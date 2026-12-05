package com.bettergi.pocket.feature.autoquest.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CommissionRouteMaterializerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val assets = mapOf(
        "commissions/A/蒙德城/a.json" to """{"info":{},"positions":[]}""",
    )

    private fun materializer() = CommissionRouteMaterializer(tmp.newFolder("cache")) { path ->
        assets[path]?.byteInputStream()
    }

    @Test
    fun `copies asset to cache`() {
        val file = materializer().materialize("commissions/A/蒙德城/a.json")
        assertNotNull(file)
        assertEquals("""{"info":{},"positions":[]}""", file!!.readText())
        assertEquals("commissions_A_蒙德城_a.json", file.name)
    }

    @Test
    fun `missing asset yields null`() {
        assertNull(materializer().materialize("commissions/A/蒙德城/none.json"))
    }

    @Test
    fun `blank path yields null`() {
        assertNull(materializer().materialize(""))
    }

    @Test
    fun `second call reuses cached file`() {
        val m = materializer()
        val first = m.materialize("commissions/A/蒙德城/a.json")
        val second = m.materialize("commissions/A/蒙德城/a.json")
        assertEquals(first, second)
    }
}
