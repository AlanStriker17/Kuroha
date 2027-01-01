package org.koitharu.kotatsu.status

import android.content.Context
import android.content.SharedPreferences
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import org.koitharu.kotatsu.core.logs.breadcrumb
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.toManga
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@HiltWorker
class StatusEnrichmentWorker @AssistedInject constructor(
	@Assisted appContext: Context,
	@Assisted params: WorkerParameters,
	private val db: MangaDatabase,
	private val statusRepository: StatusRepository,
) : CoroutineWorker(appContext, params) {

	override suspend fun doWork(): Result {
		val mangaId = inputData.getLong(KEY_MANGA_ID, Long.MIN_VALUE)
		if (mangaId == Long.MIN_VALUE) return Result.failure()
		val manga = db.getMangaDao().find(mangaId)?.toManga() ?: return Result.success()
		return try {
			statusRepository.enrich(manga)
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (e: StatusHttpException) {
			breadcrumb(TAG) { "Status enrichment HTTP ${e.statusCode} for manga $mangaId" }
			if (shouldRetryStatusEnrichment(e)) Result.retry() else Result.failure()
		} catch (e: IOException) {
			breadcrumb(TAG) { "Status enrichment network request failed for manga $mangaId" }
			Result.retry()
		}
	}

	class Scheduler @Inject constructor(
		private val workManager: WorkManager,
	) {

		fun enqueue(mangaId: Long) {
			val request = OneTimeWorkRequestBuilder<StatusEnrichmentWorker>()
				.setInputData(Data.Builder().putLong(KEY_MANGA_ID, mangaId).build())
				.setConstraints(networkConstraints())
				.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
				.build()
			workManager.enqueueUniqueWork("$TAG:$mangaId", ExistingWorkPolicy.KEEP, request)
		}
	}

	private companion object {

		const val TAG = "status_enrichment"
		const val KEY_MANGA_ID = "manga_id"
		const val RETRY_BACKOFF_MILLIS = 30_000L
	}
}

internal fun shouldRetryStatusEnrichment(error: IOException): Boolean =
	error !is StatusHttpException || error.retryable

internal fun scheduleStatusEnrichment(
	mangaIds: Iterable<Long>,
	enqueue: (Long) -> Unit,
	onFailure: (Long, RuntimeException) -> Unit,
) {
	for (mangaId in mangaIds) {
		try {
			enqueue(mangaId)
		} catch (e: IllegalStateException) {
			onFailure(mangaId, e)
		} catch (e: IllegalArgumentException) {
			onFailure(mangaId, e)
		} catch (e: SecurityException) {
			onFailure(mangaId, e)
		}
	}
}

@HiltWorker
class StatusBackfillWorker @AssistedInject constructor(
	@Assisted appContext: Context,
	@Assisted params: WorkerParameters,
	private val db: MangaDatabase,
	private val statusRepository: StatusRepository,
	private val progressStore: StatusBackfillProgressStore,
	private val workManager: WorkManager,
) : CoroutineWorker(appContext, params) {

	override suspend fun doWork(): Result {
		var progress = progressStore.read()
		if (progress.isComplete) return Result.success()

		val dao = db.getMangaDao()
		val batch = dao.findUnlinkedLibraryBatch(progress.afterMangaId, BATCH_SIZE)
		if (batch.isEmpty()) {
			return if (progressStore.markComplete()) Result.success() else Result.retry()
		}

		for (entry in batch) {
			coroutineContext.ensureActive()
			try {
				statusRepository.enrich(entry.toManga())
			} catch (e: CancellationException) {
				throw e
			} catch (e: StatusHttpException) {
				breadcrumb(TAG) { "Status backfill HTTP ${e.statusCode} for manga ${entry.manga.id}" }
				return if (e.retryable) Result.retry() else Result.failure()
			} catch (e: IOException) {
				breadcrumb(TAG) { "Status backfill request failed for manga ${entry.manga.id}" }
				return Result.retry()
			}
			progress = progress.after(entry.manga.id)
			if (!progressStore.write(progress)) {
				breadcrumb(TAG) { "Failed to persist status backfill cursor at ${entry.manga.id}" }
				return Result.retry()
			}
		}

		if (batch.size < BATCH_SIZE) {
			return if (progressStore.markComplete()) Result.success() else Result.retry()
		}

		return try {
			workManager.enqueueUniqueWork(
				TAG,
				ExistingWorkPolicy.APPEND_OR_REPLACE,
				newRequest(),
			).await()
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (e: ExecutionException) {
			breadcrumb(TAG) { "Unable to enqueue the next status backfill chunk: ${e.message}" }
			Result.retry()
		} catch (e: IllegalStateException) {
			breadcrumb(TAG) { "Unable to enqueue the next status backfill chunk: ${e.message}" }
			Result.retry()
		} catch (e: IllegalArgumentException) {
			breadcrumb(TAG) { "Unable to enqueue the next status backfill chunk: ${e.message}" }
			Result.retry()
		}
	}

	class Scheduler @Inject constructor(
		private val workManager: WorkManager,
	) {

		fun schedule() {
			workManager.enqueueUniqueWork(TAG, ExistingWorkPolicy.KEEP, newRequest())
		}
	}

	private companion object {

		const val TAG = "status_backfill"
		const val BATCH_SIZE = 8

		fun newRequest() = OneTimeWorkRequestBuilder<StatusBackfillWorker>()
			.setConstraints(networkConstraints())
			.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
			.build()
	}
}

private fun networkConstraints() = Constraints.Builder()
	.setRequiredNetworkType(NetworkType.CONNECTED)
	.build()

internal data class StatusBackfillProgress(
	val afterMangaId: Long = Long.MIN_VALUE,
	val isComplete: Boolean = false,
) {

	fun after(mangaId: Long) = copy(afterMangaId = mangaId)

	fun complete() = copy(isComplete = true)

	fun serialize(): String = "$afterMangaId:$isComplete"

	companion object {

		fun deserialize(value: String?): StatusBackfillProgress {
			if (value == null) return StatusBackfillProgress()
			val separator = value.indexOf(':')
			if (separator <= 0) return StatusBackfillProgress()
			val afterMangaId = value.substring(0, separator).toLongOrNull() ?: return StatusBackfillProgress()
			val isComplete = value.substring(separator + 1).toBooleanStrictOrNull() ?: return StatusBackfillProgress()
			return StatusBackfillProgress(afterMangaId, isComplete)
		}
	}
}

@Singleton
class StatusBackfillProgressStore @Inject constructor(
	@ApplicationContext context: Context,
) {

	private val preferences: SharedPreferences =
		context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

	internal fun read(): StatusBackfillProgress =
		StatusBackfillProgress.deserialize(preferences.getString(KEY_PROGRESS, null))

	internal fun write(progress: StatusBackfillProgress): Boolean =
		preferences.edit().putString(KEY_PROGRESS, progress.serialize()).commit()

	internal fun markComplete(): Boolean = write(read().complete())

	private companion object {

		const val PREFERENCES_NAME = "status_backfill"
		const val KEY_PROGRESS = "progress"
	}
}
