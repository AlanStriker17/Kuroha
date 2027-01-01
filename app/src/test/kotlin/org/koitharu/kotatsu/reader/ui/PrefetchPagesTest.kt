package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PrefetchPagesTest {

	@Test
	fun singlePagePrefetchesBothDirections() {
		val pages = List(20) { it }

		val result = prefetchPages(pages, lowerPos = 10, upperPos = 10, limit = 6)

		assertEquals((4..9).toList(), result.take(6))
		assertEquals((11..16).toList(), result.takeLast(6))
		assertEquals(12, result.size)
	}

	@Test
	fun spreadPagePrefetchesBothSides() {
		val pages = List(30) { it }

		val result = prefetchPages(pages, lowerPos = 10, upperPos = 11, limit = 6)

		assertEquals((4..9).toList(), result.take(6))
		assertEquals((12..17).toList(), result.takeLast(6))
	}

	@Test
	fun meteredWindowStillCoversBothDirections() {
		val pages = List(20) { it }

		val result = prefetchPages(pages, lowerPos = 10, upperPos = 10, limit = 2)

		assertEquals((8..9).toList(), result.take(2))
		assertEquals((11..12).toList(), result.takeLast(2))
	}

	@Test
	fun startOfChapterOnlyPrefetchesForward() {
		val pages = List(20) { it }

		val result = prefetchPages(pages, lowerPos = 0, upperPos = 0, limit = 6)

		assertEquals((1..6).toList(), result)
	}

	@Test
	fun endOfChapterOnlyPrefetchesBackward() {
		val pages = List(20) { it }

		val result = prefetchPages(pages, lowerPos = 19, upperPos = 19, limit = 6)

		assertEquals((13..18).toList(), result)
	}
}