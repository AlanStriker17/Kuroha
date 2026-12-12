package org.koitharu.kotatsu.tracker.ui.feed

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.viewModels
import androidx.viewbinding.ViewBinding
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.core.exceptions.resolve.SnackbarErrorObserver
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.BaseFragment
import org.koitharu.kotatsu.core.ui.util.ReversibleActionObserver
import org.koitharu.kotatsu.core.util.ext.addMenuProvider
import org.koitharu.kotatsu.core.util.ext.consumeAll
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.tracker.ui.feed.model.FeedItem
import javax.inject.Inject

class FeedComposeBinding(
	private val rootView: FrameLayout,
	val composeView: ComposeView,
) : ViewBinding {
	override fun getRoot(): View = rootView
}

@AndroidEntryPoint
class FeedFragment :
	BaseFragment<FeedComposeBinding>(),
	FeedActions {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel by viewModels<FeedViewModel>()
	private var lazyListState: LazyListState? = null

	private val leftInsetPx = mutableIntStateOf(0)
	private val rightInsetPx = mutableIntStateOf(0)
	private val bottomInsetPx = mutableIntStateOf(0)

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	): FeedComposeBinding {
		val composeView = ComposeView(inflater.context).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		}
		val wrapper = object : FrameLayout(inflater.context) {
			override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
				val safeWidthSpec = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
					MeasureSpec.makeMeasureSpec(
						resources.displayMetrics.widthPixels,
						MeasureSpec.AT_MOST,
					)
				} else {
					widthMeasureSpec
				}
				super.onMeasure(safeWidthSpec, heightMeasureSpec)
			}
		}.apply {
			addView(
				composeView,
				FrameLayout.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.MATCH_PARENT,
				),
			)
		}
		return FeedComposeBinding(wrapper, composeView)
	}

	override fun onViewBindingCreated(binding: FeedComposeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setContent {
			val items by viewModel.content.collectAsState()
			val isRunning by viewModel.isRunning.collectAsState()
			val isUnreadOnly by viewModel.isUnreadOnly.collectAsState()
			val unreadCount by viewModel.unreadCount.collectAsState()
			val lastUpdateTimeMillis by viewModel.lastUpdateTimeMillis.collectAsState()
			val undoEpoch by viewModel.undoEpoch.collectAsState()
			val state = rememberLazyListState().also { lazyListState = it }

			val density = LocalDensity.current
			val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
			val leftDp = with(density) { leftInsetPx.intValue.toDp() }
			val rightDp = with(density) { rightInsetPx.intValue.toDp() }
			val bottomDp = with(density) { bottomInsetPx.intValue.toDp() }

			KurohaTheme {
				FeedScreen(
					listState = state,
					items = items,
					isRunning = isRunning,
					isUnreadOnly = isUnreadOnly,
					unreadCount = unreadCount,
					lastUpdateTimeMillis = lastUpdateTimeMillis,
					undoEpoch = undoEpoch,
					canLoadMore = viewModel.canLoadMore,
					startInset = if (isRtl) rightDp else leftDp,
					endInset = if (isRtl) leftDp else rightDp,
					bottomInset = bottomDp,
					imageLoader = coil,
					actions = this,
				)
			}
		}

		addMenuProvider(FeedMenuProvider(binding.composeView, viewModel))
		viewModel.onError.observeEvent(viewLifecycleOwner, SnackbarErrorObserver(binding.composeView, this))
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.composeView))
	}

	override fun onPause() {
		super.onPause()
		viewModel.collapseAll()
	}

	override fun onDestroyView() {
		lazyListState = null
		super.onDestroyView()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		val bars = insets.getInsets(typeMask)
		leftInsetPx.intValue = bars.left
		rightInsetPx.intValue = bars.right
		bottomInsetPx.intValue = bars.bottom
		return insets.consumeAll(typeMask)
	}

	override fun onRefresh() {
		viewModel.update()
	}

	override fun onFilterOptionClick(option: ListFilterOption) {
		viewModel.toggleFilterOption(option)
	}

	override fun onToggleUnreadOnly() {
		viewModel.toggleUnreadOnly()
	}

	override fun onClearFiltersClick() {
		viewModel.clearFilters()
	}

	override fun onItemClick(item: FeedItem) {
		viewModel.onItemClick(item)
		router.openDetails(item.toMangaWithOverride())
	}

	override fun onReadClick(item: FeedItem) {
		viewModel.onItemClick(item)
		router.openReader(item.toMangaWithOverride())
	}

	override fun onToggleExpand(item: FeedItem) {
		viewModel.toggleExpanded(item)
	}

	override fun onSwipeMarkRead(item: FeedItem) {
		viewModel.markAsRead(item)
	}

	override fun onSwipeRemove(item: FeedItem) {
		viewModel.removeItem(item)
	}

	override fun onRequestMoreItems() {
		viewModel.requestMoreItems()
	}
}
