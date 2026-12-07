// Author: JunyoungJung
// Date: 2026-09-15

package io.github.jimmyjung.richmarkdown

import android.os.Looper
import android.util.Log
import androidx.annotation.ColorInt
import androidx.annotation.MainThread
import io.github.jimmyjung.richmarkdown.core.CoalescingWorker
import io.github.jimmyjung.richmarkdown.core.InputLimits
import io.github.jimmyjung.richmarkdown.core.MathSegment
import io.github.jimmyjung.richmarkdown.core.ParsedBlock
import io.github.jimmyjung.richmarkdown.core.ParsedDocument
import io.github.jimmyjung.richmarkdown.core.RichMarkdownParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 비동기 렌더 계약 (iOS `RichMarkdownRenderModel.swift`, DEVELOPMENT.md §4).
 *
 * main 스레드에서는 generation 관리와 게시만 한다. CPU parse/raster는 [Dispatchers.Default]에서 실행한다.
 * 게시는 2단계: (1) 수식을 원문으로 둔 [ParsedDocument], (2) 수식 이미지 hydration.
 *
 * @param scope main dispatcher 기반 scope (뷰/컴포저블 수명). worker의 perform은 이 scope에서 시작한다.
 */
class RichMarkdownRenderModel(scope: CoroutineScope) {

    /**
     * canonical 파싱 입력과 표시할 문서의 revision을 식별한다.
     * 수식 raster 설정은 포함하지 않으므로 테마/색/scale 변경 때 문서를 유지할 수 있다.
     */
    data class ParseIdentity(
        val markdown: String,
        val dollarMath: LatexDollarMathOptions,
        val wasTruncated: Boolean,
        val revisionId: UUID? = null,
    ) {
        /** 다음 파싱이 끝나기 전까지 이 문서를 표시할 수 있는가. */
        fun canDisplayWhilePreparing(next: ParseIdentity): Boolean {
            if (this == next) return true
            if (revisionId == null) return isStreamingPrefix(next)
            return revisionId == next.revisionId && dollarMath == next.dollarMath &&
                !wasTruncated && !next.wasTruncated
        }

        /**
         * 같은 문서·파싱 설정에서 이 입력이 [of]의 Markdown prefix인가.
         * 잘린 입력은 표시 상한에서 prefix 관계가 깨지므로 제외한다.
         */
        fun isStreamingPrefix(of: ParseIdentity): Boolean =
            revisionId == of.revisionId && dollarMath == of.dollarMath &&
                !wasTruncated && !of.wasTruncated &&
                of.markdown.startsWith(markdown)
    }

    data class Request(
        /** 과대 원문을 보관하지 않는 canonical bounded input이다. */
        val boundedInput: InputLimits.BoundedInput,
        val dollarMath: LatexDollarMathOptions,
        val fontSizePx: Float,
        @ColorInt val colorArgb: Int,
        /**
         * 블록(display) 수식 raster가 필요한가. View 렌더러는 블록 수식을 벡터로 그리므로 false를
         * 보낸다 — 아무도 읽지 않는 raster를 만들지 않는다. 인라인 수식 raster에는 영향이 없다.
         */
        val rastersDisplayMath: Boolean = true,
        val revisionId: UUID? = null,
    ) {
        val markdown: String get() = boundedInput.text
        val wasTruncated: Boolean get() = boundedInput.wasTruncated
        val parseIdentity: ParseIdentity get() = ParseIdentity(markdown, dollarMath, wasTruncated, revisionId)

        /**
         * markdown/파싱 조건을 제외한 raster 설정(크기·색)이 같은가.
         * 다음 파싱을 기다리는 동안 이전 이미지를 계속 써도 되는지 판정한다 —
         * 수식 raster key는 latex source 기준이라 문서 안 위치와 무관하다.
         */
        fun matchesRasterConfiguration(other: Request): Boolean =
            fontSizePx == other.fontSizePx &&
                colorArgb == other.colorArgb &&
                rastersDisplayMath == other.rastersDisplayMath

        companion object {
            /** public ingress. [InputLimits.bound]를 적용해 canonical form만 모델에 들어온다. */
            fun of(
                markdown: String,
                dollarMath: LatexDollarMathOptions,
                fontSizePx: Float,
                @ColorInt colorArgb: Int,
                rastersDisplayMath: Boolean = true,
                revisionId: UUID? = null,
            ): Request = Request(
                boundedInput = InputLimits.bound(markdown),
                dollarMath = dollarMath,
                fontSizePx = fontSizePx,
                colorArgb = colorArgb,
                rastersDisplayMath = rastersDisplayMath,
                revisionId = revisionId,
            )
        }
    }

