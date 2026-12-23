package app.deskpet.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.OrientationEventListener
import androidx.annotation.StringRes
import app.deskpet.R
import app.deskpet.brain
import app.deskpet.ui.HelperActivity

/** Counts down and takes a photo, or looks at something to answer a question about it. The camera app stays closed. */
class SnapActivity : HelperActivity(Manifest.permission.CAMERA, R.string.need_camera) {
    private val handler = Handler(Looper.getMainLooper())
    private val selfie by lazy { intent.getBooleanExtra(SELFIE, false) }
    private val question by lazy { intent.getStringExtra(QUESTION) }
    private val count by lazy { if (question == null) COUNT else SHORT_COUNT }
    private var camera: PhotoCamera? = null
    private var turned = 0

    /** Whether the brain knows already what became of the photo. */
    private var isTold = false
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
        brain.cancelPhoto = cancel
    }

    private val cancel = {
        letGo()
        finish()
    }

    private fun letGo() {
        if (brain.cancelPhoto === cancel) brain.cancelPhoto = null
    }

    override fun onDestroy() {
        letGo()
        super.onDestroy()
    }

    @SuppressLint("MissingPermission") // Checked before begin().
    override fun begin() {
        if (camera != null) return
        tilt.enable()
        brain.aim()
        val camera = PhotoCamera(this, selfie, ::onPhoto).also { camera = it }
        for (second in 0 until count) {
            handler.postDelayed({ brain.say("${count - second}") }, second * 1000L)
        }
        handler.postDelayed(camera::prepare, count * 1000L - 1000)
        handler.postDelayed({ camera.shoot(turned) }, count * 1000L)
        // Last, because it may fail at once and cancel the rest.
        camera.open()
    }

    override fun onPause() {
        stop()
        // Cancelled by the user.
        if (isFinishing) miss(R.string.no_photo_then)
        super.onPause()
    }

    override fun fail(reason: Int) {
        if (question != null) return super.fail(reason)
        miss(reason)
        finish()
    }

    private fun miss(@StringRes reason: Int) {
        if (!isTold && question == null) brain.onNoPhoto(getString(reason))
        isTold = true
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
        isTold = true
        letGo()
        question?.let { brain.examine(jpeg, it) } ?: brain.develop(jpeg)
        finish()
    }

    companion object {
        private const val SELFIE = "selfie"
        private const val QUESTION = "question"
        private const val COUNT = 3
        private const val SHORT_COUNT = 2

        /** With a [question], the photo is not kept. */
        fun open(context: Context, selfie: Boolean, question: String? = null) = context.startActivity(
            Intent(context, SnapActivity::class.java).putExtra(SELFIE, selfie).putExtra(QUESTION, question).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
