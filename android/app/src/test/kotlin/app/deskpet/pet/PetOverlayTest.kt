package app.deskpet.pet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.core.Brain
import app.deskpet.voice.ListenActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowCameraCharacteristics
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowWindowManagerImpl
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

    @After
    fun tearDown() = overlay.hide()

    @Test
    fun `flips a coin above the fox and says the result`() {
        brain.flipCoin()
        pass(600)
        val flying = window<CoinView>()!!
        assertTrue(top(flying) + flying.layoutParams.height < top(window<PetView>()!!) - 100)
        picture("coin-flying")
        pass(1500)
        assertEquals(top(window<PetView>()!!), top(window<CoinView>()!!) + window<CoinView>()!!.layoutParams.height)
        assertTrue(window<TextView>()!!.text.toString() in listOf("Heads!", "Tails!"))
        picture("coin-landed")
        pass(3500)
        assertNull(window<CoinView>())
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
        assertEquals("Listening...", window<TextView>()!!.text.toString())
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
    fun `opens the menu when held and flips from there`() {
        overlay.onHold()
        pass(100)
        picture("menu")
        val menu = window<LinearLayout>()!!
        val labels = (0 until menu.childCount).map { (menu.getChildAt(it) as TextView).text.toString() }
        menu.getChildAt(labels.indexOf(context.getString(R.string.flip_coin))).performClick()
        pass(200)
        assertNull(window<LinearLayout>())
        assertNotNull(window<CoinView>())
    }

    private fun pass(millis: Long) = repeat((millis / 20).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
    }

    private fun windows(): List<View> =
        Shadow.extract<ShadowWindowManagerImpl>(context.getSystemService(WindowManager::class.java)).views

    private inline fun <reified T : View> window(): T? = windows().filterIsInstance<T>().firstOrNull()

    private fun top(view: View) = (view.layoutParams as LayoutParams).y

    /** Saves what the screen would show, to look at after a test run. */
    private fun picture(name: String) {
        val screen = Bitmap.createBitmap(1080, 2408, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen).apply { drawColor(Color.rgb(96, 110, 128)) }
        for (view in windows()) {
            val at = view.layoutParams as LayoutParams
            view.measure(
                View.MeasureSpec.makeMeasureSpec(at.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(at.height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, at.width, at.height)
            canvas.save()
            canvas.translate(at.x.toFloat(), at.y.toFloat())
            view.draw(canvas)
            canvas.restore()
        }
        val folder = File(System.getProperty("deskpet.pictures")!!).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
