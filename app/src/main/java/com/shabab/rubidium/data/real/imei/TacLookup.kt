package com.shabab.rubidium.data.real.imei

import android.content.Context
import com.shabab.rubidium.domain.extractImeiDigits

/**
 * W10.3 — TAC (Type Allocation Code) model lookup.
 *
 * Privacy rule (from the W10.3 prompt and docs/imei-providers.md):
 * only the 8-digit TAC is ever used as a lookup key, and the only
 * lookup that exists in this slice is the OFFLINE one — the bundled
 * Osmocom TAC database. There is deliberately NO online TAC
 * provider: the only free TAC API found (imeicheck.com) requires
 * the full 15-digit IMEI and its terms forbid calls from a mobile
 * app (server-only). See docs/imei-providers.md §2. If Shabab
 * later runs a server, that doc has the endpoint.
 *
 * A TAC identifies the model a number range was allocated to; it
 * does not prove a particular phone is genuine.
 */

/** One TAC row: brand + model as the database lists them. */
data class TacResult(
    val brand: String,
    val model: String,
    /** First also-known-as name when the row has one, else [model]. */
    val marketingName: String?,
    /** Extra names from the row's `aka` column, for token matching. */
    val akaNames: List<String> = emptyList()
)

/** Why a model lookup ended in Unknown. Shown to the user as a reason pill. */
enum class TacLookupFailureReason(val label: String) {
    NO_IMEI("No IMEI saved"),
    BAD_TAC("IMEI too short for a TAC"),
    NOT_IN_DATABASE("Not in offline database"),
    DATABASE_UNAVAILABLE("Offline database unreadable"),
    ONLINE_DISABLED("Online lookup disabled")
}

enum class ModelMatchStatus {
    MATCH,
    DIFFERENT,
    UNKNOWN
}

/** The phone the TAC result is compared against. */
data class PhoneIdentity(
    val manufacturer: String,
    val model: String,
    /** Real marketing name when known; null when unknown (never a placeholder). */
    val marketingName: String?
)

/** Outcome of one "Look up model" tap, for the IMEI helper card. */
data class ModelLookupOutcome(
    val status: ModelMatchStatus,
    val lookupBrand: String?,
    val lookupModel: String?,
    val lookupMarketingName: String?,
    val reason: TacLookupFailureReason?
) {
    /** "Samsung SGH-S300" / "Apple iPhone 3GS" / null when unknown. */
    val lookupDisplayName: String?
        get() = if (lookupBrand.isNullOrBlank() && lookupModel.isNullOrBlank()) {
            null
        } else {
            listOfNotNull(lookupBrand?.takeIf { it.isNotBlank() }, lookupModel?.takeIf { it.isNotBlank() })
                .joinToString(" ")
        }
}

/**
 * A model-lookup provider. Implementations receive the 8-digit TAC
 * only — never the full IMEI.
 */
interface TacLookupProvider {
    /** Returns null when the TAC is not in this provider's data. */
    suspend fun lookup(tac: String): TacResult?
}

/**
 * Tries [primary] first, then [fallback]. The app layers the
 * verified supplement over the Osmocom database this way:
 * supplement rows win on the (currently empty) overlap, and
 * anything the supplement does not cover falls through to
 * Osmocom. Both providers are offline, so no new privacy surface.
 */
class CompositeTacProvider(
    private val primary: TacLookupProvider,
    private val fallback: TacLookupProvider
) : TacLookupProvider {
    override suspend fun lookup(tac: String): TacResult? =
        primary.lookup(tac) ?: fallback.lookup(tac)
}

/**
 * Offline-first TAC lookup. Tries the provider; there is no
 * online fallback in this slice (see the file header). The service
 * never logs an IMEI or a TAC — see [ImeiLogRedaction].
 */
class TacLookupService(
    private val provider: TacLookupProvider
) {
    /**
     * Production wiring: the verified supplement first
     * ([SupplementTacProvider]), then the Osmocom database
     * ([OfflineTacProvider]). The Osmocom file is never edited —
     * the supplement is a separate asset.
     */
    constructor(context: Context) : this(
        CompositeTacProvider(SupplementTacProvider(context), OfflineTacProvider(context))
    )

    suspend fun lookupModel(rawImei: String, phone: PhoneIdentity): ModelLookupOutcome {
        val digits = extractImeiDigits(rawImei)
        if (digits.length < 8) {
            val reason = if (digits.isEmpty()) TacLookupFailureReason.NO_IMEI else TacLookupFailureReason.BAD_TAC
            return ModelLookupOutcome(
                status = ModelMatchStatus.UNKNOWN,
                lookupBrand = null,
                lookupModel = null,
                lookupMarketingName = null,
                reason = reason
            )
        }
        val tac = digits.take(8)
        val result = try {
            provider.lookup(tac)
        } catch (_: Exception) {
            null
        }
        if (result == null) {
            // Distinguish "database unreadable" from "TAC not in it"
            // only when the provider can tell us; the offline provider
            // returns null for both, so NOT_IN_DATABASE is the honest
            // label here and DATABASE_UNAVAILABLE is kept for a
            // future provider that reports load failures.
            return ModelLookupOutcome(
                status = ModelMatchStatus.UNKNOWN,
                lookupBrand = null,
                lookupModel = null,
                lookupMarketingName = null,
                reason = TacLookupFailureReason.NOT_IN_DATABASE
            )
        }
        val status = ModelMatcher.compare(result, phone)
        return ModelLookupOutcome(
            status = status,
            lookupBrand = result.brand,
            lookupModel = result.model,
            lookupMarketingName = result.marketingName,
            reason = null
        )
    }
}
