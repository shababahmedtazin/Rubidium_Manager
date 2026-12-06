package com.shabab.rubidium.data.real.imei

/**
 * W10.3 — log redaction for IMEI work.
 *
 * Acceptance check 5: logcat must contain no IMEI / TAC / key
 * strings from Rubidium. No lookup code logs values at all; this
 * helper is the safety net for any message that might embed one
 * (e.g. a provider error body pasted into a log line) — run the
 * message through [redact] before logging.
 *
 * Rules: any run of 8+ digits is an IMEI, TAC, serial or
 * subscriber fragment — replace with `[ID]`; an `apikey=…`
 * query value is replaced with `apikey=***`. Unit-tested in
 * ImeiHelperTest.
 */
object ImeiLogRedaction {

    private val LONG_DIGITS = Regex("\\d{8,}")
    private val API_KEY_PARAM = Regex("(?i)(apikey=)[^&\\s]*")

    fun redact(text: String): String {
        return API_KEY_PARAM.replace(LONG_DIGITS.replace(text, "[ID]"), "$1***")
    }

    /** True when the text still contains a digit run that could be an IMEI/TAC. */
    fun containsDigitRun(text: String): Boolean = LONG_DIGITS.containsMatchIn(text)
}
