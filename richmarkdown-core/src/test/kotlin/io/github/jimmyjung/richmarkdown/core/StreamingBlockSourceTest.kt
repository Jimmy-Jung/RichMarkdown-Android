// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** iOS `StreamingBlockSourceTests` 이식. 스트리밍 prefix와 완성 문서의 블록 범위·펜스 상태를 비교한다. */
class StreamingBlockSourceTest {

    @Test
    fun lateReferenceResolvesWithoutMovingExistingBlocks() {
        val prefix = "[Swift 공식 문서][swift]\n\n~~~swift\nlet value = 1\n~~~"
        val preview = parse(prefix)
        val final = parse(prefix + "\n\n[swift]: https://swift.org")
        assertEquals(preview.blockSourceRanges, final.blockSourceRanges)
        assertEquals(2, final.blocks.size)
        val runs = assertIs<ParsedBlock.Paragraph>(final.blocks.first()).runs
        assertTrue(
            runs.any {
                val content = it.content
                content is InlineContent.Link &&
                    content.text == "Swift 공식 문서" &&
                    content.destination.toString() == "https://swift.org"
            },
        )
    }

    @Test
    fun fenceStatusIsIndependentForEachDiagram() {
        val prefix = "~~~~mermaid\nflowchart LR\nA --> B\n~~~~\n\n> ```mermaid\n> graph TD\n> X --> Y"
        val preview = parse(prefix)
        val final = parse(prefix + "\n> ```")
        assertEquals(listOf(CodeFence.Closed, CodeFence.Open), fences(preview.blocks))
        assertEquals(listOf(CodeFence.Closed, CodeFence.Closed), fences(final.blocks))
        assertEquals(preview.blockSourceRanges.map { it?.start }, final.blockSourceRanges.map { it?.start })
    }

    @Test
    fun fencedSourceRangePreservesOriginalCRLFAndTabs() {
        val body = "\tlet value = \"**literal**\"  \r\n\r\n"
        val code = "```swift title=example\r\n" + body + "```"
        val source = "한글 👩‍💻\r\n\r\n" + code + "\r\n"
        val document = parse(source)
        val range = assertNotNull(document.blockSourceRanges.last())
        assertEquals(code, source.substring(range.start, range.end))
        assertEquals(listOf(CodeFence.Closed), fences(document.blocks))
    }

    @Test
    fun indentedMarkerDoesNotCloseTopLevelFence() {
        assertEquals(listOf(CodeFence.Open), fences(parse("```swift\n    ```").blocks))
        assertEquals(listOf(CodeFence.Indented), fences(parse("    ```swift\n    let value = 1").blocks))
    }

    @Test
    fun indentedMarkerDoesNotCloseQuotedFence() {
        val source = "> ```swift\n>     ```"
        assertEquals(listOf(CodeFence.Open), fences(parse(source).blocks))
        assertEquals(listOf(CodeFence.Closed), fences(parse(source + "\n> ```").blocks))
    }

    private fun parse(source: String): ParsedDocument = RichMarkdownParser.parse(source, DollarMathOptions.None)

    private fun fences(blocks: List<ParsedBlock>): List<CodeFence> = blocks.flatMap { block ->
        when (block) {
            is ParsedBlock.CodeBlock -> listOf(block.fence)
            is ParsedBlock.BlockQuote -> fences(block.children)
            else -> emptyList()
        }
    }
}
