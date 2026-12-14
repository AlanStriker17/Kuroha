package org.koitharu.kotatsu.list.ui.adapter

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import coil3.size.Size
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.list.AdapterDelegateClickListenerAdapter
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.ui.image.TextDrawable
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.core.util.ext.setTooltipCompat
import org.koitharu.kotatsu.fonts.FontAccessor
import org.koitharu.kotatsu.databinding.ItemMangaGridBinding
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_ANYTHING_CHANGED
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_COUNTER_CHANGED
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

	FontAccessor.getTypeface(context)?.let { binding.textViewTitle.typeface = it }

	val newChaptersPill = TextView(context).apply {
		val density = resources.displayMetrics.density
		textSize = 10f
		setTextColor(context.getThemeColor(materialR.attr.colorOnSurfaceVariant))
		FontAccessor.getTypeface(context)?.let { typeface = it }
		gravity = Gravity.CENTER
		setPadding(
			(6f * density).toInt(),
			(2f * density).toInt(),
			(6f * density).toInt(),
			(2f * density).toInt(),
		)
		background = GradientDrawable().apply {
			shape = GradientDrawable.RECTANGLE
			cornerRadius = 999f * density
			setColor(context.getThemeColor(materialR.attr.colorSurfaceContainerHighest))
		}
		isVisible = false
		layoutParams = FrameLayout.LayoutParams(
			ViewGroup.LayoutParams.WRAP_CONTENT,
			ViewGroup.LayoutParams.WRAP_CONTENT,
			Gravity.BOTTOM or Gravity.END,
		).apply {
			val margin = (6f * density).toInt()
			marginEnd = margin
			bottomMargin = margin
		}
	}
	(binding.imageViewCover.parent as? ViewGroup)?.addView(newChaptersPill)

	val updateNewChapters: (Int) -> Unit = { count ->
		newChaptersPill.text = if (count > 99) "99+" else count.toString()
		newChaptersPill.isVisible = count > 0
	}

	var lastTooltipId = Long.MIN_VALUE
	var lastCoverWidth = -1
	var lastExactSize: Size? = null

	bind { payloads ->
		val flatPayloads = payloads.flatMap { (it as? Iterable<*>) ?: listOf(it) }
		if (flatPayloads.isNotEmpty() &&
			PAYLOAD_ANYTHING_CHANGED !in flatPayloads &&
			(PAYLOAD_PROGRESS_CHANGED in flatPayloads || PAYLOAD_COUNTER_CHANGED in flatPayloads)
		) {
			if (PAYLOAD_PROGRESS_CHANGED in flatPayloads) {
				binding.corners.progressView.setProgress(item.progress, true)
			}
			if (PAYLOAD_COUNTER_CHANGED in flatPayloads) {
				updateNewChapters(item.counter)
			}
		} else {
			if (lastTooltipId != item.id || payloads.isEmpty()) {
				lastTooltipId = item.id
				itemView.setTooltipCompat(item.getSummary(context))
			}
			val gridMargin = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer)
			val gridMarginIncreased = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer_large)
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
			binding.corners.progressView.setProgress(item.progress, PAYLOAD_PROGRESS_CHANGED in flatPayloads)
			binding.corners.imageViewPin.isVisible = false
			binding.corners.iconsView.isVisible = false
			binding.corners.badge.isVisible = false
			updateNewChapters(item.counter)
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
