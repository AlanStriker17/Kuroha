package org.koitharu.kotatsu.core.tags

import eu.kanade.tachiyomi.source.model.SManga

fun List<SManga>.applyTagFilterToSource(state: TagFilterState): List<SManga> {
    if (!state.enabled || state.blocked.isEmpty()) return this
    val normalizedBlocked = state.blocked.map { TagBlocker.normalize(it) }.toSet()
    val expanded = normalizedBlocked.flatMap { b ->
        setOf(b) + (state.aliases[b]?.map { TagBlocker.normalize(it) } ?: emptySet())
    }.toSet()
    return filter { smanga ->
        val genres = smanga.genre
            ?.split(",")
            ?.map { TagBlocker.canonicalTag(it) }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        if (genres.isEmpty()) return@filter true
        val normalizedGenres = genres
        val isBlocked = when (state.mode) {
            TagMatchMode.OR -> normalizedGenres.any { it in expanded }
            TagMatchMode.AND -> expanded.all { b -> b in normalizedGenres }
        }
        !isBlocked
    }
}
