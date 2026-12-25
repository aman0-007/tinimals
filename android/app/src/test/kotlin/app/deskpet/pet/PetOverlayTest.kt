package app.deskpet.pet

import android.speech.SpeechRecognizer
import android.speech.RecognitionService
import android.os.Bundle
import android.content.IntentFilter
import android.content.ComponentName
import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.camera.Photo
import app.deskpet.camera.SnapActivity
import app.deskpet.camera.watermark
import app.deskpet.ui.PetPortrait
import app.deskpet.core.Animal
import app.deskpet.core.Area
import app.deskpet.hands.Mark
import app.deskpet.core.Brain
import app.deskpet.core.HomePlace
import app.deskpet.core.Vehicle
import app.deskpet.inbox.Way
import app.deskpet.road.Fix
import app.deskpet.road.Point
import app.deskpet.road.RoadActivity
import app.deskpet.ui.MainActivity
import app.deskpet.ui.VoiceTestActivity
import app.deskpet.device.Forecast
import app.deskpet.device.Place
import android.media.AudioManager
import android.view.KeyEvent
import app.deskpet.voice.ListenActivity
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowCameraCharacteristics
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration

/** The real overlay, app and Rust pet together, on a simulated phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h917dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PetOverlayTest {
    private lateinit var context: Context
    private lateinit var brain: Brain
    private lateinit var overlay: PetOverlay

    @Before
    fun setUp() {
        // Frames follow the simulated clock instead of running ahead of it.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        context = RuntimeEnvironment.getApplication()
        val back = ShadowCameraCharacteristics.newCameraCharacteristics()
        shadowOf(back).set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
        shadowOf(context.getSystemService(CameraManager::class.java)).addCamera("0", back)
        brain = context.brain
        brain.settings.paused = true
        overlay = PetOverlay(context, brain) { SystemClock.uptimeMillis() * 1_000_000 }
        overlay.show()
        pass(500)
    }

    private fun addSpeechRecognition() = shadowOf(context.packageManager).run {
        val service = ComponentName("com.example.speech", "Speech")
        addServiceIfNotPresent(service)
        addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    @After
    fun tearDown() = overlay.hide()

    @Test
    fun `flips a coin above the fox and says the result`() {
        brain.flipCoin()
        pass(600)
        val flying = window<CoinView>()!!
        assertTrue(top(flying) + flying.layoutParams.height < petTop - 100)
        picture("coin-flying")
        pass(1500)
        assertEquals(petTop, top(window<CoinView>()!!) + window<CoinView>()!!.layoutParams.height)
        assertTrue(window<TextView>()!!.text.toString() in listOf("Heads!", "Tails!"))
        picture("coin-landed")
        pass(3500)
        assertNull(window<CoinView>())
    }

    @Test
    fun `rolls a die and shows its hand`() {
        for ((name, play) in listOf("die" to brain::rollDie, "orb" to brain::tellFortune)) {
            play()
            pass(600)
            picture("$name-flying")
            pass(2000)
            assertNotNull(window<TextView>())
            picture("$name-landed")
            pass(5000)
        }
        brain.playHands()
        brain.obey("rock")
        pass(1500)
        assertTrue(window<TextView>()!!.text.startsWith("I have ") || window<TextView>()!!.text.startsWith("rock too"))
        picture("hands")
        pass(5000)
    }

    @Test
    fun `wears the lamp when asked for light`() {
        brain.obey("turn on the flashlight")
        pass(700)
        assertTrue(brain.isFlashlightOn)
        assertTrue(brain.picture.lamp > 0)
        picture("lamp")
        brain.toggleFlashlight()
        pass(100)
        assertFalse(brain.isFlashlightOn)
        assertEquals(0, brain.picture.lamp)
    }

    @Test
    fun `shows what it hears and explains itself`() {
        brain.listen("")
        pass(100)
        assertNull("its headset says it", window<TextView>())
        assertNull(window<SkyView>())
        assertTrue(brain.picture.wears.headset)
        picture("listening")
        brain.obey("bla bla")
        pass(100)
        assertTrue(window<TextView>()!!.text.startsWith("I heard \"bla bla\""))
    }

    @Test
    fun `listens after a double tap, not after a single one`() {
        val fox = window<PetView>()!!
        fox.performClick()
        val app = shadowOf(RuntimeEnvironment.getApplication())
        assertNull(app.nextStartedActivity)
        fox.performClick()
        assertEquals(ListenActivity::class.java.name, app.nextStartedActivity.component?.className)
    }

    @Test
    fun `opens the camera page for a selfie and poses`() {
        brain.obey("hey foxy, click a selfie")
        val app = shadowOf(RuntimeEnvironment.getApplication())
        // Another thread waits for the photo.
        for (i in 1..1000) if (app.peekNextStartedActivity() == null) { Thread.sleep(5); pass(20) }
        val started = app.nextStartedActivity
        assertEquals(SnapActivity::class.java.name, started.component?.className)
        assertTrue(started.getBooleanExtra("selfie", false))
        brain.aim()
        brain.say("3")
        pass(100)
        picture("photo")
    }

    @Test
    fun `shows how far it is with several things`() {
        brain.obey("take a photo and take a selfie")
        for (i in 1..200) if (brain.speech?.text?.contains("Taking") != true) { Thread.sleep(5); pass(20) }
        assertEquals("Step 1 of 2\nTaking a photo", brain.speech?.text)
        pass(100)
        picture("progress")
        brain.obey("stop")
    }

    @Test
    fun `listens for its names only when asked to and not while talking`() {
        assertNull(brain.wakeWord)
        brain.settings.wakeByName = true
        assertEquals("▁HE Y ▁F O X/▁HE Y ▁F O X Y", brain.wakeWord)
        assertFalse(brain.rename("fox"))
        assertTrue(brain.rename("hello buddy"))
        assertEquals("▁HE LL O ▁BU D D Y", brain.wakeWord)
        brain.listen("")
        assertNull(brain.wakeWord)
        brain.listen(null)
        assertNotNull(brain.wakeWord)
    }

    @Test
    fun `the app page shows the voice settings`() {
        val page = Robolectric.buildActivity(MainActivity::class.java).setup().get().window.decorView
        savePage(page, "app")
        val names = page.findViewsOfType<EditText>().map { it.text.toString() }
        assertTrue("$names", "hey fox, hey foxyy" in names)
    }

    @Test
    fun `the voice test tells right from wrong, and carries nothing out`() {
        addSpeechRecognition()
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val activity = Robolectric.buildActivity(VoiceTestActivity::class.java).setup().get()
        val page = activity.window.decorView
        fun press(label: String) = page.findViewsOfType<TextView>().first { it.text.toString() == label }.performClick()
        press("Start")
        for (words in listOf("open what's that", "go bag", "scroll down", "scroll up")) {
            pass(1000)
            val recognizer = Shadow.extract<ShadowSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            recognizer.triggerOnResults(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words)) })
        }
        press("Teach")
        press("Pause")
        savePage(page, "voice-test")
        val texts = page.findViewsOfType<TextView>().map { it.text.toString() }
        assertTrue("$texts", "1 of 4 understood" in texts && "Say it now…" !in texts)
        assertEquals(listOf("scroll up → scroll up a little"), brain.status().lessons)
        assertFalse(brain.isListening)
    }

    private fun savePage(page: View, name: String) {
        val scroll = page.findViewsOfType<ScrollView>().first()
        val content = scroll.getChildAt(0)
        content.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        content.layout(0, 0, content.measuredWidth, content.measuredHeight)
        val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
        content.draw(Canvas(bitmap).apply { drawColor(Color.WHITE) })
        save(bitmap, name)
    }

    private inline fun <reified T : View> View.findViewsOfType(): List<T> {
        val all = generateSequence(listOf(this)) { level ->
            level.filterIsInstance<ViewGroup>().flatMap { group -> List(group.childCount, group::getChildAt) }.ifEmpty { null }
        }
        return all.flatten().filterIsInstance<T>().toList()
    }

    @Test
    fun `a small print slides out of the camera and goes away`() {
        val small = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawRect(0f, 200f, 300f, 400f, Paint().apply { color = Color.rgb(90, 170, 90) })
            Canvas(this).drawRect(0f, 0f, 300f, 200f, Paint().apply { color = Color.rgb(120, 190, 240) })
        }
        brain.aim()
        pass(300)
        brain.onPrint(Photo(Uri.parse("content://photo/1"), small))
        pass(300)
        picture("print-sliding")
        pass(1200)
        picture("print-out")
        val print = window<PrintView>()!!.layoutParams as LayoutParams
        assertTrue(print.x >= 0 && print.x + print.width <= 1080 && print.width < 1080 / 5)
        pass(4500)
        assertNull(window<PrintView>())
    }

    @Test
    fun `a tap on the print opens the photo`() {
        brain.onPrint(Photo(Uri.parse("content://photo/1"), Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)))
        window<PrintView>()!!.performClick()
        val opened = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals("content://photo/1", opened.dataString)
        assertNull(window<PrintView>())
    }

    @Test
    fun `every animal flips its own coin and does all the rest`() {
        brain.obey("timer ten minutes")
        for (animal in Animal.entries) {
            brain.settings.animal = animal
            pass(1700)
            assertEquals(1, brain.status().entries.size)
            brain.flipCoin()
            pass(2600)
            assertNotNull(window<CoinView>())
            picture("${animal.id}-coin")
            pass(3000)
            brain.obey("turn on the flashlight")
            pass(1500)
            picture("${animal.id}-lamp")
            brain.obey("turn off the flashlight")
            pass(3000)
            brain.aim()
            pass(300)
            brain.onPrint(Photo(Uri.parse("content://photo/1"), Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)))
            pass(1500)
            picture("${animal.id}-photo")
            pass(12_000)
        }
    }

    @Test
    fun `listens to one sentence after the other`() {
        addSpeechRecognition()
        assertFalse(brain.inSession)
        brain.obey("start listening")
        pass(300)
        assertTrue(brain.inSession && brain.picture.wears.headset)
        assertNull("its headset says it", window<TextView>())
        assertNull(window<SkyView>())
        assertTrue(brain.picture.wears.headset)
        for (animal in Animal.entries) {
            brain.settings.animal = animal
            pass(200)
            picture("${animal.id}-session")
        }
        brain.obey("scroll down")
        // The pet's hands work on another thread.
        Thread.sleep(200)
        pass(300)
        assertTrue(window<TextView>()!!.text.startsWith("Open my app and switch on"))
        assertTrue("still listening", brain.inSession)
        window<PetView>()!!.performClick()
        pass(200)
        assertTrue("a tap changes nothing", brain.inSession && brain.picture.wears.headset)
        brain.obey("stop listening")
        pass(200)
        assertFalse(brain.inSession || brain.picture.wears.headset)
    }

    @Test
    fun `asks in a card, and numbers the screen`() {
        val ask = AskView(context) {}
        ask.show(context.getString(R.string.sending, "Mom", 5), Area(700, 2000, 180, 150), Area(0, 80, 1080, 2200), canOnlyStop = true)
        picture("question")
        ask.hide()
        val marks = MarksView(context, 0.8f)
        marks.show(List(12) { Mark(it + 1, Area(it % 3 * 340, 300 + it / 3 * 260, 300, 100)) }, 1080, 2400)
        picture("numbers")
        marks.hide()
    }

    @Test
    fun `shows a picture for each thing it does`() {
        addSpeechRecognition()
        brain.startListening()
        brain.obey("set a timer for 5 minutes")
        pass(8000)
        window<TextView>()!!.text.let { assertTrue("$it", it == "5:00" || it.startsWith("4:5")) }
        picture("sign-listening")
        brain.listen("it is so dark in here")
        pass(1200)
        picture("sign-words")
        assertNull("nothing floats above it", window<SkyView>())
    }

    @Test
    fun `the bubble shrinks with its words`() {
        brain.listen("hi")
        pass(300)
        val small = window<TextView>()!!.layoutParams.width
        brain.listen("a much longer sentence that needs more than one line of the bubble")
        pass(300)
        assertTrue(window<TextView>()!!.layoutParams.width > small)
        // Android measures the view again with its old size before the window changes.
        brain.listen("hi")
        window<TextView>()!!.run { measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY)) }
        pass(300)
        assertEquals(small, window<TextView>()!!.layoutParams.width)
    }

    @Test
    fun `every animal shows its tricks`() {
        val named = listOf("signature", "snack", "trick1", "trick2", "dance", "wave")
        val size = 108
        val all = Bitmap.createBitmap(size * named.size * 2, 90 * Animal.entries.size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(all).apply { drawColor(Color.rgb(120, 150, 170)) }
        Animal.entries.forEachIndexed { row, animal ->
            brain.settings.animal = animal
            pass(100)
            assertTrue(brain.character.signature.size > 10_000)
            brain.doTrick()
            pass(600)
            val doing = brain.picture.sprite
            assertTrue("$animal does nothing", doing >= 54)
            pass(6000)
            named.forEachIndexed { i, name ->
                val cells = Regex("animations.$name]\\nframes = \\[(.*?)]").find(brain.character.manifest)!!.groupValues[1].split(", ").map(String::toInt)
                for ((k, cell) in listOf(cells[cells.size / 3], cells[cells.size / 2]).withIndex()) {
                    val x = (i * 2 + k) * size
                    brain.character.draw(canvas, cell, false, Rect(x, row * 90, x + size, row * 90 + 90))
                }
            }
        }
        save(all, "tricks")
    }

    @Test
    fun `each animal keeps its own names`() {
        val settings = brain.settings
        assertTrue(brain.rename("hey rusty"))
        settings.animal = Animal.LION
        settings.wakeByName = true
        assertEquals("hey lion", settings.names)
        assertEquals("▁HE Y ▁LI ON/▁HE Y ▁LI NE", brain.wakeWord)
        assertTrue(brain.rename("hey king leo"))
        settings.animal = Animal.FOX
        assertEquals("hey rusty", settings.names)
        settings.animal = Animal.LION
        assertEquals("hey king leo", settings.names)
    }

    @Test
    fun `puts a small fox into the corner of a photo`() {
        val photo = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(90, 140, 190)) }
        val jpeg = ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
        val stamped = watermark(jpeg, brain.character.picture(PetPortrait.SITTING))
        val result = BitmapFactory.decodeByteArray(stamped, 0, stamped.size)
        save(result, "watermark")
        assertEquals(1200 to 1600, result.width to result.height)
        fun changed(x: Int, y: Int) = Color.blue(result.getPixel(x, y)) !in 180..200
        val touched = (0 until 1600 step 4).flatMap { y -> (0 until 1200 step 4).map { it to y } }.filter { (x, y) -> changed(x, y) }
        assertTrue(touched.isNotEmpty() && touched.all { (x, y) -> x < 200 && y > 1400 })
    }

    @Test
    fun `opens the menu when held and flips from there`() {
        overlay.onHold()
        pass(100)
        picture("menu")
        for (item in listOf(R.string.games, R.string.flip_coin)) {
            val menu = window<LinearLayout>()!!
            val labels = (0 until menu.childCount).map { (menu.getChildAt(it) as? TextView)?.text?.toString() }
            menu.getChildAt(labels.indexOf(context.getString(item))).performClick()
            pass(100)
            if (item == R.string.games) picture("games")
        }
        pass(200)
        assertNull(window<LinearLayout>())
        assertNotNull(window<CoinView>())
    }

    @Test
    fun `chooses how long to focus from the menu`() {
        fun choose(label: String) {
            val menu = window<LinearLayout>()!!
            (0 until menu.childCount).map { menu.getChildAt(it) }.first { (it as? TextView)?.text == label }.performClick()
            pass(100)
        }
        overlay.onHold()
        pass(100)
        choose(context.getString(R.string.start_focus))
        picture("focus-menu")
        choose(context.getString(R.string.focus_minutes, 25))
        assertTrue(brain.status().isFocusing)
        picture("focus")
        overlay.onHold()
        pass(100)
        choose(context.getString(R.string.stop_focus))
        assertFalse(brain.status().isFocusing)
    }

    @Test
    fun `wears a headset and controls the music`() {
        brain.settings.animal = Animal.BENNY
        val audio = context.getSystemService(AudioManager::class.java)
        shadowOf(audio).setIsMusicActive(true)
        pass(6000)
        assertTrue(brain.hasMusic)
        // It may be asleep or peeking from the edge just now, and wears none then.
        for (tries in 1..10) if (!brain.picture.wears.headset) {
            brain.poke()
            pass(200)
        }
        assertTrue(brain.picture.wears.headset)
        assertTrue("notes float above it", brain.picture.sky >= 32)
        picture("music")
        brain.obey("next song")
        val keys = shadowOf(audio).dispatchedMediaKeyEvents.map { it.keyCode }
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_NEXT), keys)
        shadowOf(audio).setIsMusicActive(false)
        pass(6000)
        assertFalse(brain.picture.wears.headset)
        assertNull(window<SkyView>())
    }

    @Test
    fun `dresses for the weather in the chosen town`() {
        overlay.hide()
        val asked = mutableListOf<String>()
        var code = 63
        val forecast = Forecast { url ->
            asked += url
            if ("geocoding" in url) """{"results":[{"name":"Pune","latitude":18.51957,"longitude":73.85535}]}"""
            else """{"current":{"temperature_2m":24.3,"weather_code":$code,"is_day":1,"wind_speed_10m":8.1}}"""
        }
        val pet = Brain(context, forecast)
        val shown = PetOverlay(context, pet) { SystemClock.uptimeMillis() * 1_000_000 }
        shown.show()
        fun wait(until: () -> Boolean) = repeat(100) { if (!until()) { Thread.sleep(10); pass(40) } }
        var answer: String? = null
        pet.setTown("pune") { answer = it.getOrThrow()?.name }
        wait { pet.picture.sky >= 0 }
        assertEquals("Pune", answer)
        assertEquals("only roughly where", "latitude=18.52&longitude=73.86", asked.last().substringAfter('?').substringBefore("&current"))
        assertEquals("rain", 3, pet.picture.sky / 4)
        assertEquals("a rain hat, even at Christmas", 5, pet.picture.wears.outfit)
        picture("rain")
        pet.obey("what's the weather")
        pass(100)
        assertTrue(window<TextView>()!!.text.startsWith("It's 24°C and raining in Pune"))
        code = 95
        pet.obey("what's the weather in Amazon rainforest")
        assertEquals("Looking at the sky in Amazon rainforest", pet.run { step(0f); speech!!.text })
        wait { pet.picture.sky / 4 == 5 }
        pass(600)
        assertTrue(asked.any { "name=Amazon+rainforest" in it })
        assertTrue(window<TextView>()!!.text.startsWith("It's 24°C with a thunderstorm in Pune"))
        picture("visit")
        pass(13_000)
        code = 0
        pet.setTown("") {}
        pass(100)
        assertEquals(-1, pet.picture.sky)
        shown.hide()
    }

    @Test
    fun `rides along on the road and shows the turn`() {
        val turn = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        for (vehicle in Vehicle.entries) {
            brain.settings.vehicle = vehicle
            brain.onWay(Way(listOf("300 m", "Turn left onto Station Road", "9 min · 3 km · 10:45 ETA"), turn))
            pass(6000)
            assertEquals("300 m\nTurn left onto Station Road\n9 min · 3 km · 10:45 ETA", window<TextView>()!!.text.toString())
            assertNotNull(window<TextView>()!!.compoundDrawablesRelative[0])
            picture("road-${vehicle.name.lowercase()}")
        }
        brain.settings.ridesAlong = false
        pass(500)
        assertNull(window<TextView>())
        brain.settings.ridesAlong = true
        brain.onWay(null)
        pass(8000)
        assertNull(window<TextView>())
    }

    @Test
    fun `leads the way without a map app`() {
        overlay.hide()
        val pet = Brain(context, atlas = app.deskpet.road.Atlas { if ("nominatim" in it) PLACE else ROUTE })
        val shown = PetOverlay(context, pet) { SystemClock.uptimeMillis() * 1_000_000 }
        shown.show()
        fun go(latitude: Double) = pet.guide.onFix(Fix(Point(latitude, 77.2), 10.0, null, SystemClock.elapsedRealtime()))
        fun spoken() = pet.run { step(0f); speech?.text }
        pet.depart("India Gate", Vehicle.CAR)
        assertEquals("Looking for the way to India Gate", spoken())
        go(28.6)
        repeat(100) { if (spoken()?.startsWith("Looking") != false) { Thread.sleep(10); pass(20) } }
        assertEquals("India Gate: 4 min, 1.1 km. Let's go!", spoken())
        assertTrue(windows().filterIsInstance<PetView>().any { it.keepScreenOn })
        pass(12_000)
        go(28.602)
        assertEquals("In 800 metres, turn left onto MG Road", spoken())
        pass(9000)
        go(28.603)
        assertEquals("← 650 m\nTurn left onto MG Road\n3 min · 750 m", spoken())
        picture("leads")
        pet.obey("how far is it")
        assertEquals("3 minutes and 750 metres to go. Next, in 650 metres: turn left onto MG Road", spoken())
        pet.obey("stop navigation")
        pass(100)
        assertFalse(pet.guide.isOn)
        assertEquals("OK, no more directions", spoken())
        pass(8000)
        assertNull(spoken())
        shown.hide()
    }

    @Test
    fun `lives in a house and has a friend over`() {
        fun house() = window<HomeView>()!!
        assertEquals(View.INVISIBLE, house().visibility)
        brain.settings.homeAlways = true
        pass(100)
        assertEquals(View.VISIBLE, house().visibility)
        assertTrue("behind the pet", windows().indexOf(house()) < windows().indexOfFirst { it is PetView })
        picture("home-left")
        brain.settings.home = HomePlace.RIGHT
        brain.invite()
        pass(200)
        assertEquals(2, windows().count { it is PetView })
        for (i in 0 until 60) if (window<TextView>()?.text?.endsWith("is here!") != true) pass(500)
        pass(300)
        picture("friend")
        pass(45_000)
        assertNull(brain.guest)
        assertEquals(1, windows().count { it is PetView })
        brain.settings.home = HomePlace.NONE
        pass(100)
        assertEquals(View.INVISIBLE, house().visibility)
    }

    @Test
    fun `notices a very bright screen only when it is seen`() {
        val screen = android.provider.Settings.System.SCREEN_BRIGHTNESS
        fun brightness(value: Int) {
            android.provider.Settings.System.putInt(context.contentResolver, screen, value)
            context.contentResolver.notifyChange(android.provider.Settings.System.getUriFor(screen), null)
            pass(200)
        }
        brightness(100)
        val before = brain.picture.sprite
        brightness(255)
        assertTrue(brain.picture.sprite != before)
        picture("dazzled")
        val sensors = shadowOf(context.getSystemService(android.hardware.SensorManager::class.java))
        overlay.hide()
        assertTrue(sensors.listeners.isEmpty())
    }

    @Test
    fun `without internet the pet just goes on`() {
        val broken = Forecast { throw java.io.IOException("offline") }
        assertNull(broken.now(Place("Pune", 18.5, 73.8)))
        assertTrue(broken.find("Pune").isFailure)
        assertNull(Forecast { """{"error":true}""" }.now(Place("Pune", 18.5, 73.8)))
        assertNull(Forecast { """{}""" }.find("Nowhere").getOrThrow())
        fun town(name: String, country: String, code: String, people: Int) =
            """{"name":"$name","country":"$country","country_code":"$code","population":$people,"latitude":1,"longitude":2}"""
        fun best(name: String, vararg towns: String) = Forecast("IN") { """{"results":[${towns.joinToString()}]}""" }.find(name).getOrThrow()!!.name
        assertEquals("Salem", best("salem", town("Salem", "United States", "US", 170_000), town("Salem", "India", "IN", 800_000)))
        assertEquals("Paris, France", best("Paris", town("Paris", "India", "IN", 200), town("Paris", "France", "FR", 2_100_000)))
        assertEquals("Goa, Philippines", best("Goa", town("Genoa", "Italy", "IT", 580_000), town("Goa", "Philippines", "PH", 20_936)))
        assertEquals(Place("Paris, Texas", 33.66, -95.55), Place.parse(Place("Paris, Texas", 33.66, -95.55).toString()))
    }

    @Test
    fun `opens searches, songs, settings and the dialer`() {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        app.clearNextStartedActivities()
        fun opened(words: String) = brain.obey(words).let { pass(100); app.nextStartedActivity }
        assertEquals("https://www.google.com/search?q=pasta%20recipes", opened("search for pasta recipes").dataString)
        assertEquals("Morning Raga", opened("play Morning Raga").getStringExtra("query"))
        assertEquals("google.navigation:q=India%20Gate&mode=b", opened("navigate to India Gate by bicycle in Google Maps").dataString)
        val road = opened("find the location of India Gate and start navigating")
        assertEquals(RoadActivity::class.java.name to "India Gate", road.component?.className to road.getStringExtra("place"))
        assertEquals(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS, opened("turn on bluetooth").action)
        val call = opened("call 98765 43210")
        assertEquals(android.content.Intent.ACTION_DIAL to "tel:9876543210", call.action to call.dataString)
        assertNull("nobody is called without the contacts", opened("call Mom"))
    }

    private companion object {
        const val PLACE = """[{"name":"India Gate","lat":"28.609","lon":"77.199","importance":0.45}]"""
        const val ROUTE = """{"routes":[{"duration":240,"legs":[{"steps":[
            {"name":"","maneuver":{"type":"depart"},"geometry":{"coordinates":[[77.2,28.6],[77.2,28.609]]}},
            {"name":"MG Road","maneuver":{"type":"turn","modifier":"left"},"geometry":{"coordinates":[[77.2,28.609],[77.199,28.609]]}},
            {"name":"","maneuver":{"type":"arrive"},"geometry":{"coordinates":[[77.199,28.609]]}}]}]}]}"""
    }

    private fun pass(millis: Long) = repeat((millis / 20).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
    }

    private fun windows(): List<View> =
        Shadow.extract<ShadowWindowManagerImpl>(context.getSystemService(WindowManager::class.java)).views

    private inline fun <reified T : View> window(): T? = windows().filterIsInstance<T>().firstOrNull()

    private fun top(view: View) = (view.layoutParams as LayoutParams).y

    /** Saves what the screen would show, to look at after a test run. */
    /** Of the pet itself; its window also has room for hats. */
    private val petTop get() = brain.picture.top.roundToInt()

    private fun picture(name: String) {
        val screen = Bitmap.createBitmap(1080, 2408, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen).apply { drawColor(Color.rgb(96, 110, 128)) }
        for (view in windows().filter { it.visibility == View.VISIBLE }) {
            val at = view.layoutParams as LayoutParams
            view.measure(
                View.MeasureSpec.makeMeasureSpec(at.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(at.height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, at.width, at.height)
            canvas.save()
            canvas.translate(at.x.toFloat(), at.y.toFloat())
            canvas.clipRect(0, 0, at.width, at.height)
            view.draw(canvas)
            canvas.restore()
        }
        save(screen, name)
    }

    private fun save(bitmap: Bitmap, name: String) {
        val folder = File(System.getProperty("deskpet.pictures")!!).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
