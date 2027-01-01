package org.koitharu.kotatsu.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaState

class StatusModelTest {

	@Test
	fun mapsExternalPublicationStatuses() {
		assertEquals(MangaState.ONGOING, parseMangaState("Publishing"))
		assertEquals(MangaState.ONGOING, parseMangaState("releasing"))
		assertEquals(MangaState.FINISHED, parseMangaState("Complete"))
		assertEquals(MangaState.PAUSED, parseMangaState("hiatus"))
		assertEquals(MangaState.PAUSED, parseMangaState("On Hiatus"))
		assertEquals(MangaState.ABANDONED, parseMangaState("Cancelled"))
		assertEquals(MangaState.UPCOMING, parseMangaState("Not Yet Published"))
		assertNull(parseMangaState("Unknown"))
	}

	@Test
	fun titleMatchingIgnoresPunctuationButDoesNotGuessPartialMatches() {
		assertTrue(statusTitleMatches("The Great-Manga!", listOf("the great manga")))
		assertFalse(statusTitleMatches("Manga", listOf("Manga Plus")))
		assertEquals(2, statusTitleMatchRank("Naruto", "NARUTO", listOf("Naruto Pilot", "Naruto")))
		assertEquals(1, statusTitleMatchRank("Naruto", "Naruto Pilot", listOf("NARUTO")))
	}

	@Test
	fun statusRefreshSkipsManualOverridesAndApiConfirmedTerminalStatuses() {
		val now = 41L * 24 * 60 * 60 * 1000

		assertFalse(isStatusRefreshDue("ONGOING", STATUS_SOURCE_MANUAL, null, now))
		assertFalse(isStatusRefreshDue("FINISHED", STATUS_SOURCE_MANGABAKA, now, now))
		assertFalse(isStatusRefreshDue("PAUSED", STATUS_SOURCE_MANGAUPDATES, now, now))
		assertFalse(isStatusRefreshDue("ABANDONED", STATUS_SOURCE_MANGABAKA, now, now))
	}

	@Test
	fun terminalStatusRefreshesWhenANewChapterAppears() {
		val now = 41L * 24 * 60 * 60 * 1000

		assertFalse(isStatusRefreshDue("FINISHED", STATUS_SOURCE_MANGABAKA, now, now))
		assertTrue(
			isStatusRefreshDue(
				"FINISHED",
				STATUS_SOURCE_MANGABAKA,
				now,
				now,
				newChapterAppearedSinceLastStatusCheck = true,
			),
		)
		assertTrue(
			isStatusRefreshDue(
				"PAUSED",
				STATUS_SOURCE_MANGAUPDATES,
				now,
				now,
				newChapterAppearedSinceLastStatusCheck = true,
			),
		)
		assertFalse(
			isStatusRefreshDue(
				"FINISHED",
				STATUS_SOURCE_MANUAL,
				now,
				now,
				newChapterAppearedSinceLastStatusCheck = true,
			),
		)
	}

	@Test
	fun scraperTerminalStatusCanBeEnrichedAndOtherStatusesUseFortyDayFreshness() {
		val now = 41L * 24 * 60 * 60 * 1000

		assertTrue(isStatusRefreshDue("ONGOING", null, 0L, now))
		assertTrue(isStatusRefreshDue("UPCOMING", null, 0L, now))
		assertTrue(isStatusRefreshDue("RESTRICTED", null, 0L, now))
		assertTrue(isStatusRefreshDue(null, null, 0L, now))
		assertTrue(isStatusRefreshDue("FINISHED", null, null, now))
		assertFalse(isStatusRefreshDue("ONGOING", null, now, now))
		assertFalse(isStatusRefreshDue("ONGOING", null, now - 1L, now))
	}
}
