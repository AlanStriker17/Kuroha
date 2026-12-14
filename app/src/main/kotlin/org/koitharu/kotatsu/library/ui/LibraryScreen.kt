package org.koitharu.kotatsu.library.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.koitharu.kotatsu.parsers.model.Manga

data class LibraryEntry(
    val manga: Manga,
    val unreadCount: Int = 0,
    val coverHidden: Boolean = false,
)

enum class LibraryLayoutMode { GRID, LIST }

@Composable
fun LibraryScreen(
    mode: LibraryLayoutMode,
    items: List<LibraryEntry>,
    onMangaClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (mode) {
        LibraryLayoutMode.GRID -> LibraryGrid(items = items, onMangaClick = onMangaClick, modifier = modifier)
        LibraryLayoutMode.LIST -> LibraryList(items = items, onMangaClick = onMangaClick, modifier = modifier)
    }
}
