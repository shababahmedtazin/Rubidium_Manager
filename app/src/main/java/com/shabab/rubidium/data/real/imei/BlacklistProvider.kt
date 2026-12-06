package com.shabab.rubidium.data.real.imei

import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * W10.3 — optional PAID blacklist check via IMEI.org (see
 * docs/imei-providers.md §4).
 *
 * Disabled until the user adds their own IMEI.org API key + a
 * service ID (from the provider's own services list) in Settings →
 * Profile → IMEI → Lookup providers. The check sends the FULL
 * IMEI — a blacklist check cannot be done from the TAC alone —
 * so it runs only after the user taps the check AND confirms the
 * cost sheet ("≈ $0.01–0.06 per check, billed by IMEI.org") and
 * the disclosure ("This sends your IMEI to IMEI.org").
 *
 * Rules: HTTPS only, 8 s connect/read timeouts, no redirects
 * (a 3xx is a provider error — never follow to another host),
 * one retry on 5xx only, no logging of the URL / key / IMEI
 * (see [ImeiLogRedaction]). Only the parsed status + date are
 * ever kept; the raw provider response is never cached or stored.
 *
 * IMEI.org returns free-form per-service fields (no fixed
 * blacklist schema in its public docs), so the parser is a
 * documented heuristic: it scans the returned fields for
 * blacklist signals and maps to Clean / Blacklisted / Unknown.
 * Anything it cannot recognise is Unknown — never a guessed Clean.
 */
enum class BlacklistStatus {
    CLEAN,
    BLACKLISTED,
    UNKNOWN
}

enum class BlacklistFailureReason(val label: String) {
    NO_KEY("No API key saved"),
    NO_SERVICE_ID("No service ID saved"),
    INVALID_IMEI("IMEI is not a valid 15-digit number"),
    OFFLINE("No connection"),
    TIMEOUT("Request timed out"),
    QUOTA("Provider rate limit"),
    PROVIDER_ERROR("Provider error"),
    UNRECOGNISED_RESPONSE("Provider answer not recognised")
}

data class BlacklistResult(
    val status: BlacklistStatus,
    val reason: BlacklistFailureReason?,
    val checkedAtEpochMs: Long = System.currentTimeMillis()
)

class ImeiOrgBlacklistProvider {

    companion object {
        const val BASE_URL = "https://api-client.imei.org/api"
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 8_000
        private const val MAX_BODY_BYTES = 256 * 1024
    }

    suspend fun check(
        rawImei: String,
        apiKey: String,
        serviceId: String,
        openConnection: (URL) -> HttpURLConnection? = { url -> url.openConnection() as? HttpURLConnection }
    ): BlacklistResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.NO_KEY)
        }
        if (serviceId.isBlank()) {
            return@withContext BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.NO_SERVICE_ID)
        }
        val digits = extractImeiDigits(rawImei)
        if (digits.length != 15 || !isValidLuhnImei(digits)) {
            return@withContext BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.INVALID_IMEI)
        }
        val query = "apikey=" + URLEncoder.encode(apiKey, "UTF-8") +
            "&service_id=" + URLEncoder.encode(serviceId.trim(), "UTF-8") +
            "&input=" + URLEncoder.encode(digits, "UTF-8")
        val url = URL("$BASE_URL/submit?$query")
        var attempt = 0
        while (attempt < 2) {
            attempt++
            var conn: HttpURLConnection? = null
            try {
                conn = openConnection(url)
                if (conn == null) {
                    return@withContext BlacklistResult(
                        BlacklistStatus.UNKNOWN, BlacklistFailureReason.PROVIDER_ERROR
                    )
                }
                conn.connectTimeout = CONNECT_TIMEOUT_MS
                conn.readTimeout = READ_TIMEOUT_MS
                conn.instanceFollowRedirects = false
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", "application/json")
                val code = conn.responseCode
                when {
                    code in 200..299 -> {
                        val body = readCapped(conn)
                        return@withContext BlacklistResponseParser.parse(body)
                    }
                    code == 429 -> {
                        return@withContext BlacklistResult(
                            BlacklistStatus.UNKNOWN, BlacklistFailureReason.QUOTA
                        )
                    }
                    code in 300..399 -> {
                        // Never follow a redirect to another host.
                        return@withContext BlacklistResult(
                            BlacklistStatus.UNKNOWN, BlacklistFailureReason.PROVIDER_ERROR
                        )
                    }
                    code in 500..599 && attempt == 1 -> {
                        // One retry on 5xx, then fall through to the error.
                    }
                    else -> {
                        return@withContext BlacklistResult(
                            BlacklistStatus.UNKNOWN, BlacklistFailureReason.PROVIDER_ERROR
                        )
                    }
                }
            } catch (e: java.net.SocketTimeoutException) {
                return@withContext BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.TIMEOUT)
            } catch (_: IOException) {
                return@withContext BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.OFFLINE)
            } catch (_: Exception) {
                return@withContext BlacklistResult(
                    BlacklistStatus.UNKNOWN, BlacklistFailureReason.PROVIDER_ERROR
                )
            } finally {
                runCatching { conn?.disconnect() }
            }
            // Only a 5xx on attempt 1 falls through to here; the
            // loop runs once more, and a second 5xx returns via the
            // `else` branch above.
        }
        return@withContext BlacklistResult(
            BlacklistStatus.UNKNOWN, BlacklistFailureReason.PROVIDER_ERROR
        )
    }

    private fun readCapped(conn: HttpURLConnection): String {
        val bytes = conn.inputStream.use { stream ->
            val buffer = ByteArray(MAX_BODY_BYTES + 1)
            var read = 0
            while (read <= MAX_BODY_BYTES) {
                val n = stream.read(buffer, read, buffer.size - read)
                if (n == -1) break
                read += n
            }
            buffer.copyOf(read.coerceAtMost(MAX_BODY_BYTES))
        }
        return bytes.toString(Charsets.UTF_8)
    }
}

