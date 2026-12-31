package org.koitharu.kotatsu.mihon

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaSource

class MihonSourceSortTest {

    private val source = object : MangaSource {
        override val name: String = "test"
    }

    private class TestSort(
        name: String,
        values: Array<String>,
        state: Filter.Sort.Selection? = null,
    ) : Filter.Sort(name, values, state)

    private class TestSelect(
        name: String,
        values: Array<String>,
        state: Int = 0,
    ) : Filter.Select<String>(name, values, state)

    @Test
    fun detectFilterSort() {
        val sort = TestSort("Sort", arrayOf("A", "B", "C"), Filter.Sort.Selection(1, true))
        val sortInfo = MihonSourceSort.detect(FilterList(sort))
        assertEquals(listOf("A", "B", "C"), sortInfo?.labels)
        assertEquals(1, sortInfo?.selectedIndex)
        assertEquals(true, sortInfo?.supportsDirection)
    }

    @Test
    fun detectSelectNamedSortBy() {
        val select = TestSelect("Sort by", arrayOf("X", "Y"))
        val sortInfo = MihonSourceSort.detect(FilterList(select))
        assertEquals(listOf("X", "Y"), sortInfo?.labels)
        assertEquals(0, sortInfo?.selectedIndex)
        assertEquals(false, sortInfo?.supportsDirection)
    }

    @Test
    fun detectSelectNamedOrder() {
        val select = TestSelect("Order", arrayOf("First", "Second"), 1)
        val sortInfo = MihonSourceSort.detect(FilterList(select))
        assertEquals(listOf("First", "Second"), sortInfo?.labels)
        assertEquals(1, sortInfo?.selectedIndex)
        assertEquals(false, sortInfo?.supportsDirection)
    }

    @Test
    fun detectNone() {
        val list = FilterList(TestSelect("Status", arrayOf("All", "Ongoing")))
        assertNull(MihonSourceSort.detect(list))
    }

    @Test
    fun encodeDecodeRoundTripFilterSort() {
        val sort = TestSort("Sort", arrayOf("A", "B"), Filter.Sort.Selection(0, false))
        val defaults = FilterList(sort)
        val working = FilterList(
            TestSort("Sort", arrayOf("A", "B"), Filter.Sort.Selection(1, true)),
        )
        val tags = MihonFilterMapper.encode(working, defaults, source)
        val freshDefaults = FilterList(TestSort("Sort", arrayOf("A", "B"), Filter.Sort.Selection(0, false)))
        MihonFilterMapper.decode(freshDefaults, MangaListFilter(tags = tags))
        val decoded = (freshDefaults[0] as Filter.Sort).state
        assertEquals(Filter.Sort.Selection(1, true), decoded)
    }

    @Test
    fun encodeDecodeRoundTripSelectSort() {
        val select = TestSelect("Sort by", arrayOf("X", "Y"))
        val defaults = FilterList(select)
        val working = FilterList(TestSelect("Sort by", arrayOf("X", "Y"), 1))
        val tags = MihonFilterMapper.encode(working, defaults, source)
        val freshDefaults = FilterList(TestSelect("Sort by", arrayOf("X", "Y")))
        MihonFilterMapper.decode(freshDefaults, MangaListFilter(tags = tags))
        assertEquals(1, (freshDefaults[0] as Filter.Select<*>).state)
    }
}
