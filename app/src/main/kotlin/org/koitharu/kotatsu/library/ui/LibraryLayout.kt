package org.koitharu.kotatsu.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val HorizontalPadding = 12.dp
private val ChipSpacing = 8.dp
private val BottomBarElevation = 3.dp
private val BottomBarShadow = 6.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryLayout(
    title: String,
    onSearchClick: () -> Unit,
    onFilterClick: () -> Unit,
    onOverflowClick: () -> Unit,
    chips: List<String>,
    selectedChip: String?,
    onChipSelected: (String) -> Unit,
    bottomBar: @Composable () -> Unit,
    body: @Composable () -> Unit,
) {
    Column {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = {
                IconButton(onClick = {}) { Icon(ArrowBack, contentDescription = null) }
            },
            actions = {
                SearchBar(
                    query = "Search Library",
                    onQueryChange = {},
                    onSearch = {},
                    active = false,
                    onActiveChange = {},
                    placeholder = { Text("Search Library") },
                ) {}
                IconButton(onClick = onFilterClick) { Icon(Icons.Default.Menu, contentDescription = null) }
                IconButton(onClick = onOverflowClick) { Icon(MoreVert, contentDescription = null) }
            },
        )
        LazyRow(
            modifier = Modifier.padding(horizontal = HorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(ChipSpacing),
        ) {
            items(chips) { chip ->
                FilterChip(
                    selected = chip == selectedChip,
                    onClick = { onChipSelected(chip) },
                    label = { Text(chip) },
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) { body() }
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(50.dp),
            tonalElevation = BottomBarElevation,
            shadowElevation = BottomBarShadow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HorizontalPadding, vertical = 8.dp),
        ) {
            bottomBar()
        }
    }
}