    data class State(
        val document: ParsedDocument?,
        /** [document]를 생성한 입력이다. revision 파싱에 실패하면 실패한 입력의 식별자를 기록한다. */
        val parseIdentity: ParseIdentity?,
        val mathImages: Map<MathSegment, RenderedMath>,
        /** [mathImages]가 어느 전체 render request(크기/색 포함)로 만들어졌는지. UI는 현재 Request와 같을 때만 쓴다. */
        val imageRequest: Request?,
        /**
         * 아직 파싱되지 않은 최신 요청을 표시할 안전한 원문. 과대 입력은 [InputLimits]의 표시
         * 상한으로 잘려 있어 fallback에도 원본 전체 문자열이 전달되지 않는다.
         * [document]를 유지하는 동안에는 이전 값이 남는다.
         */
        val fallbackMarkdown: String,
    )

    private class Job(
        val generation: Int,
        val request: Request,
        /**
         * 표시 중인 문서의 스트리밍 append인가. append parse는 [ParseCache]에 넣지 않는다 —
         * tick마다 누적 원문 전체가 새 키가 되어 다른 셀의 항목을 밀어내고, 그 키는 다시 조회되지 않는다.
         */
        val isStreamingAppend: Boolean,
    )

    private val _state = MutableStateFlow(State(null, null, emptyMap(), null, ""))
    val state: StateFlow<State> = _state.asStateFlow()

    /** main에서만 쓴다. worker는 [isCurrent]로 읽기만 하므로 volatile로 충분하다. */
    @Volatile
    private var generation = 0

    private var lastRequest: Request? = null

    private val worker = CoalescingWorker<Job>(scope) { job -> runJob(job) }

    /**
     * 같은 요청 재제출은 무시한다. 컴포저블 재구성·뷰 재바인딩은 같은 값으로 다시 올 수 있다 —
     * 결과가 같으므로 게시(뷰 재구성)도 없어야 한다. 진행 중이면 그 작업이 곧 게시한다.
     */
    @MainThread
    fun submit(request: Request) {
        // JVM 단위 테스트의 android.jar stub은 두 Looper를 모두 null로 돌려줘 이 비교를 통과한다.
        check(Looper.myLooper() == Looper.getMainLooper()) { "submit은 main 스레드에서만 호출한다" }
        // 직접 생성한 Request도 fallback·cache·worker에 보관하기 전에 같은 상한을 적용한다.
        val canonical = request.copy(boundedInput = InputLimits.bound(request.boundedInput))
        if (canonical == lastRequest) return
        val current = _state.value
        val displayedIdentity = current.parseIdentity.takeIf { current.document != null }
        val nextIdentity = canonical.parseIdentity
        val parseIdentityChanged = nextIdentity != lastRequest?.parseIdentity
        val isStreamingAppend = parseIdentityChanged && displayedIdentity != null &&
            displayedIdentity != nextIdentity && displayedIdentity.isStreamingPrefix(nextIdentity)
        lastRequest = canonical
        generation += 1

        // 스트리밍 append와 같은 ID의 수정은 파싱 결과가 도착할 때까지 이전 문서와 이미지를
        // 그대로 표시한다. 이 사이에 fallback만 바뀌어 재구성되는 일을 피한다.
        if (!parseIdentityChanged) {
            _state.value = current.copy(mathImages = emptyMap(), imageRequest = null)
        } else if (!isStreamingAppend && displayedIdentity?.canDisplayWhilePreparing(nextIdentity) != true) {
            _state.value = State(null, null, emptyMap(), null, canonical.markdown)
        }

        // 캐시가 전부 있어도 여기서 동기로 게시하지 않는다(iOS 실측). 동기 게시는 셀이
        // 붙는 레이아웃 패스 안에서 리사이즈를 일으켜 스크롤이 얼어붙는다. worker 왕복
        // 뒤 publishComplete(단일 게시)로 합쳐지는 것으로 충분하다.
        //
        // generation high-water mark는 worker lock 안에서 판정한다 — 늦게 도착한 이전 job이
        // 최신 pending을 덮지 못한다.
        worker.submit(Job(generation, canonical, isStreamingAppend), generation)
    }

