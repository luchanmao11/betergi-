package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommissionSelectorTest {

    private fun catalog(): CommissionCatalog {
        val talk = CommissionPlanParser.parse(
            "对话委托", "蒙德城",
            """[{"type":"对话","data":{"skipCount":1,"priorityOptions":[],"npcWhiteList":[]}}]""",
        )
        val fight = CommissionPlanParser.parse(
            "战斗委托", "蒙德城",
            """[{"type":"地图追踪","data":"a.json","note":"清理怪物"}]""",
        )
        return CommissionCatalog.fromPlans(listOf(talk, fight))
    }

    @Test
    fun `builds queue in ocr order and reports unsupported`() {
        val entries = listOf(
            CommissionTaskListParser.Entry("对话委托", 100),
            CommissionTaskListParser.Entry("不认识的委托", 200),
            CommissionTaskListParser.Entry("战斗委托", 300),
        )
        val result = CommissionSelector.build(entries, catalog())
        assertEquals(listOf("不认识的委托"), result.unsupported)

        val queue = result.queue
        assertEquals(2, queue.snapshot().size)
        assertEquals(CommissionKind.TALK, queue.snapshot()[0].kind)
        assertEquals(CommissionKind.FIGHT, queue.snapshot()[1].kind)
    }

    @Test
    fun `empty entries give finished queue`() {
        val result = CommissionSelector.build(emptyList(), catalog())
        assertTrue(result.queue.isFinished())
        assertTrue(result.unsupported.isEmpty())
    }
}