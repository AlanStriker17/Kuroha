package org.koitharu.kotatsu.characters.resolve

data class ResolvedIds(
    val anilistId: Int? = null,
    val malId: Int? = null,
    val mangadexId: String? = null,
    val mangaupdatesId: String? = null,
    val source: String,
)

interface ExternalIdSource {
    suspend fun resolve(title: String, year: Int?, knownId: String?): ResolvedIds?
}
