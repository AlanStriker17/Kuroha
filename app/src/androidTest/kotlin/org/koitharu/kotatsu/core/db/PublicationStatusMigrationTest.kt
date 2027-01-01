package org.koitharu.kotatsu.core.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koitharu.kotatsu.core.db.migrations.Migration29To32_PublicationStatus
import org.koitharu.kotatsu.core.db.migrations.Migration30To32_PublicationStatus
import org.koitharu.kotatsu.core.db.migrations.Migration31To32_PublicationStatus

@RunWith(AndroidJUnit4::class)
class PublicationStatusMigrationTest {

	@get:Rule
	val helper: MigrationTestHelper = MigrationTestHelper(
		InstrumentationRegistry.getInstrumentation(),
		MangaDatabase::class.java,
	)

	@Test
	fun migrate30To32PreservesReadingState() {
		val db = helper.createDatabase(TEST_DB, 30)
		db.execSQL(
			"INSERT INTO manga (manga_id, title, url, public_url, rating, nsfw, cover_url, source, state) " +
				"VALUES (1, 'Test', 'u', 'pu', 0.5, 0, 'c', 'src', 'PAUSED')",
		)
		db.close()

		helper.runMigrationsAndValidate(TEST_DB, 32, true, Migration30To32_PublicationStatus())
			.use { migrated ->
				migrated.query(
					"SELECT state, publication_status FROM manga WHERE manga_id = 1",
				).use { c ->
					assertTrue(c.moveToFirst())
					assertEquals("PAUSED", c.getString(0))
					assertNull(c.getString(1))
				}
			}
	}

	@Test
	fun migrate31To32PreservesReadingState() {
		val db = helper.createDatabase(TEST_DB, 31)
		db.execSQL(
			"INSERT INTO manga (manga_id, title, url, public_url, rating, nsfw, cover_url, source, state) " +
				"VALUES (2, 'Test', 'u', 'pu', 0.5, 0, 'c', 'src', 'FINISHED')",
		)
		db.close()

		helper.runMigrationsAndValidate(TEST_DB, 32, true, Migration31To32_PublicationStatus())
			.use { migrated ->
				migrated.query(
					"SELECT state, publication_status FROM manga WHERE manga_id = 2",
				).use { c ->
					assertTrue(c.moveToFirst())
					assertEquals("FINISHED", c.getString(0))
					assertNull(c.getString(1))
				}
			}
	}

	@Test
	fun migrate29To32AddsFiveColumnsAndPreservesReadingState() {
		val context = InstrumentationRegistry.getInstrumentation().targetContext
		val config = SupportSQLiteOpenHelper.Configuration.builder(context)
			.name("$TEST_DB-29")
			.callback(callback())
			.build()
		val openHelper = FrameworkSQLiteOpenHelperFactory().create(config)
		openHelper.writableDatabase.use { db ->
			db.execSQL(
				"CREATE TABLE manga (manga_id INTEGER NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, " +
					"public_url TEXT NOT NULL, rating REAL NOT NULL, nsfw INTEGER NOT NULL, " +
					"cover_url TEXT NOT NULL, source TEXT NOT NULL, state TEXT, PRIMARY KEY(manga_id))",
			)
			db.execSQL(
				"INSERT INTO manga (manga_id, title, url, public_url, rating, nsfw, cover_url, source, state) " +
					"VALUES (3, 'Test', 'u', 'pu', 0.5, 0, 'c', 'src', 'PAUSED')",
			)
			Migration29To32_PublicationStatus().migrate(db)
			db.query(
				"SELECT state, last_status_check, status_source, external_id, external_source, publication_status " +
					"FROM manga WHERE manga_id = 3",
			).use { c ->
				assertTrue(c.moveToFirst())
				assertEquals("PAUSED", c.getString(0))
				assertTrue(c.isNull(1))
				assertTrue(c.isNull(2))
				assertTrue(c.isNull(3))
				assertTrue(c.isNull(4))
				assertTrue(c.isNull(5))
			}
		}
	}

	@Test
	fun guardedAlterCanRunTwice() {
		val context = InstrumentationRegistry.getInstrumentation().targetContext
		val config = SupportSQLiteOpenHelper.Configuration.builder(context)
			.name("$TEST_DB-guard")
			.callback(callback())
			.build()
		val openHelper = FrameworkSQLiteOpenHelperFactory().create(config)
		openHelper.writableDatabase.use { db ->
			db.execSQL(
				"CREATE TABLE manga (manga_id INTEGER NOT NULL, title TEXT NOT NULL, state TEXT, " +
					"publication_status TEXT, PRIMARY KEY(manga_id))",
			)
			db.execSQL("INSERT INTO manga VALUES (4, 'Guard', 'PAUSED', 'ON_HIATUS')")
			Migration31To32_PublicationStatus().migrate(db)
			Migration31To32_PublicationStatus().migrate(db)
			db.query("SELECT state, publication_status FROM manga WHERE manga_id = 4").use { c ->
				assertTrue(c.moveToFirst())
				assertEquals("PAUSED", c.getString(0))
				assertEquals("ON_HIATUS", c.getString(1))
			}
		}
	}

	private fun callback() = object : SupportSQLiteOpenHelper.Callback(1) {
		override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
		override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
	}

	private companion object {
		const val TEST_DB = "publication-status-test-db"
	}
}
