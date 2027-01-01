package org.koitharu.kotatsu.status

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.core.logs.breadcrumb
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.parseJson
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaBakaClient @Inject constructor(
	@BaseHttpClient private val httpClient: OkHttpClient,
	private val requestQueue: StatusRequestQueue,
) {

	suspend fun findById(id: String): StatusModel? {
		return findById(id, mutableSetOf())
	}

	internal suspend fun findByTitle(
		title: String,
		evidence: StatusMatchEvidence = StatusMatchEvidence(),
	): StatusModel? {
		breadcrumb(TAG) { "findByTitle('$title'): starting search" }
		var url = "$BASE_URL/v1/series/search".toHttpUrl().newBuilder()
			.addQueryParameter("q", title)
			.addQueryParameter("page", "1")
			.addQueryParameter("limit", SEARCH_LIMIT.toString())
			.build()
		val matchingSeries = LinkedHashMap<String, Pair<JSONObject, Int>>()
		val visitedPages = HashSet<String>()
		for (pageIndex in 0 until MAX_SEARCH_PAGES) {
			if (!visitedPages.add(url.toString())) {
				throw IncompleteStatusCandidateSetException("MangaBaka search pagination repeated a page")
			}
			val json = request(url.toString()) ?: return null
			val results = json.optJSONArray("data") ?: return null
			if (results.length() > SEARCH_LIMIT) {
				throw IncompleteStatusCandidateSetException("MangaBaka search exceeded the page limit")
			}
			for (index in 0 until results.length()) {
				val series = results.optJSONObject(index) ?: continue
				val id = series.opt("id")?.toString()?.takeIf(String::isNotBlank) ?: continue
				val matchRank = statusTitleMatchRank(
					title,
					series.getStringOrNull("title"),
					series.alternativeTitleValues(),
				)
				if (matchRank > (matchingSeries[id]?.second ?: 0)) {
					matchingSeries[id] = series to matchRank
				}
			}
			val nextPage = json.nextPageUrl(url, title) ?: break
			if (pageIndex == MAX_SEARCH_PAGES - 1) {
				throw IncompleteStatusCandidateSetException("MangaBaka search results exceeded the candidate limit")
			}
			url = nextPage
		}
		val bestRank = matchingSeries.values.maxOfOrNull { it.second } ?: run {
			breadcrumb(TAG) { "findByTitle('$title'): no candidates, returning null" }
			return null
		}
		val bestMatches = matchingSeries.filterValues { it.second == bestRank }
		val matchedId = if (bestMatches.size == 1) {
			bestMatches.keys.single()
		} else {
			val candidates = bestMatches.map { (id, value) -> value.first.toStatusCandidate(id) }
			selectStatusCandidate(candidates, evidence)?.candidate?.id ?: run {
				breadcrumb(TAG) { "findByTitle('$title'): ambiguous, no candidate selected, returning null" }
				return null
			}
		}
		breadcrumb(TAG) { "findByTitle('$title'): matched id=$matchedId (rank=$bestRank)" }
		return findById(matchedId)
	}

	private suspend fun findById(id: String, visitedIds: MutableSet<String>): StatusModel? {
		breadcrumb(TAG) { "findById('$id'): fetching detail" }
		if (visitedIds.size >= MAX_MERGED_RECORD_HOPS || !visitedIds.add(id)) {
			throw IncompleteStatusCandidateSetException("MangaBaka merged-record chain is cyclic or too long")
		}
		val response = request("$BASE_URL/v1/series/$id") ?: run {
			breadcrumb(TAG) { "findById('$id'): request returned null, skipping" }
			return null
		}
		val series = response.optJSONObject("data") ?: run {
			breadcrumb(TAG) { "findById('$id'): no data in response, skipping" }
			return null
		}
		if (series.getStringOrNull("state").equals("merged", ignoreCase = true)) {
			breadcrumb(TAG) { "findById('$id'): state=merged, following merged_with" }
			val nextId = series.mergedWithId()
				?: throw IncompleteStatusCandidateSetException("MangaBaka merged record $id has no target id")
			return findById(nextId, visitedIds)
		}
		val parsed = series.toStatusModel(id)
		breadcrumb(TAG) { "findById('$id'): state=${parsed?.state} (from status field)" }
		return parsed
	}

	private suspend fun request(url: String): JSONObject? {
		val request = Request.Builder().url(url).get().build()
		val response = try {
			requestQueue.execute(httpClient, request).use { it.parseJson() }
		} catch (e: StatusHttpException) {
			if (e.retryable) throw e
			breadcrumb(TAG) { "MangaBaka returned HTTP ${e.statusCode} for $url" }
			return null
		}
		if (response.has("status") && response.optInt("status", HTTP_OK) != HTTP_OK) {
			val statusCode = response.optInt("status")
			breadcrumb(TAG) { "MangaBaka returned API status $statusCode for $url" }
			if (statusCode == HTTP_TOO_MANY_REQUESTS || statusCode >= HTTP_SERVER_ERROR) {
				throw StatusHttpException(statusCode, retryable = true)
			}
			return null
		}
		return response
	}

	private fun JSONObject.nextPageUrl(currentUrl: HttpUrl, title: String): HttpUrl? {
		val pagination = optJSONObject("pagination") ?: return null
		val next = pagination.opt("next")
		if (next == null || next == JSONObject.NULL || next.toString().isBlank()) return null
		val nextUrl = (next as? String)?.toHttpUrlOrNull()
			?: throw IncompleteStatusCandidateSetException("MangaBaka returned an invalid pagination URL")
		if (
			nextUrl.scheme != currentUrl.scheme ||
			nextUrl.host != currentUrl.host ||
			nextUrl.encodedPath != currentUrl.encodedPath ||
			nextUrl.queryParameter("q") != title ||
			nextUrl.queryParameter("limit") != SEARCH_LIMIT.toString() ||
			nextUrl.queryParameter("page") != (currentUrl.queryParameter("page")?.toIntOrNull()?.plus(1)?.toString())
		) {
			throw IncompleteStatusCandidateSetException("MangaBaka returned unexpected search pagination")
		}
		return nextUrl
	}

	private fun JSONObject.titleValues(): List<String> {
		if (has("titles")) {
			return alternativeTitleValues()
		}
		return listOfNotNull(
			getStringOrNull("title"),
			getStringOrNull("native_title"),
			getStringOrNull("romanized_title"),
		)
	}

	private fun JSONObject.alternativeTitleValues(): List<String> {
		if (!has("titles")) {
			return listOfNotNull(
				getStringOrNull("native_title"),
				getStringOrNull("romanized_title"),
			)
		}
		val titles = optJSONArray("titles") ?: return emptyList()
		return (0 until titles.length()).mapNotNull { index -> titles.optJSONObject(index)?.getStringOrNull("title") }
	}

	private fun JSONObject.linkUrls(): List<String> {
		val modernLinks = optJSONArray("links_v2")
		if (modernLinks != null && modernLinks.length() > 0) {
			return (0 until modernLinks.length()).mapNotNull { index ->
				modernLinks.optJSONObject(index)?.getStringOrNull("url")
			}
		}
		val legacyLinks = optJSONArray("links") ?: return emptyList()
		return (0 until legacyLinks.length()).mapNotNull { index ->
			legacyLinks.optString(index).takeIf(String::isNotBlank)
		}
	}

	private fun JSONObject.toStatusCandidate(id: String): StatusCandidate {
		val creators = listOf("authors", "artists").flatMap { key ->
			val values = optJSONArray(key) ?: return@flatMap emptyList()
			(0 until values.length()).mapNotNull { index -> values.optString(index).takeIf(String::isNotBlank) }
		}.toSet()
		val year = when (val value = opt("year")) {
			is Number -> value.toInt()
			is String -> value.toIntOrNull()
			else -> null
		}?.takeIf { it > 0 }
		return StatusCandidate(
			id = id,
			externalIds = linkUrls().mapNotNull(::externalReference)
				.groupBy({ it.first }, { it.second })
				.mapValues { it.value.toSet() },
			creators = creators,
			year = year,
		)
	}

	private fun externalReference(url: String): Pair<String, String>? {
		val parsedUrl = url.toHttpUrlOrNull() ?: return null
		val service = when (parsedUrl.host) {
			"myanimelist.net", "www.myanimelist.net" -> "MAL"
			"anilist.co", "www.anilist.co" -> "ANILIST"
			else -> return null
		}
		val pathSegments = parsedUrl.pathSegments
		val mangaIndex = pathSegments.indexOf("manga")
		if (mangaIndex < 0) return null
		val id = pathSegments.getOrNull(mangaIndex + 1)?.takeIf(String::isNotBlank) ?: return null
		return service to id
	}

	private fun JSONObject.mergedWithId(): String? = when (val value = opt("merged_with")) {
		is String -> value.takeIf(String::isNotBlank)
		is Number -> value.toString()
		is JSONObject -> value.opt("id")?.toString()?.takeIf(String::isNotBlank)
			?: value.opt("book_id")?.toString()?.takeIf(String::isNotBlank)

		else -> null
	}

	private fun JSONObject.toStatusModel(idFallback: String?): StatusModel? {
		val id = opt("id")?.toString()?.takeIf(String::isNotBlank) ?: idFallback ?: return null
		val state = parseMangaBakaPublicationStatus(getStringOrNull("status")) ?: return null
		return StatusModel(
			externalId = id,
			externalSource = STATUS_SOURCE_MANGABAKA,
			state = state,
			titles = titleValues(),
			links = linkUrls(),
		)
	}

	private companion object {

		const val BASE_URL = "https://api.mangabaka.org"
		const val TAG = "MangaBakaClient"
		const val HTTP_OK = 200
		const val HTTP_TOO_MANY_REQUESTS = 429
		const val HTTP_SERVER_ERROR = 500
		const val SEARCH_LIMIT = 10
		const val MAX_SEARCH_PAGES = 5
		const val MAX_MERGED_RECORD_HOPS = 5
	}
}

class IncompleteStatusCandidateSetException(message: String) : IOException(message)
