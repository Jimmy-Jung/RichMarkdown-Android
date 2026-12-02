// Author: JunyoungJung
// Date: 2026-09-15

package io.github.jimmyjung.richmarkdown.compose

import android.content.ClipData
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jimmyjung.richmarkdown.RichMarkdownDiagramRendering
import io.github.jimmyjung.richmarkdown.RichMarkdownHighlightSpan
import io.github.jimmyjung.richmarkdown.RichMarkdownSyntaxHighlighting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** iOS `CodeBlockView`: 모서리 8, 본문 패딩 12, 헤더 좌우 패딩 12, 라벨-버튼 최소 간격 8. */
private val CODE_CORNER_RADIUS = 8.dp
private val CODE_BODY_PADDING = 12.dp
private val CODE_HEADER_HORIZONTAL_PADDING = 12.dp
private val CODE_HEADER_MIN_GAP = 8.dp

/** iOS 44pt hit target → 48dp (치환표 §4). 고정 크기 — 아이콘 교체로 헤더 폭이 흔들리지 않는다. */
private val COPY_BUTTON_SIZE = 48.dp
private val COPY_ICON_SIZE = 16.dp

/** iOS 다이어그램 모드 버튼: 선택 시 텍스트 색 14% 배경, 32×28 크기, 모서리 6. */
private val MODE_HIGHLIGHT_WIDTH = 32.dp
private val MODE_HIGHLIGHT_HEIGHT = 28.dp
private val MODE_HIGHLIGHT_CORNER_RADIUS = 6.dp
private const val MODE_SELECTED_ALPHA = 0.14f

/**
 * 코드 블록. 헤더(언어 라벨 + 복사) 아래에 가로 스크롤 monospace 본문.
 * 다이어그램 렌더러가 담당하는 언어면 본문만 대체하고 헤더는 남겨 원문을 항상 가져갈 수 있다.
 * `showsDiagramControls`가 켜져 있으면 다이어그램 블록은 코드·미리 보기 전환 헤더를 쓴다.
 *
 * @param isReceiving 스트리밍으로 아직 받는 중인 코드(열린 펜스). 다이어그램·하이라이터 없이 원문만 그린다.
 */
@Composable
internal fun CodeBlockView(language: String?, code: String, ctx: RenderContext, isReceiving: Boolean = false) {
    val styles = ctx.styles
    val diagram = if (isReceiving) null else ctx.codeBlocks.diagramRenderer(language)
    if (diagram != null && language != null && ctx.codeBlocks.showsDiagramControls) {
        DiagramCodeBlockView(language, code, diagram, ctx)
    } else {
        CodeBlockFrame(
            ctx,
            header = {
                // secondary 회색은 밝은 헤더 배경에서 작은 텍스트 대비(4.5:1) 미달 — 테마 텍스트 색을 쓴다 (iOS 동일).
                BasicText(language ?: "code", style = styles.codeLabel)
                Spacer(Modifier.weight(1f).widthIn(min = CODE_HEADER_MIN_GAP))
                CopyButton(code, contentDescription = "코드 복사", tint = styles.textColor)
            },
        ) {
            if (diagram != null) DiagramPreview(diagram, code, ctx) else CodeBody(language, code, ctx, highlights = !isReceiving)
        }
    }
}

/** 둥근 모서리 블록: 헤더 줄과 본문. 일반 코드 블록과 다이어그램 블록이 함께 쓴다. */
@Composable
private fun CodeBlockFrame(ctx: RenderContext, header: @Composable RowScope.() -> Unit, body: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(CODE_CORNER_RADIUS))) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(ctx.styles.codeHeaderBackground)
                .padding(horizontal = CODE_HEADER_HORIZONTAL_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            content = header,
        )
        body()
    }
}

@Composable
private fun DiagramPreview(diagram: RichMarkdownDiagramRendering, code: String, ctx: RenderContext) {
    Box(Modifier.fillMaxWidth().background(ctx.styles.codeBlockBackground)) {
        diagram.Content(code, ctx.theme, ctx.styles.isDark)
    }
}

private enum class DiagramMode { Source, Preview }

