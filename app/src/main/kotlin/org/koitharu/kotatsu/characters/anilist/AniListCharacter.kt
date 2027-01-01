package org.koitharu.kotatsu.characters.anilist

data class AniListCharacter(
    val id: Int,
    val name: String,
    val imageUrl: String?,
    val role: String?,
    val description: String?,
)
