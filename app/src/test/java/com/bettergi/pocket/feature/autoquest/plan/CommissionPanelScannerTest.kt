package com.bettergi.pocket.feature.autoquest.plan

import com.bettergi.pocket.recognition.IntRect
import org.junit.Assert.assertEquals
import org.junit.Test

class CommissionPanelScannerTest {

    @Test
    fun `scales reference rect to 1920`() {
        val rect = CommissionPanelScanner.scaleRect(CommissionPanelScanner.LIST_ROI_1920, 1920, 1080)
        assertEquals(80, rect.x)
        assertEquals(100, rect.y)
        assertEquals(560, rect.width)
        assertEquals(900, rect.height)
    }

    @Test
    fun `scales reference rect to narrower capture`() {
        val rect = CommissionPanelScanner.scaleRect(CommissionPanelScanner.LIST_ROI_1920, 960, 540)
        assertEquals(40, rect.x)
        assertEquals(50, rect.y)
        assertEquals(280, rect.width)
        assertEquals(450, rect.height)
    }

    @Test
    fun `clamps inside capture area`() {
        val rect = CommissionPanelScanner.scaleRect(IntRect(1000, 1000, 400, 400), 1000, 600)
        assertEquals(520, rect.x)
        assertEquals(520, rect.y)
        assertEquals(208, rect.width)
        assertEquals(80, rect.height)
    }

    @Test
    fun `invalid width yields empty`() {
        assertEquals(IntRect.EMPTY, CommissionPanelScanner.scaleRect(CommissionPanelScanner.LIST_ROI_1920, 0))
    }
}
