package org.koitharu.kotatsu.core.db.migrations

import androidx.sqlite.db.SupportSQLiteDatabase

internal fun addPublicationStatusIfMissing(db: SupportSQLiteDatabase) {
	db.query("PRAGMA table_info('manga')").use { cursor ->
		while (cursor.moveToNext()) {
			if (cursor.getString(cursor.getColumnIndexOrThrow("name")) == "publication_status") {
				return
			}
		}
	}
	db.execSQL("ALTER TABLE manga ADD COLUMN publication_status TEXT")
}
