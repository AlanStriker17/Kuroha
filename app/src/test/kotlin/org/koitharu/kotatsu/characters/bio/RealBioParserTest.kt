package org.koitharu.kotatsu.characters.bio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RealBioParserTest {
    private fun read(name: String): String =
        checkNotNull(javaClass.getResource("/real_bios/$name"))?.readText()
            ?: error("Missing fixture $name")

    @Test
    fun `solo leveling real bio splits known spoilers`() {
        val segments = BioTextParser.parse(read("solo_leveling.txt")).segments
        assertEquals(3, segments.count { it.spoiler })
        assertTrue(segments.any {
            it.spoiler && it.text.contains("Guild") && it.text.contains("Hunters Association")
        })
        assertTrue(segments.any { it.spoiler && it.text.contains("S-Rank hunter") })
    }

    @Test
    fun `jujutsu real bio has no spoilers`() {
        val segments = BioTextParser.parse(read("jujutsu_kaisen.txt")).segments
        assertEquals(1, segments.size)
        assertTrue(segments[0].text.startsWith("**Species:** Human"))
    }
}
