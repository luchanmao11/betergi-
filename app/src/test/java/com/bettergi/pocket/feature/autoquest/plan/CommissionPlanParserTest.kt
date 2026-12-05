package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommissionPlanParserTest {

    @Test
    fun `parses all known step types`() {
        val json = """
            [
              {"type":"地图追踪","data":"安娜-1.json","note":"去找安娜"},
              {"type":"对话","data":{"skipCount":3,"priorityOptions":["要我陪你去吗"],"npcWhiteList":["安娜"]},"note":"对话"},
              {"type":"按键","data":"F","note":"交互"},
              {"type":"等待","data":3000,"note":"等3秒"},
              {"type":"委托描述检测","data":{"description":"护送","executeFile":"分支.json","runType":"process","useKeyword":true},"note":"分支"}
            ]
        """.trimIndent()

        val plan = CommissionPlanParser.parse("冒险家安娜", "蒙德城", json)
        assertEquals(5, plan.steps.size)

        val path = plan.steps[0] as CommissionStep.Path
        assertEquals("安娜-1.json", path.routeFile)

        val dialogue = plan.steps[1] as CommissionStep.Dialogue
        assertEquals(3, dialogue.skipCount)
        assertEquals(listOf("要我陪你去吗"), dialogue.priorityOptions)
        assertEquals(listOf("安娜"), dialogue.npcWhiteList)

        val interact = plan.steps[2] as CommissionStep.Interact
        assertEquals("F", interact.originalKey)

        assertEquals(3000L, (plan.steps[3] as CommissionStep.Wait).millisMs)

        val branch = plan.steps[4] as CommissionStep.Branch
        assertEquals("护送", branch.description)
        assertEquals("分支.json", branch.executeFile)
        assertTrue(branch.useKeyword)
    }

    @Test
    fun `unknown step type is preserved`() {
        val plan = CommissionPlanParser.parse(
            "测试委托",
            "蒙德城",
            """[{"type":"战斗","data":{"difficulty":1},"note":"打怪"}]""",
        )
        val step = plan.steps.single() as CommissionStep.Unknown
        assertEquals("战斗", step.type)
        assertTrue(step.rawData.contains("difficulty"))
        assertEquals(CommissionKind.FIGHT, plan.kind)
    }

    @Test
    fun `dialogue-only plan is talk kind`() {
        val plan = CommissionPlanParser.parse(
            "对话委托",
            "蒙德城",
            """[{"type":"对话","data":{"skipCount":1,"priorityOptions":[],"npcWhiteList":[]}}]""",
        )
        assertEquals(CommissionKind.TALK, plan.kind)
    }

    @Test
    fun `parses legacy plain text process`() {
        val plan = CommissionPlanParser.parse(
            "旧格式",
            "蒙德城",
            """
            艾琳-1.json
            F
            3000
            艾琳-2.json
            """.trimIndent(),
        )
        assertEquals(4, plan.steps.size)
        assertEquals("艾琳-1.json", (plan.steps[0] as CommissionStep.Path).routeFile)
        assertEquals("F", (plan.steps[1] as CommissionStep.Interact).originalKey)
        assertEquals(3000L, (plan.steps[2] as CommissionStep.Wait).millisMs)
    }

    @Test
    fun `classifies fight and collect by note`() {
        val fight = CommissionPlanParser.parse(
            "战斗类", "蒙德城",
            """[{"type":"地图追踪","data":"a.json","note":"清理怪物"}]""",
        )
        assertEquals(CommissionKind.FIGHT, fight.kind)

        val collect = CommissionPlanParser.parse(
            "采集类", "蒙德城",
            """[{"type":"地图追踪","data":"b.json","note":"采集三个蘑菇"}]""",
        )
        assertEquals(CommissionKind.COLLECT, collect.kind)
    }

    @Test
    fun `handles utf8 bom`() {
        val plan = CommissionPlanParser.parse(
            "BOM",
            "蒙德城",
            "\uFEFF[{\"type\":\"等待\",\"data\":1}]",
        )
        assertEquals(1L, (plan.steps.single() as CommissionStep.Wait).millisMs)
    }

    @Test
    fun `catalog lookup prefers region`() {
        val mondstadt = CommissionPlanParser.parse("XC", "蒙德城", """[{"type":"等待","data":1}]""")
        val other = CommissionPlanParser.parse("XC", "璃月港", """[{"type":"等待","data":2}]""")
        val catalog = CommissionCatalog.fromPlans(listOf(mondstadt, other))
        assertEquals("蒙德城", catalog.planFor("XC", "蒙德城")?.region)
        assertEquals("蒙德城", catalog.planFor("XC")?.region)
        assertNull(catalog.planFor("不存在"))
    }
}