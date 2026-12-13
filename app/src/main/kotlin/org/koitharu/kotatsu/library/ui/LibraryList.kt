package org.koitharu.kotatsu.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

private val ListCoverWidth = 64.dp
private val ListSpacing = 11.dp
private val ListOuterPadding = 12.dp
private val ListBottomPadding = 96.dp
private val BadgeInset = 8.dp

@Composable
fun LibraryList(
    items: List<LibraryEntry>,
    onMangaClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = ListOuterPadding),
        verticalArrangement = Arrangement.spacedBy(ListSpacing),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = ListBottomPadding),
    ) {
        items(items, key = { it.manga.id }) { entry ->
            LibraryListRow(entry, onMangaClick)
        }
    }
}

@Composable
private fun LibraryListRow(entry: LibraryEntry, onMangaClick: (Long) -> Unit) {
    val title = entry.manga.title.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMangaClick(entry.manga.id) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = ListCoverWidth, height = ListCoverWidth * 3 / 2)
                .clip(RoundedCornerShape(12.dp)),
        ) {
            if (entry.coverHidden || entry.manga.coverUrl.isNullOrBlank()) {
                MonogramPlaceholder(title)
            } else {
                AsyncImage(
                    model = entry.manga.coverUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(
            modifier = Modifier
                .padding(start = ListSpacing)
                .weight(1f),
        ) {
            Text(
                text = title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
