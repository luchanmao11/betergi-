package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommissionPlanRunnerTest {

    private class FakeEnv : CommissionPlanRunner.Environment {
        val calls = mutableListOf<String>()
        var description = ""
        var completed = false
        var routesOk = true
        var branches = mutableMapOf<String, CommissionPlan>()

        override fun runRoute(assetPath: String): Boolean {
            calls += "route:$assetPath"
            return routesOk
        }

        override fun runDialogue(step: CommissionStep.Dialogue): Boolean {
            calls += "dialogue:${step.skipCount}"
            return true
        }

        override fun interact(step: CommissionStep.Interact): Boolean {
            calls += "interact"
            return true
        }

        override fun delay(millis: Long) {
            calls += "wait:$millis"
        }

        override fun descriptionText(): String = description

        override fun isCommissionCompleted(): Boolean = completed

        override fun loadBranch(assetDir: String, file: String): CommissionPlan? = branches[file]

        override fun log(message: String) {
            calls += "log:$message"
        }
    }

    private val plan = CommissionPlanParser.parse(
        "示例委托",
        "蒙德城",
        """[
            {"type":"地图追踪","data":"a.json"},
            {"type":"对话","data":{"skipCount":2,"priorityOptions":["陪你去"],"npcWhiteList":["安娜"]}},
            {"type":"按键","data":"F"},
            {"type":"等待","data":500}
        ]""",
    ).copy(assetDir = "commissions/示例委托/蒙德城")

    @Test
    fun `runs all steps in order`() {
        val env = FakeEnv()
        assertFalse(CommissionPlanRunner(env).run(plan))
        assertEquals(
            listOf(
                "route:commissions/示例委托/蒙德城/a.json",
                "dialogue:2",
                "interact",
                "wait:500",
            ),
            env.calls,
        )
    }

    @Test
    fun `stops when route fails`() {
        val env = FakeEnv().apply { routesOk = false }
        assertFalse(CommissionPlanRunner(env).run(plan))
        assertEquals(listOf("route:commissions/示例委托/蒙德城/a.json"), env.calls)
    }

    @Test
    fun `completion short circuits remaining steps`() {
        val env = FakeEnv()
        env.completed = true
        assertTrue(CommissionPlanRunner(env).run(plan))
        assertTrue(env.calls.isEmpty())
    }

    @Test
    fun `branch runs when description matches`() {
        val branch = CommissionPlanParser.parse(
            "示例委托-分支", "蒙德城",
            """[{"type":"等待","data":1}]""",
        )
        val env = FakeEnv().apply {
            description = "护送货运热气球"
            branches["分支.json"] = branch
        }
        val planWithBranch = CommissionPlanParser.parse(
            "示例委托", "蒙德城",
            """[{"type":"委托描述检测","data":{"description":"护送","executeFile":"分支.json","runType":"process","useKeyword":true}}]""",
        )
        assertFalse(CommissionPlanRunner(env).run(planWithBranch))
        assertEquals(listOf("wait:1"), env.calls)
    }
}
