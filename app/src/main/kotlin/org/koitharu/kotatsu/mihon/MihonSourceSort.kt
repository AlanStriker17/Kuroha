package org.koitharu.kotatsu.mihon

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

/**
 * Runtime-detected sort control declared by a Mihon/extension source via [FilterList].
 * Derived entirely from [MihonFilterMapper.findSortFilter]; no source names or labels are hardcoded.
 */
data class SourceSort(
    val labels: List<String>,
    val selectedIndex: Int,
    val supportsDirection: Boolean,
)

object MihonSourceSort {

    fun detect(filterList: FilterList): SourceSort? =
        when (val ref = MihonFilterMapper.findSortFilter(filterList)) {
            is MihonFilterMapper.SortRef.OfSort -> SourceSort(
                labels = ref.filter.values.map { it.toString() },
                selectedIndex = ref.filter.state?.index ?: 0,
                supportsDirection = true,
            )

            is MihonFilterMapper.SortRef.OfSelect -> SourceSort(
                labels = ref.filter.values.map { it.toString() },
                selectedIndex = ref.filter.state ?: 0,
                supportsDirection = false,
            )

            null -> null
        }
}
