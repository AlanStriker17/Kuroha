package org.koitharu.kotatsu.core.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import org.koitharu.kotatsu.core.db.entity.SourceActivityEntity

@Dao
interface SourceActivityDao {

    @Insert
    suspend fun insertAll(entries: List<SourceActivityEntity>)

    @Query("SELECT * FROM source_activity ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<SourceActivityEntity>

    @Query("SELECT * FROM source_activity WHERE source_id = :sourceId ORDER BY timestamp DESC, id DESC LIMIT :limit")
    suspend fun recentBySource(sourceId: String, limit: Int): List<SourceActivityEntity>

    @Query("SELECT COUNT(*) FROM source_activity")
    suspend fun count(): Int

    @Query("DELETE FROM source_activity WHERE id NOT IN (SELECT id FROM source_activity ORDER BY timestamp DESC, id DESC LIMIT 500)")
    suspend fun deleteOldestKeeping500()

    @Query("DELETE FROM source_activity")
    suspend fun clear()
}
