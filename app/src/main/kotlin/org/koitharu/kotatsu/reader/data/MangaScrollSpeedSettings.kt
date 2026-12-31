package org.koitharu.kotatsu.reader.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.Reusable
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

@Reusable
class MangaScrollSpeedSettings @Inject constructor(@ApplicationContext context: Context) {

	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	fun get(mangaId: Long): Float? {
		val key = mangaId.toString()
		if (!prefs.contains(key)) return null
		return prefs.getFloat(key, 0.5f)
	}

	fun set(mangaId: Long, speed: Float) {
		prefs.edit { putFloat(mangaId.toString(), speed) }
	}

	fun clear(mangaId: Long) {
		prefs.edit { remove(mangaId.toString()) }
	}

	fun clearAll() {
		prefs.edit { clear() }
	}

	private companion object {
		private const val PREFS_NAME = "manga_scroll_speed"
	}
}
