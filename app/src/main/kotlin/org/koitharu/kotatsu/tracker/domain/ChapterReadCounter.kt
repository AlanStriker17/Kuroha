package org.koitharu.kotatsu.tracker.domain

data class StoredChapter(val chapterId: Long, val index: Int)

data class UnreadChapterLog(val id: Long, val chapterIds: List<Long>)

data class ConsumedChapters(val consumed: Int, val readLogIds: List<Long>)

fun computeConsumedChapters(
	chapters: List<StoredChapter>,
	logs: List<UnreadChapterLog>,
	readIndex: Int,
): ConsumedChapters {
	val indexById = chapters.associate { it.chapterId to it.index }
	var consumed = 0
	val readLogIds = mutableListOf<Long>()
	for (log in logs) {
		if (log.chapterIds.isEmpty()) continue
		val indices = log.chapterIds.mapNotNull { indexById[it] }
		if (indices.isEmpty() || indices.size != log.chapterIds.size) continue
		consumed += indices.count { it <= readIndex }
		if (indices.all { it <= readIndex }) {
			readLogIds += log.id
		}
	}
	return ConsumedChapters(consumed, readLogIds)
}
