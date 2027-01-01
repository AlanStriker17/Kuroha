package org.koitharu.kotatsu.characters.bio

data class BioSegment(
    val text: String,
    val spoiler: Boolean,
)

data class BioText(
    val segments: List<BioSegment>,
)

object BioLanguage {
    enum class Setting {
        ENGLISH,
        JAPANESE,
        MATCH_APP,
    }
}

object BioTextParser {
    private val SPOILER = Regex("~!(.+?)!~", RegexOption.DOT_MATCHES_ALL)

    fun parse(text: String?): BioText {
        if (text.isNullOrBlank()) return BioText(emptyList())
        val segments = mutableListOf<BioSegment>()
        var cursor = 0
        for (match in SPOILER.findAll(text)) {
            if (match.range.first > cursor) {
                segments += BioSegment(text.substring(cursor, match.range.first), false)
            }
            segments += BioSegment(match.groupValues[1], true)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) segments += BioSegment(text.substring(cursor), false)
        return BioText(segments)
    }

    fun resolve(
        setting: BioLanguage.Setting,
        appLanguage: String,
        english: String?,
        japanese: String?,
    ): String? = when (setting) {
        BioLanguage.Setting.ENGLISH -> english ?: japanese
        BioLanguage.Setting.JAPANESE -> japanese ?: english
        BioLanguage.Setting.MATCH_APP -> {
            val normalized = appLanguage.lowercase()
            when {
                normalized.startsWith("ja") -> japanese ?: english
                else -> english ?: japanese
            }
        }
    }
}
