// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import io.github.jimmyjung.richmarkdown.RichMarkdownBlockInfo.Fence
import io.github.jimmyjung.richmarkdown.RichMarkdownBlockInfo.Kind
import io.github.jimmyjung.richmarkdown.core.DollarMathOptions
import io.github.jimmyjung.richmarkdown.core.RichMarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `presentingBlocks`에 넘기는 블록 정보와 받은 그대로의 코드 원문(iOS `RichMarkdownBlockInfo.codeSource`). */
class RichMarkdownBlockInfoTest {

    private fun infos(markdown: String): List<RichMarkdownBlockInfo> {
        val document = RichMarkdownParser.parse(markdown, DollarMathOptions.None)
        return document.blocks.mapIndexed { index, block ->
            RichMarkdownBlockInfo.of(
                index = index,
                isLast = index == document.blocks.lastIndex,
                range = document.blockSourceRanges.getOrNull(index),
                documentSource = markdown,
                block = block,
            )
        }
    }

    @Test
    fun kindsIndexesAndSourcesFollowTopLevelBlocks() {
        val code = "```swift\nlet a = 1\n```"
        val markdown = "# 제목\n\n$code\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n\\[x\\]\n\n[ref]: https://example.com"
        val blocks = infos(markdown)

        assertEquals(
            listOf(Kind.Text, Kind.Code("swift", Fence.Closed), Kind.Table(columns = 2, rows = 1), Kind.Math),
            blocks.map { it.kind },
        )
        assertEquals(listOf(0, 1, 2, 3), blocks.map { it.index })
        assertEquals(listOf(false, false, false, true), blocks.map { it.isLast })
        assertEquals("# 제목", blocks[0].source)
        assertEquals(code, blocks[1].source)
        val start = markdown.indexOf(code)
        assertEquals(start until start + code.length, blocks[1].sourceRangeUtf16)
        assertEquals("let a = 1\n", blocks[1].codeSource)
        assertNull("코드 블록이 아니면 codeSource가 없다", blocks[0].codeSource)
    }

    @Test
    fun closedFenceKeepsOriginalCrlfAndTabs() {
        val info = infos("```swift\r\n\tlet a\r\n\r\n```").single()
        assertEquals(Kind.Code("swift", Fence.Closed), info.kind)
        assertEquals("\tlet a\r\n\r\n", info.codeSource)
    }

    @Test
    fun openFenceKeepsEverythingAfterOpeningLine() {
        val info = infos("```kotlin\r\nval a\r\n\tval b").single()
        assertEquals(Kind.Code("kotlin", Fence.Open), info.kind)
        assertEquals("val a\r\n\tval b", info.codeSource)
    }

    @Test
    fun indentedCodeUsesParsedCode() {
        val info = infos("    let a\n    let b").single()
        assertEquals(Kind.Code(null, Fence.Indented), info.kind)
        assertEquals("let a\nlet b", info.codeSource)
    }

    @Test
    fun openingLineWithoutNewlineFallsBackToParsedCode() {
        val info = infos("```swift").single()
        assertEquals(Kind.Code("swift", Fence.Open), info.kind)
        assertEquals("", info.codeSource)
    }

    @Test
    fun fencedBodyTreatsCrLfAsOneLineEnding() {
        assertEquals("A\r", RichMarkdownBlockInfo.fencedBody("```\rA\r```", Fence.Closed))
        assertEquals("A\r\n", RichMarkdownBlockInfo.fencedBody("```\r\nA\r\n```", Fence.Closed))
        assertEquals("", RichMarkdownBlockInfo.fencedBody("```\r\n```", Fence.Closed))
        assertEquals("A\r\nB", RichMarkdownBlockInfo.fencedBody("```\r\nA\r\nB", Fence.Open))
        assertNull(RichMarkdownBlockInfo.fencedBody("```\nA\n```", Fence.Indented))
        assertNull(RichMarkdownBlockInfo.fencedBody("```", Fence.Open))
    }

    @Test
    fun streamingPrefixAndFinalDocumentShareBlockStarts() {
        val prefix = "앞 문단\n\n```mermaid\ngraph TD"
        val preview = infos(prefix)
        val final = infos("$prefix\nA --> B\n```")
        assertEquals(preview.map { it.sourceRangeUtf16?.first }, final.map { it.sourceRangeUtf16?.first })
        assertEquals(Kind.Code("mermaid", Fence.Open), preview.last().kind)
        assertEquals(Kind.Code("mermaid", Fence.Closed), final.last().kind)
        assertTrue(final.last().isLast)
        assertFalse(final.first().isLast)
    }
}
