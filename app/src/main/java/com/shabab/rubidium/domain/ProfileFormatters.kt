package com.shabab.rubidium.domain

private val IMEI_GROUP_REGEX = Regex("""(?<!\d)(?:\d[\s\-]?){14}\d(?!\d)""")

fun sanitizeUserNameInput(raw: String): String {
    return raw.filter { ch ->
        ch.isLetter() || ch == ' ' || ch == '\'' || ch == '\u2019'
    }.take(24)
}

fun normalizeUserName(raw: String): String {
    return raw.filter { ch ->
        ch.isLetter() || ch == ' ' || ch == '\'' || ch == '\u2019'
    }.trim().take(24)
}

/**
 * Returns possessive owner prefix using typographic apostrophe:
 * - "Shabab" -> "Shabab’s"
 * - "Lucas" -> "Lucas’"
 * - blank / skipped -> "My"
 */
fun possessiveOwner(userName: String?): String {
    val clean = normalizeUserName(userName.orEmpty())
    if (clean.isEmpty()) return "My"
    return if (clean.endsWith('s', ignoreCase = true)) {
        "$clean\u2019"
    } else {
        "$clean\u2019s"
    }
}

/**
 * Accepts spaces, hyphens, and pasted surrounding text, extracting a 15-digit IMEI candidate if present.
 */
fun extractImeiDigits(raw: String): String {
    val group = IMEI_GROUP_REGEX.find(raw)
    if (group != null) {
        return group.value.filter { it.isDigit() }.take(15)
    }
    return raw.filter { it.isDigit() }
}

fun isValidLuhnImei(raw: String): Boolean {
    val digits = extractImeiDigits(raw)
    if (digits.length != 15) return false
    var sum = 0
    for (i in 0 until 15) {
        val n = digits[14 - i] - '0'
        val v = if (i % 2 == 1) {
            val doubled = n * 2
            if (doubled > 9) doubled - 9 else doubled
        } else {
            n
        }
        sum += v
    }
    return sum % 10 == 0
}
