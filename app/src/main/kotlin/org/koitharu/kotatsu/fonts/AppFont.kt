package org.koitharu.kotatsu.fonts

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.edit
import org.koitharu.kotatsu.core.prefs.AppSettings
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object AppFont {
    @Volatile
    private var cachedTypeface: Typeface? = null

    @Volatile
    private var cachedPath: String? = null

    private val lock = ReentrantLock()

    fun getTypeface(context: Context): Typeface? {
        val appContext = context.applicationContext
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(appContext)
        val path = prefs.getString(AppSettings.KEY_FONT_PATH, null)

        if (path == cachedPath && cachedTypeface != null) {
            return cachedTypeface
        }

        lock.withLock {
            // Double-check after acquiring lock
            if (path == cachedPath && cachedTypeface != null) {
                return cachedTypeface
            }

            cachedPath = path
            cachedTypeface = null

            if (path != null) {
                val file = File(path)
                if (file.exists() && file.canRead()) {
                    cachedTypeface = runCatching { Typeface.createFromFile(file) }.getOrNull()
                    if (cachedTypeface == null) {
                        // File unreadable or invalid - clear the stored path
                        prefs.edit { remove(AppSettings.KEY_FONT_PATH) }
                        cachedPath = null
                    }
                } else {
                    // File missing - clear the stored path
                    prefs.edit { remove(AppSettings.KEY_FONT_PATH) }
                    cachedPath = null
                }
            }

            return cachedTypeface
        }
    }

    fun invalidate() {
        lock.withLock {
            cachedTypeface = null
            cachedPath = null
        }
    }
}
