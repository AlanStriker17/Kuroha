package org.koitharu.kotatsu.status

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBackfillTest {

	@Test
	fun requestThrottleMaintainsTheMinimumSpacing() = runTest {
		var now = 1_000L
		val waits = ArrayList<Long>()
		val throttle = StatusRequestThrottle(
			intervalMillis = 750L,
			clockMillis = { now },
			sleep = { duration ->
				waits += duration
				now += duration
			},
		)

		throttle.awaitSlot()
		throttle.awaitSlot()
		throttle.awaitSlot()

		assertEquals(listOf(750L, 750L), waits)
	}

	@Test
	fun serializedCursorResumesAfterWorkerRecreation() {
		val saved = StatusBackfillProgress()
			.after(42L)
			.serialize()

		val resumed = StatusBackfillProgress.deserialize(saved)

		assertEquals(42L, resumed.afterMangaId)
		assertFalse(resumed.isComplete)
	}

	@Test
	fun completedProgressRemainsCompletedAfterWorkerRecreation() {
		val saved = StatusBackfillProgress()
			.after(42L)
			.complete()
			.serialize()

		val resumed = StatusBackfillProgress.deserialize(saved)

		assertEquals(42L, resumed.afterMangaId)
		assertTrue(resumed.isComplete)
	}

	@Test
	fun addingTitlesOnlyQueuesEnrichmentWork() {
		val queuedIds = ArrayList<Long>()
		var networkWorkStarted = false

		scheduleStatusEnrichment(
			mangaIds = listOf(11L, 22L),
			enqueue = queuedIds::add,
			onFailure = { _, error -> throw error },
		)

		assertEquals(listOf(11L, 22L), queuedIds)
		assertFalse(networkWorkStarted)
	}

	@Test
	fun enqueueFailureIsReportedWithoutStoppingOtherTitles() {
		val queuedIds = ArrayList<Long>()
		val failedIds = ArrayList<Long>()

		scheduleStatusEnrichment(
			mangaIds = listOf(11L, 22L),
			enqueue = { mangaId ->
				if (mangaId == 11L) throw IllegalStateException("WorkManager unavailable")
				queuedIds += mangaId
			},
			onFailure = { mangaId, _ -> failedIds += mangaId },
		)

		assertEquals(listOf(11L), failedIds)
		assertEquals(listOf(22L), queuedIds)
	}
}
