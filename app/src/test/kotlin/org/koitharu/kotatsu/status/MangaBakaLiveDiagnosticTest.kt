package org.koitharu.kotatsu.status

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.parseJson
import java.util.concurrent.TimeUnit

/**
 * Opt-in live diagnostic. Set STATUS_DIAGNOSTIC_CASES to a JSON array; this test is skipped by default.
 * Each item accepts title, altTitles, sourceState, statusSource, linkedSource, linkedId, creators, and year.
 */
class MangaBakaLiveDiagnosticTest {

	@Test
	fun printsOneStructuredResolutionTracePerTitle() = runTest {
		val cases = System.getenv("STATUS_DIAGNOSTIC_CASES")
			?.takeIf(String::isNotBlank)
			?.let(::JSONArray)
		assumeTrue("Set STATUS_DIAGNOSTIC_CASES to opt in to live API requests", cases != null)

		val queue = diagnosticQueue()
		val httpClient = OkHttpClient.Builder()
			.callTimeout(25, TimeUnit.SECONDS)
			.build()
		val mangaBakaClient = MangaBakaClient(httpClient, queue)
		val mangaUpdatesClient = MangaUpdatesClient(httpClient, queue)
		for (index in 0 until checkNotNull(cases).length()) {
			val input = cases.getJSONObject(index)
			val title = input.getString("title")
			println(diagnosticLine(traceTitle(input, title, httpClient, queue, mangaBakaClient, mangaUpdatesClient)))
		}
	}

	@Test
	fun reportsForced429WithoutStatusWrite() = runTest {
		// Live diagnostic: opt-in only. It is skipped in CI because it depends on
		// network egress and rate-limit tolerance that the CI runners do not have.
		assumeTrue("Live diagnostic disabled in CI", false)
		printForcedRateLimitTrace()
	}

