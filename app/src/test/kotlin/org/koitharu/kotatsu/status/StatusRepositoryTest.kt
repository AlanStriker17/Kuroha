package org.koitharu.kotatsu.status

import androidx.room.InvalidationTracker
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.db.entity.MangaTagsEntity
import org.koitharu.kotatsu.core.db.entity.MangaWithTags
import org.koitharu.kotatsu.core.db.dao.LibrarySourceUsage
import org.koitharu.kotatsu.core.db.dao.MangaDao
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingDao
import org.koitharu.kotatsu.core.parser.withPersistedStatus
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingEntity
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import java.io.IOException

class StatusRepositoryTest {

	@Test
	fun usesMangaBakaScrobblingTargetWhenExternalIdIsNull() = runTest {
		runTrackerTargetCase(
			externalId = null,
			externalSource = null,
			client = hiatusClient(),
			expected = TrackerOutcome.PERSISTED,
		)
	}

	@Test
	fun usesMangaBakaScrobblingTargetOverStaleExternalId() = runTest {
		runTrackerTargetCase(
			externalId = "999",
			externalSource = STATUS_SOURCE_MANGABAKA,
			client = hiatusClient(),
			expected = TrackerOutcome.PERSISTED,
		)
	}

	@Test
	fun preservesSourceWhenTrackerFetchFails() = runTest {
		val client = createClient { request ->
			if (request.url.encodedPath == "/v1/series/588840") {
				throw IOException("tracker fetch failed")
			}
			error("unexpected MangaBaka request: ${request.url.encodedPath}")
		}
		runTrackerTargetCase(
			externalId = null,
			externalSource = null,
			client = client,
			expected = TrackerOutcome.SOURCE_PRESERVED,
		)
	}

	@Test
	fun preservesSourceWhenTrackerStatusIsUnknown() = runTest {
		val client = createClient { request ->
			when (request.url.encodedPath) {
				"/v1/series/588840" -> jsonResponse(
					request,
					"""{"status":200,"data":{"id":"588840","state":"active","status":"unknown"}}""",
				)
				else -> error("unexpected MangaBaka request: ${request.url.encodedPath}")
			}
		}
		runTrackerTargetCase(
			externalId = null,
			externalSource = null,
			client = client,
			expected = TrackerOutcome.SOURCE_PRESERVED,
		)
	}

	@Test
	fun preservesSourceWhenTrackerStatusIsNotAKnownPublicationStatus() = runTest {
		val client = createClient { request ->
			when (request.url.encodedPath) {
				"/v1/series/588840" -> jsonResponse(
					request,
					"""{"status":200,"data":{"id":"588840","state":"active","status":"upcoming"}}""",
				)
				else -> error("unexpected MangaBaka request: ${request.url.encodedPath}")
			}
		}
		runTrackerTargetCase(
			externalId = null,
			externalSource = null,
			client = client,
			expected = TrackerOutcome.SOURCE_PRESERVED,
		)
	}

	@Test
	fun keepsReadingStateWhenMangaBakaReportsHiatus() = runTest {
		runEnrichCase(
			initialState = MangaState.PAUSED,
			initialStatusSource = STATUS_SOURCE_MANGABAKA,
			client = hiatusClient(),
			assertState = MangaState.PAUSED,
			assertPublication = PublicationStatus.ON_HIATUS,
		)
	}

	@Test
	fun keepsReadingStateWhenMangaBakaReportsOngoing() = runTest {
		runEnrichCase(
			initialState = MangaState.PAUSED,
			initialStatusSource = STATUS_SOURCE_MANGABAKA,
			client = ongoingClient(),
			assertState = MangaState.PAUSED,
			assertPublication = PublicationStatus.ONGOING,
		)
	}

	@Test
	fun enrichesPublicationWithoutTouchingReadingState() = runTest {
		runEnrichCase(
			initialState = MangaState.UPCOMING,
			initialStatusSource = STATUS_SOURCE_MANGABAKA,
			client = hiatusClient(),
			assertState = MangaState.UPCOMING,
			assertPublication = PublicationStatus.ON_HIATUS,
		)
	}

