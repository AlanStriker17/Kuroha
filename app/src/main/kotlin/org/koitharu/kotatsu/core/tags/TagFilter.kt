package org.koitharu.kotatsu.core.tags

import org.koitharu.kotatsu.parsers.model.Manga

enum class TagMatchMode { OR, AND }

data class TagFilterState(
    val enabled: Boolean = true,
    val mode: TagMatchMode = TagMatchMode.OR,
    val blocked: Set<String> = emptySet(),
    val aliases: Map<String, Set<String>> = emptyMap(),
    val warned: Set<String> = emptySet(),
)

fun List<Manga>.applyTagFilter(state: TagFilterState): List<Manga> {
    if (!state.enabled || state.blocked.isEmpty()) return this
    val normalizedBlocked = state.blocked.map { TagBlocker.normalize(it) }.toSet()
    val expanded = normalizedBlocked.flatMap { b ->
        setOf(b) + (state.aliases[b]?.map { TagBlocker.normalize(it) } ?: emptySet())
    }.toSet()
    return filter { manga ->
        val tags = manga.tags
        if (tags.isEmpty()) return@filter true
        val matched = tags.map { TagBlocker.normalize(it.title) to TagBlocker.normalize(it.key) }
        val isBlocked = when (state.mode) {
            TagMatchMode.OR -> matched.any { (t, k) -> t in expanded || k in expanded }
            TagMatchMode.AND -> expanded.all { b -> matched.any { (t, k) -> t == b || k == b } }
        }
        !isBlocked
    }
}
EOF
data class TagFilterState(
    val enabled: Boolean = false,
    val mode: TagMatchMode = TagMatchMode.OR,
    val blocked: Set<String> = emptySet(),
    val aliases: Map<String, Set<String>> = emptyMap(),
    val warned: Set<String> = emptySet(),
) {
    companion object {
        val Disabled = TagFilterState(enabled = false)
    }
}
