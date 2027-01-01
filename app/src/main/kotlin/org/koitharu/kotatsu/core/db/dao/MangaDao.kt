package org.koitharu.kotatsu.core.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.db.entity.MangaTagsEntity
import org.koitharu.kotatsu.core.db.entity.MangaWithTags
import org.koitharu.kotatsu.core.db.entity.TagEntity
import org.koitharu.kotatsu.core.model.UnknownMangaSource

private const val MANUAL_STATUS_SOURCE = "manual"

data class LibrarySourceUsage(
	val source: String,
	val sourceTitle: String?,
	val mangaCount: Int,
)

@Dao
abstract class MangaDao {

	@Transaction
	@Query("SELECT * FROM manga WHERE manga_id = :id")
	abstract suspend fun find(id: Long): MangaWithTags?

	@Query("SELECT EXISTS(SELECT * FROM manga WHERE manga_id = :id)")
	abstract suspend operator fun contains(id: Long): Boolean

	@Transaction
	@Query("SELECT * FROM manga WHERE public_url = :publicUrl")
	abstract suspend fun findByPublicUrl(publicUrl: String): MangaWithTags?

	@Transaction
	@Query("SELECT * FROM manga WHERE source = :source")
	abstract suspend fun findAllBySource(source: String): List<MangaWithTags>

	@Transaction
	@Query("SELECT * FROM manga WHERE source = :source AND manga_id IN (SELECT manga_id FROM favourites UNION SELECT manga_id FROM history)")
	abstract suspend fun findLibraryBySource(source: String): List<MangaWithTags>

	@Transaction
	@Query(
		"""
		SELECT * FROM manga
		WHERE manga_id > :afterMangaId
			AND (external_id IS NULL OR external_id = '')
			AND (status_source IS NULL OR status_source != 'manual')
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
			)
		ORDER BY manga_id ASC
		LIMIT :limit
		""",
	)
	abstract suspend fun findUnlinkedLibraryBatch(afterMangaId: Long, limit: Int): List<MangaWithTags>

	@Query("SELECT author FROM manga WHERE author LIKE :query GROUP BY author ORDER BY COUNT(author) DESC LIMIT :limit")
	abstract suspend fun findAuthors(query: String, limit: Int): List<String>

    @Query("SELECT author FROM manga WHERE manga.source = :source AND author IS NOT NULL AND author != '' GROUP BY author ORDER BY COUNT(author) DESC LIMIT :limit")
    abstract suspend fun findAuthorsBySource(source: String, limit: Int): List<String>

	@Transaction
	@Query("SELECT * FROM manga WHERE (title LIKE :query OR alt_title LIKE :query) AND manga_id IN (SELECT manga_id FROM favourites UNION SELECT manga_id FROM history) LIMIT :limit")
	abstract suspend fun searchByTitle(query: String, limit: Int): List<MangaWithTags>

	@Transaction
	@Query("SELECT * FROM manga WHERE (title LIKE :query OR alt_title LIKE :query) AND source = :source AND manga_id IN (SELECT manga_id FROM favourites UNION SELECT manga_id FROM history) LIMIT :limit")
	abstract suspend fun searchByTitle(query: String, source: String, limit: Int): List<MangaWithTags>

	@Upsert
	protected abstract suspend fun upsert(manga: MangaEntity)

	@Query("SELECT * FROM manga WHERE manga_id = :id")
	protected abstract suspend fun findStoredManga(id: Long): MangaEntity?

	@Update(onConflict = OnConflictStrategy.IGNORE)
	protected abstract suspend fun updateEntity(manga: MangaEntity): Int

	@Transaction
	open suspend fun update(manga: MangaEntity): Int {
		val existing = findStoredManga(manga.id) ?: return 0
		return updateEntity(manga.keepingStatus(existing))
	}

	/** Touches nothing if they are the same already, so that nothing watching the table goes and reloads for no reason. */
	@Query(
		"""
		UPDATE manga SET cover_url = :coverUrl, large_cover_url = :largeCoverUrl
		WHERE manga_id = :id AND (cover_url != :coverUrl OR large_cover_url IS NOT :largeCoverUrl)
		""",
	)
	abstract suspend fun updateCover(id: Long, coverUrl: String, largeCoverUrl: String?)

@Query(
	"""
	UPDATE manga
	SET publication_status = :publicationStatus, last_status_check = :lastStatusCheck,
		status_source = :statusSource, external_id = :externalId, external_source = :externalSource
	WHERE manga_id = :id AND status_source IS NOT 'manual'
	""",
	)
abstract suspend fun updatePublicationStatus(
	id: Long,
	publicationStatus: String?,
	lastStatusCheck: Long?,
	statusSource: String?,
	externalId: String?,
	externalSource: String?,
): Int

	@Query(
	"""
	UPDATE manga SET last_status_check = :lastStatusCheck
	WHERE manga_id = :id AND status_source IS NOT 'manual'
	""",
	)
	abstract suspend fun updateStatusCheck(id: Long, lastStatusCheck: Long): Int

	@Query(
		"""
		UPDATE manga SET external_id = :externalId, external_source = :externalSource
		WHERE manga_id = :id
		""",
	)
	abstract suspend fun updateExternalIds(
		id: Long,
		externalId: String?,
		externalSource: String?,
	): Int

