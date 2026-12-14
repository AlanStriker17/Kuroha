package org.koitharu.kotatsu.list.ui.adapter

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.palette.graphics.Palette
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import com.google.android.material.shape.ShapeAppearanceModel
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.GridBadgeKind
import org.koitharu.kotatsu.core.prefs.GridScrimKind
import org.koitharu.kotatsu.core.prefs.GridStyleSpecs
import org.koitharu.kotatsu.core.ui.list.AdapterDelegateClickListenerAdapter
import org.koitharu.kotatsu.core.ui.list.OnListItemClickListener
import org.koitharu.kotatsu.core.ui.image.TextDrawable
import org.koitharu.kotatsu.core.util.ext.getThemeColor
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

private val gridPaletteCache = object : LruCache<String, Int>(64) {}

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
	var boundCoverUrl: String? = null
	val legacyShapeAppearance = binding.imageViewCover.shapeAppearanceModel

	binding.imageViewCover.addImageRequestListener(object : ImageRequest.Listener {

		override fun onSuccess(request: ImageRequest, result: SuccessResult) {
			val url = boundCoverUrl ?: return
			binding.imageViewCover.post {
				if (boundCoverUrl != url) {
					return@post
				}
				val tint = synchronized(gridPaletteCache) { gridPaletteCache.get(url) }
					?: extractPaletteTint(url)
					?: return@post
				val spec = GridStyleSpecs.forStyle(item.gridStyle)
				if (spec.scrim == GridScrimKind.PALETTE_TINT && item.coverUrl == url) {
					binding.viewScrim.background = paletteScrimDrawable(tint)
					binding.viewScrim.isVisible = true
				}
			}
		}

		private fun extractPaletteTint(url: String): Int? {
			val bitmap = (binding.imageViewCover.drawable as? BitmapDrawable)?.bitmap ?: return null
			val tint = runCatching {
				val scale = 48f / maxOf(bitmap.width, bitmap.height)
				val small = if (scale < 1f) {
					Bitmap.createScaledBitmap(
						bitmap,
						(bitmap.width * scale).toInt().coerceAtLeast(1),
						(bitmap.height * scale).toInt().coerceAtLeast(1),
						true,
					)
				} else {
					bitmap
				}
				val swatch = Palette.from(small)
					.maximumColorCount(8)
					.generate()
					.let { it.dominantSwatch ?: it.vibrantSwatch ?: it.mutedSwatch }
				if (small !== bitmap) {
					small.recycle()
				}
				swatch?.rgb
			}.getOrNull() ?: return null
			synchronized(gridPaletteCache) { gridPaletteCache.put(url, tint) }
			return tint
		}
	})

	bind { payloads ->
		if (payloads.isNotEmpty() &&
			PAYLOAD_PROGRESS_CHANGED in payloads &&
			PAYLOAD_ANYTHING_CHANGED !in payloads
		) {
			binding.corners.progressView.setProgress(item.progress, true)
		} else {
			val spec = GridStyleSpecs.forStyle(item.gridStyle)
			val density = context.resources.displayMetrics.density
			val gridMargin = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer)
			val gridMarginIncreased = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer_large)
			if (lastTooltipId != item.id || payloads.isEmpty()) {
				lastTooltipId = item.id
				itemView.setTooltipCompat(item.getSummary(context))
			}
			val coverMargin = when {
				spec.spacingDp != null -> (spec.spacingDp * density).toInt()
				item.isGridSpacingIncreased -> gridMarginIncreased
				else -> gridMargin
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
			binding.textViewTitle.isVisible = true
			applyCoverShape(spec, legacyShapeAppearance, density)
			binding.imageViewCover.strokeWidth = spec.borderWidthDp * density
			if (spec.borderWidthDp > 0f) {
				binding.imageViewCover.strokeColor = ColorStateList.valueOf(
					context.getThemeColor(materialR.attr.colorOutlineVariant),
				)
			}
			binding.imageViewCover.elevation = spec.elevationDp * density
			applyScrim(spec)
			applyTitle(spec, density)
			FontAccessor.getTypeface(context)?.let { binding.textViewTitle.typeface = it }
			binding.corners.progressView.setProgress(item.progress, PAYLOAD_PROGRESS_CHANGED in payloads)
			binding.corners.imageViewPin.isVisible = false
			binding.corners.iconsView.isVisible = false
			if (spec.badge == GridBadgeKind.PILL && item.counter > 0) {
				binding.corners.badge.number = item.counter
				binding.corners.badge.isVisible = true
			} else {
				binding.corners.badge.isVisible = false
			}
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
			boundCoverUrl = item.coverUrl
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

	fun applyCoverShape(
		spec: org.koitharu.kotatsu.core.prefs.GridStyleSpec,
		legacy: ShapeAppearanceModel?,
		density: Float,
	) {
		val top = spec.cornerTopDp
		val bottom = spec.cornerBottomDp
		if (top != null && bottom != null) {
			binding.imageViewCover.shapeAppearanceModel = ShapeAppearanceModel.builder()
				.setTopLeftCornerSize(top * density)
				.setTopRightCornerSize(top * density)
				.setBottomLeftCornerSize(bottom * density)
				.setBottomRightCornerSize(bottom * density)
				.build()
		} else if (legacy != null) {
			binding.imageViewCover.shapeAppearanceModel = legacy
		}
	}

	fun applyScrim(spec: org.koitharu.kotatsu.core.prefs.GridStyleSpec) {
		if (spec.scrim == GridScrimKind.PALETTE_TINT) {
			val url = item.coverUrl
			val tint = url?.let { synchronized(gridPaletteCache) { gridPaletteCache.get(it) } }
				?: context.getThemeColor(materialR.attr.colorPrimary)
			binding.viewScrim.background = paletteScrimDrawable(tint)
			binding.viewScrim.isVisible = true
		} else {
			binding.viewScrim.background = null
			binding.viewScrim.isVisible = false
		}
	}

	fun applyTitle(spec: org.koitharu.kotatsu.core.prefs.GridStyleSpec, density: Float) {
		if (spec.useFooter) {
			binding.textViewTitle.text = if (item.counter > 0) {
				"${item.title} • ${item.counter}"
			} else {
				item.title
			}
			binding.textViewTitle.setBackgroundColor(
				context.getThemeColor(materialR.attr.colorSurfaceContainerHigh),
			)
			binding.textViewTitle.setTextColor(context.getThemeColor(materialR.attr.colorOnSurface))
			binding.textViewTitle.setPadding(
				(12f * density).toInt(),
				(8f * density).toInt(),
				(12f * density).toInt(),
				(8f * density).toInt(),
			)
		} else {
			binding.textViewTitle.text = item.title
			binding.textViewTitle.background = null
			binding.textViewTitle.setTextColor(
				context.getThemeColor(android.R.attr.textColorPrimary),
			)
			binding.textViewTitle.setPadding(
				(2f * density).toInt(),
				(6f * density).toInt(),
				(2f * density).toInt(),
				(6f * density).toInt(),
			)
		}
	}

	fun paletteScrimDrawable(tint: Int): GradientDrawable = GradientDrawable(
		GradientDrawable.Orientation.TOP_BOTTOM,
		intArrayOf(Color.TRANSPARENT, tint and 0x00FFFFFF or (200 shl 24)),
	)
}
