package app.deskpet.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaActionSound
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.ui.CardDrawable
import app.deskpet.ui.FoxView
import app.deskpet.ui.HelperActivity
import app.deskpet.ui.dp
import java.io.IOException
import java.util.concurrent.Executors

/** Counts down, takes a photo and shows it for a moment. The camera app stays closed. */
class SnapActivity : HelperActivity(Manifest.permission.CAMERA, R.string.need_camera) {
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val shutter = MediaActionSound()
    private val selfie by lazy { intent.getBooleanExtra(SELFIE, false) }
    private var camera: PhotoCamera? = null
    private var isTaken = false
    private var turned = 0
    private val tilt by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees != ORIENTATION_UNKNOWN) turned = degrees
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page.contentDescription = getString(R.string.cancel_photo)
        shutter.load(MediaActionSound.SHUTTER_CLICK)
    }

    @SuppressLint("MissingPermission") // Checked before begin().
    override fun begin() {
        if (isTaken || camera != null) return
        tilt.enable()
        brain.aim()
        val camera = PhotoCamera(this, selfie, ::onPhoto).also { camera = it }
        for (second in 0 until COUNT) {
            handler.postDelayed({ brain.say("${COUNT - second}") }, second * 1000L)
        }
        handler.postDelayed(camera::prepare, COUNT * 1000L - 1000)
        handler.postDelayed({ camera.shoot(turned) }, COUNT * 1000L)
        // Last, because it may fail at once and cancel the rest.
        camera.open()
    }

    override fun onPause() {
        stop()
        super.onPause()
    }

    override fun onDestroy() {
        shutter.release()
        worker.shutdown()
        super.onDestroy()
    }

    private fun stop() {
        handler.removeCallbacksAndMessages(null)
        tilt.disable()
        camera?.close()
        camera = null
    }

    private fun onPhoto(jpeg: ByteArray?) {
        stop()
        if (jpeg == null) return fail(R.string.no_camera)
        isTaken = true
        shutter.play(MediaActionSound.SHUTTER_CLICK)
        flash()
        brain.snap(getString(R.string.photo_taken))
        val stamp = if (brain.settings.watermark) brain.character.picture(FoxView.SITTING) else null
        worker.execute {
            try {
                val uri = saveToGallery(stamp?.let { stamped(jpeg, it) } ?: jpeg)
                val small = shrink(uri)
                runOnUiThread { if (!isDestroyed) show(uri, small) }
            } catch (e: IOException) {
                Log.w("Deskpet", "Could not save the photo", e)
                runOnUiThread { if (!isDestroyed) fail(R.string.photo_not_saved) }
            }
        }
    }

    /** Null if it does not work out; the photo itself matters more. */
    private fun stamped(jpeg: ByteArray, stamp: Bitmap): ByteArray? = try {
        watermark(jpeg, stamp)
    } catch (e: IOException) {
        Log.w("Deskpet", "Could not add the watermark", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w("Deskpet", "Too large for a watermark", e)
        null
    }

    private fun shrink(uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
            decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / PREVIEW_PIXELS).coerceAtLeast(1))
        }

    private fun flash() {
        val light = View(this).apply { setBackgroundColor(Color.WHITE) }
        page.addView(light, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        light.animate().alpha(0f).setDuration(350).withEndAction { page.removeView(light) }
    }

    /** Like an instant photo. A tap opens it. */
    private fun show(uri: Uri, small: Bitmap) {
        val print = ImageView(this).apply {
            setImageBitmap(small)
            adjustViewBounds = true
            maxWidth = dp(220)
            maxHeight = dp(300)
            background = CardDrawable(context)
            setPadding(dp(10), dp(10), dp(10), dp(28))
            contentDescription = getString(R.string.open_photo)
            rotation = -3f
            translationY = dp(60).toFloat()
            alpha = 0f
            setOnClickListener { open(uri) }
        }
        page.addView(print, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        print.animate().alpha(1f).translationY(0f).setDuration(300)
        handler.postDelayed(::finish, SHOWN_MILLIS)
    }

    private fun open(uri: Uri) {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(view, null))
        finish()
    }

    companion object {
        private const val SELFIE = "selfie"
        private const val COUNT = 3
        private const val SHOWN_MILLIS = 3000L
        private const val PREVIEW_PIXELS = 1000

        fun open(context: Context, selfie: Boolean) = context.startActivity(
            Intent(context, SnapActivity::class.java).putExtra(SELFIE, selfie).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
