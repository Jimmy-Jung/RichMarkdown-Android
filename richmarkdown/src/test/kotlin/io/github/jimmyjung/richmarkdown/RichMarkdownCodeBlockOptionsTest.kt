// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 렌더러는 옵션 동등성으로 다시 그릴지 정한다. 다이어그램 컨트롤 플래그가 바뀌면 다른 옵션이어야 한다. */
class RichMarkdownCodeBlockOptionsTest {

    @Test
    fun diagramControlsFlagTakesPartInEquality() {
        val plain = RichMarkdownCodeBlockOptions()
        val withControls = RichMarkdownCodeBlockOptions(showsDiagramControls = true)

        assertNotEquals(plain, withControls)
        assertNotEquals(plain.hashCode(), withControls.hashCode())
        assertEquals(withControls, RichMarkdownCodeBlockOptions(showsDiagramControls = true))
        assertEquals(withControls.hashCode(), RichMarkdownCodeBlockOptions(showsDiagramControls = true).hashCode())
        assertEquals("기본값은 컨트롤을 표시하지 않는다", RichMarkdownCodeBlockOptions.None, plain)
    }
}
