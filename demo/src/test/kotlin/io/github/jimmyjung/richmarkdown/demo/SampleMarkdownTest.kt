// Author: JunyoungJung
// Date: 2026-12-02

package io.github.jimmyjung.richmarkdown.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 받는 중 화면(`--ez receiving true`)이 쓰는 원문이 Mermaid 펜스 안쪽에서 끝나는지 확인한다. */
class SampleMarkdownTest {

    @Test
    fun receivingSampleEndsInsideTheOpenMermaidFence() {
        val receiving = SampleMarkdown.codeBlockExtensionsReceiving

        assertTrue(SampleMarkdown.codeBlockExtensions.startsWith(receiving))
        // 여는 펜스 하나만 있고 닫는 펜스는 아직 없다.
        assertEquals(1, Regex("```").findAll(receiving).count())
        assertTrue(receiving.contains("```mermaid\nflowchart TD\n"))
        assertTrue(receiving.endsWith("S --> K[상위 k개 재순위]\n"))
    }
}
