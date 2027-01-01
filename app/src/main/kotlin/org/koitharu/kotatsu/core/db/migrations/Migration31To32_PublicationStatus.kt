package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration31To32_PublicationStatus : Migration(31, 32) {

	override fun migrate(db: SupportSQLiteDatabase) {
		addPublicationStatusIfMissing(db)
	}
}
