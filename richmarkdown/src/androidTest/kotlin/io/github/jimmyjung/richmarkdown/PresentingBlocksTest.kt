// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** `RichMarkdown(presentingBlocks = …)`는 최상위 블록마다 호출되고, 감싼 내용과 블록이 함께 보인다. */
class PresentingBlocksTest {
    @get:Rule val compose = createComposeRule()

    private fun label(info: RichMarkdownBlockInfo): String = when (val kind = info.kind) {
        RichMarkdownBlockInfo.Kind.Text -> "[${info.index}:text]"
        is RichMarkdownBlockInfo.Kind.Code -> "[${info.index}:code ${kind.language} ${kind.fence}]"
        is RichMarkdownBlockInfo.Kind.Table -> "[${info.index}:table ${kind.columns}x${kind.rows}]"
        RichMarkdownBlockInfo.Kind.Math -> "[${info.index}:math]"
    }

    private fun awaitText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    @Test
    fun wrapsEveryTopLevelBlockAndStillDrawsIt() {
        val seen = CopyOnWriteArrayList<String>()
        val markdown = "첫 문단\n\n- 항목 하나\n- 항목 둘\n\n```kotlin\nval a = 1\n```"
        compose.setContent {
            RichMarkdown(
                markdown,
                isDarkTheme = false,
                presentingBlocks = { info, block ->
                    seen.add(label(info))
                    Column {
                        BasicText(label(info))
                        block()
                        info.codeSource?.let { BasicText("received:$it") }
                    }
                },
            )
        }
        awaitText("[2:code kotlin Closed]")
        compose.onNodeWithText("[0:text]").assertExists()
        compose.onNodeWithText("[1:text]").assertExists()
        compose.onNodeWithText("첫 문단").assertExists()
        compose.onNodeWithText("항목 둘").assertExists()
        compose.onNodeWithText("val a = 1").assertExists()
        compose.onNodeWithText("received:val a = 1\n").assertExists()
        compose.runOnIdle {
            assertEquals(listOf("[0:text]", "[1:text]", "[2:code kotlin Closed]"), seen.distinct())
        }
    }

    @Test
    fun sourceComesFromDisplayedStreamingDocument() {
        val markdown = mutableStateOf("앞 문단\n\n```kotlin\nval a")
        compose.setContent {
            RichMarkdown(
                markdown.value,
                streaming = RichMarkdownStreamingOptions.Default,
                isDarkTheme = false,
                presentingBlocks = { info, block ->
                    Column {
                        block()
                        if (info.isLast) BasicText("last-source:${info.source}")
                    }
                },
            )
        }
        awaitText("last-source:```kotlin\nval a")

        compose.runOnIdle { markdown.value += " = 1\n```" }
        awaitText("last-source:```kotlin\nval a = 1\n```")
    }
}