	@Test
	fun unsetReadingStateStaysUnsetWhenHiatusIsEnriched() = runTest {
		val dao = runEnrichCase(
			initialState = null,
			initialStatusSource = STATUS_SOURCE_MANGABAKA,
			client = hiatusClient(),
			assertState = null,
			assertPublication = PublicationStatus.ON_HIATUS,
		)
		assertNull(dao.lastEntity.state)
	}

	@Test
	fun unknownMangaBakaStatusLeavesPublicationAndReadingStateUnchanged() = runTest {
		val dao = runEnrichCase(
			initialState = MangaState.PAUSED,
			initialStatusSource = STATUS_SOURCE_MANGABAKA,
			client = createClient { request ->
				when (request.url.encodedPath) {
					"/v1/series/588840" -> jsonResponse(
						request,
						"""{"status":200,"data":{"id":"588840","state":"active","status":"future-status"}}""",
					)
					"/v1/series/search" -> jsonResponse(
						request,
						"""{"status":200,"pagination":{"next":null},"data":[]}""",
					)
					else -> error("unexpected MangaBaka request: ${request.url.encodedPath}")
				}
			},
			initialPublication = PublicationStatus.COMPLETED,
			assertState = MangaState.PAUSED,
			assertPublication = PublicationStatus.COMPLETED,
		)
		assertEquals(PublicationStatus.COMPLETED, dao.lastEntity.publicationStatus)
	}

	@Test
	fun ioExceptionOnTrackerFetchLeavesPublicationAndReadingStateUnchanged() = runTest {
		val manga = sourceManga(MangaState.PAUSED)
		val stored = MangaEntity(
			id = manga.id,
			title = manga.title,
			altTitles = null,
			url = manga.url,
			publicUrl = manga.publicUrl,
			rating = manga.rating,
			isNsfw = false,
			contentRating = null,
			coverUrl = "",
			largeCoverUrl = null,
			state = MangaState.PAUSED.name,
			authors = null,
			source = manga.source.name,
			lastStatusCheck = null,
			statusSource = STATUS_SOURCE_MANGABAKA,
			externalId = "588840",
			externalSource = STATUS_SOURCE_MANGABAKA,
			publicationStatus = PublicationStatus.ON_HIATUS,
		)
		val mangaDao = FakeMangaDao(stored)
		val scrobblingDao = FakeScrobblingDao(
			listOf(ScrobblingEntity(ScrobblerService.MANGABAKA.id, 1, manga.id, 588840L, null, 0, null, 0f)),
		)
		val db = FakeMangaDatabase(mangaDao, scrobblingDao)
		val client = createClient { request ->
			if (request.url.encodedPath == "/v1/series/588840") {
				throw IOException("tracker fetch failed")
			}
			error("unexpected MangaBaka request: ${request.url.encodedPath}")
		}
		val repository = StatusRepository(db, client, mangaUpdatesClientThatReturnsNull())

		repository.enrich(manga, force = true)

		assertEquals(MangaState.PAUSED.name, mangaDao.lastEntity.state)
		assertEquals(PublicationStatus.ON_HIATUS, mangaDao.lastEntity.publicationStatus)
		assertEquals("588840", mangaDao.lastEntity.externalId)
		assertEquals(STATUS_SOURCE_MANGABAKA, mangaDao.lastEntity.externalSource)
	}

	@Test
	fun manualSourceSkipsEnrichment() = runTest {
		val dao = runEnrichCase(
			initialState = MangaState.PAUSED,
			initialStatusSource = STATUS_SOURCE_MANUAL,
			client = hiatusClient(),
			assertState = MangaState.PAUSED,
			assertPublication = null,
			assertExternalSource = STATUS_SOURCE_MANUAL,
		)
		assertNull(dao.lastEntity.lastStatusCheck)
	}

