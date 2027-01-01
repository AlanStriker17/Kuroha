package org.koitharu.kotatsu.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class StatusModelTest {

	@Test
	fun mapsExternalPublicationStatuses() {
		assertEquals(PublicationStatus.ONGOING, PublicationStatus.fromMangaBaka("releasing"))
		assertEquals(PublicationStatus.ON_HIATUS, PublicationStatus.fromMangaBaka("hiatus"))
		assertEquals(PublicationStatus.COMPLETED, PublicationStatus.fromMangaBaka("completed"))
		assertEquals(PublicationStatus.CANCELLED, PublicationStatus.fromMangaBaka("cancelled"))
		assertEquals(PublicationStatus.ONGOING, PublicationStatus.fromMangaBaka("ongoing"))
		assertNull(PublicationStatus.fromMangaBaka("upcoming"))
		assertNull(PublicationStatus.fromMangaBaka(null))
		assertEquals(PublicationStatus.ONGOING, PublicationStatus.fromApi("ongoing"))
		assertEquals(PublicationStatus.COMPLETED, PublicationStatus.fromApi("finished"))
		assertNull(PublicationStatus.fromApi(null))
		assertNull(PublicationStatus.fromApi("Unknown"))
		assertNull(PublicationStatus.fromApi("upcoming"))
	}

	@Test
	fun titleMatchingUsesNormalizedPrimaryThenAlternativeTitleAndRejectsNonMatches() {
		assertEquals(2, statusTitleMatchRank("NARU-TO!", "Naruto", listOf("ナルト")))
		assertEquals(1, statusTitleMatchRank("ナルト", "Naruto", listOf("ナルト")))
		assertEquals(0, statusTitleMatchRank("Narutoo", "Naruto", listOf("ナルト")))
		assertEquals(0, statusTitleMatchRank("", "", listOf("")))
		assertFalse(statusTitleMatches("", listOf("")))
	}

	@Test
	fun titleMatchingIgnoresPunctuationButDoesNotGuessPartialMatches() {
		assertTrue(statusTitleMatches("The Great-Manga!", listOf("the great manga")))
		assertFalse(statusTitleMatches("Manga", listOf("Manga Plus")))
		assertEquals(2, statusTitleMatchRank("Naruto", "NARUTO", listOf("Naruto Pilot", "Naruto")))
		assertEquals(1, statusTitleMatchRank("Naruto", "Naruto Pilot", listOf("NARUTO")))
	}

	@Test
	fun duplicateCandidatesUseExternalIdBeforeCreatorAndYear() {
		val matchingExternalId = StatusCandidate(
			id = "588840",
			externalIds = mapOf("MAL" to setOf("123")),
			creators = setOf("Other Author"),
			year = 2026,
		)
		val matchingCreator = StatusCandidate(
			id = "203819",
			creators = setOf("CarroToon"),
			year = 2024,
		)

		val selection = selectStatusCandidate(
			listOf(matchingExternalId, matchingCreator),
			StatusMatchEvidence(
				externalIds = mapOf("MAL" to setOf("123")),
				creators = setOf("CarroToon"),
				year = 2024,
			),
		)

		assertEquals("588840", selection?.candidate?.id)
		assertEquals(StatusMatchSignal.EXTERNAL_ID, selection?.signal)
	}

	@Test
	fun duplicateCandidatesUseCreatorBeforeYearAndYearAsLastResort() {
		val hiatus = StatusCandidate("588840", creators = setOf("CarroToon"), year = 2026)
		val releasing = StatusCandidate("203819", creators = setOf("Baek Deok-Soo"), year = 2024)

		val byCreator = selectStatusCandidate(
			listOf(hiatus, releasing),
			StatusMatchEvidence(creators = setOf("CarroToon"), year = 2024),
		)
		assertEquals("588840", byCreator?.candidate?.id)
		assertEquals(StatusMatchSignal.CREATOR, byCreator?.signal)

		val byYear = selectStatusCandidate(
			listOf(hiatus, releasing),
			StatusMatchEvidence(year = 2024),
		)
		assertEquals("203819", byYear?.candidate?.id)
		assertEquals(StatusMatchSignal.YEAR, byYear?.signal)
	}

	@Test
	fun duplicateCandidatesWithoutDistinguishingEvidenceFailClosed() {
		val candidates = listOf(
			StatusCandidate("588840", creators = setOf("CarroToon"), year = 2026),
			StatusCandidate("203819", creators = setOf("Baek Deok-Soo"), year = 2024),
		)

		assertNull(selectStatusCandidate(candidates, StatusMatchEvidence()))
	}

	@Test
	fun statusRefreshSkipsManualOverridesAndApiConfirmedTerminalStatuses() {
		val now = 41L * 24 * 60 * 60 * 1000

		assertFalse(isStatusRefreshDue(PublicationStatus.ONGOING, STATUS_SOURCE_MANUAL, null, now))
		assertFalse(shouldAttemptStatusEnrichment(STATUS_SOURCE_MANUAL, force = true, isRefreshDue = true))
		assertFalse(shouldAttemptStatusEnrichment(STATUS_SOURCE_MANUAL, force = false, isRefreshDue = true))
		assertTrue(shouldAttemptStatusEnrichment(null, force = true, isRefreshDue = false))
		assertFalse(isStatusRefreshDue(PublicationStatus.COMPLETED, STATUS_SOURCE_MANGABAKA, now, now))
		assertFalse(isStatusRefreshDue(PublicationStatus.ON_HIATUS, STATUS_SOURCE_MANGAUPDATES, now, now))
		assertFalse(isStatusRefreshDue(PublicationStatus.CANCELLED, STATUS_SOURCE_MANGABAKA, now, now))
	}

	@Test
	fun onlyTransientStatusErrorsAreRetriedByTheWorker() {
		assertTrue(shouldRetryStatusEnrichment(StatusHttpException(429, retryable = true)))
		assertFalse(shouldRetryStatusEnrichment(StatusHttpException(404, retryable = false)))
		assertTrue(shouldRetryStatusEnrichment(IOException("timeout")))
	}

	@Test
	fun terminalStatusRefreshesWhenANewChapterAppears() {
		val now = 41L * 24 * 60 * 60 * 1000

		assertFalse(isStatusRefreshDue(PublicationStatus.COMPLETED, STATUS_SOURCE_MANGABAKA, now, now))
		assertTrue(
			isStatusRefreshDue(
				PublicationStatus.COMPLETED,
				STATUS_SOURCE_MANGABAKA,
				now,
				now,
				newChapterAppearedSinceLastStatusCheck = true,
			),
		)
		assertTrue(
			isStatusRefreshDue(
				PublicationStatus.ON_HIATUS,
				STATUS_SOURCE_MANGAUPDATES,
				now,
				now,
				newChapterAppearedSinceLastStatusCheck = true,
			),
		)
		assertFalse(
			isStatusRefreshDue(
				PublicationStatus.COMPLETED,
				STATUS_SOURCE_MANUAL,
				now,
				now,
				newChapterAppearedSinceLastStatusCheck = true,
			),
		)
	}

	@Test
	fun scraperTerminalStatusCanBeEnrichedAndOtherStatusesUseFortyDayFreshness() {
		val now = 41L * 24 * 60 * 60 * 1000

		assertTrue(isStatusRefreshDue(PublicationStatus.ONGOING, null, 0L, now))
		assertTrue(isStatusRefreshDue(PublicationStatus.ONGOING, null, 0L, now))
		assertTrue(isStatusRefreshDue(null, null, 0L, now))
		assertTrue(isStatusRefreshDue(PublicationStatus.COMPLETED, null, null, now))
		assertFalse(isStatusRefreshDue(PublicationStatus.ONGOING, null, now, now))
		assertFalse(isStatusRefreshDue(PublicationStatus.ONGOING, null, now - 1L, now))
	}

	@Test
	fun completedPublicationStatusWinsConflict() {
		assertEquals(
			PublicationStatus.COMPLETED,
			mergePublicationStatus(PublicationStatus.ONGOING, PublicationStatus.COMPLETED),
		)
		assertEquals(
			PublicationStatus.COMPLETED,
			mergePublicationStatus(PublicationStatus.COMPLETED, PublicationStatus.ON_HIATUS),
		)
		assertEquals(
			PublicationStatus.ON_HIATUS,
			mergePublicationStatus(null, PublicationStatus.ON_HIATUS),
		)
		assertEquals(
			PublicationStatus.ONGOING,
			mergePublicationStatus(PublicationStatus.ONGOING, PublicationStatus.ON_HIATUS),
		)
	}
}
