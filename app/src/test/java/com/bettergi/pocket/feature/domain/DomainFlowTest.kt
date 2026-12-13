package com.bettergi.pocket.feature.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DomainFlowTest {

    private class FakeDriver : DomainFlow.Driver {
        val calls = mutableListOf<String>()
        var battleTicks = 0
        override fun navigateToDomain() = true.also { calls += "navigate" }
        override fun enterDomain() = true.also { calls += "enter" }
        override fun confirmEnter() = true.also { calls += "confirm" }
        override fun startBattle() = true.also { calls += "start" }
        override fun isBattleFinished(): Boolean {
            calls += "battle"
            return ++battleTicks >= 2
        }
        override fun claimReward() = true.also { calls += "claim" }
        override fun chooseResin() = true.also { calls += "resin" }
        override fun confirmClaim() = true.also { calls += "claimConfirm" }
        override fun againChallenge() = true.also { calls += "again" }
        override fun exitDomain() = true.also { calls += "exit" }
        override fun log(message: String) { calls += "log:$message" }
    }

    @Test
    fun `runs three rounds then exits`() {
        val driver = FakeDriver()
        val flow = DomainFlow(driver, rounds = 3)
        var guard = 0
        while (flow.tick() != DomainFlow.Phase.DONE && flow.phase != DomainFlow.Phase.FAILED) {
            if (++guard > 100) break
        }
        assertEquals(DomainFlow.Phase.DONE, flow.phase)
        assertEquals(3, flow.finishedRounds())
        assertEquals(3, driver.calls.count { it == "start" })
        assertEquals(2, driver.calls.count { it == "again" })
        assertEquals("exit", driver.calls.last())
    }

    @Test
    fun `fails when enter rejected`() {
        val driver = object : DomainFlow.Driver {
            override fun navigateToDomain() = true
            override fun enterDomain() = false
            override fun confirmEnter() = true
            override fun startBattle() = true
            override fun isBattleFinished() = true
            override fun claimReward() = true
            override fun chooseResin() = true
            override fun confirmClaim() = true
            override fun againChallenge() = true
            override fun exitDomain() = true
            override fun log(message: String) = Unit
        }
        val flow = DomainFlow(driver)
        flow.tick(); flow.tick()
        assertEquals(DomainFlow.Phase.FAILED, flow.phase)
    }
}
