package org.koitharu.kotatsu.characters.source

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.characters.resolve.ExternalIdSource
import org.koitharu.kotatsu.characters.resolve.GuardedTitleMatcher
import org.koitharu.kotatsu.characters.resolve.ResolvedIds
import org.koitharu.kotatsu.core.network.MangaHttpClient
import javax.inject.Inject

private const val BASE_API_URL = "https://api.mangabaka.org/v1"

class MangaBakaAdapter @Inject constructor(
    @MangaHttpClient private val client: OkHttpClient,
) : ExternalIdSource {

    override suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds? {
        return try {
            val json: String? = if (knownId != null) fetchSeries(knownId) else searchSeries(title)
            val root = json?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
            val data = root.optJSONObject("data") ?: return null
            val candidateTitle = data.optString("title").ifBlank { data.optString("romanized_title") }
            val candidateYear = data.optInt("year", 0).takeIf { it > 0 }
            if (candidateTitle.isBlank()) return null
            if (year != null && candidateYear != null && candidateYear != year) return null
            if (knownId == null && !GuardedTitleMatcher.accept(candidateTitle, title, candidateYear, year)) return null
            ResolvedIds(
                anilistId = data.optJSONObject("links")?.optString("anilist")?.toIntOrNull()
                    ?: data.optJSONObject("attributes")?.optJSONObject("links")?.optString("anilist")?.toIntOrNull(),
                malId = data.optJSONObject("links")?.optString("mal")?.toIntOrNull()
                    ?: data.optJSONObject("attributes")?.optJSONObject("links")?.optString("mal")?.toIntOrNull(),
                mangadexId = data.optJSONObject("links")?.optString("mangadex")
                    ?: data.optJSONObject("attributes")?.optJSONObject("links")?.optString("mangadex"),
                mangaupdatesId = data.optJSONObject("links")?.optString("mangaupdates")
                    ?: data.optJSONObject("attributes")?.optJSONObject("links")?.optString("mangaupdates"),
                source = "mangabaka",
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchSeries(id: String): String? {
        val request = Request.Builder().url("$BASE_API_URL/series/$id").get().build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }

    private fun searchSeries(title: String): String? {
        val url = "$BASE_API_URL/series/search".let { base ->
            val separator = if ('?' in base) '&' else '?'
            "$base${separator}q=${java.net.URLEncoder.encode(title, Charsets.UTF_8.name())}&limit=5&page=1"
        }
        val request = Request.Builder().url(url).get().build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    }
}
