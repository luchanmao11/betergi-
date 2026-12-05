package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Test

class CommissionTaskListParserTest {

    @Test
    fun `parses multiline list with distances`() {
        val text = """
            任务
            委托任务
            愿风带走思念
            4528m
            冰凉凉的大团危机!
            3808m
            邪恶的扩张
            5050m
        """.trimIndent()

        val entries = CommissionTaskListParser.parse(text)
        assertEquals(3, entries.size)
        assertEquals("愿风带走思念", entries[0].name)
        assertEquals(4528, entries[0].distanceMeters)
        assertEquals("冰凉凉的大团危机!", entries[1].name)
        assertEquals(3808, entries[1].distanceMeters)
    }

    @Test
    fun `parses name and distance on same line`() {
        val entries = CommissionTaskListParser.parse("攀高危险 3781m")
        assertEquals(1, entries.size)
        assertEquals("攀高危险", entries.single().name)
        assertEquals(3781, entries.single().distanceMeters)
    }

    @Test
    fun `ignores headings and duplicates`() {
        val text = """
            委托任务 100m
            愿风带走思念 4528m
            愿风带走思念 4528m
        """.trimIndent()
        val entries = CommissionTaskListParser.parse(text)
        assertEquals(1, entries.size)
        assertEquals("愿风带走思念", entries.single().name)
    }

    @Test
    fun `blank text yields empty`() {
        assertEquals(emptyList<CommissionTaskListParser.Entry>(), CommissionTaskListParser.parse(""))
    }

    @Test
    fun `fallback parses names without distance`() {
        val names = CommissionTaskListParser.parseNames(
            """
                委托任务
                愿风带走思念
                冰凉凉的大团危机!
                123
            """.trimIndent(),
        )
        assertEquals(listOf("愿风带走思念", "冰凉凉的大团危机!"), names)
    }
}