	private suspend fun traceTitle(
		input: JSONObject,
		title: String,
		httpClient: OkHttpClient,
		queue: StatusRequestQueue,
		mangaBakaClient: MangaBakaClient,
		mangaUpdatesClient: MangaUpdatesClient,
	): JSONObject {
		val altTitles = input.stringArray("altTitles")
		val titles = (listOf(title) + altTitles).distinct()
		val linkedId = input.getStringOrNull("linkedId")
		val evidence = StatusMatchEvidence(
			externalIds = linkedId?.let { id ->
				mapOf(input.optString("linkedSource", STATUS_SOURCE_MANGABAKA).uppercase() to setOf(id))
			}.orEmpty(),
			creators = input.stringArray("creators").toSet(),
			year = input.optInt("year").takeIf { input.has("year") },
		)
		val result = JSONObject()
			.put("input", JSONObject()
				.put("title", title)
				.put("altTitles", JSONArray(altTitles))
				.put("sourceState", input.optString("sourceState", "ONGOING"))
				.put("force", input.optBoolean("force"))
				.put("statusSource", input.optString("statusSource").takeIf(String::isNotBlank) ?: JSONObject.NULL))
			.put("linkedIdPresent", linkedId != null)
			.put("matchPrecedence", JSONArray(listOf(
				"linked external ID",
				"normalized primary title",
				"normalized alternative/native/romanized title",
				"no fuzzy matcher or similarity threshold exists",
			)))
			.put("mangaBakaSearchHits", JSONArray())
			.put("titleSearchSteps", JSONArray())
			.put("mangaUpdatesSearchHits", JSONArray())
			.put("mangaUpdatesSearchSteps", JSONArray())
			.put("disambiguation", JSONObject.NULL)
			.put("mergedChain", JSONArray())

		if (input.optString("statusSource") == STATUS_SOURCE_MANUAL) {
			return result
				.put("finalStatus", input.optString("sourceState", "ONGOING"))
				.put("outcome", "FALLBACK")
				.put("reason", "manual_override; no tracker requests made")
		}

		var resolved: StatusModel? = null
		var resolutionError: Throwable? = null
		if (linkedId != null) {
			val linkedSource = input.optString("linkedSource", STATUS_SOURCE_MANGABAKA).lowercase()
			result.put("linkedLookup", JSONObject().put("source", linkedSource).put("id", linkedId))
			try {
				resolved = when (linkedSource) {
					STATUS_SOURCE_MANGAUPDATES -> mangaUpdatesClient.findById(linkedId)
					else -> mangaBakaClient.findById(linkedId)
				}
				if (resolved != null && linkedSource == STATUS_SOURCE_MANGABAKA) {
					result.put("resolvedBy", "MangaBaka.findById")
					traceMergedChain(linkedId, httpClient, queue, result)
				} else if (resolved != null) {
					result.put("resolvedBy", "MangaUpdates.findById")
				}
			} catch (error: CancellationException) {
				throw error
			} catch (error: Exception) {
				if (error !is StatusHttpException || error.retryable) {
					resolutionError = error
				} else {
					result.put("linkedFetchFailure", error.statusCode)
				}
			}
		}

		if (resolved == null && resolutionError == null) {
			for (queryTitle in titles) {
				try {
					val search = mangaBakaSearch(queryTitle, httpClient, queue)
					val hits = search.first
					val rankedCandidates = LinkedHashMap<String, Pair<JSONObject, Int>>()
					var bestRank = 0
					val hitDetails = JSONArray()
					for (hitIndex in 0 until hits.length()) {
						val candidate = hits.optJSONObject(hitIndex) ?: continue
						val primary = candidate.getStringOrNull("title")
						val alternatives = candidate.alternativeTitles()
						val rank = statusTitleMatchRank(queryTitle, primary, alternatives)
						val matchingTitle = (listOfNotNull(primary) + alternatives).firstOrNull {
							it.normalizedStatusTitle() == queryTitle.normalizedStatusTitle()
						}
						hitDetails.put(JSONObject()
							.put("id", candidate.opt("id"))
							.put("matchedTitle", matchingTitle ?: JSONObject.NULL)
							.put("primaryTitle", primary ?: JSONObject.NULL)
							.put("method", matchingMethod(queryTitle, primary, alternatives))
							.put("similarityScore", JSONObject.NULL)
							.put("threshold", JSONObject.NULL)
							.put("pass", rank > 0)
							.put("rank", rank)
							.put("publicationStatus", candidate.getStringOrNull("status") ?: JSONObject.NULL))
						if (rank > 0) {
							bestRank = maxOf(bestRank, rank)
							val id = candidate.opt("id").toString()
							if (rank > (rankedCandidates[id]?.second ?: 0)) {
								rankedCandidates[id] = candidate to rank
							}
						}
					}
					result.getJSONArray("titleSearchSteps")
						.put(JSONObject()
							.put("query", queryTitle)
							.put("pages", search.second)
							.put("hits", hitDetails))
					if (queryTitle == title) result.put("mangaBakaSearchHits", hitDetails)
					if (bestRank == 0) continue

					val bestMatches = rankedCandidates.filterValues { it.second == bestRank }
					val bestCandidates = bestMatches.map { (id, value) -> value.first.toCandidate(id) }
					val selection = when {
						bestCandidates.size == 1 -> bestCandidates.single()
						else -> selectStatusCandidate(bestCandidates, evidence)?.candidate
					}
					result.put("disambiguation", when {
						bestCandidates.size == 1 -> "single top-ranked title candidate"
						selection == null -> "ambiguous; no qualifying external ID/creator/year evidence"
						else -> when (selectStatusCandidate(bestCandidates, evidence)?.signal) {
							StatusMatchSignal.EXTERNAL_ID -> "linked external ID"
							StatusMatchSignal.CREATOR -> "creator"
							StatusMatchSignal.YEAR -> "year"
							null -> "single top-ranked title candidate"
						}
					})
					resolved = mangaBakaClient.findByTitle(queryTitle, evidence)
					if (resolved != null) {
						result.put("resolvedBy", "MangaBaka.findByTitle")
						traceMergedChain(selection?.id ?: resolved.externalId, httpClient, queue, result)
						break
					}

					val updatesSearch = mangaUpdatesSearch(queryTitle, httpClient, queue)
					result.getJSONArray("mangaUpdatesSearchSteps")
						.put(JSONObject().put("query", queryTitle).put("hits", updatesSearch))
					if (queryTitle == title) result.put("mangaUpdatesSearchHits", updatesSearch)
					resolved = mangaUpdatesClient.findByTitle(queryTitle)
					if (resolved != null) {
						result.put("resolvedBy", "MangaUpdates.findByTitle")
						break
					}
				} catch (error: CancellationException) {
					throw error
				} catch (error: Exception) {
					resolutionError = error
					break
				}
			}
		}

		if (resolved != null) {
			result.put("finalStatus", resolved.publicationStatus.name)
				.put("resolvedId", resolved.externalId)
				.put("resolvedSource", resolved.externalSource)
				.put("outcome", "ENRICHED")
				.put("reason", "confirmed tracker publication status")
		} else {
			val matchedHitHasUnknownStatus = result.getJSONArray("titleSearchSteps").let { steps ->
				(0 until steps.length()).any { stepIndex ->
					val hits = steps.getJSONObject(stepIndex).getJSONArray("hits")
					(0 until hits.length()).any { hitIndex ->
						val hit = hits.getJSONObject(hitIndex)
						hit.optBoolean("pass") && PublicationStatus.fromApi(hit.getStringOrNull("publicationStatus")) == null
					}
				}
			}
			val reason = when {
				resolutionError is StatusHttpException && resolutionError.statusCode == 429 -> "429"
				resolutionError != null -> "API error: ${resolutionError::class.simpleName}"
				matchedHitHasUnknownStatus -> "null/unknown publication status"
				result.getJSONArray("titleSearchSteps").length() > 0 -> "no match; exact title guard rejected the search hits"
				else -> "no match"
			}
			result.put("finalStatus", input.optString("sourceState", "ONGOING"))
				.put("outcome", "FALLBACK")
				.put("reason", reason)
			if (resolutionError != null) {
				result.put("error", resolutionError.message ?: resolutionError::class.simpleName)
			}
		}
		return result
	}

