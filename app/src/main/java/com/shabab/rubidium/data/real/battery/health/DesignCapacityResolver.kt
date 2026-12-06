package com.shabab.rubidium.data.real.battery.health

import android.content.Context
import android.os.Build
import com.shabab.rubidium.data.model.ReferencePhoneSpec
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * W9.3 — design ("rated") capacity resolution for the health estimate.
 *
 * Resolution order (W9.3 prompt, followed exactly):
 * 1. `assets/reference_specs.json` by model (`batteryCapacityMah`),
 *    when this phone's model has an entry there.
 * 2. The user-entered value from the Health screen (DataStore).
 * 3. Unknown — the Health screen then shows the estimated capacity in
 *    mAh only, with an "Add rated capacity" button.
 *
 * Deliberately NOT used: the hidden `PowerProfile` (prompt rule), and
 * the sysfs `charge_full_design` node. The sysfs node is a live gauge
 * read that already feeds the Lab battery screen's "current capacity";
 * the prompt's order defines the *rated* capacity from the spec sheet
 * or the user, so a gauge value must not silently stand in for it.
 * A wrong rated capacity would bias every health % shown.
 *
 * A user-entered value is accepted only inside
 * [MIN_RATED_CAPACITY_MAH]..[MAX_RATED_CAPACITY_MAH] mAh; anything
 * outside is treated as unknown rather than stored as a bogus rating.
 * The asset value is trusted as shipped (the 5 bundled entries are
 * 4575–5400 mAh).
 */
object DesignCapacityResolver {

    const val MIN_RATED_CAPACITY_MAH = 500
    const val MAX_RATED_CAPACITY_MAH = 30_000

    fun isValidUserCapacity(mah: Int?): Boolean =
        mah != null && mah in MIN_RATED_CAPACITY_MAH..MAX_RATED_CAPACITY_MAH

    /**
     * First known source wins: the spec-sheet value, then the user's.
     * Returns null when neither is known (or the user's is invalid).
     */
    fun resolve(specCapacityMah: Int?, userCapacityMah: Int?): Int? {
        if (specCapacityMah != null && specCapacityMah > 0) return specCapacityMah
        if (isValidUserCapacity(userCapacityMah)) return userCapacityMah
        return null
    }

    /**
     * Pure parse of `reference_specs.json` text: the design capacity
     * for [modelCode] ([Build.MODEL]), or null when the model has no
     * entry. Unknown JSON keys (e.g. `ipRating`) are ignored.
     */
    fun parseSpecCapacity(jsonText: String, modelCode: String): Int? = runCatching {
        val specs = specJson.decodeFromString(
            ListSerializer(ReferencePhoneSpec.serializer()),
            jsonText
        )
        specs.firstOrNull { it.modelCode == modelCode }
            ?.batteryCapacityMah
            ?.takeIf { it > 0 }
    }.getOrNull()

    private val specJson = Json { ignoreUnknownKeys = true }
}

/** Reads `assets/reference_specs.json` for this phone's model. Null on any failure. */
fun Context.loadSpecDesignCapacityMah(modelCode: String = Build.MODEL): Int? = runCatching {
    assets.open("reference_specs.json").bufferedReader().use { reader ->
        DesignCapacityResolver.parseSpecCapacity(reader.readText(), modelCode)
    }
}.getOrNull()
