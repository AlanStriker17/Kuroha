package org.koitharu.kotatsu.fonts

import android.content.Context
import android.graphics.Typeface

object FontAccessor {
    fun getTypeface(context: Context): Typeface? = AppFont.getTypeface(context)

    fun setSelectedFontPath(context: Context, path: String?) {
        AppFont.invalidate()
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        prefs.edit().apply {
            if (path != null) putString(org.koitharu.kotatsu.core.prefs.AppSettings.KEY_FONT_PATH, path)
            else remove(org.koitharu.kotatsu.core.prefs.AppSettings.KEY_FONT_PATH)
        }.apply()
    }

    fun invalidate() = AppFont.invalidate()
}