	private suspend fun runEnrichCase(
		initialState: MangaState?,
		initialStatusSource: String?,
		client: MangaBakaClient,
		assertState: MangaState?,
		assertPublication: PublicationStatus?,
		assertExternalSource: String? = initialStatusSource,
		initialPublication: PublicationStatus? = null,
	): FakeMangaDao {
		val manga = sourceManga(initialState)
		val stored = MangaEntity(
			id = manga.id,
			title = manga.title,
			altTitles = null,
			url = manga.url,
			publicUrl = manga.publicUrl,
			rating = manga.rating,
			isNsfw = false,
			contentRating = null,
			coverUrl = "",
			largeCoverUrl = null,
			state = initialState?.name,
			authors = null,
			source = manga.source.name,
			lastStatusCheck = null,
			statusSource = initialStatusSource,
			externalId = "588840",
			externalSource = initialStatusSource,
			publicationStatus = initialPublication,
		)
		val mangaDao = FakeMangaDao(stored)
		val db = FakeMangaDatabase(mangaDao, FakeScrobblingDao(emptyList()))
		val repository = StatusRepository(db, client, mangaUpdatesClientThatReturnsNull())
		repository.enrich(manga, force = true)
		assertEquals(assertState?.name, mangaDao.lastEntity.state)
		assertEquals(assertPublication, mangaDao.lastEntity.publicationStatus)
		assertEquals(assertExternalSource, mangaDao.lastEntity.externalSource)
		return mangaDao
	}

	private fun ongoingClient(): MangaBakaClient = createClient { request ->
		val path = request.url.encodedPath
		when (path) {
			"/v1/series/588840" -> jsonResponse(request, fixture("mangabaka-series-588840-ongoing.json"))
			else -> error("unexpected MangaBaka request: $path")
		}
	}

	private enum class TrackerOutcome {
		PERSISTED,
		SOURCE_PRESERVED,
	}

	private suspend fun runTrackerTargetCase(
		externalId: String?,
		externalSource: String?,
		client: MangaBakaClient,
		expected: TrackerOutcome,
	) {
		val manga = sourceManga(MangaState.ABANDONED)
		val stored = MangaEntity(
			id = manga.id,
			title = manga.title,
			altTitles = null,
			url = manga.url,
			publicUrl = manga.publicUrl,
			rating = manga.rating,
			isNsfw = false,
			contentRating = null,
			coverUrl = "",
			largeCoverUrl = null,
			state = MangaState.ABANDONED.name,
			authors = null,
			source = manga.source.name,
			lastStatusCheck = null,
			statusSource = null,
			externalId = externalId,
			externalSource = externalSource,
		)
		val mangaDao = FakeMangaDao(stored)
		val scrobblingDao = FakeScrobblingDao(
			listOf(ScrobblingEntity(ScrobblerService.MANGABAKA.id, 1, manga.id, 588840L, null, 0, null, 0f)),
		)
		val db = FakeMangaDatabase(mangaDao, scrobblingDao)
		val repository = StatusRepository(db, client, mangaUpdatesClientThatReturnsNull())

		repository.enrich(manga, force = true)

		if (expected == TrackerOutcome.PERSISTED) {
			assertEquals(PublicationStatus.ON_HIATUS, mangaDao.lastEntity.publicationStatus)
			assertEquals(STATUS_SOURCE_MANGABAKA, mangaDao.lastEntity.statusSource)
			assertEquals("588840", mangaDao.lastEntity.externalId)
			assertEquals(STATUS_SOURCE_MANGABAKA, mangaDao.lastEntity.externalSource)
			assertEquals(MangaState.ABANDONED.name, mangaDao.lastEntity.state)

			val displayModel = manga.withPersistedStatus(mangaDao.lastEntity.state, mangaDao.lastEntity.statusSource)
			assertEquals(MangaState.ABANDONED, displayModel.state)
			assertNotEquals(MangaState.PAUSED, displayModel.state)
		} else {
			assertEquals(MangaState.ABANDONED.name, mangaDao.lastEntity.state)
			assertNull(mangaDao.lastEntity.publicationStatus)
			assertNull(mangaDao.lastEntity.statusSource)
			assertEquals(externalId, mangaDao.lastEntity.externalId)
			assertEquals(externalSource, mangaDao.lastEntity.externalSource)
		}
	}

	private fun hiatusClient(): MangaBakaClient = createClient { request ->
		val path = request.url.encodedPath
		when (path) {
			"/v1/series/588840" -> jsonResponse(request, fixture("mangabaka-series-588840-hiatus.json"))
			else -> error("unexpected MangaBaka request: $path")
		}
	}

