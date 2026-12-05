package com.bettergi.pocket.pathing.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 校验内置的冒险家协会路线（取自 bettergi-scripts-list 的“使用历练点完成每日委托”）。
 * 这些路线会被 AutoQuest 当作凯瑟琳导航路线使用。
 */
class AutoQuestRouteTest {
    @Test
    fun bundledKatherineRoutesParse() {
        val dir = File("src/main/assets/pathing/autoquest")
        assertTrue("缺少目录 ${dir.absolutePath}", dir.isDirectory)
        val files = dir.listFiles { file -> file.extension == "json" }?.sortedBy { it.name }.orEmpty()
        assertEquals(6, files.size)
        files.forEach { file ->
            val route = PathingRoutes.parse(file.readText())
            assertTrue(file.name, route.waypoints.isNotEmpty())
            assertNull(file.name, PathingRoutes.rejectionReason(route))
            assertTrue(file.name, route.waypoints.any { it.kind == WaypointKind.Teleport })
        }
    }
}