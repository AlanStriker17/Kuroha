package org.koitharu.kotatsu.favourites.ui.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ListMode
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import org.koitharu.kotatsu.core.ui.util.ReversibleAction
import org.koitharu.kotatsu.core.util.ext.call
import org.koitharu.kotatsu.favourites.domain.FavoritesListQuickFilter
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.favourites.ui.container.FavouritesContainerViewModel.Companion.ID_TRACKING
import org.koitharu.kotatsu.favourites.ui.list.FavouritesListFragment.Companion.NO_ID
import org.koitharu.kotatsu.history.domain.MarkAsReadUseCase
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.list.domain.MangaListMapper
import org.koitharu.kotatsu.list.domain.QuickFilterListener
import org.koitharu.kotatsu.list.ui.MangaListViewModel
import org.koitharu.kotatsu.search.domain.ScreenSearchQuery
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionScope
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.list.ui.model.QuickFilter
import org.koitharu.kotatsu.list.ui.model.toErrorState
import org.koitharu.kotatsu.parsers.model.Manga
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import org.koitharu.kotatsu.local.data.LocalStorageChanges
import org.koitharu.kotatsu.local.domain.model.LocalManga
import kotlinx.coroutines.flow.SharedFlow

private const val PAGE_SIZE = 32

private data class FavouritesPageQuery(
	val order: ListSortOrder,
	val filters: Set<ListFilterOption>,
	val searchQuery: String,
)

/**
 * Pages loaded for one [FavouritesPageQuery]. A live re-emission of the current page replaces
 * that page's segment; pages are flattened in order and de-duplicated by manga id, so overlap
 * caused by items shifting across a page boundary cannot produce duplicate entries.
 */
private class FavouritesPageAccumulator(
	private val pages: List<List<Manga>> = emptyList(),
	val isLoaded: Boolean = false,
	val isEndReached: Boolean = true,
) {

	fun withPage(page: Int, items: List<Manga>): FavouritesPageAccumulator {
		val newPages = pages.toMutableList()
		while (newPages.size < page) {
			newPages.add(emptyList())
		}
		if (page < newPages.size) {
			newPages[page] = items
		} else {
			newPages.add(items)
		}
		return FavouritesPageAccumulator(
			pages = newPages,
			isLoaded = true,
			isEndReached = items.size < PAGE_SIZE,
		)
	}

	fun flatten(): List<Manga> {
		val result = ArrayList<Manga>()
		val seenIds = HashSet<Long>()
		for (pageItems in pages) {
			for (item in pageItems) {
				if (seenIds.add(item.id)) {
					result.add(item)
				}
			}
		}
		return result
	}
}

