package com.shabab.rubidium.data.real.security

/**
 * W7.5 — signing-certificate lineage check for the sideload audit.
 *
 * Pure: unit-tested in SignatureLineageTest.
 *
 * When an app rotates its signing key, Android keeps the old certificate
 * in the APK's signing history, so the previous (baseline) certificate is
 * still present in the current history. When an APK is re-signed by
 * someone else (modded), the history holds only the new certificate and
 * the baseline is gone. So: a changed certificate whose baseline is
 * still in the current history is a legitimate rotation; a changed
 * certificate whose baseline is NOT in the history is a re-sign.
 *
 * Note the prompt's wording ("the new cert is not in
 * signingCertificateHistory") points the same way: a re-signed APK's
 * history does not contain the lineage the old certificate belonged to.
 * We check the baseline against the current history, because that is
 * the check Android's own key-rotation proof makes possible.
 */
object SignatureLineage {

    /**
     * True when the baseline certificate is still in the current signing
     * history — a legitimate key rotation, not a re-sign.
     */
    fun isCertificateRotation(
        baselineSha256: String?,
        currentHistorySha256s: List<String>
    ): Boolean {
        if (baselineSha256.isNullOrBlank()) return false
        return currentHistorySha256s.any { it.equals(baselineSha256, ignoreCase = true) }
    }
}
