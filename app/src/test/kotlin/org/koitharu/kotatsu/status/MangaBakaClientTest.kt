package org.koitharu.kotatsu.status

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaState
import java.io.IOException

class MangaBakaClientTest {

	@Test
	fun parsesLiveDetailStatusTitlesAndModernLinks() = runTest {
		val detail = JSONObject(fixture("mangabaka-series-270.json")).getJSONObject("data")
		val client = createClient { request ->
			assertEquals("/v1/series/270", request.url.encodedPath)
			jsonResponse(request, fixture("mangabaka-series-270.json"))
		}

		val result = client.findById("270")

		assertEquals("270", result?.externalId)
		assertEquals(PublicationStatus.COMPLETED, result?.publicationStatus)
		assertNotEquals(PublicationStatus.ONGOING, result?.publicationStatus)
		assertEquals(detail.titleValues(), result?.titles)
		assertEquals(detail.linkUrls("links_v2", "url"), result?.links)
	}

	@Test
	fun mapsLiveReleasingStatusToOngoing() = runTest {
		val client = createClient { request ->
			assertEquals("/v1/series/1692", request.url.encodedPath)
			jsonResponse(request, fixture("mangabaka-series-1692-releasing.json"))
		}

		assertEquals(PublicationStatus.ONGOING, client.findById("1692")?.publicationStatus)
	}

	@Test
	fun searchesLiveTitlesAndUsesTheV1QueryParameters() = runTest {
		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			when (request.url.encodedPath) {
				"/v1/series/search" -> jsonResponse(request, fixture("mangabaka-search-berserk-ko.json"))
				"/v1/series/1692" -> jsonResponse(request, fixture("mangabaka-series-1692-releasing.json"))
				else -> error("Unexpected request ${request.url}")
			}
		}

		val result = client.findByTitle("베르세르크")

