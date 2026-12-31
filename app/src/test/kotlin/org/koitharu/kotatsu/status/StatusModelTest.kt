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
		assertEquals(MangaState.FINISHED, parseMangaState("Complete"))
		assertEquals(MangaState.PAUSED, parseMangaState("On Hiatus"))
		assertEquals(MangaState.ABANDONED, parseMangaState("Cancelled"))
		assertEquals(MangaState.UPCOMING, parseMangaState("Not Yet Published"))
		assertNull(parseMangaState("Unknown"))
	}

	@Test
	fun titleMatchingIgnoresPunctuationButDoesNotGuessPartialMatches() {
		assertTrue(statusTitleMatches("The Great-Manga!", listOf("the great manga")))
		assertFalse(statusTitleMatches("Manga", listOf("Manga Plus")))
	}

	@Test
	fun statusRefreshSkipsManualOverridesAndTerminalStatuses() {
		val now = 31L * 24 * 60 * 60 * 1000

		assertFalse(isStatusRefreshDue("ONGOING", STATUS_SOURCE_MANUAL, null, now))
		assertFalse(isStatusRefreshDue("FINISHED", null, null, now))
		assertFalse(isStatusRefreshDue("PAUSED", null, null, now))
		assertFalse(isStatusRefreshDue("ABANDONED", null, null, now))
	}

	@Test
	fun terminalStatusRefreshesWhenANewChapterAppears() {
		val now = 31L * 24 * 60 * 60 * 1000

		assertTrue(isStatusRefreshDue("FINISHED", null, now, now, newChapterAppearedSinceLastStatusCheck = true))
		assertTrue(isStatusRefreshDue("PAUSED", null, now, now, newChapterAppearedSinceLastStatusCheck = true))
		assertTrue(isStatusRefreshDue("ABANDONED", null, now, now, newChapterAppearedSinceLastStatusCheck = true))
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
	fun statusRefreshUsesThirtyDayFreshnessForNonterminalStatuses() {
		val now = 31L * 24 * 60 * 60 * 1000

		assertTrue(isStatusRefreshDue("ONGOING", null, 0L, now))
		assertTrue(isStatusRefreshDue("UPCOMING", null, 0L, now))
		assertTrue(isStatusRefreshDue("RESTRICTED", null, 0L, now))
		assertTrue(isStatusRefreshDue(null, null, 0L, now))
		assertFalse(isStatusRefreshDue("ONGOING", null, now, now))
	}
}