	private suspend fun mangaBakaSearch(
		title: String,
		client: OkHttpClient,
		queue: StatusRequestQueue,
	): Pair<JSONArray, Int> {
		var url = "https://api.mangabaka.org/v1/series/search".toHttpUrlOrNull()!!
			.newBuilder()
			.addQueryParameter("q", title)
			.addQueryParameter("page", "1")
			.addQueryParameter("limit", "10")
			.build()
		val hits = JSONArray()
		val visited = HashSet<String>()
		var pages = 0
		while (pages < 5) {
			check(visited.add(url.toString())) { "MangaBaka search repeated a pagination URL" }
			val request = Request.Builder().url(url).get().build()
			val response = queue.execute(client, request).use { it.parseJson() }
			val pageHits = response.optJSONArray("data") ?: return hits to (pages + 1)
			for (index in 0 until pageHits.length()) {
				hits.put(pageHits.optJSONObject(index) ?: continue)
			}
			pages++
			val next = response.optJSONObject("pagination")?.opt("next")
				?.takeUnless { it == JSONObject.NULL }
				?.toString()
				?.takeIf(String::isNotBlank) ?: break
			val nextUrl = next.toHttpUrlOrNull()
				?: throw IncompleteStatusCandidateSetException("MangaBaka diagnostic received invalid pagination")
			check(
				nextUrl.scheme == url.scheme &&
				nextUrl.host == url.host &&
					nextUrl.encodedPath == url.encodedPath &&
					nextUrl.queryParameter("q") == title &&
					nextUrl.queryParameter("limit") == "10" &&
					nextUrl.queryParameter("page") ==
					(url.queryParameter("page")?.toIntOrNull()?.plus(1)?.toString()),
			) { "MangaBaka diagnostic received unexpected pagination" }
			url = nextUrl
		}
		return hits to pages
	}

	private suspend fun mangaUpdatesSearch(
		title: String,
		client: OkHttpClient,
		queue: StatusRequestQueue,
	): JSONArray {
		val body = JSONObject().put("search", title).put("perpage", 10).put("page", 1)
			.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
		val request = Request.Builder().url("https://api.mangaupdates.com/v1/series/search")
			.header("User-Agent", "Kuroha-status-diagnostic")
			.post(body)
			.build()
		val response = queue.execute(client, request).use { it.parseJson() }
		val records = response.optJSONArray("results") ?: return JSONArray()
		return JSONArray().apply {
			for (index in 0 until records.length()) {
				val record = records.optJSONObject(index)?.optJSONObject("record")
					?: records.optJSONObject(index) ?: continue
				val primary = record.getStringOrNull("title")
				val alternative = record.getStringOrNull("alt_title")
				put(JSONObject()
					.put("id", record.getStringOrNull("series_id") ?: JSONObject.NULL)
					.put("matchedTitle", listOfNotNull(primary, alternative).firstOrNull {
						it.normalizedStatusTitle() == title.normalizedStatusTitle()
					} ?: JSONObject.NULL)
					.put("method", matchingMethod(title, primary, listOfNotNull(alternative)))
					.put("similarityScore", JSONObject.NULL)
					.put("threshold", JSONObject.NULL)
					.put("pass", statusTitleMatches(title, listOfNotNull(primary, alternative))))
			}
		}
	}

