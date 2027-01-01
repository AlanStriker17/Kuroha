package org.koitharu.kotatsu.core.tags

import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaTag

object TagBlocker {
    fun normalize(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ").replace(Regex("[^\\p{L}\\p{N} ]"), "")

    fun isBlocked(tag: MangaTag, blocked: Set<String>): Boolean =
        normalize(tag.title) in blocked.map { normalize(it) }.toSet() ||
            normalize(tag.key) in blocked.map { normalize(it) }.toSet()

    fun isBlocked(tags: Collection<MangaTag>, blocked: Set<String>): Boolean =
        tags.any { isBlocked(it, blocked) }

    fun isBlocked(manga: Manga, blocked: Set<String>): Boolean =
        isBlocked(manga.tags, blocked)
}
