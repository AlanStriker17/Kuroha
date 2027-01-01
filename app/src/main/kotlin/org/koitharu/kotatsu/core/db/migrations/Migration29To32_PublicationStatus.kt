package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration29To32_PublicationStatus : Migration(29, 32) {

	override fun migrate(db: SupportSQLiteDatabase) {
		db.execSQL("ALTER TABLE manga ADD COLUMN last_status_check INTEGER")
		db.execSQL("ALTER TABLE manga ADD COLUMN status_source TEXT")
		db.execSQL("ALTER TABLE manga ADD COLUMN external_id TEXT")
		db.execSQL("ALTER TABLE manga ADD COLUMN external_source TEXT")
		db.execSQL("ALTER TABLE manga ADD COLUMN publication_status TEXT")
	}
}
