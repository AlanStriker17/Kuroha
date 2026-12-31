package org.koitharu.kotatsu.characters.source

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.characters.resolve.ExternalIdSource
import org.koitharu.kotatsu.characters.resolve.ResolvedIds
import org.koitharu.kotatsu.core.network.MangaHttpClient
import javax.inject.Inject

class MangaDexAdapter @Inject constructor(
    @MangaHttpClient private val client: OkHttpClient,
) : ExternalIdSource {
    override suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds? {
        val id = knownId ?: return null
        return try {
            val request = Request.Builder()
                .url("https://api.mangadex.org/manga/$id?includes[]=cover_art")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val json = JSONObject(body).optJSONObject("data") ?: return null
                val attrs = json.optJSONObject("attributes") ?: return null
                val links = attrs.optJSONObject("links")
                ResolvedIds(
                    anilistId = links?.optString("anilist")?.toIntOrNull(),
                    malId = links?.optString("mal")?.toIntOrNull(),
                    mangadexId = id,
                    source = "mangadex",
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
