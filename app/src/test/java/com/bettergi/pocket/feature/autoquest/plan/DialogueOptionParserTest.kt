package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DialogueOptionParserTest {

    @Test
    fun `parses options top to bottom`() {
        val text = """
            1. 要我陪你去吗
            2、我还有其他事
            再见。
        """.trimIndent()
        assertEquals(listOf("要我陪你去吗", "我还有其他事", "再见"), DialogueOptionParser.parse(text))
    }

    @Test
    fun `drops ui noise`() {
        val text = """
            自动
            跳过
            ◆ 前往山底
            历史记录
        """.trimIndent()
        assertEquals(listOf("前往山底"), DialogueOptionParser.parse(text))
    }

    @Test
    fun `blank input yields empty list`() {
        assertEquals(emptyList<String>(), DialogueOptionParser.parse("  "))
    }

    @Test
    fun `speaker extraction`() {
        assertEquals("安娜", DialogueOptionParser.speaker("安娜\n要我陪你去吗"))
        assertNull(DialogueOptionParser.speaker(""))
    }
}