    /** 입력 종료 후 idle 검증용. 취소·실패 cleanup 뒤에도 실제 worker 상태를 따른다. */
    val hasOutstandingWork: Boolean
        get() = worker.hasOutstandingWork

    /** 실행 중·대기 중인 작업이 모두 끝날 때까지 기다린다. */
    suspend fun awaitIdle() = worker.awaitIdle()

    private fun isCurrent(generation: Int): Boolean = generation == this.generation

    /**
     * CPU 작업은 전부 [Dispatchers.Default]에서, 게시와 cache 삽입만 main으로 hop한다
     * (iOS `nonisolated static run` + `await model.…`). generation 확인은 volatile 읽기라
     * hop이 필요 없다. 각 단계 사이에 확인해 stale job은 이후 raster·게시를 만들지 않는다.
     */
    private suspend fun runJob(job: Job) = withContext(Dispatchers.Default) {
        // service 진입 직후 generation 확인.
        if (!isCurrent(job.generation)) return@withContext
        val request = job.request

        val cacheKey = ParseCache.key(request.markdown, request.dollarMath, request.wasTruncated)
        val newDocument = ParseCache.document(cacheKey) ?: run {
            val fresh = parseOrNull(request)
            if (fresh == null) {
                if (request.revisionId != null) {
                    onMain {
                        if (isCurrent(job.generation)) {
                            _state.value = State(null, request.parseIdentity, emptyMap(), null, request.markdown)
                        }
                    }
                }
                return@withContext
            }
            // 스트리밍 append는 저장하지 않는다. 스트림의 첫 제출(교체)만 캐시에 남긴다.
            // 확인과 삽입을 같은 main turn에서 해 그 사이 새 요청이 끼어들지 않게 한다.
            if (!job.isStreamingAppend) {
                onMain { if (isCurrent(job.generation)) ParseCache.store(cacheKey, fresh) }
            }
            fresh
        }

        if (!isCurrent(job.generation)) return@withContext

        // 표시 중인 문서와 같은 블록은 이전 인스턴스를 쓴다. 블록 컴포저블의
        // 참조 비교(strong skipping)·View 재사용 비교·StateFlow 동등 비교가 바뀌지 않은 블록에서 바로 끝난다.
        // 문서가 비워진 교체(셀 재사용)는 공유할 이전 문서가 없다. 같은 값만 바꿔 끼우므로 읽는 시점이 늦어도 안전하다.
        val parsed = _state.value.document?.let { sharingUnchangedBlocks(newDocument, it) } ?: newDocument

        // 1단계 게시: 캐시된 raster는 즉시 hydration하고, 없는 수식만 원문으로 시작한다.
        // 전부 캐시에 있으면(스트리밍 append의 일반 경우) 이것이 단일 게시다 — 이미 raster된
        // 수식이 원문으로 되돌아가는 프레임을 만들지 않는다.
        val images = HashMap<MathSegment, RenderedMath>()
        val missing = ArrayList<MathSegment>()
        for (segment in rasterSegments(parsed, request)) {
            val cached = MathRenderService.shared.cachedImage(renderKey(segment, request))
            if (cached != null) images[segment] = cached else missing.add(segment)
        }
        onMain {
            if (isCurrent(job.generation)) {
                _state.value = State(parsed, request.parseIdentity, images.toMap(), request, _state.value.fallbackMarkdown)
            }
        }
        if (missing.isEmpty()) return@withContext

        for (segment in missing) {
            // 각 수식 사이에 generation 확인. stale이면 이후 raster·cache 삽입이 없다.
            if (!isCurrent(job.generation)) return@withContext
            MathRenderService.shared.render(renderKey(segment, request))?.let { images[segment] = it }
        }

        // 최종 게시 직전 확인.
        if (!isCurrent(job.generation)) return@withContext
        onMain {
            if (isCurrent(job.generation)) {
                _state.value = _state.value.copy(mathImages = images.toMap(), imageRequest = request)
            }
        }
    }

