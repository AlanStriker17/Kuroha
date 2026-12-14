package org.koitharu.kotatsu.core.prefs

import androidx.annotation.Keep
import androidx.annotation.StringRes
import org.koitharu.kotatsu.R

/**
 * Visual variant of the manga grid card. Stored under `grid_style`.
 *
 * [ULTRA_CRISP_HAIRLINE] is the default and intentionally reproduces the merged clean card
 * exactly (title below the cover, no scrim/footer/badges, legacy spacing toggle, current
 * `cover_corner_large` shape). The other variants layer optional decoration on top of that
 * same card; see [GridStyleSpec] for the single source of truth shared by the adapter and
 * the picker previews.
 */
@Keep
enum class LibraryGridStyle(@StringRes val labelRes: Int) {
	ULTRA_CRISP_HAIRLINE(R.string.grid_style_ultra_crisp_hairline),
	SEAMLESS_ATTACHED_DOCK(R.string.grid_style_seamless_attached_dock),
	EDITORIAL_GALLERY_FRAME(R.string.grid_style_editorial_gallery_frame),
	DYNAMIC_GRADIENT_TINT(R.string.grid_style_dynamic_gradient_tint),
	FLOATING_ELEVATION_CARD(R.string.grid_style_floating_elevation_card),
	;

	companion object {
		val DEFAULT: LibraryGridStyle = ULTRA_CRISP_HAIRLINE
	}
}

/** How the unread counter is shown for a style. */
enum class GridBadgeKind {

	/** Counter is not drawn on the card. */
	HIDDEN,

	/** Counter is appended to the footer title text. */
	FOOTER_TEXT,

	/** Counter is drawn as a floating pill over the cover (existing badge view). */
	PILL,
}

/** Bottom scrim drawn over the lower part of the cover. */
enum class GridScrimKind {

	/** No scrim. */
	NONE,

	/** Bottom gradient wash tinted from the cover palette. */
	PALETTE_TINT,
}

/**
 * Resolved visuals for one [LibraryGridStyle]. All dimensions are dp.
 *
 * [spacingDp] `null` keeps the legacy behaviour (`grid_spacing_outer`, or
 * `grid_spacing_outer_large` when the increased-spacing toggle is on). [cornerTopDp] /
 * [cornerBottomDp] `null` keeps the cover's XML shape appearance; values are applied
 * programmatically by the adapter so `item_manga_grid.xml` never changes.
 */
data class GridStyleSpec(
	val style: LibraryGridStyle,
	val spacingDp: Float?,
	val cornerTopDp: Float?,
	val cornerBottomDp: Float?,
	val borderWidthDp: Float,
	val useFooter: Boolean,
	val scrim: GridScrimKind,
	val elevationDp: Float,
	val badge: GridBadgeKind,
	val scrimHeightDp: Float = 0f,
	val pillCornerRadiusDp: Float = 999f,
	val pillInsetDp: Float = 6f,
)

/**
 * Single resolver for grid-card visuals, used by both `MangaGridItemAD` and the
 * `GridStylePickerSheet` previews so the two cannot drift.
 */
object GridStyleSpecs {

	fun forStyle(style: LibraryGridStyle): GridStyleSpec = when (style) {
		// Byte-for-byte the merged clean card: legacy spacing, XML cover shape, title below,
		// no border/footer/scrim/shadow/badges. The HAIRLINE blurb's 6dp corners and scrim are
		// deliberately not applied here — the no-regression constraint for the default wins.
		LibraryGridStyle.ULTRA_CRISP_HAIRLINE -> GridStyleSpec(
			style = style,
			spacingDp = null,
			cornerTopDp = null,
			cornerBottomDp = null,
			borderWidthDp = 0f,
			useFooter = false,
			scrim = GridScrimKind.NONE,
			elevationDp = 0f,
			badge = GridBadgeKind.HIDDEN,
		)

		LibraryGridStyle.SEAMLESS_ATTACHED_DOCK -> GridStyleSpec(
			style = style,
			spacingDp = 4f,
			cornerTopDp = 12f,
			cornerBottomDp = 0f,
			borderWidthDp = 0f,
			useFooter = true,
			scrim = GridScrimKind.NONE,
			elevationDp = 0f,
			badge = GridBadgeKind.FOOTER_TEXT,
		)

		LibraryGridStyle.EDITORIAL_GALLERY_FRAME -> GridStyleSpec(
			style = style,
			spacingDp = 8f,
			cornerTopDp = 4f,
			cornerBottomDp = 4f,
			borderWidthDp = 1f,
			useFooter = false,
			scrim = GridScrimKind.NONE,
			elevationDp = 0f,
			badge = GridBadgeKind.HIDDEN,
		)

		LibraryGridStyle.DYNAMIC_GRADIENT_TINT -> GridStyleSpec(
			style = style,
			spacingDp = 4f,
			cornerTopDp = 14f,
			cornerBottomDp = 14f,
			borderWidthDp = 0f,
			useFooter = false,
			scrim = GridScrimKind.PALETTE_TINT,
			elevationDp = 0f,
			badge = GridBadgeKind.HIDDEN,
			scrimHeightDp = 64f,
		)

		LibraryGridStyle.FLOATING_ELEVATION_CARD -> GridStyleSpec(
			style = style,
			spacingDp = 6f,
			cornerTopDp = 14f,
			cornerBottomDp = 14f,
			borderWidthDp = 0f,
			useFooter = false,
			scrim = GridScrimKind.NONE,
			elevationDp = 4f,
			badge = GridBadgeKind.PILL,
		)
	}
}
