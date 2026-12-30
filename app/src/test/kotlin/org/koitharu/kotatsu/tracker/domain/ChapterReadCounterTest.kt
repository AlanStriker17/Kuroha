package org.koitharu.kotatsu.tracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.core.model.TestMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

class ChapterReadCounterTest {

	private fun newChapters(start: Int = 91, end: Int = 100): List<StoredChapter> =
		(start..end).map { StoredChapter(it.toLong(), it - 1, it.toString()) }

	private fun newLog(id: Long, start: Int = 91, end: Int = 100): UnreadChapterLog =
		UnreadChapterLog(id, (start..end).map { it.toLong() })

	private fun newLogWithNames(id: Long, start: Int = 91, end: Int = 100): UnreadChapterLog =
		UnreadChapterLog(id, emptyList(), (start..end).map { it.toString() })

	private fun chapter(id: Long, title: String?): MangaChapter = MangaChapter(
		id = id,
		title = title,
		number = 1f,
		volume = 1,
		url = "/$id",
		scanlator = null,
		uploadDate = 0,
		branch = null,
		source = TestMangaSource,
	)

	@Test
	fun `opening chapter 91 of new 91-100 consumes one and leaves the log unread`() {
		val chapters = newChapters()
		val logs = listOf(newLog(1L))

		val result = computeConsumedChapters(chapters, logs, 90)

		assertEquals(1, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
		assertEquals(9, (10 - result.consumed).coerceAtLeast(0))
	}

	@Test
	fun `opening chapter 93 consumes three and leaves the log unread`() {
		val chapters = newChapters()
		val logs = listOf(newLog(1L))

		val result = computeConsumedChapters(chapters, logs, 92)

		assertEquals(3, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
		assertEquals(7, (10 - result.consumed).coerceAtLeast(0))
	}

	@Test
	fun `empty ids fall back to unique chapter names`() {
		val chapters = newChapters()
		val logs = listOf(newLogWithNames(1L))

		val result = computeConsumedChapters(chapters, logs, 90)

		assertEquals(1, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
		assertEquals(9, (10 - result.consumed).coerceAtLeast(0))
	}

	@Test
	fun `empty ids with duplicate chapter names consume nothing`() {
		val chapters = listOf(
			StoredChapter(1L, 90, "Duplicate"),
			StoredChapter(2L, 91, "Duplicate"),
			StoredChapter(3L, 92, "Other"),
		)
		val logs = listOf(UnreadChapterLog(1L, emptyList(), listOf("Duplicate", "Other")))

		val result = computeConsumedChapters(chapters, logs, 99)

		assertEquals(0, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun `empty ids with duplicate names in the log consume nothing`() {
		val chapters = listOf(
			StoredChapter(1L, 90, "A"),
			StoredChapter(2L, 91, "B"),
		)
		val logs = listOf(UnreadChapterLog(1L, emptyList(), listOf("A", "A")))

		val result = computeConsumedChapters(chapters, logs, 99)

		assertEquals(0, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun `empty ids with an unknown name consume nothing`() {
		val chapters = newChapters()
		val logs = listOf(UnreadChapterLog(1L, emptyList(), listOf("91", "Unknown")))

		val result = computeConsumedChapters(chapters, logs, 99)

		assertEquals(0, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun `all ids up to the read index consume everything and mark the log read`() {
		val chapters = newChapters()
		val logs = listOf(newLog(1L))

		val result = computeConsumedChapters(chapters, logs, 99)

		assertEquals(10, result.consumed)
		assertEquals(listOf(1L), result.readLogIds)
		assertEquals(0, (10 - result.consumed).coerceAtLeast(0))
	}

	@Test
	fun `empty log list changes nothing`() {
		val chapters = newChapters()

		val result = computeConsumedChapters(chapters, emptyList(), 99)

		assertEquals(0, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
		assertEquals(10, (10 - result.consumed).coerceAtLeast(0))
	}

	@Test
	fun `ids take precedence over names`() {
		val chapters = listOf(
			StoredChapter(91L, 90, "A"),
			StoredChapter(92L, 91, "B"),
		)
		val logs = listOf(UnreadChapterLog(1L, listOf(92L), listOf("A")))

		val before = computeConsumedChapters(chapters, logs, 90)
		assertEquals(0, before.consumed)
		assertEquals(emptyList<Long>(), before.readLogIds)

		val after = computeConsumedChapters(chapters, logs, 91)
		assertEquals(1, after.consumed)
		assertEquals(emptyList<Long>(), after.readLogIds)
	}

	@Test
	fun `ids with an unknown id skip the whole log`() {
		val chapters = newChapters()
		val logs = listOf(UnreadChapterLog(1L, listOf(999L), listOf("91")))

		val result = computeConsumedChapters(chapters, logs, 99)

		assertEquals(0, result.consumed)
		assertEquals(emptyList<Long>(), result.readLogIds)
	}

	@Test
	fun `id formatter preserves order and uses newline separators`() {
		assertEquals("91\n92\n100", formatChapterIds(listOf(91L, 92L, 100L)))
		assertEquals("", formatChapterIds(emptyList<Long>()))
	}

	@Test
	fun `chapter id formatter preserves order and uses newline separators`() {
		val chapters = listOf(chapter(91L, "91"), chapter(92L, "92"), chapter(100L, "100"))

		assertEquals("91\n92\n100", formatChapterIds(chapters))
	}

	@Test
	fun `log consumption cannot zero the counter while other unread logs remain`() {
		val consumption = computeLogConsumption(10, 100, 5)

		assertEquals(5, consumption.consumed)
		assertEquals(5, consumption.newCounter)
	}

	@Test
	fun `log consumption uses the log size when it fits`() {
		val consumption = computeLogConsumption(10, 3, 0)

		assertEquals(3, consumption.consumed)
		assertEquals(7, consumption.newCounter)
	}

	@Test
	fun `log consumption floors at zero when the log covers the counter`() {
		val consumption = computeLogConsumption(1, 3, 0)

		assertEquals(1, consumption.consumed)
		assertEquals(0, consumption.newCounter)
	}

	@Test
	fun `log consumption with no counter left consumes nothing`() {
		val consumption = computeLogConsumption(0, 3, 0)

		assertEquals(0, consumption.consumed)
		assertEquals(0, consumption.newCounter)
	}

	@Test
	fun `resolver never marks a partially consumed log read`() {
		val chapters = newChapters()
		val logs = listOf(newLog(1L))

		val result = computeConsumedChapters(chapters, logs, 95)

		assertEquals(5, result.consumed)
		assertTrue(result.readLogIds.isEmpty())
	}
}