	private fun createClient(response: (Request) -> Response): MangaBakaClient {
		val httpClient = OkHttpClient.Builder()
			.addInterceptor { chain -> response(chain.request()) }
			.build()
		return MangaBakaClient(httpClient, noDelayQueue())
	}

	private fun noDelayQueue() = StatusRequestQueue(
		StatusRequestThrottle(0L, { 0L }, {}),
		{ },
		{ 0L },
	)

	private fun mangaUpdatesClientThatReturnsNull(): MangaUpdatesClient {
		val httpClient = OkHttpClient.Builder()
			.addInterceptor { chain ->
				Response.Builder()
					.request(chain.request())
					.protocol(Protocol.HTTP_1_1)
					.code(200)
					.message("OK")
					.body("""{"results":[]}""".toResponseBody("application/json".toMediaType()))
					.build()
			}
			.build()
		return MangaUpdatesClient(httpClient, StatusRequestQueue())
	}

	private fun sourceManga(state: MangaState?) = Manga(
		id = 1L,
		title = "Got Dropped into a Ghost Story, Still Gotta Work",
		altTitles = emptySet(),
		url = "/source/588840",
		publicUrl = "https://example.com/source/588840",
		rating = -1f,
		contentRating = null,
		coverUrl = null,
		tags = emptySet(),
		state = state,
		authors = emptySet(),
		source = org.koitharu.kotatsu.core.model.UnknownMangaSource,
	)

	private fun fixture(name: String): String =
		checkNotNull(javaClass.getResourceAsStream("/org/koitharu/kotatsu/status/$name")) {
			"Missing fixture $name"
		}.bufferedReader().use { it.readText() }

	private fun jsonResponse(request: Request, body: String): Response =
		Response.Builder()
			.request(request)
			.protocol(Protocol.HTTP_1_1)
			.code(200)
			.message("Fixture")
			.body(body.toResponseBody("application/json".toMediaType()))
			.build()
}

private class FakeMangaDao(private val initial: MangaEntity) : MangaDao() {
	var lastEntity: MangaEntity = initial

	override suspend fun find(id: Long): MangaWithTags? =
		if (id == lastEntity.id) MangaWithTags(lastEntity, emptyList()) else null

	override suspend fun contains(id: Long): Boolean = id == lastEntity.id

	override suspend fun updatePublicationStatus(
		id: Long,
		publicationStatus: String?,
		lastStatusCheck: Long?,
		statusSource: String?,
		externalId: String?,
		externalSource: String?,
	): Int {
		if (id == lastEntity.id) {
			lastEntity = lastEntity.copy(
				publicationStatus = publicationStatus?.let { PublicationStatus.valueOf(it) },
				lastStatusCheck = lastStatusCheck,
				statusSource = statusSource,
				externalId = externalId,
				externalSource = externalSource,
			)
			return 1
		}
		return 0
	}

	override suspend fun updateStatusCheck(id: Long, lastStatusCheck: Long): Int {
		if (id == lastEntity.id) {
			lastEntity = lastEntity.copy(lastStatusCheck = lastStatusCheck)
			return 1
		}
		return 0
	}

	override suspend fun updateExternalIds(id: Long, externalId: String?, externalSource: String?): Int {
		if (id == lastEntity.id) {
			lastEntity = lastEntity.copy(externalId = externalId, externalSource = externalSource)
			return 1
		}
		return 0
	}

