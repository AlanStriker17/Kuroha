package org.koitharu.kotatsu.status

import org.koitharu.kotatsu.parsers.model.MangaState
import java.time.Duration
import java.util.Locale

internal const val STATUS_SOURCE_MANUAL = "manual"
internal const val STATUS_SOURCE_MANGABAKA = "mangabaka"
internal const val STATUS_SOURCE_MANGAUPDATES = "mangaupdates"
private val API_STATUS_SOURCES = setOf(STATUS_SOURCE_MANGABAKA, STATUS_SOURCE_MANGAUPDATES)

internal fun isTerminalStatus(state: String?): Boolean = when (state) {
	MangaState.FINISHED.name,
	MangaState.PAUSED.name,
	MangaState.ABANDONED.name,
	-> true

	else -> false
}

internal fun isStatusRefreshDue(
	state: String?,
	statusSource: String?,
	lastStatusCheck: Long?,
	now: Long,
	newChapterAppearedSinceLastStatusCheck: Boolean = false,
): Boolean {
	if (statusSource == STATUS_SOURCE_MANUAL) return false
	if (isTerminalStatus(state) && statusSource in API_STATUS_SOURCES) {
		return newChapterAppearedSinceLastStatusCheck
	}
	return lastStatusCheck == null || now - lastStatusCheck >= Duration.ofDays(40).toMillis()
}

data class StatusModel(
	val externalId: String,
	val externalSource: String,
	val state: MangaState,
	val titles: List<String> = emptyList(),
	val links: List<String> = emptyList(),
)

internal fun parseMangaState(value: String?): MangaState? {
	return when (value?.trim()?.lowercase(Locale.ROOT)?.replace('-', '_')?.replace(' ', '_')) {
		"ongoing", "publishing", "releasing", "current", "active", "in_progress" -> MangaState.ONGOING
		"complete", "completed", "finished", "end", "publishing_finished" -> MangaState.FINISHED
		"hiatus", "paused", "on_hold", "on_hiatus", "onhiatus" -> MangaState.PAUSED
		"cancelled", "canceled", "abandoned", "discontinued" -> MangaState.ABANDONED
		"upcoming", "not_yet_published", "not_started" -> MangaState.UPCOMING
		else -> null
	}
}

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
