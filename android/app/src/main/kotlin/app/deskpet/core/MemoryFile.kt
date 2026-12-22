package app.deskpet.core

import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.IOException

/** Keeps the pet's memory, including reminders, in one file. */
class MemoryFile(private val file: File) {
    private val atomic = AtomicFile(file)

    fun read(): String = if (file.exists()) atomic.readFully().decodeToString() else ""

    fun write(text: String) {
        try {
            val out = atomic.startWrite()
            try {
                out.write(text.encodeToByteArray())
                atomic.finishWrite(out)
            } catch (e: IOException) {
                atomic.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Log.e("Deskpet", "Could not save the pet's memory", e)
        }
    }

    /** Puts an unreadable file aside, because reminders are worth rescuing. */
    fun setAside() {
        file.renameTo(File(file.path + ".broken"))
    }
}