/**
 * Pure parser for IMEI.org `/submit` (and `/track`) responses.
 *
 * Envelope: `{"status":1,"response":{"services":[{...}]}}`.
 * The service objects are free-form key/value fields, so the
 * parser collects every string value under a blacklist-ish key
 * (name contains "blacklist", "gsma", "lost" or "stolen") plus
 * any value that literally says "blacklisted", then:
 * - any blacklisted signal ("blacklist", "lost", "stolen",
 *   "blocked", "reported" — excluding "not blacklisted") →
 *   BLACKLISTED;
 * - else any clean signal ("clean", "not blacklisted",
 *   "not found", "no record", "not reported") → CLEAN;
 * - else UNKNOWN with UNRECOGNISED_RESPONSE.
 *
 * A non-1 `status` is a provider error (e.g. bad key, no credits).
 * The response body is never stored — callers keep only the
 * [BlacklistResult] status + date.
 */
object BlacklistResponseParser {

    fun parse(body: String): BlacklistResult {
        val root = runCatching { JSONObject(body) }.getOrNull()
            ?: return BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.UNRECOGNISED_RESPONSE)
        if (root.optInt("status", 0) != 1) {
            return BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.PROVIDER_ERROR)
        }
        val services = root.optJSONObject("response")?.optJSONArray("services")
            ?: return BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.UNRECOGNISED_RESPONSE)
        if (services.length() == 0) {
            return BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.UNRECOGNISED_RESPONSE)
        }
        val fields = ArrayList<Pair<String, String>>()
        for (i in 0 until services.length()) {
            collectStrings(services.optJSONObject(i), "", fields)
        }
        var sawBlacklisted = false
        var sawClean = false
        for ((key, value) in fields) {
            val keyLower = key.lowercase()
            val valueLower = value.lowercase().trim()
            // "Not blacklisted" contains "blacklisted" — the negation
            // must be checked first, or every clean phone reads as
            // blacklisted.
            if (valueLower.contains("not blacklisted")) {
                sawClean = true
                continue
            }
            if (valueLower.contains("blacklisted")) {
                sawBlacklisted = true
                continue
            }
            val isBlacklistField = keyLower.contains("blacklist") ||
                keyLower.contains("gsma") ||
                keyLower.contains("lost") ||
                keyLower.contains("stolen")
            if (!isBlacklistField) continue
            when {
                valueLower.contains("not reported") ||
                    valueLower.contains("no record") ||
                    valueLower.contains("not found") ||
                    valueLower.contains("clean") -> sawClean = true
                // A bare "No" under a "Lost/Stolen" key means NOT
                // lost — only affirmative values count as a hit.
                isAffirmative(valueLower) &&
                    (valueLower.contains("lost") ||
                        valueLower.contains("stolen") ||
                        valueLower.contains("blocked") ||
                        valueLower.contains("reported") ||
                        valueLower.contains("blacklist")) -> sawBlacklisted = true
            }
        }
        return when {
            sawBlacklisted -> BlacklistResult(BlacklistStatus.BLACKLISTED, null)
            sawClean -> BlacklistResult(BlacklistStatus.CLEAN, null)
            else -> BlacklistResult(BlacklistStatus.UNKNOWN, BlacklistFailureReason.UNRECOGNISED_RESPONSE)
        }
    }

    /**
     * False when the value is a bare negation ("No", "None",
     * "False", "0", "No …", "Not …") — a "Lost/Stolen: No" row
     * must not read as a blacklist hit.
     */
    private fun isAffirmative(valueLower: String): Boolean {
        val t = valueLower.trim()
        return t != "no" && t != "none" && t != "false" && t != "0" &&
            !t.startsWith("no ") && !t.startsWith("not ")
    }

    /** Collects (key, string value) pairs, one level into nested objects. */
    private fun collectStrings(obj: JSONObject?, prefix: String, out: MutableList<Pair<String, String>>) {
        if (obj == null) return
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            val fullKey = if (prefix.isEmpty()) key else "$prefix.$key"
            if (value is String) {
                out.add(fullKey to value)
            } else if (value is JSONObject) {
                collectStrings(value, fullKey, out)
            } else if (value is Number || value is Boolean) {
                out.add(fullKey to value.toString())
            }
            // JSONArray / JSONObject.NULL / null: not a blacklist signal.
        }
    }
}
