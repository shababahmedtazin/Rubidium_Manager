package com.shabab.rubidium.data.real.imei

/**
 * W10.3 — pure TAC-result vs phone matcher.
 *
 * Rules (unit-tested in ImeiHelperTest):
 * - Either side's brand unknown (blank) → brand does not decide.
 * - Both brands known and different after canonicalisation
 *   (lowercase, corporate-suffix stripping, alias map) → DIFFERENT.
 * - Brand matches (or unknown), then the model:
 *   (a) the normalised model strings are equal (ignoring case,
 *       spaces, hyphens) on either side → MATCH. This covers
 *       digit-less models such as "Galaxy Fold".
 *   (b) else any shared token that contains a digit → MATCH.
 *       A digit token is what distinguishes "Galaxy S24" from
 *       "Galaxy S23" and "iPhone 15" from "iPhone 14": the shared
 *       family word ("galaxy", "iphone") alone must NOT match,
 *       or every phone in a family would "match" every TAC.
 * - Brand matches but no model match: DIFFERENT only when the
 *   phone side has a real marketing name (so the TAC names a
 *   different model than the phone in front of us); UNKNOWN when
 *   there is no marketing name, because a bare model code such as
 *   "A142" cannot be compared against TAC naming like
 *   "Phone (2a)" — guessing Different there would be a false
 *   accusation of a cloned IMEI.
 * - No lookup result at all → UNKNOWN (the service maps it to a
 *   reason; this function is only called with a result).
 *
 * Tokens are lowercased alphanumeric runs; single-character tokens
 * are kept only when they are digits ("2" in "Redmi Note 2");
 * generic words (phone, smartphone, mobile, 5g, 4g, lte, dual,
 * sim, android) are dropped.
 */
object ModelMatcher {

    private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9]+")

    private val STOPWORDS = setOf(
        "phone", "smartphone", "mobile", "5g", "4g", "3g", "lte", "nr",
        "dual", "sim", "android", "edition"
    )

    /** Corporate suffixes stripped before brand comparison. */
    private val BRAND_SUFFIX_WORDS = setOf(
        "technology", "technologies", "limited", "ltd", "inc", "corporation",
        "corp", "electronics", "mobile", "communications", "company", "co",
        "global", "group"
    )

    fun compare(
        lookup: TacResult,
        phone: PhoneIdentity,
        aliases: Map<String, String> = BrandAliases.BUILTIN
    ): ModelMatchStatus {
        val lookupBrand = canonicalBrand(lookup.brand, aliases)
        val phoneBrand = canonicalBrand(phone.manufacturer, aliases)
        if (lookupBrand.isNotEmpty() && phoneBrand.isNotEmpty() && lookupBrand != phoneBrand) {
            return ModelMatchStatus.DIFFERENT
        }
        // (a) Exact normalised model string on either side.
        val phoneNames = listOfNotNull(
            phone.model.takeIf { it.isNotBlank() },
            phone.marketingName?.takeIf { it.isNotBlank() }
        )
        val lookupNames = listOfNotNull(
            lookup.model.takeIf { it.isNotBlank() },
            lookup.marketingName?.takeIf { it.isNotBlank() }
        ) + lookup.akaNames.filter { it.isNotBlank() }
        if (phoneNames.any { pn -> lookupNames.any { ln -> flatName(pn) == flatName(ln) } }) {
            return ModelMatchStatus.MATCH
        }
        // (b) A shared token that carries a digit.
        val phoneTokens = significantTokens(phone.model) +
            significantTokens(phone.marketingName)
        val lookupTokens = significantTokens(lookup.model) +
            significantTokens(lookup.marketingName) +
            lookup.akaNames.flatMap { significantTokens(it) }
        if (phoneTokens.isEmpty() || lookupTokens.isEmpty()) {
            return ModelMatchStatus.UNKNOWN
        }
        val shared = phoneTokens.intersect(lookupTokens)
        if (shared.any { token -> token.any { ch -> ch.isDigit() } }) {
            return ModelMatchStatus.MATCH
        }
        return if (!phone.marketingName.isNullOrBlank()) {
            ModelMatchStatus.DIFFERENT
        } else {
            ModelMatchStatus.UNKNOWN
        }
    }

    /** Lowercase alphanumeric only — "Phone (2a)" → "phone2a". */
    fun flatName(raw: String): String =
        raw.lowercase().filter { it.isLetterOrDigit() }

    /** Lowercase, strip corporate suffixes, resolve the alias map. */
    fun canonicalBrand(raw: String?, aliases: Map<String, String>): String {
        val cleaned = raw.orEmpty().lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(' ')
            .filter { it.isNotBlank() && it !in BRAND_SUFFIX_WORDS }
            .joinToString(" ")
            .trim()
        if (cleaned.isEmpty()) return ""
        // Exact alias hit ("sony ericsson" -> "sony"), else the
        // space-stripped form ("hmdglobal" is not an alias; the
        // cleaned form already dropped "global").
        return aliases[cleaned] ?: aliases[cleaned.replace(" ", "")] ?: cleaned
    }

    fun significantTokens(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.lowercase()
            .split(TOKEN_SPLIT_REGEX)
            // Single-character tokens survive only when they are
            // digits ("2" in "Redmi Note 2"); a lone letter means
            // nothing on its own.
            .filter { (it.length >= 2 || (it.length == 1 && it[0].isDigit())) && it !in STOPWORDS }
            .toSet()
    }
}
