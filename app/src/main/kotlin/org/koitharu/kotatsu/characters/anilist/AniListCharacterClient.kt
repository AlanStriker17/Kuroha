package org.koitharu.kotatsu.characters.anilist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.characters.resolve.GuardedTitleMatcher
import org.koitharu.kotatsu.core.network.BaseHttpClient
import javax.inject.Inject
import javax.inject.Singleton

private const val ENDPOINT = "https://graphql.anilist.co"
private val JSON = "application/json; charset=utf-8".toMediaType()

@Singleton
class AniListCharacterClient @Inject constructor(
    @BaseHttpClient private val client: OkHttpClient,
) {
    suspend fun resolveMediaId(title: String, year: Int?, knownId: Int?): Int? {
        knownId?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val variables = JSONObject().apply { put("search", title) }
                val root = execute(
                    """
                    query(${"$"}search: String) {
                      Media(search: ${"$"}search, type: MANGA, isAdult: false) {
                        id
                        startDate { year }
                        title { romaji english native }
                      }
                    }
                    """.trimIndent(),
                    variables,
                )
                val media = root.optJSONObject("Media") ?: return@runCatching null
                val itemYear = media.optJSONObject("startDate")?.optInt("year")
                if (year != null && itemYear != null && itemYear != year) return@runCatching null
                val names = listOfNotNull(
                    media.optJSONObject("title")?.optString("romaji"),
                    media.optJSONObject("title")?.optString("english"),
                    media.optJSONObject("title")?.optString("native"),
                )
                if (names.none { GuardedTitleMatcher.accept(it, title, itemYear, year) }) return@runCatching null
                media.optInt("id").takeIf { it > 0 }
            }.getOrNull()
        }
    }

    suspend fun fetchCharacters(mediaId: Int): List<AniListCharacter> = withContext(Dispatchers.IO) {
        runCatching {
            val variables = JSONObject().apply { put("id", mediaId) }
            val root = execute(
                """
                query(${"$"}id: Int) {
                  Media(id: ${"$"}id) {
                    characters(sort: [ROLE, RELEVANCE], perPage: 25) {
                      edges {
                        role
                        node {
                          id
                          name { native }
                          image { large }
                          description
                        }
                      }
                    }
                  }
                }
                """.trimIndent(),
                variables,
            )
            val edges = root.optJSONObject("Media")
                ?.optJSONObject("characters")
                ?.optJSONArray("edges")
                ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until edges.length()) {
                    val edge = edges.optJSONObject(i) ?: continue
                    val node = edge.optJSONObject("node") ?: continue
                    val name = node.optJSONObject("name")?.optString("native")
                        ?.ifBlank { node.optString("name") }
                        ?: continue
                    add(
                        AniListCharacter(
                            id = node.optInt("id"),
                            name = name,
                            imageUrl = node.optJSONObject("image")?.optString("large"),
                            role = edge.optString("role").ifBlank { null },
                            description = node.optString("description").ifBlank { null },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun execute(query: String, variables: JSONObject): JSONObject {
        val payload = JSONObject().put("query", query).put("variables", variables)
        val request = Request.Builder()
            .url(ENDPOINT)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("AniList HTTP ${response.code}")
            val body = response.body?.string() ?: throw IllegalStateException("Empty AniList response")
            val json = JSONObject(body)
            json.optJSONObject("errors")?.let { throw IllegalStateException(it.toString()) }
            return json.optJSONObject("data") ?: throw IllegalStateException("Missing AniList data")
        }
    }
}
