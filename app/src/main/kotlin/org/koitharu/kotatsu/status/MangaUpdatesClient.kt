package org.koitharu.kotatsu.status

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.parseJson
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaUpdatesClient @Inject constructor(
	@BaseHttpClient private val httpClient: OkHttpClient,
	private val requestQueue: StatusRequestQueue,
) {

	suspend fun findById(id: String): StatusModel? {
		val request = Request.Builder().url("$BASE_URL/series/$id").get().build()
		return requestQueue.execute(httpClient, request).use { it.parseJson().toStatusModel(id) }
	}

	suspend fun findByTitle(title: String): StatusModel? {
		val body = JSONObject()
			.put("search", title)
			.put("perpage", SEARCH_LIMIT)
			.put("page", 1)
			.toString()
			.toRequestBody(JSON_MEDIA_TYPE)
		val request = Request.Builder()
			.url("$BASE_URL/series/search")
			.header("User-Agent", USER_AGENT)
			.post(body)
			.build()
		val json = requestQueue.execute(httpClient, request).use { it.parseJson() }
		val results = json.optJSONArray("results") ?: return null
		if (results.length() > SEARCH_LIMIT || json.hasMoreResults(results.length())) {
			throw IncompleteStatusCandidateSetException("MangaUpdates search results were truncated")
		}
		for (index in 0 until results.length()) {
			val result = results.optJSONObject(index) ?: continue
			val series = result.optJSONObject("record") ?: result
			val titles = listOfNotNull(
				series.getStringOrNull("title"),
				series.getStringOrNull("alt_title"),
			)
			if (!statusTitleMatches(title, titles)) continue
			val id = series.getStringOrNull("series_id") ?: continue
			findById(id)?.let { return it }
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

	private fun JSONObject.toStatusModel(idFallback: String?): StatusModel? {
		val id = opt("series_id")?.toString()?.takeIf(String::isNotBlank) ?: idFallback ?: return null
		val status = statusValue(opt("status"))
			?: statusValue(opt("state"))
			?: return null
		val publicationStatus = PublicationStatus.fromApi(status) ?: return null
		return StatusModel(
			externalId = id,
			externalSource = STATUS_SOURCE_MANGAUPDATES,
			publicationStatus = publicationStatus,
		)
	}

	private fun statusValue(value: Any?): String? = when (value) {
		is String -> value
		is JSONObject -> value.getStringOrNull("name") ?: value.getStringOrNull("status")
		is JSONArray -> (0 until value.length()).joinToString(" ") { value.optString(it) }
		else -> null
	}

	private companion object {

		const val BASE_URL = "https://api.mangaupdates.com/v1"
		const val SEARCH_LIMIT = 10
		val USER_AGENT = "Kuroha/${BuildConfig.VERSION_NAME} (+https://github.com/AlanStriker17/Kuroha)"
		val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
	}
}
