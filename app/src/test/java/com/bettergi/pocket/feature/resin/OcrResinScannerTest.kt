package com.bettergi.pocket.feature.resin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OcrResinScannerTest {

    @Test
    fun `parses condensed and original`() {
        val state = OcrResinScanner.parseCounts("4", "105/200")
        assertEquals(ResinState(105, 4), state)
    }

    @Test
    fun `tolerates ocr noise`() {
        val state = OcrResinScanner.parseCounts(" 4 ", "105 / 200")
        assertEquals(ResinState(105, 4), state)
    }

    @Test
    fun `returns null when unreadable`() {
        assertNull(OcrResinScanner.parseCounts("", "105/200"))
        assertNull(OcrResinScanner.parseCounts("4", ""))
    }
}
