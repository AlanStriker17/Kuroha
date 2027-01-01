package org.koitharu.kotatsu.characters.bio

import org.junit.Assert.assertEquals
import org.junit.Test

class CharacterBioLanguageTest {
    @Test
    fun `non-en app locale selects japanese with english fallback`() {
        assertEquals("ja", CharacterBioLanguage.primaryLanguage(listOf("ja-JP", "en-US")))
        assertEquals("ja", CharacterBioLanguage.primaryLanguage(listOf("ja")))
        assertEquals("en", CharacterBioLanguage.primaryLanguage(listOf("en-US", "ja-JP")))
        assertEquals("en", CharacterBioLanguage.primaryLanguage(emptyList()))
    }

    @Test
    fun `resolve uses japanese for ja app and english for en app`() {
        val english = "English bio"
        val japanese = "Japanese bio"
        assertEquals(
            "Japanese bio",
            BioTextParser.resolve(BioLanguage.Setting.MATCH_APP, "ja", english, japanese),
        )
        assertEquals(
            "English bio",
            BioTextParser.resolve(BioLanguage.Setting.MATCH_APP, "en", english, japanese),
        )
    }
}
