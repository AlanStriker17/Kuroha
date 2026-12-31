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
            val attributes = data.optJSONObject("attributes")
            val attributesTitle = attributes?.optString("title")?.ifBlank { null }
                ?: attributes?.optJSONObject("title")?.optString("en")
            val candidateTitle = listOf(
                data.optString("title"),
                attributesTitle,
                data.optString("romanized_title"),
            ).firstOrNull { !it.isNullOrBlank() }.orEmpty()
            val candidateYear = data.optInt("year").takeIf { it > 0 }
                ?: attributes?.optInt("year")?.takeIf { it > 0 }
            if (candidateTitle.isBlank()) return null
            if (year != null && candidateYear != null && candidateYear != year) return null
            if (knownId == null && !GuardedTitleMatcher.accept(candidateTitle, title, candidateYear, year)) return null
            MangaBakaAdapter.parseMangaBakaLinks(data)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        internal fun parseMangaBakaLinks(data: JSONObject): ResolvedIds = ResolvedIds(
        anilistId = parseLinkId(data, "anilist")?.toIntOrNull(),
        malId = parseLinkId(data, "mal")?.toIntOrNull(),
        mangadexId = parseLinkId(data, "mangadex"),
        mangaupdatesId = parseLinkId(data, "mangaupdates"),
        source = "mangabaka",
    )

    private fun parseLinkId(data: JSONObject, key: String): String? {
        val linksV2 = data.optJSONArray("links_v2") ?: return null
        for (i in 0 until linksV2.length()) {
            val url = linksV2.optJSONObject(i)?.optString("url") ?: continue
            url.toLinkId(key)?.let { return it }
        }
        val links = data.optJSONArray("links") ?: return null
        for (i in 0 until links.length()) {
            (links.optString(i)).toLinkId(key)?.let { return it }
        }
        return null
    }

    private fun String.toLinkId(key: String): String? = when (key) {
        "anilist" -> Regex("anilist\\.co/.*/(?:anime|character)/(\\d+)").find(this)?.groupValues?.get(1)
        "mal" -> Regex("myanimelist\\.net/legend/.*(\\d+)").find(this)?.groupValues?.get(1)
        "mangadex" -> Regex("mangadex\\.org/manga/(\\w+)").find(this)?.groupValues?.get(1)
        "mangaupdates" -> Regex("mangaupdates\\.com/series/(\\d+)").find(this)?.groupValues?.get(1)
        else -> null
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
