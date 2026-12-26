package org.koitharu.kotatsu.tracker.domain

import android.content.Context
import android.net.ConnectivityManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.koitharu.kotatsu.core.cache.MemoryContentCache
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.ChapterEntity
import org.koitharu.kotatsu.core.os.NetworkState
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.parser.MirrorSwitcher
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.details.domain.ProgressUpdateUseCase
import org.koitharu.kotatsu.local.data.LocalMangaRepository
import org.koitharu.kotatsu.local.data.LocalStorageManager
import org.koitharu.kotatsu.local.data.index.LocalMangaIndex
import org.koitharu.kotatsu.local.domain.MangaLock
import org.koitharu.kotatsu.local.domain.model.LocalManga
import org.koitharu.kotatsu.mihon.MihonExtensionManager
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.core.parser.bundle.ParsersUpdater
import org.koitharu.kotatsu.tracker.data.TrackEntity
import org.koitharu.kotatsu.tracker.data.TrackLogEntity
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

@Ignore("Robolectric native SQLite unavailable in CI; see run 51973047007")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class TrackingRepositoryTest {

	private lateinit var context: Context
	private lateinit var db: MangaDatabase
	private lateinit var repo: TrackingRepository

	@Before
	fun setUp() {
		context = ApplicationProvider.getApplicationContext<Context>()
		db = Room.inMemoryDatabaseBuilder(context, MangaDatabase::class.java).build()
		repo = buildRepository(db, context)
	}

	@After
	fun tearDown() {
		db.close()
	}

	private fun buildRepository(db: MangaDatabase, context: Context): TrackingRepository {
		val settings = AppSettings(context)
		val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
		val networkState = NetworkState(connectivityManager, settings)
		val localMangaRepository = LocalMangaRepository(
			null as LocalStorageManager,
			null as LocalMangaIndex,
			MutableSharedFlow<LocalManga?>(),
			settings,
			null as MangaLock,
		)
		val factory = MangaRepository.Factory(
			context,
			localMangaRepository,
			null as MangaLoaderContext,
			null as MemoryContentCache,
			null as MirrorSwitcher,
			null as ParsersUpdater,
			null as MihonExtensionManager,
			null as NovelAddonManager,
		)
		val progressUpdateUseCase = ProgressUpdateUseCase(factory, db, localMangaRepository, networkState)
		return TrackingRepository(db, settings, progressUpdateUseCase, context, factory)
	}

	private fun track(mangaId: Long, newChapters: Int): TrackEntity =
		TrackEntity(
			mangaId = mangaId,
			lastChapterId = 1L,
			newChapters = newChapters,
			lastCheckTime = 0,
			lastChapterDate = 0,
			lastResult = TrackEntity.RESULT_NONE,
			lastError = null,
		)

	private fun log(mangaId: Long, chapters: String, unread: Boolean): TrackLogEntity =
		TrackLogEntity(
			mangaId = mangaId,
			chapters = chapters,
			chapterIds = "",
			createdAt = TimeUnit.DAYS.toMillis(1),
			isUnread = unread,
		)

	@Test
	fun `markMangaRead clears the counter and marks all unread logs for that manga read`() = runBlocking {
		val other = 42L
		db.getTracksDao().upsert(track(100L, 5))
		db.getTracksDao().upsert(track(other, 3))
		db.getTrackLogsDao().insert(log(100L, "A\nB", true))
		db.getTrackLogsDao().insert(log(100L, "C", true))
		db.getTrackLogsDao().insert(log(100L, "D", false))
		db.getTrackLogsDao().insert(log(other, "E", true))

		repo.markMangaRead(100L)

		assertEquals(0, db.getTracksDao().findNewChapters(100L))
		assertEquals(3, db.getTracksDao().findNewChapters(other))
		assertTrue(db.getTrackLogsDao().findUnreadByManga(100L).isEmpty())
		assertEquals(1, db.getTrackLogsDao().findUnreadByManga(other).size)
	}

	@Test
	fun `clearUpdates clears counters and track logs for the given ids`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 3))
		db.getTracksDao().upsert(track(200L, 2))
		db.getTrackLogsDao().insert(log(100L, "A", true))
		db.getTrackLogsDao().insert(log(200L, "B", true))
		db.getTrackLogsDao().insert(log(200L, "C", true))

		repo.clearUpdates(listOf(100L, 200L))

		assertEquals(0, db.getTracksDao().findNewChapters(100L))
		assertEquals(0, db.getTracksDao().findNewChapters(200L))
		assertTrue(db.getTrackLogsDao().findUnreadByManga(100L).isEmpty())
		assertTrue(db.getTrackLogsDao().findUnreadByManga(200L).isEmpty())
	}

	@Test
	fun `clearUpdates on empty ids is a no-op`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 3))
		db.getTrackLogsDao().insert(log(100L, "A", true))

		repo.clearUpdates(emptyList())

		assertEquals(3, db.getTracksDao().findNewChapters(100L))
		assertEquals(1, db.getTrackLogsDao().findUnreadByManga(100L).size)
	}

	@Test
	fun `markLogReadConsumingChapters decrements the counter and marks the log read`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 5))
		val logId = db.getTrackLogsDao().insert(log(100L, "A\nB\nC", true))

		repo.markLogReadConsumingChapters(logId)

		val entity = db.getTrackLogsDao().find(logId)
		assertFalse(entity?.isUnread ?: true)
		assertEquals(2, db.getTracksDao().findNewChapters(100L))
	}

	@Test
	fun `markLogReadConsumingChapters floors the counter at zero`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 1))
		val logId = db.getTrackLogsDao().insert(log(100L, "A\nB\nC", true))

		repo.markLogReadConsumingChapters(logId)

		assertEquals(0, db.getTracksDao().findNewChapters(100L))
		val entity = db.getTrackLogsDao().find(logId)
		assertFalse(entity?.isUnread ?: true)
	}

	@Test
	fun `markChaptersReadUpTo decrements by chapters up to and including the read chapter`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 10))
		val chapters = (91..100).mapIndexed { i, n ->
			ChapterEntity((i + 1).toLong(), 100L, n.toString(), 1f, 0, "", null, 0, null, "src", 90 + i)
		}
		db.getChaptersDao().replaceAll(100L, chapters)
		db.getTrackLogsDao().insert(log(100L, (91..100).joinToString("\n") { it.toString() }, true))

		// chapter 91 (index 90): only chapter 91 is consumed; counter 10 -> 9, log stays unread
		repo.markChaptersReadUpTo(100L, 90)
		assertEquals(9, db.getTracksDao().findNewChapters(100L))
		assertEquals(1, db.getTrackLogsDao().findUnreadByManga(100L).size)

		// chapter 95 (index 94): chapters 92-95 consumed; counter 9 -> 5, log still not fully read
		repo.markChaptersReadUpTo(100L, 94)
		assertEquals(5, db.getTracksDao().findNewChapters(100L))
		assertEquals(1, db.getTrackLogsDao().findUnreadByManga(100L).size)
	}

	@Test
	fun `markChaptersReadUpTo floors the counter at zero`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 1))
		db.getTrackLogsDao().insert(log(100L, "A\nB\nC", true))
		db.getChaptersDao().replaceAll(100L, listOf(
			ChapterEntity(1L, 100L, "A", 1f, 0, "", null, 0, null, "src", 0),
			ChapterEntity(2L, 100L, "B", 2f, 0, "", null, 0, null, "src", 1),
			ChapterEntity(3L, 100L, "C", 3f, 0, "", null, 0, null, "src", 2),
		))

		// index 5 => 6 chapters consumed > 1 available => floor at 0
		repo.markChaptersReadUpTo(100L, 5)

		assertEquals(0, db.getTracksDao().findNewChapters(100L))
		assertTrue(db.getTrackLogsDao().findUnreadByManga(100L).isEmpty())
	}

	@Test
	fun `markChaptersReadUpTo with unknown chapter index leaves counters untouched`() = runBlocking {
		db.getTracksDao().upsert(track(100L, 10))
		db.getTrackLogsDao().insert(log(100L, "A\nB\nC", true))
		db.getChaptersDao().replaceAll(100L, listOf(
			ChapterEntity(1L, 100L, "A", 1f, 0, "", null, 0, null, "src", 0),
			ChapterEntity(2L, 100L, "B", 2f, 0, "", null, 0, null, "src", 1),
			ChapterEntity(3L, 100L, "C", 3f, 0, "", null, 0, null, "src", 2),
		))

		repo.markChaptersReadUpTo(100L, -1)

		assertEquals(10, db.getTracksDao().findNewChapters(100L))
		assertEquals(1, db.getTrackLogsDao().findUnreadByManga(100L).size)
	}

}