/**
 * iOS `DiagramCodeBlockView`: 헤더에 언어 라벨과 [복사, 코드, 미리 보기] 버튼을 두고 본문을 모드에 따라 바꾼다.
 * 기본은 미리 보기다. 코드 모드는 하이라이트 없는 원문이다 (iOS 동일).
 */
@Composable
private fun DiagramCodeBlockView(
    language: String,
    code: String,
    diagram: RichMarkdownDiagramRendering,
    ctx: RenderContext,
) {
    val styles = ctx.styles
    var mode by remember { mutableStateOf(DiagramMode.Preview) }
    CodeBlockFrame(
        ctx,
        header = {
            BasicText(
                language,
                Modifier.weight(1f).semantics { heading() },
                style = styles.codeLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(CODE_HEADER_MIN_GAP))
            CopyButton(code, contentDescription = "코드 복사", tint = styles.textColor)
            DiagramModeButton("코드", mode == DiagramMode.Source, styles.textColor, { mode = DiagramMode.Source }) {
                drawCodeSymbol(it)
            }
            DiagramModeButton("미리 보기", mode == DiagramMode.Preview, styles.textColor, { mode = DiagramMode.Preview }) {
                drawPlayFill(it)
            }
        },
    ) {
        when (mode) {
            DiagramMode.Source -> CodeBody(language, code, ctx, highlights = false)
            DiagramMode.Preview -> DiagramPreview(diagram, code, ctx)
        }
    }
}

/** 48dp 터치 영역 안에 선택 표시용 32×28dp 하이라이트를 둔다 (iOS 44pt 안 32×28pt). */
@Composable
private fun DiagramModeButton(
    label: String,
    selected: Boolean,
    tint: Color,
    onClick: () -> Unit,
    drawIcon: DrawScope.(Color) -> Unit,
) {
    Box(
        Modifier
            .size(COPY_BUTTON_SIZE)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(MODE_HIGHLIGHT_WIDTH, MODE_HIGHLIGHT_HEIGHT)
                .background(
                    if (selected) tint.copy(alpha = MODE_SELECTED_ALPHA) else Color.Transparent,
                    RoundedCornerShape(MODE_HIGHLIGHT_CORNER_RADIUS),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(COPY_ICON_SIZE)) { drawIcon(tint) }
        }
    }
}

@Composable
private fun CodeBody(language: String?, code: String, ctx: RenderContext, highlights: Boolean) {
    val highlighter = ctx.codeBlocks.highlighter.takeIf { highlights }
    // state 자체를 언어·구현 인스턴스별로 분리한다. 다른 언어·구현의 색은 섞지 않는다.
    // codeBlocks의 equals는 구현체의 값 동등성이 아니라 참조 동일성을 비교한다.
    // 원문만 바뀌면(스트리밍 tick) 새 결과가 올 때까지 이전 색을 유지한다 — plain으로 되돌렸다 다시 칠하면
    // tick마다 레이아웃이 두 번 일어나고 색이 깜빡인다. 원문 밖으로 나간 범위는 highlightedCode가 버린다.
    var spans by remember(ctx.codeBlocks, language) { mutableStateOf(emptyList<RichMarkdownHighlightSpan>()) }
    LaunchedEffect(ctx.codeBlocks, language, code, highlights) {
        val result = if (highlighter == null || language == null || code.isEmpty()) {
            emptyList()
        } else {
            highlightSpans(highlighter, code, language)
        }
        // 이전 원문의 이펙트도 같은 state에 쓴다. 취소를 무시한 구현체(계약상 허용)의 늦은 결과가
        // 새 원문의 색을 덮지 않게 쓰기 직전에 확인한다 — 취소(재구성 적용)와 대입이 모두 main이라 사이에 끼지 않는다.
        ensureActive()
        spans = result
    }
    val styles = ctx.styles
    val text = remember(code, spans, styles) { highlightedCode(code, spans, styles) }
    Box(
        Modifier
            .fillMaxWidth()
            .background(styles.codeBlockBackground)
            .horizontalScroll(rememberScrollState()),
    ) {
        BasicText(text, Modifier.padding(CODE_BODY_PADDING), style = styles.code)
    }
}

/** 하이라이트 실패는 plain (계약 §7). 구현체는 예외를 던지지 않기로 했지만 fail-open을 여기서도 지킨다. */
private suspend fun highlightSpans(
    highlighter: RichMarkdownSyntaxHighlighting,
    code: String,
    language: String,
): List<RichMarkdownHighlightSpan> = try {
    highlighter.spans(code, language)
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    emptyList()
}

