// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import android.content.Context
import android.view.View
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Compose 렌더러: 스트리밍 tail의 열린 펜스는 다이어그램·하이라이터 없이 원문으로 그리고, 받는 중이 끝나면 바꾼다. */
class ReceivingCodeBlockComposeTest {
    @get:Rule val compose = createComposeRule()

    private object PreviewDiagram : RichMarkdownDiagramRendering {
        override val languages = setOf("diagram")
        override fun createView(context: Context, source: String, theme: RichMarkdownTheme, onSizeChange: () -> Unit) =
            View(context)
        @Composable override fun Content(source: String, theme: RichMarkdownTheme) = BasicText("preview:$source")
    }

    private class CountingHighlighter : RichMarkdownSyntaxHighlighting {
        val calls = AtomicInteger()
        override suspend fun spans(code: String, language: String): List<RichMarkdownHighlightSpan> {
            calls.incrementAndGet()
            return emptyList()
        }
    }

    private val markdown = mutableStateOf("")
    private val streaming = mutableStateOf<RichMarkdownStreamingOptions?>(RichMarkdownStreamingOptions.Default)

    private fun show(initial: String, codeBlocks: RichMarkdownCodeBlockOptions) {
        markdown.value = initial
        compose.setContent {
            RichMarkdown(markdown.value, streaming = streaming.value, codeBlocks = codeBlocks, isDarkTheme = false)
        }
    }

    private fun count(text: String, substring: Boolean = true): Int =
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes(atLeastOneRootRequired = false).size

    private fun awaitText(text: String) = compose.waitUntil(10_000) { count(text) > 0 }

    /** 원문 fallback(펜스 줄 포함)이 아니라 파싱된 코드 본문이 보일 때까지 기다린다. */
    private fun awaitCodeBody(code: String) = compose.waitUntil(10_000) { count(code, substring = false) > 0 }

    private val diagramOptions = RichMarkdownCodeBlockOptions(diagram = PreviewDiagram)

    @Test
    fun receivingDiagramStaysPlainUntilFenceCloses() {
        show("```diagram\nA --> B", diagramOptions)
        awaitCodeBody("A --> B")
        compose.waitForIdle()
        assertEquals("받는 중에는 다이어그램을 그리지 않는다", 0, count("preview:"))

        compose.runOnIdle { markdown.value += "\n```" }
        awaitText("preview:A --> B")
    }

    @Test
    fun openFenceShowsDiagramWhenStreamEnds() {
        show("```diagram\nA --> B", diagramOptions)
        awaitCodeBody("A --> B")
        compose.waitForIdle()
        assertEquals(0, count("preview:"))

        compose.runOnIdle { streaming.value = null }
        awaitText("preview:A --> B")
    }

    @Test
    fun staticOpenFenceStillUsesDiagram() {
        streaming.value = null
        show("```diagram\nA --> B", diagramOptions)
        awaitText("preview:A --> B")
    }

    @Test
    fun nestedReceivingDiagramFollowsTailIntoQuote() {
        show("> ```diagram\n> A --> B", diagramOptions)
        awaitCodeBody("A --> B")
        compose.waitForIdle()
        assertEquals("인용 마지막 자식으로 내려간 tail도 받는 중으로 본다", 0, count("preview:"))

        compose.runOnIdle { markdown.value += "\n> ```" }
        awaitText("preview:A --> B")
    }

    @Test
    fun highlighterWaitsUntilCodeIsReceived() {
        val highlighter = CountingHighlighter()
        show("```kotlin\nval a", RichMarkdownCodeBlockOptions(highlighter = highlighter))
        awaitCodeBody("val a")
        compose.runOnIdle { markdown.value += " = 1" }
        awaitCodeBody("val a = 1")
        compose.waitForIdle()
        assertEquals("받는 중에는 하이라이터를 부르지 않는다", 0, highlighter.calls.get())

        compose.runOnIdle { markdown.value += "\n```" }
        compose.waitUntil(5_000) { highlighter.calls.get() > 0 }
        assertTrue(highlighter.calls.get() > 0)
    }
}
