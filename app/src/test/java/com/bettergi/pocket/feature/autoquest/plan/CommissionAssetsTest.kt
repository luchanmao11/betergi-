package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 校验内置的 BetterGI 委托流程数据能被解析（真实 assets 目录）。
 * 上游数据更新后这个测试能第一时间发现格式变化。
 */
class CommissionAssetsTest {

    private fun commissionsRoot(): File =
        listOf(File("src/main/assets/commissions"), File("app/src/main/assets/commissions"))
            .firstOrNull { it.isDirectory }
            ?: error("找不到 commissions 资源目录")

    @Test
    fun `all bundled process files parse`() {
        val root = commissionsRoot()
        val processFiles = root.walkTopDown()
            .filter { it.isFile && it.name == "process.json" }
            .toList()
        assertTrue("委托流程数量过少: ${processFiles.size}", processFiles.size >= 40)

        val allowedTypes = setOf("地图追踪", "对话", "按键", "等待", "委托描述检测")
        var unknownTypes = 0
        processFiles.forEach { file ->
            val relative = file.relativeTo(root).path.replace('\\', '/')
            val parts = relative.split('/')
            assertTrue("路径层级异常: $relative", parts.size >= 3)
            val name = parts[0]
            val region = parts[1]
            val plan = CommissionPlanParser.parseFile(name, region, file)
            assertNotNull(plan)
            assertTrue("$relative 没有步骤", plan.steps.isNotEmpty())
            plan.steps.filterIsInstance<CommissionStep.Unknown>().forEach {
                unknownTypes++
                assertFalse("未预期的新步骤类型: ${it.type} ($relative)", it.type.isBlank())
            }
        }
        // 只统计，不失败：上游新增步骤类型时允许先降级为 Unknown。
        println("parsed ${processFiles.size} process files, unknown steps = $unknownTypes")
    }

    @Test
    fun `route references mostly exist`() {
        val root = commissionsRoot()
        val processFiles = root.walkTopDown().filter { it.isFile && it.name == "process.json" }.toList()
        var total = 0
        var missing = 0
        processFiles.forEach { file ->
            val dir = file.parentFile ?: return@forEach
            val plan = CommissionPlanParser.parseFile(file.parentFile.parentFile?.name ?: "", dir.name, file)
            plan.steps.filterIsInstance<CommissionStep.Path>().forEach { step ->
                total++
                if (!File(dir, step.routeFile).isFile) missing++
            }
        }
        val ratio = if (total == 0) 0.0 else (total - missing).toDouble() / total
        println("route refs total=$total missing=$missing ratio=$ratio")
        assertTrue("路线引用缺失过多: $missing/$total", ratio >= 0.9)
    }

    @Test
    fun `talk commissions are classified`() {
        val root = commissionsRoot()
        val plans = root.walkTopDown()
            .filter { it.isFile && it.name == "process.json" }
            .map { file ->
                val parts = file.relativeTo(root).path.replace('\\', '/').split('/')
                CommissionPlanParser.parseFile(parts[0], parts[1], file)
            }
            .toList()

        val talk = plans.filter { it.kind == CommissionKind.TALK }
        assertTrue("没有识别出任何对话类委托", talk.isNotEmpty())
        assertTrue(talk.all { plan -> plan.steps.any { it is CommissionStep.Dialogue } })
    }

    @Test
    fun `catalog built from bundled plans finds a known commission`() {
        val root = commissionsRoot()
        val plans = root.walkTopDown()
            .filter { it.isFile && it.name == "process.json" }
            .map { file ->
                val parts = file.relativeTo(root).path.replace('\\', '/').split('/')
                CommissionPlanParser.parseFile(parts[0], parts[1], file)
            }
            .toList()
        val catalog = CommissionCatalog.fromPlans(plans)
        println(catalog.summary())
        assertTrue(catalog.summary().contains("流程="))
        assertNull(catalog.planFor("这个委托不存在"))
        val sample = catalog.names().first()
        assertNotNull(catalog.planFor(sample))
    }
}