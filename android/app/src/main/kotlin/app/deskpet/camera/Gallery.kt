package app.deskpet.camera

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Saves [jpeg] where the Gallery app finds it, in an album of its own. */
@Throws(IOException::class)
fun Context.saveToGallery(jpeg: ByteArray, title: String): Uri {
    val name = title + "_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
    val about = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Tinimals")
        put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val photos = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val uri = contentResolver.insert(photos, about) ?: throw IOException("no place for the photo")
    try {
        (contentResolver.openOutputStream(uri) ?: throw IOException("cannot write the photo")).use { it.write(jpeg) }
    } catch (e: IOException) {
        contentResolver.delete(uri, null, null)
        throw e
    }
    contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    return uri
}
