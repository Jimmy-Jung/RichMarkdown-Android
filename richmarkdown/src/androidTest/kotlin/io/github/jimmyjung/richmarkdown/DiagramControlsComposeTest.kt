// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import android.content.Context
import android.view.View
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Compose 다이어그램 블록의 복사·코드·미리 보기 컨트롤 (iOS `showsDiagramControls`). */
class DiagramControlsComposeTest {
    @get:Rule val compose = createComposeRule()

    private object PreviewDiagram : RichMarkdownDiagramRendering {
        override val languages = setOf("diagram")
        override fun createView(context: Context, source: String, theme: RichMarkdownTheme, onSizeChange: () -> Unit) =
            View(context)
        @Composable override fun Content(source: String, theme: RichMarkdownTheme) = BasicText("preview:$source")
    }

    private val markdown = mutableStateOf("")
    private val withControls = RichMarkdownCodeBlockOptions(diagram = PreviewDiagram, showsDiagramControls = true)

    private fun show(
        initial: String,
        codeBlocks: RichMarkdownCodeBlockOptions = withControls,
        streaming: RichMarkdownStreamingOptions? = null,
    ) {
        markdown.value = initial
        compose.setContent {
            RichMarkdown(markdown.value, streaming = streaming, codeBlocks = codeBlocks, isDarkTheme = false)
        }
    }

    private fun countText(text: String, substring: Boolean = true): Int =
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes(atLeastOneRootRequired = false).size

    private fun countDescription(label: String): Int =
        compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes(atLeastOneRootRequired = false).size

    private fun awaitText(text: String, substring: Boolean = true) =
        compose.waitUntil(10_000) { countText(text, substring) > 0 }

    private fun assertNoModeButtons() {
        assertEquals(0, countDescription("코드"))
        assertEquals(0, countDescription("미리 보기"))
    }

    @Test
    fun controlsOffKeepsStandardDiagramBlock() {
        show("```diagram\nA --> B\n```", RichMarkdownCodeBlockOptions(diagram = PreviewDiagram))
        awaitText("preview:A --> B")
        assertNoModeButtons()
        assertEquals(1, countDescription("코드 복사"))
    }

    @Test
    fun controlsOnStartInPreviewAndSwitchModes() {
        show("```diagram\nA --> B\n```")
        awaitText("preview:A --> B")
        assertEquals(1, countDescription("코드 복사"))
        compose.onNodeWithContentDescription("미리 보기").assertIsSelected()
        compose.onNodeWithContentDescription("코드").assertIsNotSelected()
        assertEquals("미리 보기에서는 원문 본문을 그리지 않는다", 0, countText("A --> B", substring = false))
        assertEquals(1, compose.onAllNodes(hasText("diagram") and isHeading()).fetchSemanticsNodes().size)

        compose.onNodeWithContentDescription("코드").performClick()
        awaitText("A --> B", substring = false)
        assertEquals(0, countText("preview:"))
        compose.onNodeWithContentDescription("코드").assertIsSelected()
        compose.onNodeWithContentDescription("미리 보기").assertIsNotSelected()

        compose.onNodeWithContentDescription("미리 보기").performClick()
        awaitText("preview:A --> B")
        assertEquals(0, countText("A --> B", substring = false))
        compose.onNodeWithContentDescription("미리 보기").assertIsSelected()
    }

    @Test
    fun receivingDiagramShowsPlainCodeWithoutControls() {
        show("```diagram\nA --> B", streaming = RichMarkdownStreamingOptions.Default)
        awaitText("A --> B", substring = false)
        compose.waitForIdle()
        assertNoModeButtons()
        assertEquals(0, countText("preview:"))

        compose.runOnIdle { markdown.value += "\n```" }
        awaitText("preview:A --> B")
        assertEquals(1, countDescription("미리 보기"))
    }

    @Test
    fun nonDiagramLanguageHasNoControls() {
        show("```kotlin\nval a = 1\n```")
        awaitText("val a = 1", substring = false)
        assertNoModeButtons()
        assertEquals(1, countDescription("코드 복사"))
    }
}
