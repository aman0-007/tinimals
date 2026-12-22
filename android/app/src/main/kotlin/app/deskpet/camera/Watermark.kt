package app.deskpet.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Draws [stamp] small into the bottom right corner of a photo, and returns the new JPEG. */
fun watermark(jpeg: ByteArray, stamp: Bitmap): ByteArray {
    // This also turns the photo upright, so the corner is the one people see.
    val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(jpeg))) { decoder, _, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = true
    }
    try {
        // Whole pixels only, so the pixel art stays sharp.
        val scale = (minOf(photo.width, photo.height) / SHARE / stamp.height).coerceAtLeast(1)
        val width = stamp.width * scale
        val height = stamp.height * scale
        val gap = height / 4
        val right = photo.width - gap
        val bottom = photo.height - gap
        val paint = Paint().apply {
            isFilterBitmap = false
            alpha = OPACITY
        }
        Canvas(photo).drawBitmap(stamp, null, Rect(right - width, bottom - height, right, bottom), paint)
        return ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray()
    } finally {
        photo.recycle()
    }
}

/** The stamp is this many times smaller than the photo's short side. */
private const val SHARE = 9
private const val OPACITY = 230
private const val QUALITY = 95
