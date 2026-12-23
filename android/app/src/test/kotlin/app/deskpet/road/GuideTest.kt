package app.deskpet.road

import app.deskpet.R
import app.deskpet.core.Vehicle
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** About 1 km to the north, 500 m to the west, and round a roundabout. */
internal object Town {
    private const val STEP = 0.0009
    val start = Point(28.6, 77.2)

    /** [north] and [east] are in hundreds of metres from the start. */
    fun at(north: Double, east: Double) = Point(28.6 + north * STEP, 77.2 + east * STEP / 0.878)

    private fun step(type: String, side: String, name: String, vararg line: Point, more: String = "") =
        """{"name":"$name","maneuver":{"type":"$type","modifier":"$side"$more},"geometry":{"coordinates":[${line.joinToString { "[${it.longitude},${it.latitude}]" }}]}}"""

    val route = """{"code":"Ok","routes":[{"duration":240,"legs":[{"steps":[${listOf(
        step("depart", "", "Station Road", start, at(5.0, 0.0)),
        step("new name", "straight", "Temple Road", at(5.0, 0.0), at(10.0, 0.0)),
        step("turn", "left", "MG Road", at(10.0, 0.0), at(10.0, -5.0)),
        step("roundabout", "right", "Lake Road", at(10.0, -5.0), at(10.2, -5.2), more = ""","exit":2"""),
        step("exit roundabout", "left", "Lake Road", at(10.2, -5.2), at(10.2, -8.0)),
        step("end of road", "right", "", at(10.2, -8.0), at(10.5, -8.0)),
        step("arrive", "", "", at(10.5, -8.0)),
    ).joinToString()}]}]}]}"""

    val PLACE = "[${place("India Gate", 28.61, 77.19, 0.45)}]"

    fun place(name: String, latitude: Double, longitude: Double, fame: Double, town: String = "New Delhi", type: String = "x") =
        """{"name":"$name","lat":"$latitude","lon":"$longitude","importance":$fame,"type":"$type","address":{"city":"$town"}}"""

