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
}