	@Insert(onConflict = OnConflictStrategy.IGNORE)
	abstract suspend fun insertTagRelation(tag: MangaTagsEntity): Long

	@Query("DELETE FROM manga_tags WHERE manga_id = :mangaId")
	abstract suspend fun clearTagRelation(mangaId: Long)

	@Transaction
	@Delete
	abstract suspend fun delete(subjects: Collection<MangaEntity>)

	@Query(
		"""
		DELETE FROM manga WHERE NOT EXISTS(SELECT * FROM history WHERE history.manga_id == manga.manga_id) 
			AND NOT EXISTS(SELECT * FROM favourites WHERE favourites.manga_id == manga.manga_id)
			AND NOT EXISTS(SELECT * FROM bookmarks WHERE bookmarks.manga_id == manga.manga_id)
			AND NOT EXISTS(SELECT * FROM suggestions WHERE suggestions.manga_id == manga.manga_id)
			AND NOT EXISTS(SELECT * FROM scrobblings WHERE scrobblings.manga_id == manga.manga_id)
			AND NOT EXISTS(SELECT * FROM local_index WHERE local_index.manga_id == manga.manga_id)
			AND manga.manga_id NOT IN (:idsToKeep)
		""",
	)
	abstract suspend fun cleanup(idsToKeep: Set<Long>)

	@Transaction
	@Query(
		"""
		SELECT DISTINCT source FROM manga
		WHERE source LIKE 'MIHON\_%' ESCAPE '\'
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
			)
		""",
	)
	abstract suspend fun findExternalSourcesInLibrary(): List<String>

	@Transaction
	open suspend fun upsert(manga: MangaEntity, tags: Iterable<TagEntity>? = null) {
		val stored = manga.keepingItsSource()
		upsert(stored)
		// Tags that came with a manga of no source are tags of no source: the ones it has are left as they are
		if (tags != null && (manga.source != UnknownMangaSource.name || stored.source == manga.source)) {
			clearTagRelation(manga.id)
			tags.map {
				MangaTagsEntity(manga.id, it.id)
			}.forEach {
				insertTagRelation(it)
			}
		}
	}

	/**
	 * A manga read while the app did not know its source comes back with no source at all, and written as such it
	 * would lose for good which source it is of. Sources come and go while the app runs now: one that only
	 * downloaded parsers have is unknown for as long as those are not loaded.
	 */
	private suspend fun MangaEntity.keepingItsSource(): MangaEntity {
		val existing = findStoredManga(id) ?: return this
		return keepingStatus(existing).copy(
			source = if (source == UnknownMangaSource.name) existing.source else source,
		)
	}

	private fun MangaEntity.keepingStatus(existing: MangaEntity): MangaEntity = copy(
		state = if (existing.statusSource != null) existing.state else state,
		lastStatusCheck = lastStatusCheck ?: existing.lastStatusCheck,
		statusSource = if (existing.statusSource == MANUAL_STATUS_SOURCE) {
			existing.statusSource
		} else {
			statusSource ?: existing.statusSource
		},
		externalId = externalId ?: existing.externalId,
		externalSource = externalSource ?: existing.externalSource,
	)

	@Transaction
	@Query(
		"""
		SELECT * FROM manga
		WHERE source NOT LIKE 'MIHON\_%' ESCAPE '\'
			AND source NOT IN ('LOCAL', 'UNKNOWN')
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
				UNION SELECT manga_id FROM bookmarks
				UNION SELECT manga_id FROM tracks
				UNION SELECT manga_id FROM scrobblings
			)
		""",
	)
	abstract suspend fun findLegacyMangaWithUserData(): List<MangaWithTags>

	@Transaction
	@Query(
		"""
		SELECT * FROM manga
		WHERE source LIKE 'MIHON\_%' ESCAPE '\'
			AND (url LIKE 'http://%' OR url LIKE 'https://%')
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
				UNION SELECT manga_id FROM bookmarks
				UNION SELECT manga_id FROM tracks
				UNION SELECT manga_id FROM scrobblings
			)
		""",
	)
	abstract suspend fun findMigratedMangaWithAbsoluteUrl(): List<MangaWithTags>

	@Transaction
	@Query(
		"""
		SELECT source, NULL AS sourceTitle, COUNT(*) AS mangaCount
		FROM manga
		WHERE source NOT IN ('LOCAL', 'UNKNOWN')
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
			)
		GROUP BY source
		ORDER BY source COLLATE NOCASE
		""",
	)
	abstract fun observeLibrarySourceUsage(): Flow<List<LibrarySourceUsage>>

	@Query(
		"""
		SELECT manga_id FROM manga
		WHERE source IN (:sources)
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
			)
		""",
	)
	abstract suspend fun findLibraryMangaIdsBySources(sources: Collection<String>): List<Long>

	@Transaction
	@Query(
		"""
		SELECT * FROM manga
		WHERE source IN (:sources)
			AND manga_id IN (
				SELECT manga_id FROM favourites WHERE deleted_at = 0
				UNION SELECT manga_id FROM history WHERE deleted_at = 0
			)
		ORDER BY title COLLATE NOCASE
		""",
	)
	abstract suspend fun findLibraryMangaBySources(sources: Collection<String>): List<MangaWithTags>
}
