package com.bettergi.pocket.feature.resin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResinPolicyTest {

    @Test
    fun `crafts only when original enough and condensed not capped`() {
        assertTrue(ResinPolicy.shouldCraft(ResinState(original = 60, condensed = 0)))
        assertFalse(ResinPolicy.shouldCraft(ResinState(original = 59, condensed = 0)))
        assertFalse(ResinPolicy.shouldCraft(ResinState(original = 600, condensed = 5)))
    }

    @Test
    fun `craftable count limited by both resin and cap`() {
        assertEquals(2, ResinPolicy.craftableCount(ResinState(120, 1)))
        assertEquals(1, ResinPolicy.craftableCount(ResinState(600, 4)))
        assertEquals(0, ResinPolicy.craftableCount(ResinState(59, 0)))
    }

    @Test
    fun `expected condensed after craft`() {
        assertEquals(3, ResinPolicy.expectedCondensedAfterCraft(ResinState(120, 1)))
        assertEquals(5, ResinPolicy.expectedCondensedAfterCraft(ResinState(600, 3)))
    }
}

class ResinCraftFlowTest {

    private class FakeDriver(var state: ResinState?) : ResinCraftDriver {
        val calls = mutableListOf<String>()
        override fun openCraftPanel(): Boolean { calls += "open"; return true }
        override fun selectCondensedRecipe(): Boolean { calls += "recipe"; return true }
        override fun craftOne(): Boolean {
            calls += "craft"
            val s = state ?: return false
            if (s.original < ResinPolicy.RESIN_PER_CONDENSED || s.condensed >= ResinPolicy.CONDENSED_CAP) return false
            state = ResinState(s.original - ResinPolicy.RESIN_PER_CONDENSED, s.condensed + 1)
            return true
        }
        override fun closePanel(): Boolean { calls += "close"; return true }
        override fun readResin(): ResinState? = state
    }

    @Test
    fun `no craft when condensed full`() {
        val driver = FakeDriver(ResinState(600, 5))
        val flow = ResinCraftFlow(driver)
        assertEquals(ResinCraftFlow.Phase.DONE, flow.tick())
        assertTrue(driver.calls.isEmpty())
    }

    @Test
    fun `crafts until cap then closes`() {
        val driver = FakeDriver(ResinState(300, 0))
        val flow = ResinCraftFlow(driver)
        var guard = 0
        while (flow.tick() != ResinCraftFlow.Phase.DONE && flow.phase != ResinCraftFlow.Phase.FAILED) {
            if (++guard > 20) break
        }
        assertEquals(ResinCraftFlow.Phase.DONE, flow.phase)
        assertEquals(ResinState(0, 5), driver.state)
        assertEquals(listOf("open", "recipe", "craft", "craft", "craft", "craft", "craft", "close"), driver.calls)
    }

    @Test
    fun `fails when resin unreadable`() {
        val flow = ResinCraftFlow(FakeDriver(null))
        assertEquals(ResinCraftFlow.Phase.FAILED, flow.tick())
    }
}
