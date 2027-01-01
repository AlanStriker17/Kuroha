package org.koitharu.kotatsu.details.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.model.UnknownMangaSource
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaState

class DetailsEmissionTest {

	@Test
	fun keepsLoadedDetailsWithoutChaptersSoEnrichedStatusCanReachUi() {
		val sourceManga = Manga(
			id = 101L,
			title = "Chapterless title",
			altTitles = emptySet(),
			url = "/source/101",
			publicUrl = "https://example.com/source/101",
			rating = -1f,
			contentRating = null,
			coverUrl = null,
			tags = emptySet(),
			state = MangaState.ONGOING,
			authors = emptySet(),
			source = UnknownMangaSource,
		)

		assertFalse(shouldEmitDetails(MangaDetails(sourceManga)))
		assertTrue(
			shouldEmitDetails(
				MangaDetails(
					manga = sourceManga.copy(state = MangaState.PAUSED),
					localManga = null,
					override = null,
					description = null,
					isLoaded = true,
				),
			),
		)
	}
}
