package org.koitharu.kotatsu.status

import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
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

	suspend fun findByTitle(title: String): StatusModel? {
		val url = "$BASE_URL/v1/series/search".toHttpUrl().newBuilder()
			.addQueryParameter("q", title)
			.addQueryParameter("page", "1")
			.addQueryParameter("limit", SEARCH_LIMIT.toString())
			.build()
		val json = request(url.toString()) ?: return null
		val results = json.optJSONArray("data") ?: return null
		if (results.length() > SEARCH_LIMIT || json.hasMoreResults()) {
			throw IncompleteStatusCandidateSetException("MangaBaka search results were truncated")
		}
		return results.firstStatus(title)
	}

	private suspend fun findById(id: String, visitedIds: MutableSet<String>): StatusModel? {
		if (visitedIds.size >= MAX_MERGED_RECORD_HOPS || !visitedIds.add(id)) {
			throw IncompleteStatusCandidateSetException("MangaBaka merged-record chain is cyclic or too long")
		}
		val response = request("$BASE_URL/v1/series/$id") ?: return null
		val series = response.optJSONObject("data") ?: return null
		if (series.getStringOrNull("state").equals("merged", ignoreCase = true)) {
			val nextId = series.mergedWithId()
				?: throw IncompleteStatusCandidateSetException("MangaBaka merged record $id has no target id")
			return findById(nextId, visitedIds)
		}
		return series.toStatusModel(id)
	}

	private suspend fun request(url: String): JSONObject? {
		val request = Request.Builder().url(url).get().build()
		val response = try {
			requestQueue.execute(httpClient, request).use { it.parseJson() }
		} catch (e: StatusHttpException) {
			Log.w(TAG, "MangaBaka returned HTTP ${e.statusCode} for $url", e)
			return null
		}
		if (response.has("status") && response.optInt("status", HTTP_OK) != HTTP_OK) {
			Log.w(TAG, "MangaBaka returned API status ${response.optInt("status")} for $url")
			return null
		}
		return response
	}

	private suspend fun JSONArray.firstStatus(title: String): StatusModel? {
		for (index in 0 until length()) {
			val series = optJSONObject(index) ?: continue
			if (statusTitleMatches(title, series.titleValues())) {
				val id = series.opt("id")?.toString()?.takeIf(String::isNotBlank) ?: continue
				return findById(id)
			}
		}
		return null
	}

	private fun JSONObject.hasMoreResults(): Boolean {
		val next = optJSONObject("pagination")?.opt("next")
		return next != null && next != JSONObject.NULL && next.toString().isNotBlank()
	}

	private fun JSONObject.titleValues(): List<String> {
		if (has("titles")) {
			val titles = optJSONArray("titles") ?: return emptyList()
			return (0 until titles.length()).mapNotNull { index ->
				titles.optJSONObject(index)?.getStringOrNull("title")
			}
		}
		return listOfNotNull(
			getStringOrNull("title"),
			getStringOrNull("native_title"),
			getStringOrNull("romanized_title"),
		)
	}

	private fun JSONObject.linkUrls(): List<String> {
		val modernLinks = optJSONArray("links_v2")
		if (modernLinks != null) {
			return (0 until modernLinks.length()).mapNotNull { index ->
				modernLinks.optJSONObject(index)?.getStringOrNull("url")
			}
		}
		val legacyLinks = optJSONArray("links") ?: return emptyList()
		return (0 until legacyLinks.length()).mapNotNull { index ->
			legacyLinks.optString(index).takeIf(String::isNotBlank)
		}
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
		val state = parseMangaState(getStringOrNull("status")) ?: return null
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
		const val SEARCH_LIMIT = 10
		const val MAX_MERGED_RECORD_HOPS = 5
	}
}

class IncompleteStatusCandidateSetException(message: String) : IOException(message)
