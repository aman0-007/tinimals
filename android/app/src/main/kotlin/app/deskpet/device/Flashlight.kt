package app.deskpet.device

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/** The phone's flashlight. [onChange] also hears about other apps switching it. */
class Flashlight(context: Context, private val onChange: (Boolean) -> Unit) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val camera: String? = findCamera()

    var isOn = false
        private set

    init {
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, enabled: Boolean) = update(id, enabled)
            /** Another app opened the camera, which also puts the light out. */
            override fun onTorchModeUnavailable(id: String) = update(id, false)
        }
        if (camera != null) cameras.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
    }

    private fun update(id: String, on: Boolean) {
        if (id != camera || on == isOn) return
        isOn = on
        onChange(on)
    }

    /** Returns false if there is no flashlight, or the camera is using it. */
    fun set(on: Boolean): Boolean = try {
        camera?.let { cameras.setTorchMode(it, on) } != null
    } catch (_: CameraAccessException) {
        false
    }

    private fun findCamera(): String? = try {
        cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (_: CameraAccessException) {
        null
    }
}
