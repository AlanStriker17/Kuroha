package org.koitharu.kotatsu.status

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.parsers.util.json.getStringOrNull
import org.koitharu.kotatsu.parsers.util.parseJson
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaUpdatesClient @Inject constructor(
	@BaseHttpClient private val httpClient: OkHttpClient,
) {

	private val searchMutex = Mutex()
	private var lastSearchAt = 0L

	suspend fun findById(id: String): StatusModel? {
		val request = Request.Builder().url("$BASE_URL/series/$id").get().build()
		return httpClient.newCall(request).await().parseJson().toStatusModel(id)
	}

	suspend fun findByTitle(title: String): StatusModel? {
		awaitSearchSlot()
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
		val results = httpClient.newCall(request).await().parseJson().optJSONArray("results") ?: return null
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

	private fun JSONObject.toStatusModel(idFallback: String?): StatusModel? {
		val id = opt("series_id")?.toString()?.takeIf(String::isNotBlank) ?: idFallback ?: return null
		val status = statusValue(opt("status"))
			?: statusValue(opt("state"))
			?: return null
		val state = parseMangaState(status) ?: return null
		return StatusModel(id, STATUS_SOURCE_MANGAUPDATES, state)
	}

	private fun statusValue(value: Any?): String? = when (value) {
		is String -> value
		is JSONObject -> value.getStringOrNull("name") ?: value.getStringOrNull("status")
		is JSONArray -> (0 until value.length()).joinToString(" ") { value.optString(it) }
		else -> null
	}

	private suspend fun awaitSearchSlot() {
		searchMutex.withLock {
			val elapsed = SystemClock.elapsedRealtime() - lastSearchAt
			delay((SEARCH_INTERVAL_MILLIS - elapsed).coerceAtLeast(0L))
			lastSearchAt = SystemClock.elapsedRealtime()
		}
	}

	private companion object {

		const val BASE_URL = "https://api.mangaupdates.com/v1"
		const val SEARCH_LIMIT = 10
		const val SEARCH_INTERVAL_MILLIS = 600L
		val USER_AGENT = "Kuroha/${BuildConfig.VERSION_NAME} (+https://github.com/AlanStriker17/Kuroha)"
		val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
	}
}
