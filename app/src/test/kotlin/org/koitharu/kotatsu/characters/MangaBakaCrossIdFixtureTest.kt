package org.koitharu.kotatsu.characters

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.characters.resolve.ExternalIdResolver
import org.koitharu.kotatsu.characters.resolve.ExternalIdSource
import org.koitharu.kotatsu.characters.resolve.ResolvedIds
import org.koitharu.kotatsu.characters.source.MangaBakaAdapter

class MangaBakaCrossIdFixtureTest {
    private val fixture = """
        {
          "id": 123,
          "title": "Fixture Series",
          "year": 2020,
          "links": [],
          "links_v2": [
            {"url": "https://anilist.co/anime/12345"},
            {"url": "https://myanimelist.net/legend/anime/67890"},
            {"url": "https://mangaupdates.com/series/999"},
            {"url": "https://mangadex.org/manga/abcdef"}
          ]
        }
    """.trimIndent()

    @Test
    fun `extracts exact cross ids from links_v2`() {
        val ids = MangaBakaAdapter.parseMangaBakaLinks(JSONObject(fixture))
        assertEquals(12345, ids.anilistId)
        assertEquals(67890, ids.malId)
        assertEquals("abcdef", ids.mangadexId)
        assertEquals("999", ids.mangaupdatesId)
        assertEquals("mangabaka", ids.source)
    }

    @Test
    fun `external resolver preserves fixture cross ids`() = runTest {
        val source = object : ExternalIdSource {
            override suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds? =
                MangaBakaAdapter.parseMangaBakaLinks(JSONObject(fixture))
        }
        val result = ExternalIdResolver(listOf(source)).resolve("Fixture Series", 2020, null)
        assertEquals(12345, result?.anilistId)
        assertEquals(67890, result?.malId)
        assertEquals("abcdef", result?.mangadexId)
        assertEquals("999", result?.mangaupdatesId)
    }
}
