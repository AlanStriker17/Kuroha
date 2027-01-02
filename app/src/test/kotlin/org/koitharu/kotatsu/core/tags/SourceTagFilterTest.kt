package org.koitharu.kotatsu.core.tags

import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceTagFilterTest {
    private fun sm(genre: String?) = SManga.create().apply { title = "t"; genre = genre }

    @Test fun hideDropsBlocked() {
        val state = TagFilterState(blocked = setOf("yaoi"))
        val result = listOf(sm("Action, Yaoi"), sm("Comedy")).applyTagFilterToSource(state)
        assertEquals(1, result.size)
    }

    @Test fun emptyGenreNeverBlocked() {
        val state = TagFilterState(blocked = setOf("yaoi"))
        val result = listOf(sm(null), sm("")).applyTagFilterToSource(state)
        assertEquals(2, result.size)
    }

    @Test fun disabledPassesAll() {
        val state = TagFilterState.Disabled
        val result = listOf(sm("Yaoi")).applyTagFilterToSource(state)
        assertEquals(1, result.size)
    }
}
class CanonicalTagTest {
    private fun sm(genre: String?) = SManga.create().apply { title = "t"; genre = genre }

    @Test fun canonicalTagStripsDecoration() {
        assertEquals("yaoi", TagBlocker.canonicalTag("**yaoi**"))
        assertEquals("yaoi", TagBlocker.canonicalTag("[yaoi]"))
        assertEquals("yaoi", TagBlocker.canonicalTag("(yaoi)"))
        assertEquals("yaoi", TagBlocker.canonicalTag("-yaoi-"))
        assertEquals("yaoi", TagBlocker.canonicalTag("_yaoi_"))
        assertEquals("yaoi", TagBlocker.canonicalTag(" Yaoi "))
    }

    @Test fun separatorVariantsProduceSameSet() {
        val split = { g: String -> g.split(",").map { TagBlocker.canonicalTag(it) }.filter { it.isNotEmpty() }.toSet() }
        assertEquals(setOf("yaoi", "raw"), split("Yaoi, Raw"))
        assertEquals(setOf("yaoi", "raw"), split("Yaoi,Raw"))
    }

    @Test fun exactNotSubstring() {
        val state = TagFilterState(blocked = setOf("yaoi"))
        val result = listOf(sm("yaoi-adjacent")).applyTagFilterToSource(state)
        assertEquals(1, result.size)
    }

    @Test fun decoratedBlockedHides() {
        val state = TagFilterState(blocked = setOf("yaoi"))
        val result = listOf(sm("**yaoi**")).applyTagFilterToSource(state)
        assertEquals(0, result.size)
    }
}
