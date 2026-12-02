// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jimmyjung.richmarkdown.core.CodeFence
import io.github.jimmyjung.richmarkdown.core.DollarMathOptions
import io.github.jimmyjung.richmarkdown.core.ParsedBlock
import io.github.jimmyjung.richmarkdown.view.AppearanceKey
import io.github.jimmyjung.richmarkdown.view.BlockViewBuilder
import io.github.jimmyjung.richmarkdown.view.IncrementalRebuild
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** View 렌더러: 스트리밍 tail의 열린 펜스는 다이어그램·하이라이터 없이 원문으로 그리고, 받는 중이 끝나면 바꾼다. */
@RunWith(AndroidJUnit4::class)
class ReceivingCodeBlockViewTest {
    private class RecordingDiagram : RichMarkdownDiagramRendering {
        override val languages = setOf("diagram")
        val created = ArrayList<String>()
        override fun createView(context: Context, source: String, theme: RichMarkdownTheme, onSizeChange: () -> Unit): View {
            created.add(source)
            return View(context)
        }
        @Composable override fun Content(source: String, theme: RichMarkdownTheme) {}
    }

    private class CountingHighlighter : RichMarkdownSyntaxHighlighting {
        val calls = AtomicInteger()
        override suspend fun spans(code: String, language: String): List<RichMarkdownHighlightSpan> {
            calls.incrementAndGet()
            return emptyList()
        }
    }

    private val streaming = RichMarkdownStreamingOptions.Default

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    /**
     * 다이어그램 렌더러·하이라이터를 건 IncrementalRebuild. 렌더는 메인 스레드에서 하고, 하이라이트 코루틴까지
     * 끝나도록 메인 큐가 빌 때를 기다린다 — 늦게 시작한 코루틴 때문에 "호출 0회"가 거짓으로 통과하지 않게 한다.
     */
    private fun withRenderer(
        block: (render: (List<ParsedBlock>, RichMarkdownStreamingOptions?) -> Unit, stack: LinearLayout,
                diagram: RecordingDiagram, highlighter: CountingHighlighter) -> Unit,
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            val context = instrumentation.targetContext
            val diagram = RecordingDiagram()
            val highlighter = CountingHighlighter()
            val options = RichMarkdownCodeBlockOptions(highlighter = highlighter, diagram = diagram)
            val appearance = AppearanceKey(RichMarkdownTheme.Default, false, 32f, options)
            lateinit var stack: LinearLayout
            lateinit var rebuild: IncrementalRebuild
            instrumentation.runOnMainSync {
                stack = LinearLayout(context)
                rebuild = IncrementalRebuild(stack)
            }
            val render = { blocks: List<ParsedBlock>, tail: RichMarkdownStreamingOptions? ->
                instrumentation.runOnMainSync {
                    val builder = BlockViewBuilder(
                        context, RichMarkdownTheme.Default, false, DollarMathOptions.None, options, scope, {}, {},
                    )
                    rebuild.renderBlocks(blocks, emptyMap(), appearance, tail, builder)
                }
                instrumentation.waitForIdleSync()
            }
            block(render, stack, diagram, highlighter)
        } finally {
            scope.cancel()
        }
    }

    private fun code(language: String, code: String, fence: CodeFence) = ParsedBlock.CodeBlock(language, code, fence)

    @Test
    fun receivingDiagramStaysPlainAndKeepsItsViewUntilFenceCloses() = withRenderer { render, stack, diagram, _ ->
        val intro = ParsedBlock.Paragraph(emptyList())
        render(listOf(intro, code("diagram", "A", CodeFence.Open)), streaming)
        val receiving = stack.getChildAt(1)
        assertTrue("받는 중에는 다이어그램을 만들지 않는다", diagram.created.isEmpty())
        assertTrue(texts(receiving).contains("A"))

        render(listOf(intro, code("diagram", "A\nB", CodeFence.Open)), streaming)
        assertSame("받는 중 tick 사이에는 같은 코드 뷰를 제자리 갱신한다", receiving, stack.getChildAt(1))
        assertTrue(texts(receiving).contains("A\nB"))
        assertTrue(diagram.created.isEmpty())

        render(listOf(intro, code("diagram", "A\nB", CodeFence.Closed)), streaming)
        assertNotSame("펜스가 닫히면 뷰를 다시 만든다", receiving, stack.getChildAt(1))
        assertEquals(listOf("A\nB"), diagram.created)
    }

    @Test
    fun openFenceShowsDiagramWhenStreamEnds() = withRenderer { render, stack, diagram, _ ->
        render(listOf(code("diagram", "A", CodeFence.Open)), streaming)
        assertTrue(diagram.created.isEmpty())

        render(listOf(code("diagram", "A", CodeFence.Open)), null)
        assertEquals("스트림이 끝나면 열린 펜스도 다이어그램으로 그린다", listOf("A"), diagram.created)
        assertEquals(1, stack.childCount)
    }

    @Test
    fun staticOpenFenceAndClosedFenceUseDiagram() = withRenderer { render, _, diagram, _ ->
        render(listOf(code("diagram", "A", CodeFence.Open)), null)
        render(listOf(code("diagram", "A", CodeFence.Open), code("diagram", "B", CodeFence.Closed)), null)
        assertEquals("정적 문서의 열린 펜스는 지금처럼 다이어그램으로 그린다", listOf("A", "B"), diagram.created)
    }

    @Test
    fun nestedReceivingDiagramFollowsTailIntoQuote() = withRenderer { render, _, diagram, _ ->
        render(listOf(ParsedBlock.BlockQuote(listOf(code("diagram", "A", CodeFence.Open)))), streaming)
        assertTrue("인용 마지막 자식으로 내려간 tail도 받는 중으로 본다", diagram.created.isEmpty())

        render(listOf(ParsedBlock.BlockQuote(listOf(code("diagram", "A", CodeFence.Closed)))), streaming)
        assertEquals(listOf("A"), diagram.created)
    }

    @Test
    fun highlighterWaitsUntilCodeIsReceived() = withRenderer { render, _, _, highlighter ->
        render(listOf(code("kotlin", "val a", CodeFence.Open)), streaming)
        render(listOf(code("kotlin", "val a = 1", CodeFence.Open)), streaming)
        assertEquals("받는 중에는 하이라이터를 부르지 않는다", 0, highlighter.calls.get())

        render(listOf(code("kotlin", "val a = 1", CodeFence.Closed)), streaming)
        assertEquals(1, highlighter.calls.get())
    }
}
