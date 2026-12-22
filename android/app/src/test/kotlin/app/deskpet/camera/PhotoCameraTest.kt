package app.deskpet.camera

import app.deskpet.camera.PhotoCamera.Companion.uprightRotation
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoCameraTest {
    @Test
    fun `photos are upright however the phone is held`() {
        // Usual phones: back sensor at 90 degrees, front sensor at 270.
        assertEquals(listOf(90, 180, 270, 0, 90), listOf(10, 80, 170, 280, 350).map { uprightRotation(90, it, false) })
        assertEquals(listOf(270, 180, 90, 0, 270), listOf(10, 80, 170, 280, 350).map { uprightRotation(270, it, true) })
    }
}
