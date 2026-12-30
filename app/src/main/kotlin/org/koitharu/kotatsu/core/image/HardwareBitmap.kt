package org.koitharu.kotatsu.core.image

import android.graphics.Bitmap

object HardwareBitmap {
	fun isHardware(bitmap: Bitmap): Boolean = bitmap.config == Bitmap.Config.HARDWARE

	fun copyToSoftware(bitmap: Bitmap): Bitmap =
		if (isHardware(bitmap)) bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap else bitmap
}
