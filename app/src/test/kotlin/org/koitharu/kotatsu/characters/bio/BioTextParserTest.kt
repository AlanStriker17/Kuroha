package org.koitharu.kotatsu.characters.bio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BioTextParserTest {
    @Test
    fun `parses spoiler as separate segment`() {
        val text = BioTextParser.parse("Before ~!secret!~ after")
        assertEquals(3, text.segments.size)
        assertEquals("Before ", text.segments[0].text)
        assertFalse(text.segments[0].spoiler)
        assertEquals("secret", text.segments[1].text)
        assertTrue(text.segments[1].spoiler)
        assertEquals(" after", text.segments[2].text)
        assertFalse(text.segments[2].spoiler)
    }

    @Test
    fun `language settings fall back`() {
        assertEquals("EN", BioTextParser.resolve(BioLanguage.Setting.ENGLISH, "en", "EN", null))
        assertEquals("JA", BioTextParser.resolve(BioLanguage.Setting.JAPANESE, "en", "EN", "JA"))
        assertEquals("EN", BioTextParser.resolve(BioLanguage.Setting.MATCH_APP, "en-US", "EN", "JA"))
        assertEquals("JA", BioTextParser.resolve(BioLanguage.Setting.MATCH_APP, "ja-JP", "EN", "JA"))
    }
}
