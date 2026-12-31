package org.koitharu.kotatsu.list.ui.adapter

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.palette.graphics.Palette
import androidx.recyclerview.widget.RecyclerView

import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import com.google.android.material.shape.ShapeAppearanceModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.pow
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.image.HardwareBitmap
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.GridBadgeKind
import org.koitharu.kotatsu.core.prefs.GridScrimKind
import org.koitharu.kotatsu.core.prefs.GridStyleSpec
import org.koitharu.kotatsu.core.prefs.GridStyleSpecs
import org.koitharu.kotatsu.core.prefs.LibraryGridStyle
import org.koitharu.kotatsu.core.ui.list.AdapterDelegateClickListenerAdapter
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.ui.image.TextDrawable
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.core.util.ext.setTooltipCompat
import org.koitharu.kotatsu.core.util.ext.toBitmapOrNull
import org.koitharu.kotatsu.fonts.FontAccessor
import org.koitharu.kotatsu.databinding.ItemMangaGridBinding
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_ANYTHING_CHANGED
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_COUNTER_CHANGED
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_TINT
import org.koitharu.kotatsu.list.ui.ListModelDiffCallback.Companion.PAYLOAD_PROGRESS_CHANGED
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.MangaGridModel
import org.koitharu.kotatsu.list.ui.model.MangaListModel
import org.koitharu.kotatsu.list.ui.size.ItemSizeResolver
import com.google.android.material.R as materialR

private val gridTintCache = object : LruCache<String, Int>(64) {}

private val gridTintScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private const val WHITE_CONTRAST_LUMINANCE_LIMIT = 0.1833f

private fun relativeLuminance(color: Int): Float = ColorUtils.calculateLuminance(color).toFloat()

private fun darkenForWhiteText(color: Int): Int {
	var result = color
	var fraction = 0f
	while (relativeLuminance(result) > WHITE_CONTRAST_LUMINANCE_LIMIT && fraction < 0.9f) {
		fraction += 0.1f
		val keep = 1f - fraction
		result = Color.rgb(
			(Color.red(color) * keep).toInt(),
			(Color.green(color) * keep).toInt(),
			(Color.blue(color) * keep).toInt(),
		)
	}
	return result
}

