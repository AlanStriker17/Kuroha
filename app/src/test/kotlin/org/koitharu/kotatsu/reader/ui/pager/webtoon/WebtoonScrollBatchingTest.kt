package org.koitharu.kotatsu.reader.ui.pager.webtoon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebtoonScrollBatchingTest {

	@Test
	fun repeatedRepinRequestsStayOneBatch() {
		val batch = PendingBatch<String>()
		assertTrue(batch.add("a"))
		assertTrue(batch.add("b"))
		assertTrue(batch.add("c"))
		assertTrue(batch.isScheduled())
		assertEquals(3, batch.size)
		assertEquals(listOf("a", "b", "c"), batch.drain())
		assertFalse(batch.isScheduled())
		assertTrue(batch.isEmpty())
	}

	@Test
	fun resizeShiftsFromSeveralPagesAreSummedIntoOneCorrection() {
		val shifts = PendingShiftBatch<String>()
		assertTrue(shifts.add("a", 100))
		assertTrue(shifts.add("b", -40))
		assertTrue(shifts.isScheduled())
		assertEquals(2, shifts.size)
		assertEquals(60, shifts.drainTotal())
		assertFalse(shifts.isScheduled())
		assertEquals(0, shifts.size)
	}

	@Test
	fun removingAPageRemovesItsShift() {
		val shifts = PendingShiftBatch<String>()
		shifts.add("a", 100)
		shifts.add("b", -40)
		shifts.remove("a")
		assertEquals(-40, shifts.drainTotal())
	}

	@Test
	fun zeroShiftDoesNotSchedule() {
		val shifts = PendingShiftBatch<String>()
		assertFalse(shifts.add("a", 0))
		assertFalse(shifts.isScheduled())
		assertEquals(0, shifts.size)
	}

	@Test
	fun netZeroShiftStillRepresentsOneCorrection() {
		val shifts = PendingShiftBatch<String>()
		shifts.add("a", 50)
		shifts.add("b", -50)
		assertTrue(shifts.isScheduled())
		assertEquals(0, shifts.drainTotal())
	}

	@Test
	fun correctionTargetReturnsNullWhenAlreadyCorrect() {
		assertNull(webtoonScrollCorrectionTarget(0, 200, 200, 500, 0))
	}

	@Test
	fun pageBelowTopCorrectsToZero() {
		assertEquals(0, webtoonScrollCorrectionTarget(10, 300, 200, 500, 50))
	}

	@Test
	fun pageAboveBottomCorrectsToRange() {
		assertEquals(500, webtoonScrollCorrectionTarget(-100, 100, 200, 500, 50))
	}

	@Test
	fun onScreenPageClampsCurrentScroll() {
		assertEquals(500, webtoonScrollCorrectionTarget(0, 200, 200, 500, 700))
	}
}
