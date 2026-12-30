package org.koitharu.kotatsu.core.image

internal object CoverBitmapPolicy {
	fun allowHardwareForListCovers(): Boolean = false
	fun allowHardwareForGlobalCoil(): Boolean = true
}
