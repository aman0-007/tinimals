package app.deskpet.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaActionSound
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/** A saved photo, with a small copy to show. */
class Photo(val uri: Uri, val small: Bitmap)

/** A copy of [jpeg] that is big enough to recognize things, and quick to send. Upright, and without where it was taken. */
@Throws(IOException::class)
fun smallCopy(jpeg: ByteArray): ByteArray {
    val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(jpeg))) { decoder, info, _ ->
        val shrink = (maxOf(info.size.width, info.size.height) / 1024f).coerceAtLeast(1f)
        decoder.setTargetSize((info.size.width / shrink).toInt(), (info.size.height / shrink).toInt())
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}

/** Turns what the camera saw into a photo in the gallery, in the background. */
class Darkroom(private val context: Context) {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val shutter = MediaActionSound()

    fun warmUp() = shutter.load(MediaActionSound.SHUTTER_CLICK)

    /** The file name starts with [title]. [onDone] runs on the main thread, with null if the photo could not be saved. */
    fun develop(jpeg: ByteArray, stamp: Bitmap?, title: String, onDone: (Photo?) -> Unit) {
        shutter.play(MediaActionSound.SHUTTER_CLICK)
        worker.execute {
            val photo = try {
                val uri = context.saveToGallery(stamp?.let { stamped(jpeg, it) } ?: jpeg, title)
                Photo(uri, shrink(uri))
            } catch (e: IOException) {
                Log.w("Deskpet", "Could not save the photo", e)
                null
            }
            main.post { onDone(photo) }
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
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / SMALL).coerceAtLeast(1))
        }

    private companion object {
        const val SMALL = 400
    }
}