	override suspend fun findByPublicUrl(publicUrl: String): MangaWithTags? = error("not used")
	override suspend fun findAllBySource(source: String): List<MangaWithTags> = error("not used")
	override suspend fun findLibraryBySource(source: String): List<MangaWithTags> = error("not used")
	override suspend fun findUnlinkedLibraryBatch(afterMangaId: Long, limit: Int): List<MangaWithTags> = error("not used")
	override suspend fun findAuthors(query: String, limit: Int): List<String> = error("not used")
	override suspend fun findAuthorsBySource(source: String, limit: Int): List<String> = error("not used")
	override suspend fun searchByTitle(query: String, limit: Int): List<MangaWithTags> = error("not used")
	override suspend fun searchByTitle(query: String, source: String, limit: Int): List<MangaWithTags> = error("not used")
	protected override suspend fun upsert(manga: MangaEntity) = error("not used")
	protected override suspend fun findStoredManga(id: Long): MangaEntity? = error("not used")
	protected override suspend fun updateEntity(manga: MangaEntity): Int = error("not used")
	override suspend fun updateCover(id: Long, coverUrl: String, largeCoverUrl: String?) = error("not used")
	override suspend fun insertTagRelation(tag: MangaTagsEntity): Long = error("not used")
	override suspend fun clearTagRelation(mangaId: Long): Unit = error("not used")
	override suspend fun delete(subjects: Collection<MangaEntity>) = error("not used")
	override suspend fun cleanup(idsToKeep: Set<Long>) = error("not used")
	override suspend fun findExternalSourcesInLibrary(): List<String> = error("not used")
	override suspend fun findLegacyMangaWithUserData(): List<MangaWithTags> = error("not used")
	override suspend fun findMigratedMangaWithAbsoluteUrl(): List<MangaWithTags> = error("not used")
	override fun observeLibrarySourceUsage(): kotlinx.coroutines.flow.Flow<List<LibrarySourceUsage>> = emptyFlow()
	override suspend fun findLibraryMangaIdsBySources(sources: Collection<String>): List<Long> = error("not used")
	override suspend fun findLibraryMangaBySources(sources: Collection<String>): List<MangaWithTags> = error("not used")
}

private class FakeScrobblingDao(private val scrobblings: List<ScrobblingEntity>) : ScrobblingDao() {
	override suspend fun find(scrobbler: Int, mangaId: Long): ScrobblingEntity? =
		scrobblings.firstOrNull { it.scrobbler == scrobbler && it.mangaId == mangaId }

	override suspend fun findAll(mangaId: Long): List<ScrobblingEntity> =
		scrobblings.filter { it.mangaId == mangaId }

	override suspend fun findLinkedMangaIds(mangaId: Long): LongArray = error("not used")
	override suspend fun findMangaIds(scrobbler: Int): LongArray = error("not used")
	override suspend fun findAllOf(scrobbler: Int): List<ScrobblingEntity> = error("not used")
	override suspend fun findMangaIdByTarget(scrobbler: Int, targetId: Long): Long? = error("not used")
	override suspend fun countOtherLinks(scrobbler: Int, targetId: Long, mangaId: Long): Int = error("not used")
	override suspend fun upsert(entity: ScrobblingEntity) = error("not used")
	override suspend fun delete(scrobbler: Int, mangaId: Long) = error("not used")
	protected override suspend fun findDumpAfter(lastRowId: Long, limit: Int): List<ScrobblingDumpRow> = error("not used")
	override fun observe(scrobbler: Int, mangaId: Long): kotlinx.coroutines.flow.Flow<ScrobblingEntity?> = error("not used")
	override fun observe(scrobbler: Int): kotlinx.coroutines.flow.Flow<List<ScrobblingEntity>> = error("not used")
}

private class FakeMangaDatabase(
	private val mangaDao: MangaDao,
	private val scrobblingDao: ScrobblingDao,
) : MangaDatabase() {
	override fun getHistoryDao() = error("not used")
	override fun getTagsDao() = error("not used")
	override fun getMangaDao() = mangaDao
	override fun getFavouritesDao() = error("not used")
	override fun getPreferencesDao() = error("not used")
	override fun getFavouriteCategoriesDao() = error("not used")
	override fun getTracksDao() = error("not used")
	override fun getTrackLogsDao() = error("not used")
	override fun getSuggestionDao() = error("not used")
	override fun getBookmarksDao() = error("not used")
	override fun getScrobblingDao() = scrobblingDao
	override fun getSourcesDao() = error("not used")
	override fun getStatsDao() = error("not used")
	override fun getLocalMangaIndexDao() = error("not used")
	override fun getChaptersDao() = error("not used")
	override fun getSourcePresetsDao() = error("not used")
	override fun getSyncDao() = error("not used")
	override fun createInvalidationTracker(): InvalidationTracker = error("not used")
	override fun clearAllTables() = Unit
}