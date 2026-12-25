package org.koitharu.kotatsu.alternatives.domain

import kotlin.math.abs
import org.koitharu.kotatsu.parsers.model.MangaChapter

/**
 * Picks the replacement chapter for a migrated manga on a single branch.
 *
 * Resolution order:
 *  1. exact volume + number
 *  2. normalized title (lowercase, punctuation and "chapter"/"ch" tokens removed)
 *  3. one-shot: one chapter on each side
 *  4. when several candidates tie, prefer matching scanlator, then closest upload date
 *  5. null when nothing matches
 *
 * Pure Kotlin: no Android dependencies.
 */
class ChapterMigrationMatcher {

    fun match(old: MangaChapter, candidates: List<MangaChapter>, oldCount: Int): MangaChapter? {
        if (candidates.isEmpty()) return null

        // 1. exact volume + number
        if (old.number > 0f) {
            val exact = candidates.filter { it.volume == old.volume && it.number == old.number }
            if (exact.isNotEmpty()) return pickBest(old, exact)
        }

        // 2. normalized title
        val oldNorm = normalizeTitle(old.title)
        if (oldNorm.isNotBlank()) {
            val byTitle = candidates.filter { normalizeTitle(it.title) == oldNorm }
            if (byTitle.isNotEmpty()) return pickBest(old, byTitle)
        }

        // 3. one-shot: one chapter on each side
        if (old.number <= 0f && oldCount == 1 && candidates.size == 1 && candidates.first().number <= 0f) {
            return candidates.first()
        }

        return null
    }

    private fun pickBest(old: MangaChapter, tied: List<MangaChapter>): MangaChapter {
        return tied.minWithOrNull(
            compareBy<MangaChapter>(
                { if (it.scanlator == old.scanlator) 0 else 1 },
                { abs(it.uploadDate - old.uploadDate) },
            )
        )!!
    }

    private fun normalizeTitle(title: String?): String {
        var s = title?.lowercase() ?: return ""
        s = s.replace(Regex("\\bchapter\\b"), "")
        s = s.replace(Regex("\\bch\\b"), "")
        val sb = StringBuilder()
        for ((i, c) in s.withIndex()) {
            val keep = c.isLetterOrDigit() ||
                (c == '.' && i > 0 && i < s.lastIndex && s[i - 1].isDigit() && s[i + 1].isDigit())
            sb.append(if (keep) c else ' ')
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
