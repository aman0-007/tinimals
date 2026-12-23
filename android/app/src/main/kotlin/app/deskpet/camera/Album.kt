package app.deskpet.camera

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import java.io.IOException

/** Knows the photo or screenshot that was taken last, for whoever wants to send it. */
class Album(private val context: Context) {
    private var last: () -> Uri? = ::newest

    @Synchronized
    fun keep(photo: Uri) {
        last = { photo }
    }

    /** A screenshot, which is saved only once somebody wants it. None can be taken where an app forbids it. */
    @Synchronized
    fun keepScreen(jpeg: ByteArray?) {
        last = { jpeg?.let(::save)?.also(::keep) }
    }

    /** May take a moment, so it belongs on a background thread. */
    @Synchronized
    fun last(): Uri? = last.invoke()

    private fun save(jpeg: ByteArray): Uri? = try {
        context.saveToGallery(jpeg, "Screenshot")
    } catch (e: IOException) {
        Log.w("Deskpet", "Could not save the screenshot", e)
        null
    }

    /** From before the app was started. Android shows it only the pictures that it saved itself. */
    private fun newest(): Uri? {
        val photos = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val order = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        return context.contentResolver.query(photos, arrayOf(MediaStore.Images.Media._ID), null, null, order)?.use {
            if (it.moveToFirst()) ContentUris.withAppendedId(photos, it.getLong(0)) else null
        }
    }
}
