package app.deskpet.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class WakeWordsTest {
    private val words = WakeWords(File("src/main/assets/wake/pieces.txt").readText())

    /** The expected pieces come from the model's own tokenizer. */
    @Test
    fun `spells names like the model does`() {
        assertEquals("▁HE Y ▁F O X", words.encode("hey fox"))
        assertEquals("▁HE LL O ▁BU D D Y", words.encode("Hello Buddy"))
        assertEquals("▁WA KE ▁UP ▁SHE R LO CK", words.encode(" wake  up sherlock "))
        assertEquals("▁NA MA S TE ▁F O X/▁OKAY ▁GO O G LE", words.encode("namaste fox, okay google,"))
    }

    @Test
    fun `hears stretched spellings as they are said`() =
        assertEquals("▁HE Y ▁F O X/▁HE Y ▁F O X Y", words.encode("hey fox, hey foxyy"))

    @Test
    fun `refuses what it cannot listen for`() {
        for (names in listOf("", " , ", "fox", "hey fox, yo", "hey लोमड़ी", "hey fox 2/#")) assertNull(names, words.encode(names))
    }

    @Test
    fun `every animal's own name can be heard`() {
        for (animal in app.deskpet.core.Animal.entries) assertNotNull(animal.names, words.encode(animal.names))
        assertEquals("with what they are mistaken for", 3, words.encode("hey rusty")!!.split('/').size)
    }
}
