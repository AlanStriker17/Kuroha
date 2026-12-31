package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Migration from DB 29 to 30: add source activity log table */
class Migration29To30 : Migration(29, 30) {

	override fun migrate(db: SupportSQLiteDatabase) {
		db.execSQL(
			"CREATE TABLE IF NOT EXISTS `source_activity` (" +
				"`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
				"`timestamp` INTEGER NOT NULL, " +
				"`source_id` TEXT NOT NULL, " +
				"`host` TEXT NOT NULL, " +
				"`status` INTEGER NOT NULL, " +
				"`latency_ms` INTEGER NOT NULL, " +
				"`error_type` TEXT)"
		)
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_source_activity_timestamp` ON `source_activity` (`timestamp`)")
		db.execSQL("CREATE INDEX IF NOT EXISTS `index_source_activity_source_id` ON `source_activity` (`source_id`)")
	}
}
