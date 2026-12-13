package org.koitharu.kotatsu.favourites.ui.container

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.view.animation.AnimationUtils
import androidx.appcompat.view.ActionMode
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.BaseFragment
import org.koitharu.kotatsu.core.ui.dialog.buildAlertDialog
import org.koitharu.kotatsu.core.ui.util.ActionModeListener
import org.koitharu.kotatsu.core.ui.util.RecyclerViewOwner
import org.koitharu.kotatsu.core.ui.util.ReversibleActionObserver
import org.koitharu.kotatsu.core.util.ext.addMenuProvider
import org.koitharu.kotatsu.core.util.ext.centerContentOnDisplay
import org.koitharu.kotatsu.core.util.ext.findCurrentPagerFragment
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.recyclerView
import org.koitharu.kotatsu.core.util.ext.setTextAndVisible
import org.koitharu.kotatsu.databinding.FragmentLibraryContainerBinding
import org.koitharu.kotatsu.databinding.ItemEmptyStateBinding
import org.koitharu.kotatsu.main.ui.MainNavigationDelegate.TabTransition
import org.koitharu.kotatsu.main.ui.owners.AppBarOwner
import org.koitharu.kotatsu.settings.compose.KurohaTheme

@AndroidEntryPoint
class FavouritesContainerFragment : BaseFragment<FragmentLibraryContainerBinding>(),
	ActionModeListener,
	RecyclerViewOwner,
	ViewStub.OnInflateListener,
	View.OnClickListener {

	private val viewModel: FavouritesContainerViewModel by viewModels()

	// Set by MainNavigationDelegate when an animated tab switch creates this tab, so onViewCreated leaves
	// the category strip for showTabsInAppBar to add at the handoff.
	var isTabsAttachDeferred = false
	private var pendingTabsEnter: Runnable? = null

	private var selectedTabIndex by mutableIntStateOf(0)
	private var pagerPosition by mutableFloatStateOf(0f)
	private var isActionModeActive by mutableStateOf(false)

	private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
		override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
			pagerPosition = position + positionOffset
		}

		override fun onPageSelected(position: Int) {
			selectedTabIndex = position
		}
	}

	override val recyclerView: RecyclerView?
		get() = (findCurrentFragment() as? RecyclerViewOwner)?.recyclerView

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = FragmentLibraryContainerBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: FragmentLibraryContainerBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val pagerAdapter = FavouritesContainerAdapter(this)
		binding.pager.adapter = pagerAdapter
		binding.pager.offscreenPageLimit = 1
		binding.pager.recyclerView?.isNestedScrollingEnabled = false
		binding.pager.registerOnPageChangeCallback(pageChangeCallback)
		selectedTabIndex = binding.pager.currentItem
		pagerPosition = binding.pager.currentItem.toFloat()

		binding.tabs.apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(viewLifecycleOwner))
			setContent {
				KurohaTheme {
					val items by viewModel.categories.collectAsState()
					val usePillTabs by viewModel.isPillTabsEnabled.collectAsState()
					LibraryCategoryTabs(
						items = items,
						selectedIndex = selectedTabIndex,
						pagerPositionProvider = { pagerPosition },
						usePillStyle = usePillTabs,
						enabled = !isActionModeActive,
						onSelectIndex = { idx ->
							viewBinding?.pager?.setCurrentItem(idx, true)
						},
						onEditCategory = { id -> router.openFavoriteCategoryEdit(id) },
						onDeleteCategory = { id -> confirmDeleteCategory(id) },
						onHideCategory = { id -> viewModel.hide(id) },
						onManageCategories = { router.openFavoriteCategories() },
					)
				}
			}
		}

		binding.stubEmpty.setOnInflateListener(this)
		if (!isHidden && !isTabsAttachDeferred) {
			attachTabsToAppBar()
		}
		actionModeDelegate.addListener(this)
		viewModel.categories.observe(viewLifecycleOwner, pagerAdapter)
		viewModel.isEmpty.observe(viewLifecycleOwner, ::onEmptyStateChanged)
		viewModel.isPillTabsEnabled.observe(viewLifecycleOwner, ::onTabStyleChanged)
		addMenuProvider(FavouritesContainerMenuProvider(router, this, viewModel))
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.pager))
	}

	override fun onDestroyView() {
		viewBinding?.pager?.unregisterOnPageChangeCallback(pageChangeCallback)
		cancelPendingTabsEnter()
		detachTabsFromAppBar()
		actionModeDelegate.removeListener(this)
		super.onDestroyView()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onHiddenChanged(hidden: Boolean) {
		super.onHiddenChanged(hidden)
		if (!hidden) {
			// This tab is kept alive across bottom-nav switches, so its category lists would retain
			// their previous scroll. Reset every instantiated category page (the visible one plus any
			// cached offscreen pages) to the top whenever Favourites is reopened, matching the other tabs.
			for (page in childFragmentManager.fragments) {
				val recyclerView = (page as? RecyclerViewOwner)?.recyclerView ?: continue
				when (val lm = recyclerView.layoutManager) {
					is LinearLayoutManager -> lm.scrollToPositionWithOffset(0, 0)
					else -> recyclerView.scrollToPosition(0)
				}
			}
		}
	}

	override fun onActionModeStarted(mode: ActionMode) {
		isActionModeActive = true
		viewBinding?.pager?.isUserInputEnabled = false
	}

	override fun onActionModeFinished(mode: ActionMode) {
		isActionModeActive = false
		viewBinding?.pager?.isUserInputEnabled = true
	}

	override fun onInflate(stub: ViewStub?, inflated: View) {
		val stubBinding = ItemEmptyStateBinding.bind(inflated)
		inflated.centerContentOnDisplay()
		stubBinding.icon.setImageAsync(R.drawable.ic_empty_favourites)
		stubBinding.textPrimary.setText(R.string.text_empty_holder_primary)
		stubBinding.textSecondary.setTextAndVisible(R.string.empty_favourite_categories)
		stubBinding.buttonRetry.setTextAndVisible(R.string.manage)
		stubBinding.buttonRetry.setOnClickListener(this)
	}

	override fun onClick(v: View) {
		when (v.id) {
			R.id.button_retry -> router.openFavoriteCategories()
		}
	}

	private fun onEmptyStateChanged(isEmpty: Boolean) {
		viewBinding?.run {
			pager.isGone = isEmpty
			tabs.isGone = isEmpty
			stubEmpty.isVisible = isEmpty
		}
	}

	private fun onTabStyleChanged(usePillTabs: Boolean) {
		val pager = viewBinding?.pager ?: return
		if (usePillTabs) {
			pager.background = null
		} else {
			pager.setBackgroundColor(
				MaterialColors.getColor(
					pager,
					com.google.android.material.R.attr.colorSurfaceContainerLow,
				),
			)
		}
	}

	private fun confirmDeleteCategory(categoryId: Long) {
		buildAlertDialog(requireContext(), isCentered = true) {
			setMessage(R.string.categories_delete_confirm)
			setTitle(R.string.remove_category)
			setIcon(R.drawable.ic_delete)
			setNegativeButton(android.R.string.cancel, null)
			setPositiveButton(R.string.remove) { _, _ -> viewModel.deleteCategory(categoryId) }
		}.show()
	}

	fun showGenreFilterSheet() {
		val tag = org.koitharu.kotatsu.favourites.ui.list.LibraryGenreFilterSheet.TAG
		if (childFragmentManager.findFragmentByTag(tag) == null) {
			val categoryId = (findCurrentFragment() as? org.koitharu.kotatsu.favourites.ui.list.FavouritesListFragment)?.categoryId
				?: org.koitharu.kotatsu.favourites.ui.list.FavouritesListFragment.NO_ID
			org.koitharu.kotatsu.favourites.ui.list.LibraryGenreFilterSheet.newInstance(categoryId)
				.show(childFragmentManager, tag)
		}
	}

	fun showFilterSortSheet(initialTab: Int = org.koitharu.kotatsu.favourites.ui.list.FavouritesFilterSortSheet.TAB_DISPLAY) {
		when (val current = findCurrentFragment()) {
			is org.koitharu.kotatsu.favourites.ui.list.FavouritesListFragment -> current.showFilterSortSheet(initialTab)
			else -> {
				val tag = "FavouritesFilterSortSheet"
				if (childFragmentManager.findFragmentByTag(tag) == null) {
					org.koitharu.kotatsu.favourites.ui.list.FavouritesFilterSortSheet.newInstance(initialTab)
						.show(childFragmentManager, tag)
				}
			}
		}
	}

	private fun findCurrentFragment(): Fragment? {
		return childFragmentManager.findCurrentPagerFragment(
			viewBinding?.pager ?: return null,
		)
	}

	// The category tabs live in the activity's AppBarLayout while this tab is visible, so they scroll
	// off-screen together with the search bar instead of being pinned above the (edge-to-edge) lists.
	// Called by MainActivity at bottom-nav commit time, not from onHiddenChanged (only delivered after the
	// switch animation). Adding or removing the strip resizes the app bar and shifts every tab's content,
	// so on an animated switch that happens at the handoff, while both tabs are invisible, and the strip
	// itself slides along with the content.
	fun showTabsInAppBar(transition: TabTransition) {
		val tabs = viewBinding?.tabs ?: return
		val appBar = (activity as? AppBarOwner)?.appBar ?: return
		cancelPendingTabsEnter()
		when {
			transition == TabTransition.NONE -> {
				attachTabsToAppBar()
				tabs.stopTabsAnimation()
			}
			// Switched back before the strip finished sliding out: glide it back from where it is.
			tabs.parent === appBar -> tabs.slideTabsIn()
			else -> {
				val enter = Runnable {
					pendingTabsEnter = null
					attachTabsToAppBar()
					val distance = resources.getDimension(R.dimen.nav_tab_slide_distance)
					tabs.alpha = 0f
					tabs.translationX = -transition.slideX * distance
					tabs.translationY = -transition.slideY * distance
					tabs.slideTabsIn()
				}
				pendingTabsEnter = enter
				requireView().postDelayed(enter, resources.getInteger(R.integer.nav_tab_exit_duration).toLong())
			}
		}
	}

	fun hideTabsFromAppBar(transition: TabTransition) {
		val tabs = viewBinding?.tabs ?: return
		cancelPendingTabsEnter()
		if (transition == TabTransition.NONE || tabs.parent !== (activity as? AppBarOwner)?.appBar) {
			detachTabsFromAppBar()
			return
		}
		val distance = resources.getDimension(R.dimen.nav_tab_exit_distance)
		tabs.animate()
			.alpha(0f)
			.translationX(transition.slideX * distance)
			.translationY(transition.slideY * distance)
			.setDuration(resources.getInteger(R.integer.nav_tab_exit_duration).toLong())
			.setInterpolator(AnimationUtils.loadInterpolator(tabs.context, R.interpolator.m3_easing_emphasized_accelerate))
			.withLayer()
			.withEndAction(::detachTabsFromAppBar)
	}

	// Same curve as the incoming tab's content after its hold (see interpolator/nav_tab_enter).
	private fun View.slideTabsIn() {
		animate()
			.alpha(1f)
			.translationX(0f)
			.translationY(0f)
			.setDuration(
				(resources.getInteger(R.integer.nav_tab_enter_duration) -
					resources.getInteger(R.integer.nav_tab_exit_duration)).toLong(),
			)
			.setInterpolator(AnimationUtils.loadInterpolator(context, R.interpolator.m3_easing_emphasized_decelerate))
			.withLayer()
	}

	private fun View.stopTabsAnimation() {
		animate().cancel()
		alpha = 1f
		translationX = 0f
		translationY = 0f
	}

	private fun cancelPendingTabsEnter() {
		isTabsAttachDeferred = false
		val enter = pendingTabsEnter ?: return
		pendingTabsEnter = null
		view?.removeCallbacks(enter)
	}

	private fun attachTabsToAppBar() {
		val tabs = viewBinding?.tabs ?: return
		val appBar = (activity as? AppBarOwner)?.appBar ?: return
		if (tabs.parent === appBar) {
			return
		}
		(tabs.parent as? ViewGroup)?.removeView(tabs)
		appBar.addView(
			tabs,
			AppBarLayout.LayoutParams(
				AppBarLayout.LayoutParams.MATCH_PARENT,
				AppBarLayout.LayoutParams.WRAP_CONTENT,
			).apply {
				scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
					AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or
					AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
			},
		)
	}

	private fun detachTabsFromAppBar() {
		val tabs = viewBinding?.tabs ?: return
		tabs.stopTabsAnimation()
		val parent = tabs.parent as? ViewGroup ?: return
		if (parent !== viewBinding?.root) {
			parent.removeView(tabs)
		}
	}
}
