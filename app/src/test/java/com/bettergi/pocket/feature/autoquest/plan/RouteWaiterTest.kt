package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteWaiterTest {

    private fun waiter() = RouteWaiter(timeoutMs = 10_000, startGraceMs = 2_000)

    @Test
    fun `waits during start grace then finishes when route never starts`() {
        val w = waiter()
        w.start(0)
        assertEquals(RouteWaiter.State.RUNNING, w.tick(1_000, false))
        assertEquals(RouteWaiter.State.RUNNING, w.tick(1_999, false))
        assertEquals(RouteWaiter.State.FINISHED, w.tick(2_000, false))
    }

    @Test
    fun `finishes after route stops`() {
        val w = waiter()
        w.start(0)
        assertEquals(RouteWaiter.State.RUNNING, w.tick(500, true))
        assertEquals(RouteWaiter.State.RUNNING, w.tick(1_000, true))
        assertEquals(RouteWaiter.State.FINISHED, w.tick(1_500, false))
    }

    @Test
    fun `times out when route runs too long`() {
        val w = waiter()
        w.start(0)
        assertEquals(RouteWaiter.State.RUNNING, w.tick(5_000, true))
        assertEquals(RouteWaiter.State.TIMEOUT, w.tick(10_000, true))
    }

    @Test
    fun `reset allows reuse`() {
        val w = waiter()
        w.start(0)
        w.tick(11_000, true)
        w.reset()
        w.start(20_000)
        assertEquals(RouteWaiter.State.RUNNING, w.tick(20_100, true))
    }
}
