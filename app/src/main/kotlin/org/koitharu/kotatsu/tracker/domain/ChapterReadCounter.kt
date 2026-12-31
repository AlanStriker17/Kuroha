package org.koitharu.kotatsu.tracker.domain

import org.koitharu.kotatsu.parsers.model.MangaChapter

data class StoredChapter(
	val chapterId: Long,
	val index: Int,
	val name: String = "",
)

data class UnreadChapterLog(
	val id: Long,
	val chapterIds: List<Long>,
	val chapterNames: List<String> = emptyList(),
)

data class ConsumedChapters(
	val consumed: Int,
	val readLogIds: List<Long>,
)

data class LogConsumption(
	val consumed: Int,
	val newCounter: Int,
)

fun computeLogConsumption(currentCounter: Int, logSize: Int, otherUnread: Int): LogConsumption {
	val consumed = logSize.coerceAtMost(maxOf(0, currentCounter - otherUnread))
	return LogConsumption(consumed, (currentCounter - consumed).coerceAtLeast(0))
}

fun computeConsumedChapters(
	chapters: List<StoredChapter>,
	logs: List<UnreadChapterLog>,
	readIndex: Int,
): ConsumedChapters {
	var consumed = 0
	val readLogIds = mutableListOf<Long>()
	for (log in logs) {
		val indices = resolveLogIndices(chapters, log) ?: continue
		consumed += indices.count { it <= readIndex }
		if (indices.all { it <= readIndex }) {
			readLogIds += log.id
		}
	}
	return ConsumedChapters(consumed, readLogIds)
}

fun resolveLogIndices(
	chapters: List<StoredChapter>,
	log: UnreadChapterLog,
): List<Int>? {
	if (log.chapterIds.isNotEmpty()) {
		val indexById = chapters.associateBy { it.chapterId }
		val indices = ArrayList<Int>(log.chapterIds.size)
		val seen = HashSet<Long>()
		for (id in log.chapterIds) {
			if (!seen.add(id)) continue
			val index = indexById[id]?.index ?: return null
			indices += index
		}
		return indices
	}
	if (log.chapterNames.isEmpty()) return null
	val indicesByName = chapters.groupBy { it.name }.mapValues { (_, entries) -> entries.map { it.index } }
	val indices = ArrayList<Int>(log.chapterNames.size)
	for (name in log.chapterNames) {
		if (name.isBlank()) return null
		val matches = indicesByName[name] ?: return null
		if (matches.size != 1) return null
		indices += matches.single()
	}
	if (indices.size != log.chapterNames.size) return null
	if (indices.toSet().size != indices.size) return null
	return indices
}

fun formatChapterIds(chapterIds: Iterable<Long>): String =
	chapterIds.joinToString("\n") { it.toString() }

fun formatChapterIds(chapters: List<MangaChapter>): String =
	formatChapterIds(chapters.map { it.id })
