package org.koitharu.kotatsu.core.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MangaDatabaseMigrationTest {

	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@get:Rule
	val helper = MigrationTestHelper(instrumentation, MangaDatabase::class.java)

	@Test
	fun migrationFromV29AddsAllStatusColumns() {
		val databaseName = "status-migration-v29-test"
		instrumentation.targetContext.deleteDatabase(databaseName)
		val database = helper.createDatabase(databaseName, DATABASE_VERSION)
		// The v29 schema is the current schema without the four columns introduced in v30.
		for (column in STATUS_COLUMNS) {
			database.execSQL("ALTER TABLE manga DROP COLUMN `$column`")
		}
		database.execSQL("PRAGMA user_version = 29")
		val legacyVersion = database.query("PRAGMA user_version").use { cursor ->
			check(cursor.moveToFirst())
			cursor.getInt(0)
		}
		database.close()
		assertEquals(29, legacyVersion)

		val migrated = helper.runMigrationsAndValidate(
			databaseName,
			DATABASE_VERSION,
			true,
			*getDatabaseMigrations(instrumentation.targetContext),
		)
		val columns = migrated.query("PRAGMA table_info(`manga`)").use { cursor ->
			buildSet {
				while (cursor.moveToNext()) {
					add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
				}
			}
		}
		migrated.close()

		assertTrue(columns.containsAll(STATUS_COLUMNS))
	}

	private companion object {

		val STATUS_COLUMNS = setOf(
			"last_status_check",
			"status_source",
			"external_id",
			"external_source",
		)
	}
}
