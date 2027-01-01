package org.koitharu.kotatsu.core.tags

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagBlockerTest {
    @Test fun normalizeTrimsLowercasesCollapsesSpacesStripsPunctuation() {
        org.junit.Assert.assertEquals("raw", TagBlocker.normalize("  RAW  "))
        org.junit.Assert.assertEquals("raw manga", TagBlocker.normalize("Raw   Manga!!!"))
        org.junit.Assert.assertEquals("raw", TagBlocker.normalize("ra w"))
    }

    @Test fun matchingCaseInsensitive() {
        val blocked = setOf("Raw")
        assertTrue(TagBlocker.isBlocked(listOf(fakeTag("raw")), blocked))
        assertTrue(TagBlocker.isBlocked(listOf(fakeTag("RAW ")), blocked))
        assertFalse(TagBlocker.isBlocked(listOf(fakeTag("comedy")), blocked))
    }

    @Test fun emptyTagsNotBlocked() {
        assertFalse(TagBlocker.isBlocked(emptyList(), setOf("raw")))
    }

    private fun fakeTag(title: String): org.koitharu.kotatsu.parsers.model.MangaTag =
        org.koitharu.kotatsu.parsers.model.MangaTag(title = title, key = title, source = org.koitharu.kotatsu.parsers.model.UnknownMangaSource)
}
EOF