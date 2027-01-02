package org.koitharu.kotatsu.core.tags

fun parseBlockedTags(raw: String): Set<String> =
    raw.split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { TagBlocker.normalize(it) }
        .filter { it.isNotEmpty() }
        .toSet()
