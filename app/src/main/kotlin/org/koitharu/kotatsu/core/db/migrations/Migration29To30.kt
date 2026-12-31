package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration29To30 : Migration(29, 30) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS character_cache (
                manga_id INTEGER NOT NULL PRIMARY KEY,
                source_id TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                fetched_at INTEGER NOT NULL,
                expires_at INTEGER NOT NULL,
                last_opened_at INTEGER NOT NULL,
                is_preview INTEGER NOT NULL DEFAULT 0,
                is_user_owned INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }
}
