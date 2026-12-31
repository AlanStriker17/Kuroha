package org.koitharu.kotatsu.status

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.parseJson
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaBakaClient @Inject constructor(
	@BaseHttpClient private val httpClient: OkHttpClient,
) {

	suspend fun findById(id: String): StatusModel? {
		val response = request("$BASE_URL/series/$id")
		val series = response.optJSONObject("data") ?: response
		return series.toStatusModel(id)
	}

	suspend fun findByTitle(title: String): StatusModel? {
		val url = "$BASE_URL/series/search".toHttpUrl().newBuilder()
			.addQueryParameter("q", title)
			.addQueryParameter("limit", SEARCH_LIMIT.toString())
			.addQueryParameter("page", "1")
			.build()
		val request = Request.Builder().url(url).get().build()
		val results = httpClient.newCall(request).await().parseJson().optJSONArray("data") ?: return null
		return results.firstStatus(title)
	}

	private suspend fun request(url: String): JSONObject {
		val request = Request.Builder().url(url).get().build()
		return httpClient.newCall(request).await().parseJson()
	}

	private fun JSONArray.firstStatus(title: String): StatusModel? {
		for (index in 0 until length()) {
			val series = optJSONObject(index) ?: continue
			val titles = listOfNotNull(
				series.getStringOrNull("title"),
				series.getStringOrNull("native_title"),
				series.getStringOrNull("romanized_title"),
			)
			if (statusTitleMatches(title, titles)) {
				series.toStatusModel(series.optString("id").takeIf(String::isNotBlank))?.let { return it }
			}
		}
		return null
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

		const val BASE_URL = "https://api.mangabaka.org/v1"
		const val SEARCH_LIMIT = 10
	}
}
