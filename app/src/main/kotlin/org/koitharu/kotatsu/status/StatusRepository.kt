package org.koitharu.kotatsu.status

import android.util.Log
import java.io.IOException
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatusRepository @Inject constructor(
	private val db: MangaDatabase,
	private val mangaBakaClient: MangaBakaClient,
	private val mangaUpdatesClient: MangaUpdatesClient,
) {

	suspend fun enrich(
		manga: Manga,
		newChapterAppearedSinceLastStatusCheck: Boolean = false,
		force: Boolean = false,
	) {
		val dao = db.getMangaDao()
		val entity = dao.find(manga.id)?.manga ?: run {
			Log.w(TAG, "enrich(${manga.id}): manga not in DB, skipping")
			return
		}
		val now = System.currentTimeMillis()
		val attempt = shouldAttemptStatusEnrichment(
			statusSource = entity.statusSource,
			force = force,
			isRefreshDue = isStatusRefreshDue(entity, now, newChapterAppearedSinceLastStatusCheck),
		)
		Log.d(TAG, "enrich(${manga.id}): source=${entity.statusSource}, force=$force, stale=${entity.lastStatusCheck}, attempt=$attempt")
		if (!attempt) return

		resolveAndPersistConfirmedStatus(
			resolve = { findStatus(entity.externalId, entity.externalSource, manga) },
			persist = { result ->
				val publicationStatus = mergePublicationStatus(
					existing = entity.publicationStatus,
					incoming = result.publicationStatus,
				) ?: return@resolveAndPersistConfirmedStatus
				Log.d(TAG, "enrich(${manga.id}): persisting publication_status=$publicationStatus, source=${result.externalSource}, id=${result.externalId}")
				dao.updatePublicationStatus(
					id = manga.id,
					publicationStatus = publicationStatus.name,
					lastStatusCheck = now,
					statusSource = result.externalSource,
					externalId = result.externalId,
					externalSource = result.externalSource,
				)
			},
			onNoMatch = {
				Log.d(TAG, "enrich(${manga.id}): no match, refreshing timestamp only")
				dao.updateStatusCheck(manga.id, now)
			},
		)
	}

	suspend fun isStaleForStatusRefresh(
		mangaId: Long,
		newChapterAppearedSinceLastStatusCheck: Boolean = false,
	): Boolean {
		val manga = db.getMangaDao().find(mangaId)?.manga ?: return false
		return isStatusRefreshDue(
			manga,
			System.currentTimeMillis(),
			newChapterAppearedSinceLastStatusCheck,
		)
	}

	private fun isStatusRefreshDue(
		manga: MangaEntity,
		now: Long,
		newChapterAppearedSinceLastStatusCheck: Boolean,
	): Boolean {
		if (manga.statusSource == STATUS_SOURCE_MANUAL) return false
		return isStatusRefreshDue(
			manga.publicationStatus,
			manga.statusSource,
			manga.lastStatusCheck,
			now,
			newChapterAppearedSinceLastStatusCheck = newChapterAppearedSinceLastStatusCheck,
		)
	}

	private suspend fun findStatus(
		externalId: String?,
		externalSource: String?,
		manga: Manga,
	): StatusModel? {
		val trackerTargetId = db.getScrobblingDao().find(ScrobblerService.MANGABAKA.id, manga.id)?.targetId
		if (trackerTargetId != null) {
			Log.d(TAG, "enrich(${manga.id}): using MangaBaka tracker record $trackerTargetId")
			val result = try {
				mangaBakaClient.findById(trackerTargetId.toString())
			} catch (error: IOException) {
				Log.d(TAG, "enrich(${manga.id}): MangaBaka tracker fetch failed: ${error.message}")
				null
			}
			return result
		}
		return resolveLinkedStatusOrSearch(
			fetchLinked = {
				when (externalSource) {
					STATUS_SOURCE_MANGABAKA -> externalId?.let { mangaBakaClient.findById(it) }
					STATUS_SOURCE_MANGAUPDATES -> externalId?.let { mangaUpdatesClient.findById(it) }
					else -> null
				}
			},
			searchByTitle = { searchStatusByTitle(manga) },
		)
	}

	private suspend fun searchStatusByTitle(manga: Manga): StatusModel? {
		val evidence = mangaBakaEvidence(manga)
		val titles = listOf(manga.title) + manga.altTitles
		for (title in titles) {
			mangaBakaClient.findByTitle(title, evidence)?.let { return it }
			mangaUpdatesClient.findByTitle(title)?.let { return it }
		}
		return null
	}

	private suspend fun mangaBakaEvidence(manga: Manga): StatusMatchEvidence {
		val trackerIds = db.getScrobblingDao().findAll(manga.id).mapNotNull { scrobbling ->
			val service = when (scrobbling.scrobbler) {
				ScrobblerService.MAL.id -> ScrobblerService.MAL.name
				ScrobblerService.ANILIST.id -> ScrobblerService.ANILIST.name
				else -> null
			} ?: return@mapNotNull null
			service to scrobbling.targetId.toString()
		}.groupBy({ it.first }, { it.second })
			.mapValues { it.value.toSet() }
		return StatusMatchEvidence(
			externalIds = trackerIds,
			creators = manga.authors,
		)
	}

	companion object {
		private const val TAG = "StatusRepository"
	}
}

internal suspend fun <T> resolveLinkedStatusOrSearch(
	fetchLinked: suspend () -> T?,
	searchByTitle: suspend () -> T?,
): T? {
	try {
		fetchLinked()?.let { return it }
	} catch (error: IOException) {
		if (error is StatusHttpException && error.retryable) throw error
	}
	return searchByTitle()
}

internal suspend fun <T> resolveAndPersistConfirmedStatus(
	resolve: suspend () -> T?,
	persist: suspend (T) -> Unit,
	onNoMatch: suspend () -> Unit = {},
) {
	val confirmed = resolve()
	if (confirmed == null) {
		onNoMatch()
		return
	}
	persist(confirmed)
}
