package org.koitharu.kotatsu.characters.resolve

object GuardedTitleMatcher {
    const val THRESHOLD = 0.85

    fun score(a: String, b: String): Double {
        val na = normalize(a)
        val nb = normalize(b)
        if (na == nb) return 1.0
        if (na.isBlank() || nb.isBlank()) return 0.0
        val distance = levenshtein(na, nb)
        val maxLen = maxOf(na.length, nb.length)
        return 1.0 - (distance.toDouble() / maxLen.toDouble())
    }

    fun accept(candidateTitle: String, queryTitle: String, candidateYear: Int?, queryYear: Int?): Boolean {
        if (score(candidateTitle, queryTitle) < THRESHOLD) return false
        if (queryYear != null && candidateYear != null && queryYear != candidateYear) return false
        return true
    }

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
            }
        }
        return dp[a.length][b.length]
    }
}
