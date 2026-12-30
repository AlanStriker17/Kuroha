package org.koitharu.kotatsu.tracker.ui.feed

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import org.koitharu.kotatsu.core.prefs.observeAsStateFlow
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.ui.model.DateTimeAgo
import org.koitharu.kotatsu.core.ui.util.ReversibleAction
import org.koitharu.kotatsu.core.util.ext.MutableEventFlow
import org.koitharu.kotatsu.core.util.ext.calculateTimeAgo
import org.koitharu.kotatsu.core.util.ext.call
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.MangaListMapper
import org.koitharu.kotatsu.list.domain.QuickFilterListener
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.ListHeader
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.list.ui.model.QuickFilter
import org.koitharu.kotatsu.list.ui.model.toErrorState
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import org.koitharu.kotatsu.tracker.domain.UpdatesListQuickFilter
import org.koitharu.kotatsu.tracker.domain.model.TrackingLogItem
import org.koitharu.kotatsu.tracker.ui.feed.model.FeedItem
import org.koitharu.kotatsu.tracker.work.TrackWorker
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

private const val PAGE_SIZE = 20

data object FeedUpdatedBar : ListModel {
	override fun areItemsTheSame(other: ListModel): Boolean = other === FeedUpdatedBar
}

@HiltViewModel
class FeedViewModel @Inject constructor(
	private val settings: AppSettings,
	private val repository: TrackingRepository,
	private val scheduler: TrackWorker.Scheduler,
	private val mangaListMapper: MangaListMapper,
	private val quickFilter: UpdatesListQuickFilter,
) : BaseViewModel(), QuickFilterListener by quickFilter {

	private val limit = MutableStateFlow(PAGE_SIZE)
	private val isReady = AtomicBoolean(false)
	private val expandedIds = MutableStateFlow<Set<Long>>(emptySet())
	private val pendingRemovedIds = MutableStateFlow<Set<Long>>(emptySet())
	private val _isUnreadOnly = MutableStateFlow(false)
	val isUnreadOnly = _isUnreadOnly.asStateFlow()
	private val _undoEpoch = MutableStateFlow(0)
	val undoEpoch = _undoEpoch.asStateFlow()
	private val _lastUpdateTimeMillis = MutableStateFlow(0L)
	val lastUpdateTimeMillis = _lastUpdateTimeMillis.asStateFlow()

	@Volatile
	var canLoadMore: Boolean = false
		private set

	val isRunning = scheduler.observeIsRunning()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(15_000L), false)

	val unreadCount = repository.observeUnreadUpdatesCount()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(15_000L), 0)

	val isHeaderEnabled = settings.observeAsStateFlow(
		scope = viewModelScope + Dispatchers.Default,
		key = AppSettings.KEY_FEED_HEADER,
		valueProducer = { isFeedHeaderVisible },
	)

	val onActionDone = MutableEventFlow<ReversibleAction>()

	private val baseSlice = combine(
		limit,
		quickFilter.appliedOptions.combineWithSettings(),
		::Pair,
	).flatMapLatest { (currentLimit, filters) ->
		repository.observeTrackingLog(currentLimit, filters)
	}.combine(quickFilter.appliedOptions) { rawList, filters ->
		val mapped = mangaListMapper.toFeedItems(rawList)
		val newest = rawList.firstOrNull()?.createdAt?.toEpochMilli() ?: 0L
		if (newest > 0L) {
			_lastUpdateTimeMillis.value = newest
		}
		val hasMore = rawList.size >= limit.value
		canLoadMore = hasMore
		isReady.set(hasMore)
		FeedBaseSlice(
			rawItems = rawList,
			mappedItems = mapped,
			filters = filters,
			quickFilter = quickFilter.filterItem(filters),
		)
	}

	@Suppress("USELESS_CAST")
	val content = combine(
		baseSlice,
		isUnreadOnly,
		expandedIds,
		pendingRemovedIds,
	) { slice, unreadOnly, expanded, removedIds ->
		buildFeedList(slice, unreadOnly, expanded, removedIds) as List<ListModel>
	}.distinctUntilChanged().catch { e ->
		emit(listOf(e.toErrorState(canRetry = false)))
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(30_000L), listOf(LoadingState()))

	init {
		launchJob(Dispatchers.Default) {
			repository.gc()
		}
	}

	fun clearFeed(clearCounters: Boolean) {
		launchLoadingJob(Dispatchers.Default) {
			repository.clearLogs()
			pendingRemovedIds.value = emptySet()
			if (clearCounters) {
				repository.clearCounters()
			}
			onActionDone.call(ReversibleAction(R.string.updates_feed_cleared, null))
		}
	}

	fun requestMoreItems() {
		if (canLoadMore && isReady.compareAndSet(true, false)) {
			limit.value += PAGE_SIZE
		}
	}

	fun update() {
		scheduler.startNow()
	}

	fun setHeaderEnabled(value: Boolean) {
		settings.isFeedHeaderVisible = value
	}

	fun toggleUnreadOnly() {
		_isUnreadOnly.update { !it }
	}

	fun clearFilters() {
		_isUnreadOnly.value = false
		for (option in quickFilter.appliedOptions.value) {
			quickFilter.setFilterOption(option, false)
		}
	}

	fun toggleExpanded(item: FeedItem) {
		expandedIds.update { current ->
			if (item.id in current) current - item.id else current + item.id
		}
	}

	fun collapseAll() {
		expandedIds.update { if (it.isEmpty()) it else emptySet() }
	}

	fun removeItem(item: FeedItem) {
		pendingRemovedIds.update { it + item.id }
		launchJob(Dispatchers.Default) {
			val removed = repository.removeLog(item.id)
			if (removed == null) {
				pendingRemovedIds.update { it - item.id }
				_undoEpoch.update { it + 1 }
				return@launchJob
			}
			onActionDone.call(
				ReversibleAction(R.string.feed_entry_removed) {
					repository.restoreLog(removed)
					pendingRemovedIds.update { it - item.id }
					_undoEpoch.update { it + 1 }
				},
			)
		}
	}

	fun markAsRead(item: FeedItem) {
		launchJob(Dispatchers.Default, CoroutineStart.ATOMIC) {
			repository.markLogReadConsumingChapters(item.id)
		}
	}

	fun onItemClick(item: FeedItem) {
		launchJob(Dispatchers.Default) {
			repository.markMangaRead(item.manga.id)
		}
	}

	private fun buildFeedList(
		slice: FeedBaseSlice,
		unreadOnly: Boolean,
		expanded: Set<Long>,
		removedIds: Set<Long>,
	): List<ListModel> {
		val result = ArrayList<ListModel>((slice.mappedItems.size * 1.35).toInt().coerceAtLeast(4))
		result += slice.quickFilter ?: QuickFilter(emptyList())
		result += FeedUpdatedBar

		val visiblePairs = ArrayList<Pair<DateTimeAgo?, FeedItem>>(slice.mappedItems.size)
		for (i in slice.mappedItems.indices) {
			val feedItem = slice.mappedItems[i]
			if (feedItem.id in removedIds) continue
			if (unreadOnly && !feedItem.isNew) continue
			val date = calculateTimeAgo(slice.rawItems[i].createdAt)
			visiblePairs += date to feedItem
		}

		if (visiblePairs.isEmpty()) {
			val hasFilters = unreadOnly || slice.filters.isNotEmpty()
			result += EmptyState(
				icon = R.drawable.ic_empty_feed,
				textPrimary = R.string.text_feed_holder_primary,
				textSecondary = if (hasFilters) R.string.text_empty_holder_secondary_filtered else R.string.text_feed_holder,
				actionStringRes = if (hasFilters) R.string.show_all else R.string.update,
			)
			return result
		}

		var i = 0
		while (i < visiblePairs.size) {
			val sectionDate = visiblePairs[i].first
			result += if (sectionDate != null) ListHeader(sectionDate) else ListHeader(R.string.unknown)
			var j = i
			while (j < visiblePairs.size && visiblePairs[j].first == sectionDate) {
				j++
			}
			val groupSize = j - i
			for (k in i until j) {
				val pos = when {
					groupSize == 1 -> FeedItem.GroupPosition.SINGLE
					k == i -> FeedItem.GroupPosition.FIRST
					k == j - 1 -> FeedItem.GroupPosition.LAST
					else -> FeedItem.GroupPosition.MIDDLE
				}
				val item = visiblePairs[k].second
				result += item.copy(
					groupPosition = pos,
					isExpanded = item.id in expanded,
				)
			}
			i = j
		}
		return result
	}

	private fun Flow<Set<ListFilterOption>>.combineWithSettings(): Flow<Set<ListFilterOption>> = combine(
		settings.observeAsFlow(AppSettings.KEY_DISABLE_NSFW) { isNsfwContentDisabled },
	) { filters, skipNsfw ->
		if (skipNsfw) {
			filters + ListFilterOption.SFW
		} else {
			filters
		}
	}

	private data class FeedBaseSlice(
		val rawItems: List<TrackingLogItem>,
		val mappedItems: List<FeedItem>,
		val filters: Set<ListFilterOption>,
		val quickFilter: QuickFilter?,
	)
}
