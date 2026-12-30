package org.koitharu.kotatsu.core.image

import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView

object TransitionBitmapSafety {
	fun makeSafe(root: View): Boolean {
		val safe = booleanArrayOf(true)
		visit(root, safe)
		return safe[0]
	}

	private fun visit(view: View, safe: BooleanArray) {
		copyHardwareBitmaps(view.background, safe)
		copyHardwareBitmaps(view.foreground, safe)
		(view as? ImageView)?.let { copyHardwareBitmaps(it.drawable, safe) }
		if (view is ViewGroup) {
			for (index in 0 until view.childCount) {
				visit(view.getChildAt(index), safe)
			}
		}
	}

	private fun copyHardwareBitmaps(drawable: Drawable?, safe: BooleanArray) {
		when (drawable) {
			is BitmapDrawable -> {
				val bitmap = drawable.bitmap
				if (HardwareBitmap.isHardware(bitmap)) {
					drawable.setBitmap(HardwareBitmap.copyToSoftware(bitmap))
				}
			}

			is LayerDrawable -> {
				for (index in 0 until drawable.numberOfLayers) {
					copyHardwareBitmaps(drawable.getDrawable(index), safe)
				}
			}
		}
	}
}
