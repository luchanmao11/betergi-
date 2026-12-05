package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueOptionSelectorTest {

    private val options = listOf("要我陪你去吗", "我还有其他事", "再见")

    @Test
    fun `prefers priority option`() {
        val choice = DialogueOptionSelector.choose(options, listOf("陪你去"))
        assertEquals(0, choice?.index)
    }

    @Test
    fun `falls back to first option`() {
        val choice = DialogueOptionSelector.choose(options, listOf("不存在的选项"))
        assertEquals(0, choice?.index)
    }

    @Test
    fun `empty options yield null`() {
        assertNull(DialogueOptionSelector.choose(emptyList(), listOf("x")))
    }

    @Test
    fun `npc whitelist check`() {
        assertTrue(DialogueOptionSelector.matchesNpc("安娜", listOf("安娜")))
        assertTrue(DialogueOptionSelector.matchesNpc("安娜", emptyList()))
        assertFalse(DialogueOptionSelector.matchesNpc("凯亚", listOf("安娜")))
        assertFalse(DialogueOptionSelector.matchesNpc(null, listOf("安娜")))
    }
}

class CommissionCompletionProbeTest {

    @Test
    fun `detects completion toast`() {
        assertTrue(CommissionCompletionProbe.isCompleted("委托完成"))
        assertTrue(CommissionCompletionProbe.isCompleted("每日委托已完成"))
        assertFalse(CommissionCompletionProbe.isCompleted("委托进行中"))
        assertFalse(CommissionCompletionProbe.isCompleted(""))
    }

    @Test
    fun `detects all daily completed`() {
        assertTrue(CommissionCompletionProbe.isAllDailyCompleted("今日委托 全部完成"))
        assertFalse(CommissionCompletionProbe.isAllDailyCompleted("今日委托 2/4"))
    }
}