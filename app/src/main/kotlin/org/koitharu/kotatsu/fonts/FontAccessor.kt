package org.koitharu.kotatsu.fonts

import android.content.Context
import android.graphics.Typeface
import org.koitharu.kotatsu.core.prefs.AppSettings
import javax.inject.Inject

object FontAccessor {
    fun getTypeface(context: Context): Typeface? {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val path = prefs.getString(AppSettings.KEY_FONT_PATH, null) ?: return null
        return runCatching { Typeface.createFromFile(path) }.getOrNull()
    }

    fun setSelectedFontPath(context: Context, path: String?) {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .edit().apply {
                if (path != null) putString(AppSettings.KEY_FONT_PATH, path)
                else remove(AppSettings.KEY_FONT_PATH)
            }.apply()
    }
}
