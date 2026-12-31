package org.koitharu.kotatsu.mihon

import org.koitharu.kotatsu.mihon.MihonExtensionLoader.Companion.getSignatures

sealed class ExtensionSignatureResult {
    data object Match : ExtensionSignatureResult()
    data object Mismatch : ExtensionSignatureResult()
    data object NoFingerprint : ExtensionSignatureResult()
    data object Unsigned : ExtensionSignatureResult()
}

/**
 * Verifies an APK's signing certificate SHA-256 hashes against a repository's published
 * [signingKeyFingerprint][org.koitharu.kotatsu.mihon.model.ExternalRepoInfo.fingerprint].
 *
 * Both sides are normalized (colons and whitespace stripped, lowercased) before comparison.
 * A match occurs when the store fingerprint equals ANY of the APK's certificate hashes.
 */
object ExtensionSignatureVerifier {

    /**
     * @param apkSignatureSha256s SHA-256 hashes of the APK's signing certificates, as produced by
     * [getSignatures].
     * @param storeFingerprint the repository's published signing key fingerprint, or null if the
     * repo does not publish one.
     */
    fun verify(apkSignatureSha256s: Collection<String>, storeFingerprint: String?): ExtensionSignatureResult {
        if (apkSignatureSha256s.isEmpty()) {
            return ExtensionSignatureResult.Unsigned
        }
        val normalizedStore = normalize(storeFingerprint) ?: return ExtensionSignatureResult.NoFingerprint
        return if (apkSignatureSha256s.any { normalize(it) == normalizedStore }) {
            ExtensionSignatureResult.Match
        } else {
            ExtensionSignatureResult.Mismatch
        }
    }

    private fun normalize(value: String?): String? = value?.replace(Regex("[\\s:]+"), "")?.lowercase()?.takeUnless { it.isEmpty() }
}
