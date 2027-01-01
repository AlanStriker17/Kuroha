package org.koitharu.kotatsu.characters.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface CharactersDao {
    @Query("SELECT * FROM character_cache WHERE manga_id = :mangaId LIMIT 1")
    suspend fun find(mangaId: Long): CharacterCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CharacterCacheEntity)

    @Query("DELETE FROM character_cache WHERE manga_id = :mangaId AND is_preview = 1")
    suspend fun clearPreview(mangaId: Long)

    @Query("DELETE FROM character_cache WHERE is_preview = 1 AND expires_at < :now")
    suspend fun clearExpiredPreviews(now: Long)

    @Query("SELECT COUNT(*) FROM character_cache WHERE is_preview = 0")
    suspend fun permanentCount(): Int

    @Query("DELETE FROM character_cache WHERE manga_id IN (SELECT manga_id FROM character_cache WHERE is_preview = 0 AND is_user_owned = 0 ORDER BY last_opened_at ASC LIMIT :count)")
    suspend fun evictOldestPermanent(count: Int)
}
