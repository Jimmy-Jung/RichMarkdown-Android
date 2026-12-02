// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import io.github.jimmyjung.richmarkdown.core.CodeFence
import io.github.jimmyjung.richmarkdown.core.ParsedBlock
import io.github.jimmyjung.richmarkdown.core.Utf16Range

/**
 * `RichMarkdown(presentingBlocks = …)`가 최상위 블록마다 넘기는 정보 (iOS `RichMarkdownBlockInfo`).
 *
 * 원문 위치는 표시 중인 블록을 만든 bounded 원문 기준 UTF-16 code unit이다. 스트리밍 중에는 새 parse가
 * 게시되기 전까지 이전 prefix 문서를 보여 주므로, 요청한 `markdown`이 아니라 그 prefix를 기준으로 한다.
 */
class RichMarkdownBlockInfo internal constructor(
    /** 문서 안 최상위 블록 순서. 0부터. */
    val index: Int,
    /** 문서의 마지막 블록인가. 스트리밍 중에는 아직 받는 중인 블록이다. */
    val isLast: Boolean,
    /** 원문 UTF-16 범위. 위치를 모르면 null. */
    val sourceRangeUtf16: IntRange?,
    val kind: Kind,
    private val documentSource: String,
    private val parsedCode: String?,
) {
    sealed interface Kind {
        /** 문단·제목·인용·목록·구분선처럼 아래 종류가 아닌 블록. */
        data object Text : Kind

        data class Code(val language: String?, val fence: Fence) : Kind

        data class Table(val columns: Int, val rows: Int) : Kind

        data object Math : Kind
    }

    /** 코드 블록의 펜스 상태. [Open]은 닫는 펜스를 아직 받지 못했다. [Indented]는 들여쓰기 코드 블록이다. */
    enum class Fence { Open, Closed, Indented }

    /** 이 블록의 원문 조각. 범위를 모르면 빈 문자열. */
    val source: String
        get() = sourceRangeUtf16?.let { documentSource.substring(it.first, it.last + 1) } ?: ""

    /**
     * 받은 그대로의 코드 원문. 원래 줄바꿈(`\r\n` 포함)과 들여쓰기를 보존한다. 코드 블록이 아니면 null.
     * 펜스 줄을 찾을 수 없거나 들여쓰기 코드면 파싱된 코드를 돌려준다.
     */
    val codeSource: String?
        get() {
            val fence = (kind as? Kind.Code)?.fence ?: return null
            return fencedBody(source, fence) ?: parsedCode
        }

    internal companion object {
        fun of(index: Int, isLast: Boolean, range: Utf16Range?, documentSource: String, block: ParsedBlock): RichMarkdownBlockInfo {
            val kind = when (block) {
                is ParsedBlock.CodeBlock -> Kind.Code(block.language, block.fence.toPublic())
                is ParsedBlock.Table -> Kind.Table(columns = block.table.header.size, rows = block.table.rows.size)
                is ParsedBlock.BlockMath -> Kind.Math
                else -> Kind.Text
            }
            return RichMarkdownBlockInfo(
                index = index,
                isLast = isLast,
                sourceRangeUtf16 = range?.let { it.start until it.end },
                kind = kind,
                documentSource = documentSource,
                parsedCode = (block as? ParsedBlock.CodeBlock)?.code,
            )
        }

        private fun CodeFence.toPublic(): Fence = when (this) {
            CodeFence.Open -> Fence.Open
            CodeFence.Closed -> Fence.Closed
            CodeFence.Indented -> Fence.Indented
        }

        /**
         * 펜스 코드 원문에서 여는 펜스 줄과 닫는 펜스 줄을 뺀 본문 (iOS `fencedBody`).
         * 열린 펜스는 여는 줄 다음부터 끝까지, 닫힌 펜스는 닫는 줄 앞 줄바꿈까지 포함한다.
         * 줄바꿈은 CommonMark 줄 끝인 `\n`, `\r\n`, `\r`이며 `\r\n`은 한 덩어리로 본다.
         */
        fun fencedBody(source: String, fence: Fence): String? {
            if (fence == Fence.Indented) return null
            val openerEnd = source.indexOfAny(LINE_ENDINGS)
            if (openerEnd < 0) return null
            val begin = if (source.startsWith("\r\n", openerEnd)) openerEnd + 2 else openerEnd + 1
            if (fence == Fence.Open) return source.substring(begin)
            // 마지막 줄바꿈이 `\r\n`이어도 마지막 글자는 `\n`이라 +1이 줄바꿈 끝이다.
            val closerStart = source.lastIndexOfAny(LINE_ENDINGS)
            return source.substring(begin, closerStart + 1)
        }

        private val LINE_ENDINGS = charArrayOf('\n', '\r')
    }
}
