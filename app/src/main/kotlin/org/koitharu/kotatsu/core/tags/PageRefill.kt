package org.koitharu.kotatsu.core.tags

/**
 * Refills a page when filtering removes all items.
 * Pure helper: given a fetch function returning pages, returns the first non-empty
 * filtered page up to [maxAttempts], else an empty list.
 */
object PageRefill {
    fun <T> refill(
        fetch: (page: Int) -> List<T>,
        filter: (T) -> Boolean,
        maxAttempts: Int = 5,
        startPage: Int = 0,
    ): List<T> {
        var page = startPage
        var attempts = 0
        while (attempts < maxAttempts) {
            val raw = fetch(page)
            val filtered = raw.filter(filter)
            if (filtered.isNotEmpty()) return filtered
            if (raw.isEmpty()) return emptyList() // genuine end
            page++
            attempts++
        }
        return emptyList()
    }
}
EOF