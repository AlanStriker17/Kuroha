package org.koitharu.kotatsu.alternatives.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaSource

class ChapterMigrationMatcherTest {

	private fun chapter(
		id: Long = 0,
		title: String? = null,
		number: Float = 1f,
		volume: Int = 1,
		scanlator: String? = null,
		uploadDate: Long = 0,
	): MangaChapter = MangaChapter(
		id = id,
		title = title,
		number = number,
		volume = volume,
		url = "/$id",
		scanlator = scanlator,
		uploadDate = uploadDate,
		branch = scanlator,
		source = MangaSource("src"),
	)

	private val matcher = ChapterMigrationMatcher()

	@Test
	fun numberedMatchByVolumeAndNumber() {
		val old = chapter(id = 1, number = 5f, volume = 1, scanlator = "A")
		val candidates = listOf(
			chapter(id = 10, number = 3f, volume = 1, scanlator = "B"),
			chapter(id = 11, number = 5f, volume = 1, scanlator = "C"),
		)
		assertEquals(11L, matcher.match(old, candidates, oldCount = 2)?.id)
	}

	@Test
	fun unnumberedSpecialMatchedByNormalizedTitle() {
		val old = chapter(id = 1, number = 0f, title = "Special Chapter", scanlator = "A")
		val candidates = listOf(
			chapter(id = 10, number = 1f, volume = 1, title = "Prologue", scanlator = "A"),
			chapter(id = 11, number = 2f, volume = 1, title = "Special", scanlator = "B"),
		)
		assertEquals(11L, matcher.match(old, candidates, oldCount = 2)?.id)
	}

	@Test
	fun oneShotMatchesSingleChapter() {
		val old = chapter(id = 1, number = 0f, title = "One Shot", scanlator = "A")
		val candidates = listOf(chapter(id = 10, number = 0f, title = "Completely Different", scanlator = "Z"))
		assertEquals(10L, matcher.match(old, candidates, oldCount = 1)?.id)
	}

	@Test
	fun duplicateNumbersPreferMatchingScanlator() {
		val old = chapter(id = 1, number = 5f, volume = 1, scanlator = "GroupA", uploadDate = 1000)
		val candidates = listOf(
			chapter(id = 10, number = 5f, volume = 1, scanlator = "GroupB", uploadDate = 2000),
			chapter(id = 11, number = 5f, volume = 1, scanlator = "GroupA", uploadDate = 3000),
		)
		assertEquals(11L, matcher.match(old, candidates, oldCount = 2)?.id)
	}

	@Test
	fun tieBreaksByClosestUploadDateWhenScanlatorDoesNotMatch() {
		val old = chapter(id = 1, number = 5f, volume = 1, scanlator = "GroupA", uploadDate = 1000)
		val candidates = listOf(
			chapter(id = 10, number = 5f, volume = 1, scanlator = "GroupB", uploadDate = 1100),
			chapter(id = 11, number = 5f, volume = 1, scanlator = "GroupC", uploadDate = 1050),
		)
		assertEquals(11L, matcher.match(old, candidates, oldCount = 2)?.id)
	}

	@Test
	fun twoUnnumberedSpecialsMapToDifferentChapters() {
		val oldA = chapter(id = 1, number = 0f, title = "Special One", scanlator = "A")
		val oldB = chapter(id = 2, number = 0f, title = "Special Two", scanlator = "A")
		val candidates = listOf(
			chapter(id = 10, number = 0f, title = "Special One", scanlator = "A"),
			chapter(id = 11, number = 0f, title = "Special Two", scanlator = "A"),
		)
		assertEquals(10L, matcher.match(oldA, candidates, oldCount = 2)?.id)
		assertEquals(11L, matcher.match(oldB, candidates, oldCount = 2)?.id)
	}

	@Test
	fun emptyNormalizedTitleReturnsNull() {
		val old = chapter(id = 1, number = 0f, title = "Chapter", scanlator = "A")
		val candidates = listOf(
			chapter(id = 10, number = 1f, volume = 1, title = "Prologue", scanlator = "A"),
		)
		assertNull(matcher.match(old, candidates, oldCount = 1))
	}

	@Test
	fun noMatchReturnsNull() {
		val old = chapter(id = 1, number = 5f, volume = 1, scanlator = "A", title = "Alpha")
		val candidates = listOf(
			chapter(id = 10, number = 3f, volume = 1, title = "Beta", scanlator = "A"),
			chapter(id = 11, number = 4f, volume = 1, title = "Gamma", scanlator = "A"),
		)
		assertNull(matcher.match(old, candidates, oldCount = 2))
	}

	@Test
	fun dotBetweenDigitsIsPreserved() {
		val old = chapter(id = 1, number = 0f, title = "Chapter 5.5", scanlator = "A")
		val candidates = listOf(
			chapter(id = 10, number = 0f, title = "Chapter 55", scanlator = "A"),
			chapter(id = 11, number = 0f, title = "Chapter 5.5", scanlator = "B"),
		)
		assertEquals(11L, matcher.match(old, candidates, oldCount = 2)?.id)
	}

	@Test
	fun japaneseTitleMatchesItself() {
		val old = chapter(id = 1, number = 0f, title = "漫画 第1話", scanlator = "A")
		val candidates = listOf(chapter(id = 10, number = 0f, title = "漫画　第1話！", scanlator = "B"))
		assertEquals(10L, matcher.match(old, candidates, oldCount = 2)?.id)
	}
}