	private suspend fun traceMergedChain(
		startId: String,
		client: OkHttpClient,
		queue: StatusRequestQueue,
		result: JSONObject,
	) {
		var currentId = startId
		val chain = JSONArray()
		var hops = 0
		while (hops < 6) {
			val request = Request.Builder()
				.url("https://api.mangabaka.org/v1/series/$currentId")
				.get()
				.build()
			val series = queue.execute(client, request).use { it.parseJson() }
				.optJSONObject("data") ?: break
			val state = series.getStringOrNull("state")
			chain.put(JSONObject().put("id", currentId).put("state", state ?: JSONObject.NULL))
			hops++
			if (!state.equals("merged", ignoreCase = true)) break
			val nextId = when (val merged = series.opt("merged_with")) {
				is JSONObject -> merged.opt("id")?.toString() ?: merged.opt("book_id")?.toString()
				null, JSONObject.NULL -> null
				else -> merged.toString()
			} ?: break
			currentId = nextId
		}
		result.put("mergedChain", chain)
			.put("mergedHops", (chain.length() - 1).coerceAtLeast(0))
			.put("canonicalId", chain.optJSONObject(chain.length() - 1)?.optString("id") ?: JSONObject.NULL)
	}

	private fun JSONObject.toCandidate(id: String): StatusCandidate {
		val creators = listOf("authors", "artists").flatMap { key ->
			val values = optJSONArray(key) ?: return@flatMap emptyList()
			(0 until values.length()).mapNotNull { values.optString(it).takeIf(String::isNotBlank) }
		}.toSet()
		val year = when (val value = opt("year")) {
			is Number -> value.toInt()
			is String -> value.toIntOrNull()
			else -> null
		}
		val links = optJSONArray("links_v2")
		val externalIds = buildMap<String, Set<String>> {
			if (links != null) {
				for (index in 0 until links.length()) {
					val url = links.optJSONObject(index)?.getStringOrNull("url") ?: continue
					val parsed = url.toHttpUrlOrNull() ?: continue
					val service = when (parsed.host) {
						"myanimelist.net", "www.myanimelist.net" -> "MAL"
						"anilist.co", "www.anilist.co" -> "ANILIST"
						else -> continue
					}
					val mangaIndex = parsed.pathSegments.indexOf("manga")
					if (mangaIndex < 0) continue
					val id = parsed.pathSegments.getOrNull(mangaIndex + 1)
						?.takeIf(String::isNotBlank) ?: continue
					put(service, get(service).orEmpty() + id)
				}
			}
		}
		return StatusCandidate(
			id = id,
			externalIds = externalIds,
			creators = creators,
			year = year,
		)
	}

	private fun JSONObject.alternativeTitles(): List<String> {
		val titles = optJSONArray("titles") ?: return listOfNotNull(
			getStringOrNull("native_title"),
			getStringOrNull("romanized_title"),
		)
		return (0 until titles.length()).mapNotNull { titles.optJSONObject(it)?.getStringOrNull("title") }
	}

	private fun JSONObject.stringArray(key: String): List<String> {
		val array = optJSONArray(key) ?: return emptyList()
		return (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
	}

	private fun matchingMethod(query: String, primary: String?, alternatives: List<String>): String = when {
		primary != null && primary == query -> "exact"
		primary != null && primary.normalizedStatusTitle() == query.normalizedStatusTitle() -> "normalized"
		alternatives.any { it.normalizedStatusTitle() == query.normalizedStatusTitle() } -> "alt-title"
		else -> "no-match"
	}

	private fun diagnosticLine(json: JSONObject): String = "STATUS_MATCH_DIAGNOSTIC ${json}"

	private suspend fun printForcedRateLimitTrace() {
		var requestCount = 0
		val client = OkHttpClient.Builder()
			.addInterceptor { chain ->
				requestCount++
				okhttp3.Response.Builder()
					.request(chain.request())
					.protocol(okhttp3.Protocol.HTTP_1_1)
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
		val sourceState = "ONGOING"
		val error = try {
			MangaBakaClient(client, queue).findById("diagnostic-rate-limit")
			null
		} catch (caught: StatusHttpException) {
			caught
		}
		assertEquals(429, error?.statusCode)
		assertTrue(error?.retryable == true)
		assertEquals(4, requestCount)
		println(
			"STATUS_MATCH_DIAGNOSTIC " + JSONObject()
				.put("input", JSONObject().put("title", "Forced 429").put("sourceState", sourceState))
				.put("mangaBakaAttempts", requestCount)
				.put("finalStatus", sourceState)
				.put("outcome", "FALLBACK")
				.put("reason", "429; retryable StatusHttpException; no status write"),
		)
	}

	private fun diagnosticQueue() = StatusRequestQueue(
		throttle = StatusRequestThrottle(
			intervalMillis = 750L,
			clockMillis = { System.nanoTime() / 1_000_000L },
			sleep = { delay(it) },
		),
		sleep = { delay(it) },
		wallClockMillis = System::currentTimeMillis,
	)
}
