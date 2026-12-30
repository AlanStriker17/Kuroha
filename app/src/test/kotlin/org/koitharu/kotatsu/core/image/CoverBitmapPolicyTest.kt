package org.koitharu.kotatsu.core.image

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverBitmapPolicyTest {
	@Test
	fun listCoversUseSoftwareBitmaps() {
		assertEquals(false, CoverBitmapPolicy.allowHardwareForListCovers())
	}

	@Test
	fun globalCoilDefaultUnchanged() {
		assertEquals(true, CoverBitmapPolicy.allowHardwareForGlobalCoil())
	}
}
