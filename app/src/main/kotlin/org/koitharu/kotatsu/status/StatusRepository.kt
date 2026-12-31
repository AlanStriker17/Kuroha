package org.koitharu.kotatsu.status

import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.parsers.model.Manga
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatusRepository @Inject constructor(
	private val db: MangaDatabase,
	private val mangaBakaClient: MangaBakaClient,
	private val mangaUpdatesClient: MangaUpdatesClient,
) {

	suspend fun enrich(manga: Manga) {
		val dao = db.getMangaDao()
		val entity = dao.find(manga.id)?.manga ?: return
		val now = System.currentTimeMillis()
		if (!isStatusRefreshDue(entity, now)) return

		val result = findStatus(entity.externalId, entity.externalSource, manga)
		if (result == null) {
			dao.updateStatus(manga.id, entity.state, now, entity.statusSource)
			return
		}
		dao.updateStatus(manga.id, result.state.name, now, result.externalSource)
		dao.updateExternalIds(manga.id, result.externalId, result.externalSource)
	}

	suspend fun isStaleForStatusRefresh(mangaId: Long): Boolean {
		val manga = db.getMangaDao().find(mangaId)?.manga ?: return false
		return isStatusRefreshDue(manga, System.currentTimeMillis())
	}

	private suspend fun isStatusRefreshDue(manga: MangaEntity, now: Long): Boolean {
		if (manga.statusSource == STATUS_SOURCE_MANUAL) return false
		val lastStatusCheck = manga.lastStatusCheck
		// TODO: Replace this log-time inference with the worker-supplied new-chapter flag.
		val newChapterAppeared = lastStatusCheck != null &&
			isTerminalStatus(manga.state) &&
			(db.getTrackLogsDao().getLastLogTime(manga.id) ?: 0L) > lastStatusCheck
		return isStatusRefreshDue(
			manga.state,
			manga.statusSource,
			lastStatusCheck,
			now,
			newChapterAppearedSinceLastStatusCheck = newChapterAppeared,
		)
	}

	private suspend fun findStatus(
		externalId: String?,
		externalSource: String?,
		manga: Manga,
	): StatusModel? {
		val linkedStatus = when (externalSource) {
			STATUS_SOURCE_MANGABAKA -> externalId?.let { mangaBakaClient.findById(it) }
			STATUS_SOURCE_MANGAUPDATES -> externalId?.let { mangaUpdatesClient.findById(it) }
			else -> null
		}
		if (linkedStatus != null) return linkedStatus

		val titles = listOf(manga.title) + manga.altTitles
		for (title in titles) {
			mangaBakaClient.findByTitle(title)?.let { return it }
			mangaUpdatesClient.findByTitle(title)?.let { return it }
		}
		return null
	}
}
