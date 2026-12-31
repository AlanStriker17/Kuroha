package org.koitharu.kotatsu.characters.resolve

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ExternalIdResolver(
    private val sources: List<ExternalIdSource>,
) {
    private val mutex = Mutex()
    private val cache = mutableMapOf<String, ResolvedIds?>()

    suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds? {
        val key = "$title|$year|$knownId"
        mutex.withLock {
            cache[key]?.let { return it }
            var result: ResolvedIds? = null
            for (source in sources) {
                if (result?.anilistId != null && result.malId != null) break
                val next = runCatching { source.resolve(title, year, knownId) }.getOrNull()
                if (next != null) {
                    result = merge(result, next)
                }
            }
            cache[key] = result
            return result
        }
    }

    private fun merge(existing: ResolvedIds?, next: ResolvedIds): ResolvedIds {
        if (existing == null) return next
        return ResolvedIds(
            anilistId = existing.anilistId ?: next.anilistId,
            malId = existing.malId ?: next.malId,
            mangadexId = existing.mangadexId ?: next.mangadexId,
            mangaupdatesId = existing.mangaupdatesId ?: next.mangaupdatesId,
            source = existing.source,
        )
    }
}
