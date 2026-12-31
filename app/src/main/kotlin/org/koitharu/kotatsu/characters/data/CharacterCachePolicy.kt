package org.koitharu.kotatsu.characters.data

class CharacterCachePolicy(
    private val dao: CharactersDao,
    private val maxPermanentTitles: Int = 500,
) {
    suspend fun touch(mangaId: Long, now: Long = System.currentTimeMillis()) {
        val existing = dao.find(mangaId) ?: return
        dao.upsert(existing.copy(lastOpenedAt = now))
    }

    suspend fun evictIfNeeded() {
        val count = dao.permanentCount()
        if (count <= maxPermanentTitles) return
        dao.evictOldestPermanent(count - maxPermanentTitles)
    }
}
