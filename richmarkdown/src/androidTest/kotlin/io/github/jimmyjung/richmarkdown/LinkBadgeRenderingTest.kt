// Author: JunyoungJung
// Date: 2026-12-04

package io.github.jimmyjung.richmarkdown

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LinkBadgeRenderingTest {
    @get:Rule val compose = createComposeRule()

    private val badge = RichMarkdownLinkBadge(
        hosts = setOf("Cite.Example"),
        background = RichMarkdownColor.rgb(light = 0x28DB81, dark = 0x2B5B98),
        foreground = RichMarkdownColor.rgb(light = 0x40217C, dark = 0xFFD847),
    )
    private val plainMarkdown = "앞 시작 [문서](https://cite.example.org/b) [출처](https://cite.example:8443/a)"
    private val plainText = "앞 시작 문서 출처"
    private val badgeText = "앞 시작 문서 \u2002출처\u2002"
    private val green = Color(0xFF28DB81)
    private val blue = Color(0xFF2B5B98)
    private val purple = Color(0xFF40217C)
    private val regularLink = Color(0xFF0A4FB8)
    private val destinations = listOf("https://cite.example:8443/a", "https://cite.example.org/b")

    @Test
    fun composeRendersHostBadgeAndOpensBothLinksDuringStreaming() {
        val markdown = mutableStateOf("앞 시작")
        val theme = mutableStateOf(RichMarkdownTheme(linkBadge = badge))
        val dark = mutableStateOf(false)
        val opened = mutableListOf<String>()
        compose.setContent {
            RichMarkdown(
                markdown.value,
                modifier = Modifier.background(Color.White),
                theme = theme.value,
                streaming = RichMarkdownStreamingOptions.Default,
                onOpenLink = { opened += it.toString() },
                isDarkTheme = dark.value,
            )
        }
        awaitComposeText("앞 시작")
        compose.runOnIdle { markdown.value = plainMarkdown }
        awaitComposeText(badgeText)
        val node = compose.onNodeWithText(badgeText)
        val image = node.captureToImage()
        assertCapsule(image, green)
        assertTrue(containsColor(image, purple))
        assertTrue(containsColor(image, regularLink))

        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        for (label in listOf("출처", "문서")) {
            val center = layout.getBoundingBox(badgeText.indexOf(label)).center
            node.performTouchInput { click(center) }
        }
        compose.runOnIdle {
            assertEquals(destinations, opened)
            dark.value = true
        }
        assertCapsule(node.captureToImage(), blue)

        compose.runOnIdle { theme.value = RichMarkdownTheme.Default }
        awaitComposeText(plainText)
        assertFalse(containsColor(compose.onNodeWithText(plainText).captureToImage(), blue))
    }

    @Test
    fun viewRendersHostBadgeAndOpensBothLinksDuringStreaming() {
        val markdown = mutableStateOf("앞 시작")
        val theme = mutableStateOf(RichMarkdownTheme(linkBadge = badge))
        val dark = mutableStateOf(false)
        val opened = mutableListOf<String>()
        lateinit var renderer: RichMarkdownView
        compose.setContent {
            AndroidView(
                factory = { context ->
                    RichMarkdownView(context).also {
                        renderer = it
                        it.streaming = RichMarkdownStreamingOptions.Default
                        it.onOpenLink = { uri -> opened += uri.toString() }
                    }
                },
                update = {
                    it.theme = theme.value
                    it.isDarkTheme = dark.value
                    it.markdown = markdown.value
                },
            )
        }
        fun paragraph(): TextView? = renderer.getChildAt(0) as? TextView
        fun awaitParagraph(text: String) = compose.waitUntil(10_000) {
            compose.runOnIdle {
                paragraph()?.let { it.text.toString() == text && it.width > 0 && it.height > 0 } == true
            }
        }
        awaitParagraph("앞 시작")
        compose.runOnIdle { markdown.value = plainMarkdown }
        awaitParagraph(badgeText)
        compose.runOnIdle {
            val text = checkNotNull(paragraph())
            val image = capture(text)
            assertCapsule(image, green)
            assertTrue(containsColor(image, purple))
            assertTrue(containsColor(image, regularLink))
            tap(text, "출처")
            assertEquals(listOf(destinations.first()), opened)
        }
        SystemClock.sleep(ViewConfiguration.getDoubleTapTimeout().toLong() + 1)
        compose.runOnIdle {
            tap(checkNotNull(paragraph()), "문서")
            assertEquals(destinations, opened)
            dark.value = true
        }
        compose.waitUntil(10_000) {
            compose.runOnIdle {
                paragraph()?.takeIf { it.width > 0 && it.height > 0 }?.let { containsColor(capture(it), blue) } == true
            }
        }
        compose.runOnIdle {
            assertCapsule(capture(checkNotNull(paragraph())), blue)
            theme.value = RichMarkdownTheme.Default
        }
        awaitParagraph(plainText)
        compose.runOnIdle { assertFalse(containsColor(capture(checkNotNull(paragraph())), blue)) }
    }

    private fun awaitComposeText(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun capture(view: TextView): ImageBitmap {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        view.draw(Canvas(bitmap))
        return bitmap.asImageBitmap()
    }

    private fun containsColor(image: ImageBitmap, color: Color): Boolean {
        val pixels = image.toPixelMap()
        return (0 until pixels.height).any { y -> (0 until pixels.width).any { x -> pixels[x, y] == color } }
    }

    private fun assertCapsule(image: ImageBitmap, fill: Color) {
        val pixels = image.toPixelMap()
        val widths = (0 until pixels.height).mapNotNull { y ->
            val row = (0 until pixels.width).filter { x -> pixels[x, y] == fill }
            if (row.isEmpty()) null else row.last() - row.first() + 1
        }
        assertTrue("배지 배경색이 표시되어야 한다", widths.size >= 3)
        assertTrue("배지 위아래가 가운데보다 좁아야 한다", widths.first() < widths.max() && widths.last() < widths.max())
    }

    private fun tap(text: TextView, label: String) {
        val offset = text.text.indexOf(label)
        val layout = text.layout
        val line = layout.getLineForOffset(offset)
        val x = text.totalPaddingLeft + (layout.getPrimaryHorizontal(offset) + layout.getPrimaryHorizontal(offset + 1)) / 2
        val y = text.totalPaddingTop + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
        val time = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(time, time, action, x, y, 0)
            text.dispatchTouchEvent(event)
            event.recycle()
        }
    }
}
