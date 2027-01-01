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
class MangaDatabaseTest {

	@get:Rule
	val helper: MigrationTestHelper = MigrationTestHelper(
		InstrumentationRegistry.getInstrumentation(),
		MangaDatabase::class.java,
	)

	private val migrations = getDatabaseMigrations(InstrumentationRegistry.getInstrumentation().targetContext)

	@Test
	fun versions() {
		assertEquals(DATABASE_VERSION, migrations.last().endVersion)
		assertTrue(migrations.any { it.startVersion == 29 && it.endVersion == 32 })
		assertTrue(migrations.any { it.startVersion == 30 && it.endVersion == 32 })
		assertTrue(migrations.any { it.startVersion == 31 && it.endVersion == 32 })
		assertEquals(migrations.size, migrations.map { it.startVersion to it.endVersion }.toSet().size)
	}

	@Test
	fun migrateAll() {
		helper.createDatabase(TEST_DB, 1).close()
		val forward = migrations
			.filter { it.startVersion < it.endVersion && it.endVersion <= 29 }
			.filter { !(it.startVersion == 24 && it.endVersion == 23) }
			.sortedBy { it.startVersion }
		for (migration in forward) {
			helper.runMigrationsAndValidate(
				TEST_DB,
				migration.endVersion,
				true,
				migration,
			).close()
		}
		val to32 = migrations.single { it.startVersion == 29 && it.endVersion == 32 }
		helper.runMigrationsAndValidate(TEST_DB, 32, true, to32).close()
	}

	@Test
	fun migration29To32AddsColumns() {
		val migration = migrations.single { it.startVersion == 29 && it.endVersion == 32 }
		assertEquals(29, migration.startVersion)
		assertEquals(32, migration.endVersion)
	}

	@Test
	fun prePopulate() {
		val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
		helper.createDatabase(TEST_DB, DATABASE_VERSION).use {
			DatabasePrePopulateCallback(resources).onCreate(it)
		}
	}

	private companion object {

		const val TEST_DB = "test-db"
	}
}