    /**
     * D3a: commonmark-java 0.30.0은 `List.of`(API 30)를 쓴다. desugaring이 꺼진 소비 앱에서는
     * [NoSuchMethodError]/[NoClassDefFoundError]가 나므로 여기서 잡아 원문 fail-open으로 둔다
     * (document = null → fallbackMarkdown 표시). 로그는 프로세스당 1회.
     */
    private fun parseOrNull(request: Request): ParsedDocument? = try {
        RichMarkdownParser.parse(request.boundedInput, request.dollarMath.toCore())
    } catch (e: NoSuchMethodError) {
        logParserFailure(e)
    } catch (e: NoClassDefFoundError) {
        logParserFailure(e)
    } catch (e: Throwable) {
        logParserFailure(e)
    }

    private fun logParserFailure(error: Throwable): ParsedDocument? {
        if (parserFailureLogged.compareAndSet(false, true)) {
            Log.e(
                TAG,
                "Markdown 파서 실패 — 원문을 그대로 표시한다. API 30 미만은 coreLibraryDesugaring이 필요하다 (DEVELOPMENT.md D3a)",
                error,
            )
        }
        return null
    }

    private suspend inline fun onMain(crossinline block: () -> Unit) =
        withContext(Dispatchers.Main.immediate) { block() }

    private companion object {
        const val TAG = "RichMarkdown"
        val parserFailureLogged = AtomicBoolean(false)

        /**
         * 이 요청이 raster해야 하는 수식 segment (문서 순서, 중복 제거).
         *
         * 문단 중간의 표시 수식도 파서가 별도 블록으로 나누므로 display segment는 모두 BlockMath다.
         */
        fun rasterSegments(parsed: ParsedDocument, request: Request): List<MathSegment> {
            val all = parsed.allMathSegments
            return if (request.rastersDisplayMath) all else all.filter { !it.kind.isDisplay }
        }

        /**
         * [next]에서 [previous]의 같은 위치 블록과 같은(==) 블록을 그 인스턴스로 바꾼다. 인용·리스트는 자식까지 내려간다.
         * 결과는 [next]와 같다(==). 전부 같으면 [previous] 자체를 돌려준다.
         * ponytail: 바뀐 컨테이너는 동등 비교 뒤 자식을 다시 비교한다(깊이만큼 반복). 문서 크기 O(n·깊이), parse와 같은 worker에서 한다.
         */
        fun sharingUnchangedBlocks(next: ParsedDocument, previous: ParsedDocument): ParsedDocument =
            if (next == previous) previous else next.copy(blocks = shareBlocks(next.blocks, previous.blocks))

        private fun shareBlocks(next: List<ParsedBlock>, previous: List<ParsedBlock>): List<ParsedBlock> =
            next.mapIndexed { index, block -> shareBlock(block, previous.getOrNull(index)) }

        private fun shareBlock(next: ParsedBlock, previous: ParsedBlock?): ParsedBlock = when {
            previous == null -> next
            next == previous -> previous
            next is ParsedBlock.BlockQuote && previous is ParsedBlock.BlockQuote ->
                ParsedBlock.BlockQuote(shareBlocks(next.children, previous.children))
            next is ParsedBlock.UnorderedList && previous is ParsedBlock.UnorderedList ->
                ParsedBlock.UnorderedList(shareItems(next.items, previous.items))
            next is ParsedBlock.OrderedList && previous is ParsedBlock.OrderedList ->
                next.copy(items = shareItems(next.items, previous.items))
            else -> next
        }

        private fun shareItems(next: List<List<ParsedBlock>>, previous: List<List<ParsedBlock>>): List<List<ParsedBlock>> =
            next.mapIndexed { index, item ->
                val old = previous.getOrNull(index)
                when {
                    old == null -> item
                    item == old -> old
                    else -> shareBlocks(item, old)
                }
            }

        fun renderKey(segment: MathSegment, request: Request): MathRenderKey = MathRenderKey(
            latex = segment.latex,
            fontSizePx = request.fontSizePx,
            colorArgb = request.colorArgb,
            isDisplay = segment.kind.isDisplay,
        )
    }
}
