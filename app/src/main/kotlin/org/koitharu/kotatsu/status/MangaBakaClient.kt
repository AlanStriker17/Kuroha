package org.koitharu.kotatsu.status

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
		val url = "$BASE_URL/search".toHttpUrl().newBuilder()
			.addQueryParameter("query", title)
			.build()
		val request = Request.Builder().url(url).get().build()
		val json = requestQueue.execute(httpClient, request).use { it.parseJson() }
		val payload = json.optJSONObject("data") ?: json
		val results = payload.optJSONArray("results")
			?: payload.optJSONArray("data")
			?: return null
		if (results.length() > SEARCH_LIMIT || payload.hasMoreResults(results.length())) {
			throw IncompleteStatusCandidateSetException("MangaBaka search results were truncated")
		}
		return results.firstStatus(title)
	}

	private suspend fun findById(id: String, visitedIds: MutableSet<String>): StatusModel? {
		if (visitedIds.size >= MAX_MERGED_RECORD_HOPS || !visitedIds.add(id)) {
			throw IncompleteStatusCandidateSetException("MangaBaka merged-record chain is cyclic or too long")
		}
		val response = request("$BASE_URL/book/$id")
		val series = response.optJSONObject("data") ?: response
		val status = series.getStringOrNull("status")
			?: series.getStringOrNull("state")
			?: series.getStringOrNull("publication_status")
		if (status.equals("merged", ignoreCase = true)) {
			val nextId = series.mergedWithId()
				?: throw IncompleteStatusCandidateSetException("MangaBaka merged record $id has no target id")
			return findById(nextId, visitedIds)
		}
		return series.toStatusModel(id)
	}

	private suspend fun request(url: String): JSONObject {
		val request = Request.Builder().url(url).get().build()
		return requestQueue.execute(httpClient, request).use { it.parseJson() }
	}

	private suspend fun JSONArray.firstStatus(title: String): StatusModel? {
		for (index in 0 until length()) {
			val series = optJSONObject(index) ?: continue
			val titles = listOfNotNull(
				series.getStringOrNull("title"),
				series.getStringOrNull("native_title"),
				series.getStringOrNull("romanized_title"),
			)
			if (statusTitleMatches(title, titles)) {
				val id = series.opt("id")?.toString()?.takeIf(String::isNotBlank) ?: continue
				return findById(id)
			}
		}
		return null
	}

	private fun JSONObject.hasMoreResults(returnedCount: Int): Boolean {
		if (optBoolean("has_more") || optBoolean("has_next")) return true
		val total = optInt("total", -1)
			.takeIf { it >= 0 }
			?: optInt("total_results", -1).takeIf { it >= 0 }
			?: optJSONObject("pagination")?.optInt("total", -1)?.takeIf { it >= 0 }
		return total?.let { it > returnedCount } ?: false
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
		val state = parseMangaState(
			getStringOrNull("status")
				?: getStringOrNull("state")
				?: getStringOrNull("publication_status"),
		) ?: return null
		return StatusModel(id, STATUS_SOURCE_MANGABAKA, state)
	}

	private companion object {

		const val BASE_URL = "https://api.mangabaka.org"
		const val SEARCH_LIMIT = 10
		const val MAX_MERGED_RECORD_HOPS = 5
	}
}

class IncompleteStatusCandidateSetException(message: String) : IOException(message)
