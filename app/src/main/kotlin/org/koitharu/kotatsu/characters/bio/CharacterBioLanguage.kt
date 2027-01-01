package org.koitharu.kotatsu.characters.bio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.os.LocaleListCompat
import org.koitharu.kotatsu.core.prefs.AppSettings

object CharacterBioLanguage {
    fun primaryLanguage(tags: List<String>): String =
        tags.firstNotNullOfOrNull { tag ->
            tag.substringBefore('-').ifBlank { null }
        }?.lowercase() ?: "en"

    fun fromAppLocales(locales: LocaleListCompat): String {
        if (locales.isEmpty) return "en"
        val tags = buildList {
            for (i in 0 until locales.size()) add(locales.get(i)?.toLanguageTag().orEmpty())
        }
        return primaryLanguage(tags)
    }

    fun tags(settings: AppSettings): List<String> {
        val locales = settings.appLocales
        return buildList {
            for (i in 0 until locales.size()) add(locales.get(i)?.toLanguageTag().orEmpty())
        }
    }

    @Composable
    fun appLanguage(settings: AppSettings): String = remember(settings) {
        fromAppLocales(settings.appLocales)
    }
}
