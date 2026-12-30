package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrySublistTest {

	@Test
	fun emptyListReturnsEmpty() {
		assertTrue(emptyList<Int>().trySublist(0, 0).isEmpty())
		assertTrue(emptyList<Int>().trySublist(-5, 5).isEmpty())
		assertTrue(emptyList<Int>().trySublist(3, 9).isEmpty())
	}

	@Test
	fun negativeStartClampsToZero() {
		assertEquals(listOf(1, 2), listOf(1, 2, 3).trySublist(-1, 3))
		assertEquals(listOf(1), listOf(1, 2, 3).trySublist(-100, 1))
	}

	@Test
	fun startPastLastIndexReturnsEmpty() {
		assertTrue(listOf(1, 2, 3).trySublist(3, 5).isEmpty())
		assertTrue(listOf(1, 2, 3).trySublist(100, 200).isEmpty())
	}

	@Test
	fun normalRangeReturnsSubList() {
		assertEquals(listOf(2, 3, 4), listOf(1, 2, 3, 4, 5).trySublist(1, 4))
		assertEquals(listOf(1, 2), listOf(1, 2, 3, 4, 5).trySublist(0, 2))
		assertEquals(listOf(3), listOf(1, 2, 3, 4, 5).trySublist(2, 3))
	}
}