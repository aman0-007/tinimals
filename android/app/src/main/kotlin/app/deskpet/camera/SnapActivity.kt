package app.deskpet.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.OrientationEventListener
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.ui.HelperActivity

/** Counts down and takes a photo. The camera app stays closed. */
class SnapActivity : HelperActivity(Manifest.permission.CAMERA, R.string.need_camera) {
    private val handler = Handler(Looper.getMainLooper())
    private val selfie by lazy { intent.getBooleanExtra(SELFIE, false) }
    private var camera: PhotoCamera? = null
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
    }

    @SuppressLint("MissingPermission") // Checked before begin().
    override fun begin() {
        if (camera != null) return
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

    private fun stop() {
        handler.removeCallbacksAndMessages(null)
        tilt.disable()
        camera?.close()
        camera = null
    }

    private fun onPhoto(jpeg: ByteArray?) {
        stop()
        if (jpeg == null) return fail(R.string.no_camera)
        brain.develop(jpeg)
        finish()
    }

    companion object {
        private const val SELFIE = "selfie"
        private const val COUNT = 3

        fun open(context: Context, selfie: Boolean) = context.startActivity(
            Intent(context, SnapActivity::class.java).putExtra(SELFIE, selfie).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