@HiltViewModel
class FavouritesListViewModel @Inject constructor(
	savedStateHandle: SavedStateHandle,
	private val repository: FavouritesRepository,
	private val mangaListMapper: MangaListMapper,
	private val markAsReadUseCase: MarkAsReadUseCase,
	quickFilterFactory: FavoritesListQuickFilter.Factory,
	private val screenSearchQuery: ScreenSearchQuery,
	private val appSettings: AppSettings,
	mangaDataRepository: MangaDataRepository,
	@LocalStorageChanges localStorageChanges: SharedFlow<LocalManga?>,
) : MangaListViewModel(appSettings, mangaDataRepository, localStorageChanges, useFavoritesListMode = true), QuickFilterListener {

	val categoryId: Long = savedStateHandle[AppRouter.KEY_ID] ?: NO_ID
	private val quickFilter = quickFilterFactory.create(categoryId)
	private val refreshTrigger = MutableStateFlow(Any())
	private val pageRequestTicks = MutableStateFlow(0)
	private val isPaginationReady = AtomicBoolean(false)

	val appliedFilterOptions: StateFlow<Set<ListFilterOption>> = quickFilter.appliedOptions

	suspend fun getAvailableFilterOptions(): List<ListFilterOption> = quickFilter.availableOptions()

	var favoritesListMode: ListMode
		get() = appSettings.favoritesListMode
		set(value) {
			appSettings.favoritesListMode = value
		}

	var gridSize: Int
		get() = appSettings.gridSize
		set(value) {
			appSettings.gridSize = value
		}

	var isTitleOverCover: Boolean
		get() = appSettings.isTitleOverCover
		set(value) {
			appSettings.isTitleOverCover = value
		}

	var isGridSpacingIncreased: Boolean
		get() = appSettings.isGridSpacingIncreased
		set(value) {
			appSettings.isGridSpacingIncreased = value
		}

	val sortOrder: StateFlow<ListSortOrder?> = if (categoryId == NO_ID || categoryId == ID_TRACKING) {
		appSettings.observeAsFlow(AppSettings.KEY_FAVORITES_ORDER) {
			allFavoritesSortOrder
		}
	} else {
		repository.observeCategory(categoryId)
			.withErrorHandling()
			.map { it?.order }
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5_000), null)

	private val persistedGenreFilters = appSettings.observeAsFlow(AppSettings.KEY_LIBRARY_GENRE_FILTERS) {
		libraryGenreFilters.mapTo(HashSet()) { ListFilterOption.TagTitle(it) }
	}.stateIn(
		viewModelScope + Dispatchers.Default,
		SharingStarted.WhileSubscribed(5_000),
		appSettings.libraryGenreFilters.mapTo(HashSet()) { ListFilterOption.TagTitle(it) },
	)

	override val content = combine(
		observeFavorites(),
		quickFilter.appliedOptions,
		observeListModeWithTriggers(),
		refreshTrigger,
	) { list, filters, mode, _ ->
		list.mapList(mode, filters)
	}.distinctUntilChanged().catch {
		emit(listOf(it.toErrorState(canRetry = false)))
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(60_000), listOf(LoadingState()))

	override fun onRefresh() {
		refreshTrigger.value = Any()
	}

	override fun onRetry() = Unit

	override fun setFilterOption(option: ListFilterOption, isApplied: Boolean) =
		quickFilter.setFilterOption(option, isApplied)

	override fun toggleFilterOption(option: ListFilterOption) {
		when {
			option is ListFilterOption.All -> quickFilter.clearFilter()
			categoryId == ID_TRACKING && option is ListFilterOption.TrackingStatus -> {
				if (option in quickFilter.appliedOptions.value) {
					quickFilter.clearFilter()
				} else {
					quickFilter.clearFilter()
					quickFilter.setFilterOption(option, true)
				}
			}

			else -> quickFilter.toggleFilterOption(option)
		}
	}

	override fun clearFilter() {
		screenSearchQuery.clear(SearchSuggestionScope.FAVOURITES)
		appSettings.libraryGenreFilters = emptySet()
		quickFilter.clearFilter()
	}

	fun markAsRead(items: Set<Manga>) {
		launchLoadingJob(Dispatchers.Default) {
			markAsReadUseCase(items)
			onRefresh()
		}
	}

	fun setPinned(ids: Set<Long>, isPinned: Boolean) {
		launchJob(Dispatchers.Default) {
			repository.setPinned(ids, categoryId, isPinned)
			onRefresh()
		}
	}

	fun removeFromFavourites(ids: Set<Long>) {
		if (ids.isEmpty()) {
			return
		}
		launchJob(Dispatchers.Default) {
			val handle = if (categoryId == NO_ID) {
				repository.removeFromFavourites(ids)
			} else {
				repository.removeFromCategory(categoryId, ids)
			}
			onActionDone.call(ReversibleAction(R.string.removed_from_favourites, handle))
		}
	}

	fun setSortOrder(order: ListSortOrder) {
		if (categoryId == NO_ID || categoryId == ID_TRACKING) {
			appSettings.allFavoritesSortOrder = order
			return
		}
		launchJob {
			repository.setCategoryOrder(categoryId, order)
		}
	}

	fun createCategory(title: String) {
		val trimmed = title.trim()
		if (trimmed.isEmpty()) return
		launchJob(Dispatchers.Default) {
			repository.createCategory(
				title = trimmed,
				sortOrder = ListSortOrder.NEWEST,
				isTrackerEnabled = true,
				isVisibleOnShelf = true,
			)
		}
	}

	fun requestMoreItems() {
		if (isPaginationReady.compareAndSet(true, false)) {
			pageRequestTicks.update { it + 1 }
		}
	}

	private suspend fun List<Manga>.mapList(
		mode: ListMode,
		filters: Set<ListFilterOption>,
	): List<ListModel> {
		val headerChipBar = if (categoryId == ID_TRACKING) {
			quickFilter.filterItem(filters)
		} else {
			null
		}
		if (isEmpty()) {
			// A text filter counts as a filter: the "no favourites yet" copy would otherwise suggest the
			// list is empty rather than that nothing matched.
			val hasFilters = filters.isNotEmpty() || screenSearchQuery.query(SearchSuggestionScope.FAVOURITES).value.isNotEmpty()
			return if (!hasFilters) {
				listOfNotNull(headerChipBar, getEmptyState(hasFilters = false))
			} else {
				listOfNotNull(headerChipBar, getEmptyState(hasFilters = true))
			}
		}
		val pinnedIds = repository.getPinnedIds(categoryId)
		val result = ArrayList<ListModel>(size + 1)
		headerChipBar?.let(result::add)
		mangaListMapper.toListModelList(result, this, mode, MangaListMapper.NO_FAVORITE, pinnedIds)
		return result
	}

	/**
	 * Offset paging over a fixed [PAGE_SIZE] window. Changing sort order, filters or the search
	 * query produces a new query, which cancels the in-flight page load and restarts accumulation
	 * from page 0 (each category tab has its own ViewModel instance, so switching category also
	 * starts again at page 0). Successive pages are appended segment by segment; only the most
	 * recently requested page stays live, so its updates replace its segment and the accumulated
	 * window is remapped in full by [content] as before.
	 */
	private fun observeFavorites() = observeFavouritesQuery()
		.flatMapLatest { query ->
			observeRequestedPages()
				.flatMapLatest { page -> observePage(query, page).map { page to it } }
				.scan(FavouritesPageAccumulator()) { accumulator, (page, items) ->
					accumulator.withPage(page, items)
				}
				.onEach { isPaginationReady.set(!it.isEndReached) }
				.filter { it.isLoaded }
				.map { it.flatten() }
				.distinctUntilChanged()
		}

	private fun observeFavouritesQuery(): Flow<FavouritesPageQuery> {
		val filters = combine(
			quickFilter.appliedOptions.combineWithSettings(),
			persistedGenreFilters,
		) { applied, persisted -> applied + persisted }
		val searchQuery = screenSearchQuery.query(SearchSuggestionScope.FAVOURITES)
		val order = if (categoryId == NO_ID || categoryId == ID_TRACKING) {
			sortOrder.filterNotNull()
		} else {
			repository.observeCategory(categoryId)
				.filterNotNull()
				.map { it.order }
		}
		return combine(order, filters, searchQuery) { sortOrder, filterOptions, query ->
			FavouritesPageQuery(sortOrder, filterOptions, query)
		}.distinctUntilChanged()
	}

	private fun observePage(query: FavouritesPageQuery, page: Int): Flow<List<Manga>> {
		return if (categoryId == ID_TRACKING) {
			// The tracking query has no OFFSET support yet (see observeTracking in FavouritesDao),
			// so fetch the prefix and slice the requested page out of it here.
			repository.observeAll(
				categoryId,
				query.order,
				query.filters,
				(page + 1) * PAGE_SIZE,
				query.searchQuery,
			).map { items -> items.drop(page * PAGE_SIZE) }
		} else {
			repository.observeAll(
				categoryId,
				query.order,
				query.filters,
				PAGE_SIZE,
				query.searchQuery,
				offset = page * PAGE_SIZE,
			)
		}
	}

	/**
	 * Page indices requested since collection started. Ticks that happened before this flow was
	 * collected (e.g. while a query change was being applied) are used as the baseline, never
	 * replayed as skipped pages.
	 */
	private fun observeRequestedPages(): Flow<Int> = flow {
		var lastTick = pageRequestTicks.value
		var page = 0
		emit(page)
		pageRequestTicks.collect { tick ->
			if (tick != lastTick) {
				lastTick = tick
				page++
				emit(page)
			}
		}
	}

	private fun getEmptyState(hasFilters: Boolean) = if (hasFilters) {
		EmptyState(
			icon = R.drawable.ic_empty_favourites,
			textPrimary = R.string.nothing_found,
			textSecondary = R.string.text_empty_holder_secondary_filtered,
			actionStringRes = R.string.reset_filter,
		)
	} else {
		EmptyState(
			icon = R.drawable.ic_empty_favourites,
			textPrimary = R.string.text_empty_holder_primary,
			textSecondary = when (categoryId) {
				NO_ID -> R.string.you_have_not_favourites_yet
				ID_TRACKING -> R.string.scrobbling_empty_hint
				else -> R.string.favourites_category_empty
			},
			actionStringRes = 0,
		)
	}
}
