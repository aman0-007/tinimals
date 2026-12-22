package app.deskpet.camera

import android.Manifest
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.annotation.RequiresPermission

/**
 * Takes one photo without showing a viewfinder. Callbacks run on the main
 * thread; [onPhoto] gets a JPEG, or null if the camera cannot be used.
 */
class PhotoCamera(context: Context, private val selfie: Boolean, private val onPhoto: (ByteArray?) -> Unit) : AutoCloseable {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var photo: ImageReader? = null
    private var traits: CameraCharacteristics? = null
    /** Frames that let the camera find its focus and brightness; nobody sees them. */
    private val texture = SurfaceTexture(false).apply { setDefaultBufferSize(640, 480) }
    private val preview = Surface(texture)
    private var isDone = false

    /** Starts the camera, which then needs a moment to adjust. */
    @RequiresPermission(Manifest.permission.CAMERA)
    fun open() = attempt {
        val facing = if (selfie) CameraMetadata.LENS_FACING_FRONT else CameraMetadata.LENS_FACING_BACK
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
        } ?: return@attempt finish(null)
        val traits = manager.getCameraCharacteristics(id).also { traits = it }
        val sizes = traits.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(ImageFormat.JPEG)
        val largest = sizes.maxBy { it.width.toLong() * it.height }
        photo = ImageReader.newInstance(largest.width, largest.height, ImageFormat.JPEG, 1).apply {
            setOnImageAvailableListener({ reader ->
                reader.acquireNextImage()?.use { image ->
                    val buffer = image.planes[0].buffer
                    finish(ByteArray(buffer.remaining()).also(buffer::get))
                }
            }, main)
        }
        manager.openCamera(id, onDevice, main)
    }

    /** Measures the light again, with a flash if it is dark. Call about a second before [shoot]. */
    fun prepare() = attempt {
        val request = request(CameraDevice.TEMPLATE_PREVIEW, preview) ?: return@attempt
        request.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START)
        session?.capture(request.build(), null, main)
    }

    /** [turned] is how far the phone is turned clockwise, in degrees. */
    fun shoot(turned: Int) = attempt {
        val session = session
        val request = photo?.let { request(CameraDevice.TEMPLATE_STILL_CAPTURE, it.surface) }
        if (session == null || request == null) return@attempt finish(null)
        val sensor = traits?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        request.set(CaptureRequest.JPEG_ORIENTATION, uprightRotation(sensor, turned, selfie))
        request.set(CaptureRequest.JPEG_QUALITY, 95)
        session.capture(request.build(), null, main)
        main.postDelayed({ finish(null) }, GIVE_UP_MILLIS)
    }

    override fun close() {
        isDone = true
        main.removeCallbacksAndMessages(null)
        device?.close()
        device = null
        session = null
        photo?.close()
        photo = null
        preview.release()
        texture.release()
    }

    private val onDevice = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            val photo = photo
            if (isDone || photo == null) return camera.close()
            device = camera
            val outputs = listOf(preview, photo.surface).map(::OutputConfiguration)
            attempt {
                camera.createCaptureSession(
                    SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, main::post, onSession),
                )
            }
        }

        override fun onDisconnected(camera: CameraDevice) = lose(camera)
        override fun onError(camera: CameraDevice, error: Int) = lose(camera)

        private fun lose(camera: CameraDevice) {
            camera.close()
            finish(null)
        }
    }

    private val onSession = object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(ready: CameraCaptureSession) {
            if (isDone) return
            session = ready
            attempt {
                request(CameraDevice.TEMPLATE_PREVIEW, preview)?.let { ready.setRepeatingRequest(it.build(), null, main) }
            }
        }

        override fun onConfigureFailed(failed: CameraCaptureSession) = finish(null)
    }

    private fun request(template: Int, target: Surface): CaptureRequest.Builder? = device?.createCaptureRequest(template)?.apply {
        addTarget(target)
        offers(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) {
            set(CaptureRequest.CONTROL_AF_MODE, it)
        }
        if (traits?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
            set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH)
        }
    }

    private fun offers(modes: CameraCharacteristics.Key<IntArray>, mode: Int, use: (Int) -> Unit) {
        if (traits?.get(modes)?.contains(mode) == true) use(mode)
    }

    /** The camera can be taken away by another app at any moment. */
    private fun attempt(action: () -> Unit) = try {
        action()
    } catch (e: CameraAccessException) {
        Log.w("Deskpet", "The camera is not available", e)
        finish(null)
    } catch (e: IllegalStateException) {
        Log.w("Deskpet", "The camera went away", e)
        finish(null)
    }

    private fun finish(jpeg: ByteArray?) {
        if (isDone) return
        isDone = true
        onPhoto(jpeg)
    }

    companion object {
        private const val GIVE_UP_MILLIS = 6000L

        /** How far to turn the picture clockwise so that up is up. */
        fun uprightRotation(sensor: Int, turned: Int, selfie: Boolean): Int {
            val quarter = (turned + 45) / 90 * 90
            return (sensor + (if (selfie) -quarter else quarter) + 720) % 360
        }
    }
}
