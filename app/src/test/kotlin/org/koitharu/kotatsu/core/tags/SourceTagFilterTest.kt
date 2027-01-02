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
EOF