    fun answer(url: String) = if ("nominatim" in url) PLACE else route
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GuideTest {
    private val asked = mutableListOf<String>()
    private var answer: (String) -> String = Town::answer
    private val said = mutableListOf<String>()
    private val guide = Guide(object : Guide.Events {
        override fun onWay(lines: List<String>) { said += lines.joinToString(" | ") }
        override fun onFound(place: String, summary: String) { said += "found $place, $summary" }
        override fun onNewWay() { said += "new way" }
        override fun onTrouble(reason: Int, place: String) { said += "trouble ${if (reason == R.string.road_no_place) "place" else "way"} $place" }
        override fun onEnd() { said += "end" }
    }, Runnable::run, { it() }, Atlas { url -> asked += url; answer(url) })
    private var millis = 0L

    private fun be(at: Point, accuracy: Double = 10.0, heading: Float? = null): String? {
        millis += 10_000
        said.clear()
        guide.onFix(Fix(at, accuracy, heading, millis))
        return said.lastOrNull()
    }

    @Test
    fun `leads from turn to turn until it is there`() {
        guide.depart("India Gate", Vehicle.MOTORCYCLE)
        assertNull("too vague", be(Town.start, 900.0))
        assertEquals("found India Gate, New Delhi, 4 min · 1.8 km", be(Town.start))
        assertTrue(asked[0], asked[0].startsWith("https://nominatim.openstreetmap.org/search?q=India+Gate&viewbox=76.950,28.850,77.450,28.350&bounded=0&"))
        assertTrue(asked[1], asked[1].startsWith("https://routing.openstreetmap.de/routed-car/route/v1/driving/77.200000,28.600000;77.190000,28.610000?"))
        assertEquals("1 km | Turn left onto MG Road | 4 min · 1.8 km", be(Town.at(0.1, 0.1)))
        assertEquals("a little beside the road", "300 m | Turn left onto MG Road | 2 min · 1.1 km", be(Town.at(7.0, 0.25)))
        assertEquals("450 m | At the roundabout, take the 2nd exit onto Lake Road | 2 min · 800 m", be(Town.at(10.0, -0.5)))
        assertEquals("250 m | Turn right | 1 min · 300 m", be(Town.at(10.2, -5.5)))
        assertEquals("30 m | Arrive at India Gate, New Delhi | 1 min · 30 m", be(Town.at(10.22, -8.0)))
        be(Town.at(10.4, -8.0))
        assertEquals("end", said.last())
        assertFalse(guide.isOn)
        assertEquals("the servers hear of it only once", 2, asked.size)
    }

    @Test
    fun `finds a new way after a wrong turn, but not for one bad position`() {
        guide.depart("India Gate", Vehicle.BICYCLE)
        be(Town.start)
        be(Town.at(8.0, 0.0))
        assertNull(be(Town.at(8.0, 3.0)))
        assertEquals("250 m | Turn left onto MG Road | 2 min · 1.1 km", be(Town.at(7.5, 0.0)))
        repeat(3) { assertNull(be(Town.at(8.0, 3.0 + it), heading = 90f)) }
        assertEquals("new way", be(Town.at(8.0, 6.0), heading = 90f))
        assertTrue(asked.last(), "routed-bike" in asked.last() && asked.last().endsWith("&bearings=90,60;"))
        assertEquals("it still knows the place", 3, asked.size)
        // Back towards the start.
        be(Town.at(6.0, 0.0))
        repeat(3) { be(Town.at(4.0 - it, 0.0)) }
        assertEquals("new way", be(Town.at(0.5, 0.0)))
    }

    @Test
    fun `says what is wrong`() {
        answer = { if ("nominatim" in it) "[]" else "{}" }
        guide.depart("Nowhere", Vehicle.FOOT)
        be(Town.start)
        assertEquals(listOf("trouble place Nowhere", "end"), said)
        answer = { throw IOException("offline") }
        guide.depart("India Gate", Vehicle.FOOT)
        be(Town.start)
        assertEquals(listOf("trouble way India Gate", "end"), said)
        // Without internet on the road, it goes on, and tries again.
        answer = Town::answer
        guide.depart("India Gate", Vehicle.FOOT)
        be(Town.start)
        answer = { throw IOException("offline") }
        repeat(5) { be(Town.at(3.0, 5.0)) }
        assertTrue(guide.isOn)
        answer = { if ("bearings" in it) throw IOException("no road that way") else Town.answer(it) }
        assertEquals("new way", be(Town.at(3.0, 5.0), heading = 10f))
    }

    @Test
    fun `looks for kinds of places close by`() {
        assertEquals("amenity=fuel", Atlas.kindOf("the nearest petrol pump"))
        assertEquals("amenity=atm", Atlas.kindOf("ATM near me"))
        assertNull(Atlas.kindOf("City Hospital"))
        // Nothing within 3 km, and the closest one has no name.
        answer = { if ("bounded=1" in it && asked.size > 1) "[${Town.place("HP", 28.7, 77.3, 0.0)},${Town.place("", 28.65, 77.2, 0.0)}]" else "[]" }
        val near = Atlas { asked += it; answer(it) }.find("the nearest petrol pump", Town.start)!!
        assertEquals("Petrol pump, New Delhi" to 28.65, near.name to near.latitude)
        assertEquals(listOf(true, true), asked.map { "q=%5Bamenity%3Dfuel%5D" in it })
    }

    @Test
    fun `takes the famous one of two, or else the close one`() {
        fun find(name: String, vararg all: String) = Atlas { "[${all.joinToString()}]" }.find(name, Town.start)!!.name
        assertEquals("Taj Mahal, Agra", find("taj mahal", Town.place("Taj Mahal", 28.59, 77.25, 0.01), Town.place("Taj Mahal", 27.17, 78.04, 0.7, "Agra")))
        assertEquals("Hanuman Mandir, Noida", find("hanuman mandir", Town.place("Hanuman Mandir", 28.4, 77.0, 0.0), Town.place("HANUMAN MANDIR", 28.59, 77.21, 0.0, "Noida")).replace("HANUMAN MANDIR", "Hanuman Mandir"))
        assertEquals("DLF Mall Of India, Noida", find("dlf mall", Town.place("DLF Mall of India", 28.6, 77.2, 0.0, "Gurgaon", "construction"), Town.place("DLF Mall Of India", 28.56, 77.32, 0.0, "Noida")))
    }

    @Test
    fun `rounds distances as people say them`() {
        assertEquals(listOf("10 m", "80 m", "100 m", "950 m", "1 km", "1.4 km", "10 km", "125 km"), listOf(2.0, 83.0, 96.0, 960.0, 990.0, 1_380.0, 9_960.0, 125_300.0).map(Journey::distance))
    }
}
