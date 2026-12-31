package org.koitharu.kotatsu.reader.ui.pager.webtoon

internal class PendingBatch<T> {

	private val items = LinkedHashSet<T>()
	private var scheduled = false

	fun add(item: T): Boolean {
		val added = items.add(item)
		if (!scheduled) {
			scheduled = true
		}
		return added
	}

	fun drain(): List<T> {
		val result = items.toList()
		items.clear()
		scheduled = false
		return result
	}

	fun isScheduled(): Boolean = scheduled

	val size: Int
		get() = items.size

	fun isEmpty(): Boolean = items.isEmpty()
}

internal class PendingShiftBatch<T> {

	private val shifts = LinkedHashMap<T, Int>()
	private var scheduled = false

	fun add(key: T, shift: Int): Boolean {
		if (shift == 0) {
			return false
		}
		shifts[key] = (shifts[key] ?: 0) + shift
		if (!scheduled) {
			scheduled = true
		}
		return true
	}

	fun remove(key: T) {
		shifts.remove(key)
		if (shifts.isEmpty()) {
			scheduled = false
		}
	}

	fun drainTotal(): Int {
		val total = shifts.values.sum()
		shifts.clear()
		scheduled = false
		return total
	}

	fun isScheduled(): Boolean = scheduled

	val size: Int
		get() = shifts.size
}

internal fun webtoonScrollCorrectionTarget(
	childTop: Int,
	childBottom: Int,
	viewportHeight: Int,
	scrollRange: Int,
	currentScroll: Int,
): Int? {
	val target = when {
		childTop > 0 -> 0
		childBottom < viewportHeight -> scrollRange
		else -> currentScroll.coerceIn(0, scrollRange)
	}
	return if (target == currentScroll) null else target
}
