package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommissionSessionTest {

    private fun catalog(): CommissionCatalog {
        val talk = CommissionPlanParser.parse(
            "对话委托", "蒙德城",
            """[{"type":"对话","data":{"skipCount":1,"priorityOptions":[],"npcWhiteList":[]}}]""",
        )
        return CommissionCatalog.fromPlans(listOf(talk))
    }

    @Test
    fun `runs all commissions then finishes`() {
        var now = 0L
        val queue = CommissionQueue(
            listOf(CommissionQueue.Item("对话委托"), CommissionQueue.Item("对话委托")),
            timeoutMs = 1000,
        )
        val session = CommissionSession(queue, catalog(), { true }) { now }

        val first = session.step()
        assertTrue(first is CommissionSession.Outcome.Ran && first.success)
        now += 10
        val second = session.step()
        assertTrue(second is CommissionSession.Outcome.Ran && second.success)
        now += 10
        val third = session.step()
        assertTrue(third is CommissionSession.Outcome.Finished)
        assertEquals(2, (third as CommissionSession.Outcome.Finished).done)
    }

    @Test
    fun `unsupported commission is skipped`() {
        var now = 0L
        val queue = CommissionQueue(listOf(CommissionQueue.Item("不存在的委托")), timeoutMs = 1000)
        val session = CommissionSession(queue, catalog(), { true }) { now }
        val result = session.step()
        assertTrue(result is CommissionSession.Outcome.Ran && !result.success)
        now += 10
        val finished = session.step()
        assertTrue(finished is CommissionSession.Outcome.Finished)
        assertEquals(1, (finished as CommissionSession.Outcome.Finished).skipped)
    }

    @Test
    fun `executor failure is retried once then skipped`() {
        var now = 0L
        val queue = CommissionQueue(listOf(CommissionQueue.Item("对话委托")), timeoutMs = 1000, maxRetries = 1)
        var calls = 0
        val session = CommissionSession(queue, catalog(), { calls++; false }) { now }

        assertTrue(session.step() is CommissionSession.Outcome.Ran)
        assertTrue(session.step() is CommissionSession.Outcome.Ran)
        now += 10
        val finished = session.step()
        assertTrue(finished is CommissionSession.Outcome.Finished)
        assertEquals(1, (finished as CommissionSession.Outcome.Finished).skipped)
        assertEquals(2, calls)
    }
}
