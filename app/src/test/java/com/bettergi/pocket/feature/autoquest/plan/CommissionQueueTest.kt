package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommissionQueueTest {

    private fun queue(maxRetries: Int = 1, timeoutMs: Long = 1000L) = CommissionQueue(
        items = listOf(
            CommissionQueue.Item("委托A", CommissionKind.TALK),
            CommissionQueue.Item("委托B", CommissionKind.FIGHT),
        ),
        timeoutMs = timeoutMs,
        maxRetries = maxRetries,
    )

    @Test
    fun `runs items in order and finishes`() {
        val q = queue()
        assertFalse(q.isFinished())

        val first = q.startNext(0)
        assertNotNull(first)
        assertEquals("委托A", first!!.name)
        assertEquals(1, first.attempts)
        assertNull(q.startNext(1))

        q.markDone()
        assertEquals(1, q.doneCount())

        val second = q.startNext(2)
        assertEquals("委托B", second?.name)
        q.markDone()

        assertTrue(q.isFinished())
        assertEquals(2, q.doneCount())
    }

    @Test
    fun `failed item retries once then is skipped`() {
        val q = queue(maxRetries = 1)
        q.startNext(0)
        q.markFailed("识别失败")
        // 还有一次机会，回到待执行
        assertEquals(CommissionQueue.Item.State.PENDING, q.snapshot()[0].state)

        q.startNext(10)
        assertEquals(2, q.snapshot()[0].attempts)
        q.markFailed("又失败")
        assertEquals(CommissionQueue.Item.State.SKIPPED, q.snapshot()[0].state)

        q.startNext(20)
        q.markDone()
        assertTrue(q.isFinished())
        assertEquals(1, q.doneCount())
        assertEquals(1, q.skippedCount())
    }

    @Test
    fun `timeout fails the running item`() {
        val q = queue(timeoutMs = 1000L)
        q.startNext(0)
        assertFalse(q.checkTimeout(500))
        assertTrue(q.checkTimeout(1000))
        assertNull(q.current())
    }

    @Test
    fun `empty queue is finished`() {
        assertTrue(CommissionQueue(emptyList()).isFinished())
    }
}