package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration30To32_PublicationStatus : Migration(30, 32) {

	override fun migrate(db: SupportSQLiteDatabase) {
		addPublicationStatusIfMissing(db)
	}
}