		assertEquals("1692", result?.externalId)
		assertEquals(PublicationStatus.ONGOING, result?.publicationStatus)
		val searchUrl = requests.first().url
		assertEquals("/v1/series/search", searchUrl.encodedPath)
		assertEquals("베르세르크", searchUrl.queryParameter("q"))
		assertEquals("1", searchUrl.queryParameter("page"))
		assertEquals("10", searchUrl.queryParameter("limit"))
		assertEquals(listOf("/v1/series/search", "/v1/series/1692"), requests.map { it.url.encodedPath })
	}

	@Test
	fun followsSearchPaginationToResolveHiatusStatus() = runTest {
		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			when (request.url.queryParameter("page")) {
				"1" -> jsonResponse(
					request,
					"""{"status":200,"pagination":{"next":"https://api.mangabaka.org/v1/series/search?limit=10&page=2&q=Test%20Manhwa"},"data":[{"id":1,"titles":[{"title":"Another Series"}]}]}""",
				)

				"2" -> jsonResponse(
					request,
					"""{"status":200,"pagination":{"next":null},"data":[{"id":2,"titles":[{"title":"Test Manhwa"}]}]}""",
				)

				null -> jsonResponse(
					request,
					"""{"status":200,"data":{"id":2,"state":"active","status":"hiatus","titles":[{"title":"Test Manhwa"}]}}""",
				)

				else -> error("Unexpected request ${request.url}")
			}
		}

		val result = client.findByTitle("Test Manhwa")

		assertEquals("2", result?.externalId)
		assertEquals(PublicationStatus.ON_HIATUS, result?.publicationStatus)
		assertEquals(listOf("1", "2", null), requests.map { it.url.queryParameter("page") })
	}

	@Test
	fun matchedHiatusStatusReachesTheDetailsDisplayModel() = runTest {
		val detail = JSONObject(fixture("mangabaka-series-588840-hiatus.json")).getJSONObject("data")
		val client = createClient { request ->
			jsonResponse(request, fixture("mangabaka-series-588840-hiatus.json"))
		}
		val sourceManga = sourceManga(MangaState.ONGOING)
		var persistedStatus: StatusModel? = null

		resolveAndPersistConfirmedStatus(
			resolve = { client.findById("588840") },
			persist = { persistedStatus = it },
		)
		val displayModel = MangaDetails(
			manga = sourceManga,
			localManga = null,
			override = null,
			description = null,
			isLoaded = false,
			publicationStatus = persistedStatus?.publicationStatus,
		)

		assertEquals(PublicationStatus.ON_HIATUS, persistedStatus?.publicationStatus)
		assertEquals("active", detail.getString("state"))
		assertEquals("hiatus", detail.getString("status"))
		assertEquals(MangaState.ONGOING, displayModel.toManga().state)
		assertEquals(PublicationStatus.ON_HIATUS, displayModel.publicationStatus)
	}

	@Test
	fun nullOrUnknownPublicationStatusDoesNotProduceAModel() = runTest {
		for (statusValue in listOf("null", "\"future-status\"")) {
			val client = createClient { request ->
				jsonResponse(
					request,
					"""{"status":200,"data":{"id":"588840","state":"active","status":$statusValue}}""",
				)
			}

			assertNull(client.findById("588840"))
		}
	}

	@Test
	fun noMatchingRecordDoesNotProduceAModel() = runTest {
		val client = createClient { request ->
			jsonResponse(request, """{"status":200,"pagination":{"next":null},"data":[]}""")
		}
		var persistedPublication: PublicationStatus? = null
		var persistedSource: String? = "source"
		var checkTimestampWrites = 0

		resolveAndPersistConfirmedStatus(
			resolve = { client.findByTitle("No match") },
			persist = {
				persistedPublication = it.publicationStatus
				persistedSource = it.externalSource
			},
			onNoMatch = { checkTimestampWrites++ },
		)

		assertNull(persistedPublication)
		assertEquals("source", persistedSource)
		assertEquals(1, checkTimestampWrites)
	}

	@Test
	fun failedNonRetryableLinkedIdFallsBackToTitleSearch() = runTest {
		var titleSearches = 0

		val result = resolveLinkedStatusOrSearch(
			fetchLinked = { throw StatusHttpException(404, retryable = false) },
			searchByTitle = {
				titleSearches++
				"matched-by-title"
			},
		)

		assertEquals("matched-by-title", result)
		assertEquals(1, titleSearches)

		val rateLimit = StatusHttpException(429, retryable = true)
		try {
			resolveLinkedStatusOrSearch(
				fetchLinked = { throw rateLimit },
				searchByTitle = {
					titleSearches++
					"must-not-be-used"
				},
			)
			fail("Expected retryable linked-ID failure")
		} catch (error: StatusHttpException) {
			assertSame(rateLimit, error)
		}
		assertEquals(1, titleSearches)
	}

	@Test
	fun transportFailureOnLinkedIdFallsBackToTitleSearch() = runTest {
		var titleSearches = 0

		val result = resolveLinkedStatusOrSearch(
			fetchLinked = { throw IOException("timeout") },
			searchByTitle = {
				titleSearches++
				"matched-by-title"
			},
		)

		assertEquals("matched-by-title", result)
		assertEquals(1, titleSearches)
	}

	@Test
	fun paginatesLiveNarutoSearchAndResolvesTheExactCandidate() = runTest {
		val requests = mutableListOf<Request>()
		val response = JSONObject(fixture("mangabaka-search-naruto.json"))
		assertTrue(response.getJSONObject("pagination").getString("next").isNotBlank())
		val client = createClient { request ->
			requests += request
			when {
				request.url.encodedPath.endsWith("/search") && request.url.queryParameter("page") == "1" ->
					jsonResponse(request, fixture("mangabaka-search-naruto.json"))

				request.url.encodedPath.endsWith("/search") ->
					jsonResponse(request, """{"status":200,"pagination":{"next":null},"data":[]}""")

				else -> jsonResponse(request, fixture("mangabaka-series-270.json"))
			}
		}

		val result = client.findByTitle("Naruto")

		assertEquals("270", result?.externalId)
		assertEquals(PublicationStatus.COMPLETED, result?.publicationStatus)
		assertEquals(listOf("1", "2", null), requests.map { it.url.queryParameter("page") })
		assertEquals(listOf("Naruto", "Naruto", null), requests.map { it.url.queryParameter("q") })
		assertEquals(listOf("10", "10", null), requests.map { it.url.queryParameter("limit") })
	}

	@Test
	fun duplicateLiveCanonicalTitlesResolveByCreatorToHiatusRecord() = runTest {
		val searchData = JSONObject(fixture("mangabaka-search-ghost-story-duplicates.json"))
			.getJSONArray("data")
		val candidates = (0 until searchData.length()).map { index ->
			val record = searchData.getJSONObject(index)
			val creators = listOf("authors", "artists").flatMap { key ->
				val values = record.getJSONArray(key)
				(0 until values.length()).map(values::getString)
			}.toSet()
			StatusCandidate(
				id = record.getInt("id").toString(),
				creators = creators,
				year = record.getInt("year"),
			)
		}
		val selection = selectStatusCandidate(
			candidates,
			StatusMatchEvidence(creators = setOf("CarroToon")),
		)
		assertEquals("588840", selection?.candidate?.id)
		assertEquals(StatusMatchSignal.CREATOR, selection?.signal)

		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			when (request.url.encodedPath) {
				"/v1/series/search" -> jsonResponse(
					request,
					fixture("mangabaka-search-ghost-story-duplicates.json"),
				)

				"/v1/series/588840" -> jsonResponse(
					request,
					fixture("mangabaka-series-588840-hiatus.json"),
				)

				else -> error("Unexpected request ${request.url}")
			}
		}

		val result = client.findByTitle(
			"Got Dropped Into a Ghost Story, Still Gotta Work",
			StatusMatchEvidence(creators = setOf("CarroToon")),
		)

		assertEquals("588840", result?.externalId)
		assertEquals(PublicationStatus.ON_HIATUS, result?.publicationStatus)
		assertNotEquals(PublicationStatus.ONGOING, result?.publicationStatus)
		assertEquals(listOf("/v1/series/search", "/v1/series/588840"), requests.map { it.url.encodedPath })
	}

	@Test
	fun duplicateLiveCanonicalTitlesFailClosedWithoutSecondaryEvidence() = runTest {
		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			jsonResponse(request, fixture("mangabaka-search-ghost-story-duplicates.json"))
		}

		val result = client.findByTitle("Got Dropped Into a Ghost Story, Still Gotta Work")

		assertNull(result)
		assertEquals(listOf("/v1/series/search"), requests.map { it.url.encodedPath })
	}

	@Test
	fun duplicateTitlesPreferMatchingMALCrossReferenceOverCreator() = runTest {
		val client = createClient { request ->
			when (request.url.encodedPath) {
				"/v1/series/search" -> jsonResponse(
					request,
					"""{"status":200,"pagination":{"next":null},"data":[{"id":1,"title":"Same Title","links_v2":[{"url":"https://myanimelist.net/manga/123/first"}]},{"id":2,"title":"Same Title","authors":["Right Author"]}]}""",
				)

				"/v1/series/1" -> jsonResponse(
					request,
					"""{"status":200,"data":{"id":1,"status":"hiatus"}}""",
				)

				else -> error("Unexpected request ${request.url}")
			}
		}

		val result = client.findByTitle(
			"Same Title",
			StatusMatchEvidence(
				externalIds = mapOf("MAL" to setOf("123")),
				creators = setOf("Right Author"),
			),
		)

		assertEquals("1", result?.externalId)
		assertEquals(PublicationStatus.ON_HIATUS, result?.publicationStatus)
	}

	@Test
	fun paginationBeyondConfiguredCandidateLimitFailsClosed() = runTest {
		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			val nextPage = request.url.queryParameter("page")!!.toInt() + 1
			jsonResponse(
				request,
				"""{"status":200,"pagination":{"next":"https://api.mangabaka.org/v1/series/search?limit=10&page=$nextPage&q=book"},"data":[]}""",
			)
		}

		expectIncompleteCandidateSet {
			client.findByTitle("book")
		}

		assertEquals(5, requests.size)
	}

	@Test
	fun followsLiveMergedRecordToTheCanonicalIdAndStatus() = runTest {
		val requests = mutableListOf<Request>()
		val merged = JSONObject(fixture("mangabaka-series-909-merged.json")).getJSONObject("data")
		assertEquals("merged", merged.getString("state"))
		assertEquals(270, merged.getInt("merged_with"))
		val client = createClient { request ->
			requests += request
			when (request.url.encodedPath) {
				"/v1/series/909" -> jsonResponse(request, fixture("mangabaka-series-909-merged.json"))
				"/v1/series/270" -> jsonResponse(request, fixture("mangabaka-series-270.json"))
				else -> error("Unexpected request ${request.url}")
			}
		}

		val result = client.findById("909")

		assertEquals("270", result?.externalId)
		assertEquals(PublicationStatus.COMPLETED, result?.publicationStatus)
		assertEquals(listOf("/v1/series/909", "/v1/series/270"), requests.map { it.url.encodedPath })
	}

	@Test
	fun fallsBackToDeprecatedTitlesAndLinksWhenModernFieldsAreAbsent() = runTest {
		val client = createClient { request ->
			jsonResponse(
				request,
				"""{"status":200,"data":{"id":"legacy","status":"completed","title":"Main","native_title":"Native","romanized_title":"Romanized","links":["https://example.test/series/legacy"]}}""",
			)
		}

		val result = client.findById("legacy")

		assertEquals(listOf("Main", "Native", "Romanized"), result?.titles)
		assertEquals(listOf("https://example.test/series/legacy"), result?.links)
	}

	@Test
	fun mergedRecordCycleFailsClosedAfterBoundedFollow() = runTest {
		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			val id = request.url.pathSegments.last()
			val nextId = if (id == "a") "b" else "a"
			jsonResponse(
				request,
				"""{"status":200,"data":{"id":"$id","state":"merged","status":"completed","merged_with":"$nextId"}}""",
			)
		}

		expectIncompleteCandidateSet {
			client.findById("a")
		}

		assertEquals(2, requests.size)
	}

	@Test
	fun overCapSearchFailsClosedBeforeFetchingDetails() = runTest {
		val results = (1..11).joinToString(",") {
			"""{"id":"$it","state":"active","status":"completed","titles":[{"title":"Book"}]}"""
		}
		val requests = mutableListOf<Request>()
		val client = createClient { request ->
			requests += request
			jsonResponse(request, """{"status":200,"pagination":{"next":null},"data":[$results]}""")
		}

		expectIncompleteCandidateSet {
			client.findByTitle("Book")
		}

		assertEquals(1, requests.size)
	}

	@Test
	fun detailFetchFailureDoesNotWriteAStatus() = runTest {
		assertNoWriteWhenResolutionFails(StatusHttpException(503, retryable = true))
	}

	@Test
	fun mangaBakaRateLimitIsNotMistakenForNoMatch() = runTest {
		var requests = 0
		val httpClient = OkHttpClient.Builder()
			.addInterceptor { chain ->
				requests++
				Response.Builder()
					.request(chain.request())
					.protocol(Protocol.HTTP_1_1)
					.code(429)
					.message("Too Many Requests")
					.body("{}".toResponseBody("application/json".toMediaType()))
					.build()
			}
			.build()
		val queue = StatusRequestQueue(
			throttle = StatusRequestThrottle(0L, { 0L }, {}),
			sleep = {},
			wallClockMillis = { 0L },
		)
		val client = MangaBakaClient(httpClient, queue)
		var writes = 0

		try {
			resolveAndPersistConfirmedStatus(
				resolve = { client.findById("588840") },
				persist = { writes++ },
			)
			fail("Expected retryable rate limit")
		} catch (error: StatusHttpException) {
			assertEquals(429, error.statusCode)
			assertTrue(error.retryable)
			assertTrue(shouldRetryStatusEnrichment(error))
		}

		assertEquals(4, requests)
		assertEquals(0, writes)
	}

	@Test
	fun overCapTruncationDoesNotWriteAStatus() = runTest {
		assertNoWriteWhenResolutionFails(
			IncompleteStatusCandidateSetException("Search response was truncated"),
		)
	}

	private suspend fun assertNoWriteWhenResolutionFails(error: IOException) {
		var writes = 0
		var checkTimestampWrites = 0
		try {
			resolveAndPersistConfirmedStatus(
				resolve = { throw error },
				persist = { writes++ },
				onNoMatch = { checkTimestampWrites++ },
			)
			fail("Expected resolution failure")
		} catch (actual: IOException) {
			assertSame(error, actual)
		}
		assertEquals(0, writes)
		assertEquals(0, checkTimestampWrites)
	}

	private fun createClient(response: (Request) -> Response): MangaBakaClient {
		val httpClient = OkHttpClient.Builder()
			.addInterceptor { chain -> response(chain.request()) }
			.build()
		return MangaBakaClient(httpClient, noDelayQueue())
	}

	private fun fixture(name: String): String =
		checkNotNull(javaClass.getResourceAsStream("/org/koitharu/kotatsu/status/$name")) {
			"Missing fixture $name"
		}.bufferedReader().use { it.readText() }

	private fun sourceManga(state: MangaState) = Manga(
		id = 588840L,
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
		source = UnknownMangaSource,
	)

	private fun jsonResponse(request: Request, body: String): Response =
		Response.Builder()
			.request(request)
			.protocol(Protocol.HTTP_1_1)
			.code(200)
			.message("Fixture")
			.body(body.toResponseBody("application/json".toMediaType()))
			.build()

	private fun JSONObject.titleValues(): List<String> {
		val titles = getJSONArray("titles")
		return (0 until titles.length()).map { titles.getJSONObject(it).getString("title") }
	}

	private fun JSONObject.linkUrls(arrayName: String, valueKey: String?): List<String> {
		val links = getJSONArray(arrayName)
		return (0 until links.length()).map { index ->
			if (valueKey == null) links.getString(index) else links.getJSONObject(index).getString(valueKey)
		}
	}

	private fun noDelayQueue() = StatusRequestQueue(
		throttle = StatusRequestThrottle(
			intervalMillis = 0L,
			clockMillis = { 0L },
			sleep = {},
		),
		sleep = {},
		wallClockMillis = { 0L },
	)

	private suspend fun expectIncompleteCandidateSet(block: suspend () -> Unit) {
		try {
			block()
			fail("Expected incomplete candidate set")
		} catch (_: IncompleteStatusCandidateSetException) {
			// Expected fail-closed outcome.
		}
	}
}
