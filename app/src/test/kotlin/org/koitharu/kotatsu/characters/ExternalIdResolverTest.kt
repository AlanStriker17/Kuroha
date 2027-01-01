package org.koitharu.kotatsu.characters

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.characters.resolve.ExternalIdResolver
import org.koitharu.kotatsu.characters.resolve.ExternalIdSource
import org.koitharu.kotatsu.characters.resolve.ResolvedIds

class ExternalIdResolverTest {
    private class FakeSource(
        private val result: ResolvedIds?,
        private val onResolve: (() -> Unit)? = null,
    ) : ExternalIdSource {
        override suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds? {
            onResolve?.invoke()
            return result
        }
    }

    @Test
    fun `complete first source stops chain`() = runTest {
        val calls = mutableListOf<String>()
        val first = FakeSource(ResolvedIds(anilistId = 1, malId = 2, source = "first")) { calls += "first" }
        val second = FakeSource(ResolvedIds(anilistId = 99, source = "second")) { calls += "second" }
        val resolver = ExternalIdResolver(listOf(first, second))
        val result = resolver.resolve("title", 2000, null)
        assertEquals(1, result?.anilistId)
        assertEquals(listOf("first"), calls)
    }

    @Test
    fun `missing fields are filled without overwriting`() = runTest {
        val first = FakeSource(ResolvedIds(anilistId = 1, source = "first"))
        val second = FakeSource(ResolvedIds(malId = 2, mangadexId = "md", source = "second"))
        val resolver = ExternalIdResolver(listOf(first, second))
        val result = resolver.resolve("title", 2000, null)
        assertEquals(1, result?.anilistId)
        assertEquals(2, result?.malId)
        assertEquals("md", result?.mangadexId)
        assertEquals("first", result?.source)
    }

    @Test
    fun `all failing returns null`() = runTest {
        val resolver = ExternalIdResolver(listOf(FakeSource(null), FakeSource(null)))
        assertNull(resolver.resolve("title", 2000, null))
    }
}
