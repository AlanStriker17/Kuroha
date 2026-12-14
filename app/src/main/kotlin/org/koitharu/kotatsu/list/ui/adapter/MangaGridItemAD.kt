package org.koitharu.kotatsu.list.ui.adapter

import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import coil3.size.Size
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.list.AdapterDelegateClickListenerAdapter
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.ui.image.TextDrawable
import org.koitharu.kotatsu.core.util.ext.setTooltipCompat
import org.koitharu.kotatsu.fonts.FontAccessor
import org.koitharu.kotatsu.databinding.ItemMangaGridBinding
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_ANYTHING_CHANGED
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_PROGRESS_CHANGED
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.MangaGridModel
import org.koitharu.kotatsu.list.ui.model.MangaListModel
import org.koitharu.kotatsu.list.ui.size.ItemSizeResolver
import com.google.android.material.R as materialR

fun mangaGridItemAD(
	sizeResolver: ItemSizeResolver,
	clickListener: OnListItemClickListener<MangaListModel>,
) = mangaGridItemAD(sizeResolver, clickListener, null)

fun mangaGridItemAD(
	sizeResolver: ItemSizeResolver,
	clickListener: OnListItemClickListener<MangaListModel>,
	titleClickListener: OnListItemClickListener<MangaListModel>?,
) = adapterDelegateViewBinding<MangaGridModel, ListModel, ItemMangaGridBinding>(
	{ inflater, parent -> ItemMangaGridBinding.inflate(inflater, parent, false) },
) {

	AdapterDelegateClickListenerAdapter(this, clickListener).attach(itemView)
	if (titleClickListener != null) {
		val onTitleClick: (View) -> Unit = { view -> titleClickListener.onItemClick(item, view) }
		binding.textViewTitleOverlay.attachTitleClickToRead(itemView, onTitleClick)
		binding.textViewTitle.attachTitleClickToRead(itemView, onTitleClick)
	}

	var lastTooltipId = Long.MIN_VALUE
	var lastCoverWidth = -1
	var lastExactSize: Size? = null

	bind { payloads ->
		if (payloads.isNotEmpty() &&
			PAYLOAD_PROGRESS_CHANGED in payloads &&
			PAYLOAD_ANYTHING_CHANGED !in payloads
		) {
			binding.corners.progressView.setProgress(item.progress, true)
		} else {
			val gridMargin = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer)
			val gridMarginIncreased = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer_large)
			if (lastTooltipId != item.id || payloads.isEmpty()) {
				lastTooltipId = item.id
				itemView.setTooltipCompat(item.getSummary(context))
			}
			val coverMargin = if (item.isGridSpacingIncreased) gridMarginIncreased else gridMargin
			val lp = itemView.layoutParams as ViewGroup.MarginLayoutParams
			if (
				lp.leftMargin != coverMargin ||
				lp.topMargin != coverMargin ||
				lp.rightMargin != coverMargin ||
				lp.bottomMargin != coverMargin
			) {
				lp.setMargins(coverMargin, coverMargin, coverMargin, coverMargin)
				itemView.layoutParams = lp
			}
			binding.textViewTitleOverlay.isVisible = false
			binding.viewScrim.isVisible = false
			binding.textViewTitle.text = item.title
			binding.textViewTitle.isVisible = true
			FontAccessor.getTypeface(context)?.let { binding.textViewTitle.typeface = it }
			binding.corners.progressView.setProgress(item.progress, PAYLOAD_PROGRESS_CHANGED in payloads)
			binding.corners.imageViewPin.isVisible = false
			binding.corners.iconsView.isVisible = false
			binding.corners.badge.isVisible = false
			// Load at a stable size derived from the grid cell width (not the transient measured view
			// size), so covers in the ViewPager2-hosted grids stay sharp after rotation/settling.
			val coverWidth = sizeResolver.cellWidth - coverMargin * 2
			if (coverWidth != lastCoverWidth) {
				lastCoverWidth = coverWidth
				lastExactSize = if (coverWidth > 0) {
					Size(coverWidth, coverWidth * 18 / 13)
				} else {
					null
				}
			}
			binding.imageViewCover.exactImageSize = lastExactSize
			if (item.coverUrl.isNullOrBlank()) {
				val letter = item.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
				binding.imageViewCover.setImageDrawable(
					TextDrawable.create(context, letter, com.google.android.material.R.attr.textAppearanceTitleSmall)
				)
			} else {
				binding.imageViewCover.setImageAsync(item.coverUrl, item.manga)
			}
		}
	}
}
