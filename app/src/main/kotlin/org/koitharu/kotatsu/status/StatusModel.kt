package org.koitharu.kotatsu.status

import java.time.Duration
import java.util.Locale

internal const val STATUS_SOURCE_MANUAL = "manual"
internal const val STATUS_SOURCE_MANGABAKA = "mangabaka"
internal const val STATUS_SOURCE_MANGAUPDATES = "mangaupdates"
private val API_STATUS_SOURCES = setOf(STATUS_SOURCE_MANGABAKA, STATUS_SOURCE_MANGAUPDATES)

internal fun isPublicationTerminal(status: PublicationStatus?): Boolean =
	status == PublicationStatus.COMPLETED ||
		status == PublicationStatus.CANCELLED ||
		status == PublicationStatus.ON_HIATUS

internal fun mergePublicationStatus(
	existing: PublicationStatus?,
	incoming: PublicationStatus?,
): PublicationStatus? = when {
	existing == PublicationStatus.COMPLETED || incoming == PublicationStatus.COMPLETED -> PublicationStatus.COMPLETED
	existing != null -> existing
	else -> incoming
}

internal fun isStatusRefreshDue(
	publicationStatus: PublicationStatus?,
	statusSource: String?,
	lastStatusCheck: Long?,
	now: Long,
	newChapterAppearedSinceLastStatusCheck: Boolean = false,
): Boolean {
	if (statusSource == STATUS_SOURCE_MANUAL) return false
	if (isPublicationTerminal(publicationStatus) && statusSource in API_STATUS_SOURCES) {
		return newChapterAppearedSinceLastStatusCheck
	}
	return lastStatusCheck == null || now - lastStatusCheck >= Duration.ofDays(40).toMillis()
}

internal fun shouldAttemptStatusEnrichment(
	statusSource: String?,
	force: Boolean,
	isRefreshDue: Boolean,
): Boolean = statusSource != STATUS_SOURCE_MANUAL && (force || isRefreshDue)

data class StatusModel(
	val externalId: String,
	val externalSource: String,
	val publicationStatus: PublicationStatus,
	val titles: List<String> = emptyList(),
	val links: List<String> = emptyList(),
)

internal data class StatusMatchEvidence(
	val externalIds: Map<String, Set<String>> = emptyMap(),
	val creators: Set<String> = emptySet(),
	val year: Int? = null,
)

internal data class StatusCandidate(
	val id: String,
	val externalIds: Map<String, Set<String>> = emptyMap(),
	val creators: Set<String> = emptySet(),
	val year: Int? = null,
)

internal enum class StatusMatchSignal {
	EXTERNAL_ID,
	CREATOR,
	YEAR,
}

internal data class StatusCandidateSelection(
	val candidate: StatusCandidate,
	val signal: StatusMatchSignal,
)

internal fun String.normalizedStatusTitle(): String =
	lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

internal fun statusTitleMatches(expected: String, candidates: Iterable<String>): Boolean {
	val normalizedExpected = expected.normalizedStatusTitle()
	return normalizedExpected.isNotEmpty() &&
		candidates.any { it.normalizedStatusTitle() == normalizedExpected }
}

internal fun statusTitleMatchRank(expected: String, primary: String?, alternatives: Iterable<String>): Int {
	if (primary != null && statusTitleMatches(expected, listOf(primary))) return 2
	if (statusTitleMatches(expected, alternatives)) return 1
	return 0
}

internal fun selectStatusCandidate(
	candidates: List<StatusCandidate>,
	evidence: StatusMatchEvidence,
): StatusCandidateSelection? {
	if (candidates.size < 2) return null

	val externalIdMatches = candidates.filter { candidate ->
		candidate.externalIds.any { (service, ids) ->
			ids.any { it in evidence.externalIds[service].orEmpty() }
		}
	}
	externalIdMatches.uniqueSelection(StatusMatchSignal.EXTERNAL_ID)?.let { return it }

	val normalizedCreators = evidence.creators.mapTo(HashSet(), String::normalizedStatusCreator)
	if (normalizedCreators.isNotEmpty()) {
		val creatorScores = candidates.associateWith { candidate ->
			candidate.creators.map(String::normalizedStatusCreator).toSet().count(normalizedCreators::contains)
		}
		val maxScore = creatorScores.values.maxOrNull() ?: 0
		if (maxScore > 0) {
			creatorScores.filterValues { it == maxScore }.keys.toList()
				.uniqueSelection(StatusMatchSignal.CREATOR)?.let { return it }
		}
	}

	evidence.year?.let { year ->
		candidates.filter { it.year == year }
			.uniqueSelection(StatusMatchSignal.YEAR)?.let { return it }
	}
	return null
}

private fun List<StatusCandidate>.uniqueSelection(signal: StatusMatchSignal): StatusCandidateSelection? =
	singleOrNull()?.let { StatusCandidateSelection(it, signal) }

private fun String.normalizedStatusCreator(): String =
	lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
