package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommissionStepCursorTest {
    private val plan = CommissionPlanParser.parse(
        "游标",
        "蒙德城",
        """[
            {"type":"地图追踪","data":"a.json"},
            {"type":"对话","data":{"skipCount":1}},
            {"type":"等待","data":1000}
        ]""",
    )

    @Test
    fun `walks through steps and ends`() {
        val cursor = CommissionStepCursor(plan)
        assertEquals(3, cursor.remaining())
        assertTrue(cursor.current() is CommissionStep.Path)
        assertTrue(cursor.advance())
        assertTrue(cursor.current() is CommissionStep.Dialogue)
        assertTrue(cursor.advance())
        assertTrue(cursor.current() is CommissionStep.Wait)
        assertFalse(cursor.advance())
        assertTrue(cursor.isFinished())
        assertEquals(0, cursor.remaining())
    }

    @Test
    fun `reset starts over`() {
        val cursor = CommissionStepCursor(plan)
        cursor.advance(); cursor.advance(); cursor.advance()
        assertTrue(cursor.isFinished())
        cursor.reset()
        assertEquals(0, cursor.position())
        assertTrue(cursor.current() is CommissionStep.Path)
    }
}
