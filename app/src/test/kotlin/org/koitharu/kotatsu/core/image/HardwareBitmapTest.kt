package org.koitharu.kotatsu.core.image

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HardwareBitmapTest {

	@Test
	fun `detects hardware bitmap`() {
		val hardware = Bitmap.createBitmap(1, 1, Bitmap.Config.HARDWARE)
		val software = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
		assertTrue(HardwareBitmap.isHardware(hardware))
		assertFalse(HardwareBitmap.isHardware(software))
	}

	@Test
	fun `copies hardware bitmap to software`() {
		val hardware = Bitmap.createBitmap(1, 1, Bitmap.Config.HARDWARE)
		val copy = HardwareBitmap.copyToSoftware(hardware)
		assertNotSame(hardware, copy)
		assertEquals(Bitmap.Config.ARGB_8888, copy.config)
		assertFalse(HardwareBitmap.isHardware(copy))
	}

	@Test
	fun `leaves software bitmap unchanged`() {
		val software = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
		assertSame(software, HardwareBitmap.copyToSoftware(software))
	}
}
