package org.koitharu.kotatsu.characters.source

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.characters.resolve.ExternalIdSource
import org.koitharu.kotatsu.characters.resolve.GuardedTitleMatcher
import org.koitharu.kotatsu.characters.resolve.ResolvedIds
import org.koitharu.kotatsu.core.network.MangaHttpClient
import javax.inject.Inject

private const val BASE_API_URL = "https://api.mangadex.org"

class GuardedTitleAdapter @Inject constructor(
    @MangaHttpClient private val client: OkHttpClient,
) : ExternalIdSource {

    override suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds? {
        if (knownId != null) return null
        return try {
            val query = java.net.URLEncoder.encode(title, Charsets.UTF_8.name())
            val request = Request.Builder()
                .url("$BASE_API_URL/manga?title=$query&limit=10")
                .build()
            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string() ?: return null
            }
            val root = JSONObject(body)
            val results = root.optJSONArray("results") ?: return null
            var best: ResolvedIds? = null
            var bestScore = 0.0
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val candidateTitle = item.optString("title").ifBlank { item.optString("altTitles") }
                val candidateYear = item.optString("year").toIntOrNull()
                    ?: item.optString("publicationYear").toIntOrNull()
                if (candidateTitle.isBlank()) continue
                if (year != null && candidateYear != null && candidateYear != year) continue
                val score = GuardedTitleMatcher.score(candidateTitle, title)
                if (score >= GuardedTitleMatcher.THRESHOLD && score > bestScore) {
                    bestScore = score
                    best = ResolvedIds(
                        mangadexId = item.optString("id"),
                        source = "guarded-title",
                    )
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }
}
