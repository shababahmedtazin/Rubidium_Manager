package com.shabab.rubidium

import com.shabab.rubidium.data.real.apps.CertificateInfo
import java.util.Base64
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W7.2 — the test certificate is a real self-signed cert generated with
 * openssl (CN=Test App, O=Rubidium Test, C=BD, 2026-12-05 → 2027-12-05);
 * the expected fingerprints come from `openssl x509 -fingerprint`.
 */
class CertificateInfoTest {

    companion object {
        const val TEST_CERT_DER_B64: String =
            "MIIDUTCCAjmgAwIBAgIUUCHR2CKX/04AoGS9IgxR3zObSJswDQYJKoZIhvcNAQELBQAwODERMA8GA1UEAwwIVGVzdCBBcHAxFjAUBgNVBAoMDVJ1YmlkaXVtIFRlc3QxCzAJBgNVBAYTAkJEMB4XDTI2MTIwNTE2MzEyNVoXDTI3MTIwNTE2MzEyNVowODERMA8GA1UEAwwIVGVzdCBBcHAxFjAUBgNVBAoMDVJ1YmlkaXVtIFRlc3QxCzAJBgNVBAYTAkJEMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA7MrdGh9DYaR7NtkX+vDfw4ztOkfaFtV3ouZpZHBZOJvywmTy1rKtmVdMERIm4Qr21NGfDQz1q/vR2gGOUsZNP2c6CIfwr98XZh00Kzd4sdLF9q4KUKuC9lLj1QhuPXoOvhJNH4VUk3JrE4tN4SWsdUDOmEFr0hPrwVG/0PUV4pge8GTXcqar15qIbBEGDxioR+FBdtI2lQHscOQHJiK5SZ0kFiBHyRAqzaKjswVqFOzabPj+WZOLi0L5MpbB8nukHRj+sfFVz9EYcBAK76MxMJHvd31CAhMiN1L1cVbutrcFluUUiqigL7svA9NgLj8S/RJxKjf1uSsVYvavHjenVQIDAQABo1MwUTAdBgNVHQ4EFgQU7qGfx7soWypzbBYd70dW5wb7gqwwHwYDVR0jBBgwFoAU7qGfx7soWypzbBYd70dW5wb7gqwwDwYDVR0TAQH/BAUwAwEB/zANBgkqhkiG9w0BAQsFAAOCAQEADrjCYXRdkpmZSbz8gI4/NYjGiVXgb4Owwuy9XaWgYcMmsmBEq01ff2Bd/Xunz6AUblhfWK5pzyfQlZeCkNSkZXdnZ1Gz1qN1vlIa9hIhe/6xFII8/waICpBUBDdAkH45WUhgs6JKCvtL1TbsiFlJqNsZeY2B76nYi7/I94N2kj90/wb/JDjQXZ012DJ6K2XV+msvRNm4Mj0vj8pq/TNo0zVg3UYSM2k3/zfrkpeSZo+KPp7kxIJqTtLBhGD1La3q1rx/6oLHNnaW9ux3n10F3JOyNCAKK5XwatiaOlXXsCeARfefDf3FnyO56Kc8Ev74QIHGyhCRVKe7GpCqc7SmvA=="
        const val EXPECTED_SHA256: String =
            "DC:61:60:1B:13:26:9D:94:8F:04:4A:3C:14:EA:81:29:BB:17:17:23:D2:CD:41:D4:84:ED:E0:46:39:5B:9B:70"
        const val EXPECTED_SHA1: String =
            "DE:47:C5:B0:6D:94:41:95:54:C3:88:85:3C:5B:30:04:42:5E:52:CB"
    }

    @Test
    fun parsesTestCertificate() {
        val der = Base64.getDecoder().decode(TEST_CERT_DER_B64)
        val cert = CertificateInfo.parseX509Certificate(der)
        assertNotNull(cert)
        val details = CertificateInfo.details(cert!!)
        assertEquals("SHA256withRSA", details.algorithm)
        assertTrue(details.subject.contains("CN=Test App"))
        assertTrue(details.issuer.contains("CN=Test App"))
        assertEquals("2026-12-05", details.validFrom)
        assertEquals("2027-12-05", details.validTo)
        assertEquals(EXPECTED_SHA256, details.sha256Fingerprint)
        assertEquals(EXPECTED_SHA1, details.sha1Fingerprint)
    }

    @Test
    fun garbageBytesReturnNull() {
        assertNull(CertificateInfo.parseX509Certificate(byteArrayOf(1, 2, 3, 4)))
        assertNull(CertificateInfo.parseX509Certificate(ByteArray(0)))
    }

    @Test
    fun fingerprintOfKnownBytes() {
        // SHA-256("abc") = ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad
        assertEquals(
            "BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD",
            CertificateInfo.fingerprint("abc".toByteArray(Charsets.US_ASCII), "SHA-256")
        )
    }

    @Test
    fun formatDateIsUtc() {
        assertEquals("1970-01-01", CertificateInfo.formatDate(Date(0L)))
    }
}
