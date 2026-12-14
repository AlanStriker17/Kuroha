package org.koitharu.kotatsu.core.image

import android.content.Context
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.SizeResolver
import org.koitharu.kotatsu.core.ui.image.TrimTransformation
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.parsers.model.Manga

private val TRIM_TRANSFORMATIONS = listOf(TrimTransformation())

/**
 * Builds the cache-relevant parts of a cover [ImageRequest]: data, manga extras, resolved size,
 * scale, bitmap config, and trim transformation. Display-only options (target, lifecycle,
 * listener, placeholder/error/fallback, crossfade) are layered on by the view in
 * `CoilImageView.applyViewOptions`, so bound covers and prefetches sharing this builder produce
 * identical memory/disk cache entries.
 */
internal fun buildCoverRequest(
	context: Context,
	coverUrl: String?,
	manga: Manga?,
	sizeResolver: SizeResolver,
	scale: Scale,
	allowRgb565: Boolean,
	applyTrim: Boolean,
): ImageRequest.Builder = ImageRequest.Builder(context).apply {
	data(coverUrl)
	mangaExtra(manga)
	size(sizeResolver)
	scale(scale)
	// Coil 3 has no FilterQuality builder param (removed after Coil 2); Precision.EXACT is the
	// sharp-decode equivalent: the bitmap is decoded to the requested size instead of leaving
	// scaling to draw time. Grid covers additionally pass an explicit exact size, so they never
	// decode at original size mid-scroll.
	precision(Precision.EXACT)
	allowRgb565(allowRgb565)
	if (applyTrim) {
		transformations(TRIM_TRANSFORMATIONS)
	}
}
