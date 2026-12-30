package org.koitharu.kotatsu.tracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterReadCounterTest {
	@Test
	fun duplicateTitlesDoNotMiscount() {
		val chapters = listOf(
			StoredChapter(1L, 0),
			StoredChapter(2L, 1),
		)
		val logs = listOf(UnreadChapterLog(10L, listOf(1L, 2L)))
		val result = computeConsumedChapters(chapters, logs, 1)
		assertEquals(2, result.consumed)
		assertEquals(listOf(10L), result.readLogIds)
	}

	@Test
	fun renumberedChaptersMatchById() {
		val chapters = listOf(
			StoredChapter(1L, 5),
			StoredChapter(2L, 6),
		)
		val logs = listOf(UnreadChapterLog(11L, listOf(1L, 2L)))
		val result = computeConsumedChapters(chapters, logs, 5)
		assertEquals(1, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun noMatchDoesNotSkipOrMiscountOtherLog() {
		val chapters = listOf(StoredChapter(1L, 0))
		val logs = listOf(
			UnreadChapterLog(12L, listOf(999L)),
			UnreadChapterLog(13L, listOf(1L)),
		)
		val result = computeConsumedChapters(chapters, logs, 0)
		assertEquals(1, result.consumed)
		assertEquals(listOf(13L), result.readLogIds)
	}

	@Test
	fun openingChapter91Of91To100CountsTenToNine() {
		val chapters = (91..100).map { StoredChapter(it.toLong(), it - 91) }
		val logs = listOf(UnreadChapterLog(14L, (91..100).map { it.toLong() }))
		val result = computeConsumedChapters(chapters, logs, 0)
		assertEquals(1, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun openingChapter95CountsFive() {
		val chapters = (91..100).map { StoredChapter(it.toLong(), it - 91) }
		val logs = listOf(UnreadChapterLog(15L, (91..100).map { it.toLong() }))
		val result = computeConsumedChapters(chapters, logs, 4)
		assertEquals(5, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun openingLastChapterMarksLogRead() {
		val chapters = (91..100).map { StoredChapter(it.toLong(), it - 91) }
		val logs = listOf(UnreadChapterLog(16L, (91..100).map { it.toLong() }))
		val result = computeConsumedChapters(chapters, logs, 9)
		assertEquals(10, result.consumed)
		assertEquals(listOf(16L), result.readLogIds)
	}

	@Test
	fun repeatedOpenDoesNotDoubleCount() {
		val chapters = (91..100).map { StoredChapter(it.toLong(), it - 91) }
		val logs = emptyList<UnreadChapterLog>()
		val result = computeConsumedChapters(chapters, logs, 9)
		assertEquals(0, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}
}
