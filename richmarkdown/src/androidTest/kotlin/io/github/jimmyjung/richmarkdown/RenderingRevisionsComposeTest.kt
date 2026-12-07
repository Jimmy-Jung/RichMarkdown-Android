// Author: JunyoungJung
// Date: 2026-12-07

package io.github.jimmyjung.richmarkdown

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

class RenderingRevisionsComposeTest {
    @get:Rule val compose = createComposeRule()

    private data class Input(val id: UUID, val markdown: String, val reportDisplay: Boolean = false)

    @Test
    fun retainsDraftThroughCitationRewriteAndHidesItOnRetry() {
        val heading = "# 제목\n\n"
        val draftBody = "첫 문단입니다"
        val finalBody = "첫 [출처](https://example.com) 문단입니다"
        val retryBody = "$finalBody 새 답변"
        val draft = Input(UUID.randomUUID(), heading + draftBody)
        val final = draft.copy(markdown = heading + finalBody, reportDisplay = true)
        val retry = final.copy(id = UUID.randomUUID(), markdown = heading + retryBody)
        val input = mutableStateOf(draft)
        val darkTheme = mutableStateOf(false)
        val displayedBlocks = CopyOnWriteArrayList<Pair<Input, String>>()
        val displayEvents = CopyOnWriteArrayList<Input>()

        compose.setContent {
            val requested = input.value
            RichMarkdown(
                requested.markdown,
                revisionId = requested.id,
                isDarkTheme = darkTheme.value,
                onDisplay = if (requested.reportDisplay) ({ displayEvents += requested }) else null,
                presentingBlocks = { info, block ->
                    if (info.isLast) SideEffect { displayedBlocks.add(requested to info.source) }
                    block()
                },
            )
        }

        awaitText(draftBody)
        assertTrue(displayEvents.isEmpty())

        val alreadyDisplayed = draft.copy(reportDisplay = true)
        compose.runOnIdle { input.value = alreadyDisplayed }
        compose.waitUntil(10_000) { displayEvents.contains(alreadyDisplayed) }

        compose.runOnIdle { input.value = final }
        awaitText("첫 출처 문단입니다")
        compose.waitUntil(10_000) { displayEvents.contains(final) }
        assertTrue("최종본을 준비하는 첫 composition에서 직전 문단을 표시해야 한다", (final to draftBody) in displayedBlocks)
        assertTrue((final to finalBody) in displayedBlocks)

        compose.runOnIdle { darkTheme.value = true }
        compose.waitForIdle()
        assertEquals(listOf(alreadyDisplayed, final), displayEvents.toList())

        compose.runOnIdle { input.value = retry }
        awaitText("첫 출처 문단입니다 새 답변")
        compose.waitUntil(10_000) { displayEvents.contains(retry) }
        assertFalse("새 ID의 요청에서는 이전 문단이 한 번도 표시되면 안 된다", (retry to finalBody) in displayedBlocks)
        assertEquals(listOf(alreadyDisplayed, final, retry), displayEvents.toList())
    }

    private fun awaitText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }
}
