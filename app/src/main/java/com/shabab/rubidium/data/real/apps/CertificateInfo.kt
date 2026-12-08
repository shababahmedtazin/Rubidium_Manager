package com.shabab.rubidium.data.real.apps

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * W7.2 — signing-certificate parsing + fingerprints.
 *
 * Pure JVM (java.security / java.text): the DER bytes come from
 * PackageInfo.signingInfo (API 28+) or the legacy signatures array, but
 * everything here is testable with a fixed certificate.
 *
 * Fingerprints are colon-separated upper-case hex, matching what
 * `keytool -printcert` and `openssl x509 -fingerprint` print, so the user
 * can compare them against a developer's published fingerprint.
 */
object CertificateInfo {

    data class Details(
        val algorithm: String,
        val subject: String,
        val issuer: String,
        val validFrom: String,
        val validTo: String,
        val sha256Fingerprint: String,
        val sha1Fingerprint: String
    )

    fun parseX509Certificate(derBytes: ByteArray): X509Certificate? = runCatching {
        CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(derBytes)) as? X509Certificate
    }.getOrNull()

    /** Colon-separated upper-case hex digest (e.g. "AB:12:…"). */
    fun fingerprint(bytes: ByteArray, algorithm: String): String =
        MessageDigest.getInstance(algorithm).digest(bytes)
            .joinToString(":") { "%02X".format(it) }

    fun details(cert: X509Certificate): Details {
        val encoded = runCatching { cert.encoded }.getOrDefault(ByteArray(0))
        return Details(
            algorithm = cert.sigAlgName ?: "",
            subject = cert.subjectX500Principal.name,
            issuer = cert.issuerX500Principal.name,
            validFrom = formatDate(cert.notBefore),
            validTo = formatDate(cert.notAfter),
            sha256Fingerprint = fingerprint(encoded, "SHA-256"),
            sha1Fingerprint = fingerprint(encoded, "SHA-1")
        )
    }

    /** ISO date in UTC, so the day never shifts with the device timezone. */
    fun formatDate(date: Date): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(date)
}
