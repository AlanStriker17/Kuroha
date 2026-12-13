package org.koitharu.kotatsu.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage

private val GridSpacing = 11.dp
private val GridOuterPadding = 12.dp
private val GridBottomPadding = 96.dp
private val CardCorner = 16.dp
private val CoverAspect = 2f / 3f

@Composable
fun LibraryGrid(
    items: List<LibraryEntry>,
    onMangaClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.padding(horizontal = GridOuterPadding),
        verticalArrangement = Arrangement.spacedBy(GridSpacing),
        horizontalArrangement = Arrangement.spacedBy(GridSpacing),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = GridBottomPadding),
    ) {
        items(items, key = { it.manga.id }) { entry ->
            LibraryGridCard(entry, onMangaClick)
        }
    }
}

@Composable
private fun LibraryGridCard(entry: LibraryEntry, onMangaClick: (Long) -> Unit) {
    val title = entry.manga.title.orEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = title,
            ) { onMangaClick(entry.manga.id) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CoverAspect)
                .clip(RoundedCornerShape(CardCorner)),
        ) {
            if (entry.coverHidden || entry.manga.coverUrl.isNullOrBlank()) {
                MonogramPlaceholder(title)
            } else {
                SubcomposeAsyncImage(
                    model = entry.manga.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { MonogramPlaceholder(title) },
                    error = { MonogramPlaceholder(title) },
                )
            }
        }
        Text(
            text = title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
internal fun MonogramPlaceholder(title: String) {
    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
