package org.koitharu.kotatsu.list.ui.model

import org.koitharu.kotatsu.core.prefs.LibraryGridStyle
import org.koitharu.kotatsu.core.ui.model.MangaOverride
import org.koitharu.kotatsu.list.domain.ReadingProgress
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_ANYTHING_CHANGED
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_COUNTER_CHANGED
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_PROGRESS_CHANGED
import org.koitharu.kotatsu.parsers.model.Manga

data class MangaGridModel(
	override val manga: Manga,
	override val override: MangaOverride?,
	override val counter: Int,
	val progress: ReadingProgress?,
	val isFavorite: Boolean,
	val isSaved: Boolean,
	val isTitleHidden: Boolean = false,
	val isTitleOverCover: Boolean = true,
	val isGridSpacingIncreased: Boolean = false,
	val isPinned: Boolean = false,
	val gridStyle: LibraryGridStyle = LibraryGridStyle.DEFAULT,
) : MangaListModel() {

	override fun getChangePayload(previousState: ListModel): Any? = when {
		previousState !is MangaGridModel || !isSameManga(previousState.manga) -> null

		previousState.isFavorite != isFavorite ||
			previousState.isSaved != isSaved ||
			previousState.isTitleHidden != isTitleHidden ||
			previousState.isTitleOverCover != isTitleOverCover ||
			previousState.isGridSpacingIncreased != isGridSpacingIncreased ||
			previousState.gridStyle != gridStyle ||
			previousState.isPinned != isPinned ||
			previousState.manga != manga -> PAYLOAD_ANYTHING_CHANGED

		else -> when {
			previousState.progress != progress && previousState.counter != counter ->
				listOf(PAYLOAD_PROGRESS_CHANGED, PAYLOAD_COUNTER_CHANGED)

			previousState.counter != counter -> PAYLOAD_COUNTER_CHANGED
			previousState.progress != progress -> PAYLOAD_PROGRESS_CHANGED
			else -> null
		}
	}
}
