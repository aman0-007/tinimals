package app.deskpet.device

import org.junit.Assert.assertEquals
import org.junit.Test

class ShakesTest {
    /** How often the phone counts as shaken, for forces measured every 60 ms. */
    private fun count(vararg forces: Float) = Shakes().let { shakes -> forces.withIndex().count { (i, force) -> shakes.feel(force, i * 60L) } }

    @Test
    fun `knows shaking from a bump and from walking`() {
        val shaking = FloatArray(20) { if (it % 2 == 0) 28f else 6f }
        assertEquals("once, however long it lasts", 1, count(*shaking))
        assertEquals("put on a table", 0, count(9.8f, 9.8f, 35f, 30f, 9.8f, 9.8f, 9.8f))
        assertEquals("walking", 0, count(*FloatArray(60) { if (it % 8 == 0) 14f else 9f }))
        assertEquals("bumps far apart", 0, count(*FloatArray(120) { if (it % 15 == 0) 25f else 9f }))
    }
}
