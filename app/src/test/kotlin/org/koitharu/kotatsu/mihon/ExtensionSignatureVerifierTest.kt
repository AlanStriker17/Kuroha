package org.koitharu.kotatsu.mihon

import org.junit.Assert.assertEquals
import org.junit.Test

class ExtensionSignatureVerifierTest {

	private const val MATCH_HASH = "a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6e7f8a9b0"

	@Test
	fun match_whenStoreFingerprintEqualsAnyApkCertHash() {
		assertEquals(
			ExtensionSignatureResult.Match,
			ExtensionSignatureVerifier.verify(
				listOf("deadbeef", MATCH_HASH),
				MATCH_HASH,
			)
		)
	}

	@Test
	fun match_isCaseInsensitive() {
		assertEquals(
			ExtensionSignatureResult.Match,
			ExtensionSignatureVerifier.verify(
				listOf("A1B2C3D4E5F6A7B8C9D0E1F2A3B4C5D6E7F8A9B0"),
				MATCH_HASH,
			)
		)
	}

	@Test
	fun match_ignoresColons() {
		assertEquals(
			ExtensionSignatureResult.Match,
			ExtensionSignatureVerifier.verify(
				listOf("A1:B2:C3:D4:E5:F6:A7:B8:C9:D0:E1:F2:A3:B4:C5:D6:E7:F8:A9:B0"),
				MATCH_HASH,
			)
		)
	}

	@Test
	fun match_ignoresWhitespace() {
		assertEquals(
			ExtensionSignatureResult.Match,
			ExtensionSignatureVerifier.verify(
				listOf("a1 b2 c3 d4 e5 f6 a7 b8 c9 d0 e1 f2 a3 b4 c5 d6 e7 f8 a9 b0"),
				MATCH_HASH,
			)
		)
	}

	@Test
	fun mismatch_whenNoCertHashMatchesStoreFingerprint() {
		assertEquals(
			ExtensionSignatureResult.Mismatch,
			ExtensionSignatureVerifier.verify(
				listOf("deadbeef", "cafebabe"),
				MATCH_HASH,
			)
		)
	}

	@Test
	fun unsigned_whenApkHasNoSignatures() {
		assertEquals(
			ExtensionSignatureResult.Unsigned,
			ExtensionSignatureVerifier.verify(emptyList(), MATCH_HASH)
		)
		assertEquals(
			ExtensionSignatureResult.Unsigned,
			ExtensionSignatureVerifier.verify(emptyList(), null)
		)
	}

	@Test
	fun noFingerprint_whenStorePublishesNoFingerprint() {
		assertEquals(
			ExtensionSignatureResult.NoFingerprint,
			ExtensionSignatureVerifier.verify(listOf(MATCH_HASH), null)
		)
		assertEquals(
			ExtensionSignatureResult.NoFingerprint,
			ExtensionSignatureVerifier.verify(listOf(MATCH_HASH), "")
		)
		assertEquals(
			ExtensionSignatureResult.NoFingerprint,
			ExtensionSignatureVerifier.verify(listOf(MATCH_HASH), "   ")
		)
	}
}
