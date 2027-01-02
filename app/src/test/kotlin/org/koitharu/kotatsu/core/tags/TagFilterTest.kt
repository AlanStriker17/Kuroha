package org.koitharu.kotatsu.core.tags

import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.UnknownMangaSource

class TagFilterTest {
    private fun manga(tags: List<String>) = Manga(
        id = 1, title = "t", altTitle = null, url = "u", publicUrl = null, rating = 0f,
        contentRating = null, coverUrl = null, largeCoverUrl = null, author = null, artist = null,
        description = null, tags = tags.map { MangaTag(it, it, UnknownMangaSource) },
        state = null, source = UnknownMangaSource, favoriteCategory = null,
    )

    @Test fun hideDropsBlocked() {
        val state = TagFilterState(blocked = setOf("raw"))
        val result = listOf(manga(listOf("raw")), manga(listOf("comedy"))).applyTagFilter(state)
        assertEquals(1, result.size)
    }

    @Test fun noTagTitlesNeverBlocked() {
        val state = TagFilterState(blocked = setOf("raw"))
        val result = listOf(manga(emptyList())).applyTagFilter(state)
        assertEquals(1, result.size)
    }

    @Test fun orMode() {
        val state = TagFilterState(blocked = setOf("raw", "yaoi"), mode = TagMatchMode.OR)
        val result = listOf(manga(listOf("yaoi")), manga(listOf("comedy"))).applyTagFilter(state)
        assertEquals(1, result.size)
    }

    @Test fun andModeRequiresAll() {
        val state = TagFilterState(blocked = setOf("raw", "yaoi"), mode = TagMatchMode.AND)
        val result = listOf(manga(listOf("raw")), manga(listOf("raw", "yaoi")), manga(listOf("comedy"))).applyTagFilter(state)
        assertEquals(2, result.size)
    }

    @Test fun disabledPassesAll() {
        val state = TagFilterState(enabled = false, blocked = setOf("raw"))
        val result = listOf(manga(listOf("raw"))).applyTagFilter(state)
        assertEquals(1, result.size)
    }

    @Test fun emptyBlockedPassesAll() {
        val state = TagFilterState(blocked = emptySet())
        val result = listOf(manga(listOf("raw"))).applyTagFilter(state)
        assertEquals(1, result.size)
    }
}
EOF