private fun extractGridTint(bitmap: Bitmap): Int? {
	val source = HardwareBitmap.copyToSoftware(bitmap)
	val scale = 64f / maxOf(source.width, source.height)
	val small = if (scale < 1f) {
		Bitmap.createScaledBitmap(
			source,
			(source.width * scale).toInt().coerceAtLeast(1),
			(source.height * scale).toInt().coerceAtLeast(1),
			true,
		)
	} else {
		source
	}
	return try {
		val swatch = Palette.from(small)
			.maximumColorCount(8)
			.generate()
			.let { it.dominantSwatch ?: it.vibrantSwatch ?: it.mutedSwatch }
		swatch?.let { darkenForWhiteText(it.rgb) }
	} finally {
		if (small !== source) {
			small.recycle()
		}
	}
}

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
	binding.imageViewCover.crossfadeDurationFactor = 0f

	val coverContainer = binding.imageViewCover.parent as? FrameLayout
	val pill = LayoutInflater.from(context).inflate(R.layout.item_unread_pill, coverContainer, false) as TextView
	coverContainer?.addView(pill)

	FontAccessor.getTypeface(context)?.let { pill.typeface = it }

	val updateNewChapters: (Int) -> Unit = { count ->
		val res = context.resources
		pill.text = if (count > 99) "99+" else count.toString()
		pill.contentDescription = if (count > 0) {
			res.getQuantityString(R.plurals.unread_count_pill, count, count)
		} else null
		pill.isVisible = count > 0
		pill.importantForAccessibility = if (count > 0) {
			View.IMPORTANT_FOR_ACCESSIBILITY_YES
		} else {
			View.IMPORTANT_FOR_ACCESSIBILITY_NO
		}
	}

	val legacyShapeAppearance = binding.imageViewCover.shapeAppearanceModel
	val legacyScrimHeightPx = binding.viewScrim.layoutParams.height
	var boundCoverUrl: String? = null
	var lastTintSpec: GridStyleSpec? = null

	val applyTintScrim: (GridStyleSpec, Int?) -> Unit = { spec, tint ->
		val density = context.resources.displayMetrics.density
		val base = tint ?: context.getThemeColor(materialR.attr.colorSurfaceVariant)
		binding.viewScrim.background = GradientDrawable(
			GradientDrawable.Orientation.TOP_BOTTOM,
			intArrayOf(Color.TRANSPARENT, base and 0x00FFFFFF or (200 shl 24)),
		)
		binding.viewScrim.layoutParams.height = (spec.scrimHeightDp * density).toInt()
		binding.viewScrim.isVisible = true
	}

	val holderScope = this
	binding.imageViewCover.addImageRequestListener(object : ImageRequest.Listener {

		override fun onSuccess(request: ImageRequest, result: SuccessResult) {
			val url = request.data as? String ?: return
			if (url.isBlank() ||
				holderScope.item.gridStyle != LibraryGridStyle.DYNAMIC_GRADIENT_TINT
			) {
				return
			}
			val bitmap = result.toBitmapOrNull()
				?: (holderScope.binding.imageViewCover.drawable as? BitmapDrawable)?.bitmap
				?: return
			gridTintScope.launch {
				val tint = runCatching { extractGridTint(bitmap) }.getOrNull() ?: return@launch
				synchronized(gridTintCache) { gridTintCache.put(url, tint) }
				binding.imageViewCover.post {
					if (boundCoverUrl != url ||
						holderScope.item.gridStyle != LibraryGridStyle.DYNAMIC_GRADIENT_TINT
					) {
						return@post
					}
					val recyclerView = holderScope.itemView.parent as? RecyclerView ?: return@post
					val position = recyclerView.getChildAdapterPosition(holderScope.itemView)
					if (position == RecyclerView.NO_POSITION) {
						return@post
					}
					if (recyclerView.isComputingLayout) {
						recyclerView.post {
							if (boundCoverUrl != url ||
								holderScope.item.gridStyle != LibraryGridStyle.DYNAMIC_GRADIENT_TINT
							) {
								return@post
							}
							val deferredPosition = recyclerView.getChildAdapterPosition(holderScope.itemView)
							if (deferredPosition != RecyclerView.NO_POSITION) {
								recyclerView.adapter?.notifyItemChanged(deferredPosition, PAYLOAD_TINT)
							}
						}
					} else {
						recyclerView.adapter?.notifyItemChanged(position, PAYLOAD_TINT)
					}
				}
			}
		}
	})

	var lastTooltipId = Long.MIN_VALUE
	var lastCoverWidth = -1
	var lastExactSize: Size? = null

	bind { payloads ->
		val flatPayloads = payloads.flatMap { (it as? Iterable<*>) ?: listOf(it) }
		val spec by lazy { GridStyleSpecs.forStyle(item.gridStyle) }
		val showPill by lazy { spec.badge == GridBadgeKind.PILL }
		if (PAYLOAD_TINT in flatPayloads && PAYLOAD_ANYTHING_CHANGED !in flatPayloads) {
			val tintSpec = lastTintSpec ?: spec
			if (!item.coverUrl.isNullOrBlank() &&
				item.gridStyle == LibraryGridStyle.DYNAMIC_GRADIENT_TINT
			) {
				val tint = synchronized(gridTintCache) { gridTintCache.get(item.coverUrl) }
				applyTintScrim(tintSpec, tint)
			}
			if (PAYLOAD_PROGRESS_CHANGED in flatPayloads) {
				binding.corners.progressView.setProgress(item.progress, true)
			}
			if (PAYLOAD_COUNTER_CHANGED in flatPayloads && tintSpec.badge == GridBadgeKind.PILL) {
				updateNewChapters(item.counter)
			}
		} else if (flatPayloads.isNotEmpty() &&
			PAYLOAD_ANYTHING_CHANGED !in flatPayloads &&
			(PAYLOAD_PROGRESS_CHANGED in flatPayloads || PAYLOAD_COUNTER_CHANGED in flatPayloads)
		) {
			if (PAYLOAD_PROGRESS_CHANGED in flatPayloads) {
				binding.corners.progressView.setProgress(item.progress, true)
			}
			if (PAYLOAD_COUNTER_CHANGED in flatPayloads && showPill) {
				updateNewChapters(item.counter)
			}
		} else {
			if (lastTooltipId != item.id || payloads.isEmpty()) {
				lastTooltipId = item.id
				itemView.setTooltipCompat(item.getSummary(context))
			}
			val isDynamicTint = spec.scrim == GridScrimKind.PALETTE_TINT
			val density = context.resources.displayMetrics.density
			val gridMargin = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer)
			val gridMarginIncreased = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer_large)
			val spacing = spec.spacingDp
			val coverMargin = if (isDynamicTint && spacing != null) {
				(spacing * density).toInt()
			} else if (item.isGridSpacingIncreased) {
				gridMarginIncreased
			} else {
				gridMargin
			}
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
			val cornerTopDp = spec.cornerTopDp
			val cornerBottomDp = spec.cornerBottomDp
			if (isDynamicTint && cornerTopDp != null && cornerBottomDp != null) {
				val cornerTopPx = cornerTopDp * density
				val cornerBottomPx = cornerBottomDp * density
				binding.imageViewCover.shapeAppearanceModel = ShapeAppearanceModel.builder()
					.setTopLeftCornerSize(cornerTopPx)
					.setTopRightCornerSize(cornerTopPx)
					.setBottomLeftCornerSize(cornerBottomPx)
					.setBottomRightCornerSize(cornerBottomPx)
					.build()
			} else if (legacyShapeAppearance != null) {
				binding.imageViewCover.shapeAppearanceModel = legacyShapeAppearance
			}
			if (isDynamicTint && !item.coverUrl.isNullOrBlank()) {
				lastTintSpec = spec
				val cachedTint = synchronized(gridTintCache) { gridTintCache.get(item.coverUrl) }
				applyTintScrim(spec, cachedTint)
			} else {
				binding.viewScrim.background = null
				binding.viewScrim.layoutParams.height = legacyScrimHeightPx
				binding.viewScrim.isVisible = false
			}
			if (showPill) {
				val density = context.resources.displayMetrics.density
				val radius = spec.pillCornerRadiusDp * density
				(pill.background as GradientDrawable).cornerRadius = radius
				val inset = (spec.pillInsetDp * density).toInt()
				pill.setPadding(inset, (2f * density).toInt(), inset, (2f * density).toInt())
				val margin = inset
				(pill.layoutParams as FrameLayout.LayoutParams).apply {
					marginEnd = margin
					bottomMargin = margin
				}
				updateNewChapters(item.counter)
			} else {
				pill.isVisible = false
			}
			binding.textViewTitle.text = item.title
			binding.textViewTitle.isVisible = true
			binding.corners.progressView.setProgress(item.progress, PAYLOAD_PROGRESS_CHANGED in flatPayloads)
			binding.corners.imageViewPin.isVisible = false
			binding.corners.iconsView.isVisible = false
			binding.corners.badge.isVisible = false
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
			boundCoverUrl = item.coverUrl
			if (item.coverUrl.isNullOrBlank()) {
				val letter = item.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
				binding.imageViewCover.setImageDrawable(
					TextDrawable.create(context, letter, com.google.android.material.R.attr.textAppearanceTitleSmall)
				)
			} else {
				binding.imageViewCover.allowHardware = false
				binding.imageViewCover.setImageAsync(item.coverUrl, item.manga)
			}
		}
	}
}