/** iOS `RichMarkdownHighlightSegments`: 시작 순 정렬, 겹침·빈 범위·원문 밖 범위는 건너뛴다. 원문은 바꾸지 않는다. */
private fun highlightedCode(
    code: String,
    spans: List<RichMarkdownHighlightSpan>,
    styles: ResolvedTheme,
): AnnotatedString {
    if (spans.isEmpty()) return AnnotatedString(code)
    return buildAnnotatedString {
        append(code)
        var cursor = 0
        for (span in spans.sortedBy { it.range.start }) {
            val range = span.range
            if (range.start < cursor || range.isEmpty || range.end > code.length) continue
            addStyle(SpanStyle(color = styles.syntaxColor(span.kind)), range.start, range.end)
            cursor = range.end
        }
    }
}

/**
 * 코드·수식 원문 복사 버튼. iOS `CopyButton`. 아이콘은 Material 의존 없이 Canvas로 그린다.
 * ponytail: 체크 표시는 다시 누를 때까지 유지한다 — 타이머 복귀는 UI 테스트 idle을 붙잡는다 (iOS 동일).
 */
@Composable
internal fun CopyButton(text: String, contentDescription: String, tint: Color) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(text) { mutableStateOf(false) }
    Box(
        Modifier
            .size(COPY_BUTTON_SIZE)
            .clickable(role = Role.Button) {
                // 원래 구분자를 포함한 원문 source를 그대로 넣는다.
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, text))) }
                copied = true
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(COPY_ICON_SIZE)) { if (copied) drawCheckmark(tint) else drawDocOnDoc(tint) }
    }
}

/** SF Symbol `doc.on.doc` 대응: 겹친 둥근 사각 둘. */
private fun DrawScope.drawDocOnDoc(tint: Color) {
    val s = size.minDimension
    val stroke = Stroke(width = s * 0.1f)
    val radius = CornerRadius(s * 0.12f)
    val doc = Size(s * 0.62f, s * 0.72f)
    drawRoundRect(tint, topLeft = Offset(s * 0.05f, s * 0.28f), size = doc, cornerRadius = radius, style = stroke)
    drawRoundRect(tint, topLeft = Offset(s * 0.33f, 0f), size = doc, cornerRadius = radius, style = stroke)
}

/** SF Symbol `checkmark` 대응. */
private fun DrawScope.drawCheckmark(tint: Color) {
    val s = size.minDimension
    val path = Path().apply {
        moveTo(s * 0.15f, s * 0.52f)
        lineTo(s * 0.4f, s * 0.78f)
        lineTo(s * 0.86f, s * 0.24f)
    }
    drawPath(path, tint, style = Stroke(width = s * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** SF Symbol `chevron.left.forwardslash.chevron.right` 대응: `</>`. */
private fun DrawScope.drawCodeSymbol(tint: Color) {
    val s = size.minDimension
    val stroke = Stroke(width = s * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val leftChevron = Path().apply {
        moveTo(s * 0.3f, s * 0.25f)
        lineTo(s * 0.05f, s * 0.5f)
        lineTo(s * 0.3f, s * 0.75f)
    }
    val rightChevron = Path().apply {
        moveTo(s * 0.7f, s * 0.25f)
        lineTo(s * 0.95f, s * 0.5f)
        lineTo(s * 0.7f, s * 0.75f)
    }
    drawPath(leftChevron, tint, style = stroke)
    drawPath(rightChevron, tint, style = stroke)
    drawLine(tint, Offset(s * 0.58f, s * 0.15f), Offset(s * 0.42f, s * 0.85f), strokeWidth = s * 0.1f, cap = StrokeCap.Round)
}

/** SF Symbol `play.fill` 대응: 채운 오른쪽 삼각형. */
private fun DrawScope.drawPlayFill(tint: Color) {
    val s = size.minDimension
    val triangle = Path().apply {
        moveTo(s * 0.22f, s * 0.12f)
        lineTo(s * 0.88f, s * 0.5f)
        lineTo(s * 0.22f, s * 0.88f)
        close()
    }
    drawPath(triangle, tint)
}
