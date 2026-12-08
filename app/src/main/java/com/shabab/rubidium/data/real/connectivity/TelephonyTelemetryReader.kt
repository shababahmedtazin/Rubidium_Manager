package com.shabab.rubidium.data.real.connectivity

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrength
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.shabab.rubidium.data.model.CellTowerEntry
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.NetworkSimTelemetry
import com.shabab.rubidium.data.model.SimSlotEntry
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * W6.3 — real Network & SIM telemetry.
 *
 * Sources:
 * - [SubscriptionManager.activeSubscriptionInfoList] for SIM slots
 *   (needs READ_PHONE_STATE; without it the slots still render with
 *   their [TelephonyManager.getSimState] state and "—" for the rest).
 * - [TelephonyManager.signalStrength] + a [TelephonyCallback] (API 31)
 *   implementing SignalStrengths / ServiceState / DisplayInfo /
 *   DataConnectionState listeners, registered only while collected and
 *   only when READ_PHONE_STATE is held (registration throws without it).
 * - [TelephonyManager.requestCellInfoUpdate] for the tower list
 *   (needs ACCESS_FINE_LOCATION, throttled to one request per 3 s —
 *   the platform rate-limits it); the last received list is cached.
 * - [NfcAdapter] + PackageManager features for NFC / HCE / secure
 *   element / UWB; the satellite feature flag only (no SatelliteManager
 *   system APIs — those are not available to apps).
 * - IMEI rows come ONLY from [com.shabab.rubidium.data.ImeiStore];
 *   [TelephonyManager.getImei] is never called. The model's
 *   fallbackImei1/2 are always "" here, so the UI shows its "Add IMEI"
 *   row until the user stores one.
 *
 * Honesty rules, all deliberate:
 * - `iccId` returns "" to apps on Android 10+ — the slot rows show
 *   "Blocked by Android" (the UI renders that string unmasked).
 * - The phone number is never requested (no READ_PHONE_NUMBERS) —
 *   the row shows "Limited — not requested".
 * - The NFC controller model is not readable — the row says
 *   "Controller model not exposed", never a guessed vendor.
 * - The satellite rows only report the framework feature flag;
 *   no attach/provisioning detail is readable by apps.
 * - eSIM support is [EuiccManager.isEnabled]; MEP (Multiple Enabled
 *   Profiles) is not claimed — it is not readable from the public API.
 * - Cells whose RSRP is unknown (Int.MAX_VALUE) are dropped from the
 *   tower list rather than shown with a made-up dBm. WCDMA/GSM cells
 *   have no RSRQ — their rows carry rsrqDb = 0 and the UI renders "—".
 * - Nothing here throws: every platform call is wrapped in runCatching
 *   and logged. Callbacks are unregistered on release (leaving the
 *   screen); the listener executor is a single thread owned by the
 *   reader for the process lifetime.
 */
class TelephonyTelemetryReader(context: Context) {

    private val appContext: Context = context.applicationContext

    private val telephonyManager: TelephonyManager? =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val subscriptionManager: SubscriptionManager? =
        appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
    private val euiccManager: EuiccManager? =
        appContext.getSystemService(Context.EUICC_SERVICE) as? EuiccManager
    private val nfcAdapter: NfcAdapter? = runCatching { NfcAdapter.getDefaultAdapter(appContext) }.getOrNull()
    private val packageManager: PackageManager = appContext.packageManager

    private val lock = Any()
    private var collectors = 0

    private val callbackExecutor: Executor = Executors.newSingleThreadExecutor()
    private var telephonyCallback: TelephonyCallback? = null

    // Live state from the TelephonyCallback (null until it fires).
    @Volatile private var lastSignalStrength: SignalStrength? = null
    @Volatile private var lastServiceState: ServiceState? = null
    @Volatile private var lastDisplayInfo: TelephonyDisplayInfo? = null
    @Volatile private var lastDataState: Int? = null
    @Volatile private var lastDataNetworkType: Int? = null

    // Last cell list from requestCellInfoUpdate (empty until the first
    // successful update). Guarded by [lock].
    private var lastCellInfos: List<CellInfo> = emptyList()
    private var lastCellRequestMs: Long = 0L
    private var cellRequestInFlight: Boolean = false

    private val _changes = MutableStateFlow(0L)
    /** Bumped on every callback event and cell-list refresh. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private fun bumpChanges() {
        _changes.value += 1
    }

    /** True when SIM slots / signal strength are readable. */
    fun hasPhoneStatePermission(): Boolean =
        isGranted(Manifest.permission.READ_PHONE_STATE)

    /** True when cell info (tower list) is readable. */
    fun hasFineLocation(): Boolean =
        isGranted(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    fun hasTelephonyHardware(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    /**
     * Register the TelephonyCallback (first collector only). Safe to
     * call repeatedly; only the 0→1 transition does work. Returns true
     * when this call did the registration.
     */
    fun acquire(): Boolean {
        val first = synchronized(lock) {
            val wasZero = collectors == 0
            collectors++
            wasZero
        }
        if (!first) return false
        ensureCallbackLocked()
        // One best-effort cell refresh so the tower list is not empty
        // until the user presses Refresh.
        refreshCellInfo()
        Log.d(TAG, "Telephony reader acquired (callback registered: ${telephonyCallback != null})")
        return true
    }

    /** Unregister the callback when the last collector leaves. */
    fun release() {
        val last = synchronized(lock) {
            collectors = (collectors - 1).coerceAtLeast(0)
            collectors == 0
        }
        if (!last) return
        synchronized(lock) {
            telephonyCallback?.let { cb ->
                runCatching { telephonyManager?.unregisterTelephonyCallback(cb) }
                    .onFailure { Log.w(TAG, "unregisterTelephonyCallback failed", it) }
            }
            telephonyCallback = null
        }
        Log.d(TAG, "Telephony callback unregistered (collectors 0)")
    }

    private fun ensureCallbackLocked() {
        if (telephonyCallback != null) return
        if (!hasPhoneStatePermission()) return
        val tm = telephonyManager ?: return
        val callback = object : TelephonyCallback(),
            TelephonyCallback.SignalStrengthsListener,
            TelephonyCallback.ServiceStateListener,
            TelephonyCallback.DisplayInfoListener,
            TelephonyCallback.DataConnectionStateListener {
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                lastSignalStrength = signalStrength
                bumpChanges()
            }

            override fun onServiceStateChanged(serviceState: ServiceState) {
                lastServiceState = serviceState
                bumpChanges()
            }

            override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                lastDisplayInfo = telephonyDisplayInfo
                bumpChanges()
            }

            override fun onDataConnectionStateChanged(state: Int, networkType: Int) {
                lastDataState = state
                lastDataNetworkType = networkType
                bumpChanges()
            }
        }
        runCatching { tm.registerTelephonyCallback(callbackExecutor, callback) }
            .onSuccess { telephonyCallback = callback }
            .onFailure { Log.w(TAG, "registerTelephonyCallback failed", it) }
    }

    /**
     * One platform cell-info refresh. Throttled to one request per 3 s
     * (the platform rate-limits it); a throttled call is a no-op and the
     * cached list is kept. Returns true when a request was actually sent.
     */
    fun refreshCellInfo(): Boolean {
        if (!hasFineLocation()) return false
        val tm = telephonyManager ?: return false
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (cellRequestInFlight) return false
            if (now - lastCellRequestMs < CELL_REFRESH_MIN_MS) return false
            lastCellRequestMs = now
            cellRequestInFlight = true
        }
        val callback = object : TelephonyManager.CellInfoCallback() {
            override fun onCellInfo(cellInfo: List<CellInfo>) {
                synchronized(lock) {
                    lastCellInfos = cellInfo
                    cellRequestInFlight = false
                }
                bumpChanges()
            }

            override fun onError(errorCode: Int, detail: Throwable?) {
                synchronized(lock) { cellRequestInFlight = false }
                Log.w(TAG, "requestCellInfoUpdate failed: $errorCode", detail)
            }
        }
        runCatching { tm.requestCellInfoUpdate(callbackExecutor, callback) }
            .onFailure {
                synchronized(lock) { cellRequestInFlight = false }
                Log.w(TAG, "requestCellInfoUpdate threw", it)
                return false
            }
        return true
    }

    /** The full telemetry snapshot for the Lab Network & SIM module. */
    fun readSnapshot(): NetworkSimTelemetry {
        val phoneGranted = hasPhoneStatePermission()
        val locationGranted = hasFineLocation()
        val hasHardware = hasTelephonyHardware()

        val tm = telephonyManager
        val defaultDataSubId = runCatching {
            SubscriptionManager.getDefaultDataSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        val defaultVoiceSubId = runCatching {
            SubscriptionManager.getDefaultVoiceSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)

        val subscriptions = readSubscriptions()
        val simSlots = buildSimSlots(subscriptions, defaultDataSubId, defaultVoiceSubId, phoneGranted)
        val hasSim = simSlots.any { it.state != "No SIM" } || (tm?.simState == TelephonyManager.SIM_STATE_READY)

        val signal = readPrimarySignal()
        val hasSignal = signal != null
        val displayInfo = lastDisplayInfo
        val dataNetworkType = lastDataNetworkType
        val networkType = when {
            displayInfo != null -> TelephonyMath.networkTypeLabel(
                displayInfo.networkType, displayInfo.overrideNetworkType
            )
            // The data-connection listener knows the RAT even when the
            // signal list is momentarily empty (e.g. during handover).
            dataNetworkType != null -> TelephonyMath.networkTypeLabel(
                dataNetworkType, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NONE
            )
            signal != null -> ratLabelFor(signal)
            else -> "Unknown"
        }

        val cells = synchronized(lock) { lastCellInfos }
            .ifEmpty { readAllCellInfo() }
        val towerEntries = mapCellTowers(cells)
        val registeredCell = cells.firstOrNull { it.isRegistered }

        val operator = readOperatorName(defaultDataSubId)
        val roaming = lastServiceState?.roaming
            ?: runCatching { tm?.isNetworkRoaming == true }.getOrDefault(false)
        // Data state comes only from the DataConnectionStateListener —
        // TelephonyManager has no public synchronous getter for it.
        val dataState = lastDataState?.let { TelephonyMath.dataStateLabel(it) }
            ?: "Unknown"

        val availability: LabAvailability = when {
            !hasHardware -> LabAvailability.Unsupported
            !phoneGranted -> LabAvailability.NeedsPermission(
                permissionType = "Phone state",
                reason = "Reading live cell tower band, RSRP, and dual-SIM slot status requires Read Phone State.",
                worksWithoutIt = "SIM state and phone count still show."
            )
            !hasSim -> LabAvailability.Limited(
                reason = "No SIM inserted",
                explanation = "Insert a SIM to see operator, signal and cell details. NFC, UWB and satellite rows below do not need one."
            )
            else -> LabAvailability.Available
        }

        return NetworkSimTelemetry(
            availability = availability,
            networkType = networkType,
            supportedNetworkTypes = listOf(networkType),
            operatorName = operator,
            isRoaming = roaming,
            signalDbm = signal?.dbm ?: 0,
            signalAsu = signal?.asu ?: 0,
            bandAndArfcn = registeredCell?.let { bandAndArfcnLabel(it) } ?: "—",
            cellId = registeredCell?.let { cellIdLabel(it) } ?: "—",
            tacLac = registeredCell?.let { tacLabel(it) } ?: "—",
            pci = registeredCell?.let { pciLabel(it) } ?: "—",
            dataState = dataState,
            cellTowers = towerEntries,
            simSlots = simSlots,
            esimSupported = runCatching { euiccManager?.isEnabled == true }.getOrDefault(false),
            esimDetails = if (runCatching { euiccManager?.isEnabled == true }.getOrDefault(false)) {
                "eSIM supported · Android LPA"
            } else {
                "Physical SIM only"
            },
            fallbackImei1 = "",
            fallbackImei2 = "",
            nfcSupported = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC),
            nfcEnabled = runCatching { nfcAdapter?.isEnabled == true }.getOrDefault(false),
            nfcController = "Controller model not exposed",
            hceSupported = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION),
            hceDetails = buildHceDetails(),
            secureElementLimited = "Secure element details aren't readable",
            uwbSupported = packageManager.hasSystemFeature("android.hardware.uwb"),
            uwbReason = if (packageManager.hasSystemFeature("android.hardware.uwb")) {
                "Supported"
            } else {
                "Not on this device"
            },
            satelliteSupported = packageManager.hasSystemFeature("android.hardware.telephony.satellite"),
            satelliteSupportedLabel = if (packageManager.hasSystemFeature("android.hardware.telephony.satellite")) {
                "Satellite supported"
            } else {
                "Not supported on this device"
            },
            satelliteDetails = "Satellite details are not available to apps beyond the framework feature flag.",
            hasPhoneStatePermission = phoneGranted,
            hasLocationPermission = locationGranted,
            hasSignal = hasSignal
        )
    }

    /** Signal level 0–4 for the Home Network tile (mobile leg). Null when unreadable. */
    fun readMobileSignalLevel(): Int? {
        val signal = readPrimarySignal() ?: return null
        return signal.level
    }

    /** Operator name for the Home Network tile ("" when unreadable). */
    fun readOperatorText(): String {
        val defaultDataSubId = runCatching {
            SubscriptionManager.getDefaultDataSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        return readOperatorName(defaultDataSubId)
    }

    private data class PrimarySignal(val dbm: Int, val asu: Int, val level: Int, val rat: String)

    private fun readPrimarySignal(): PrimarySignal? {
        if (!hasPhoneStatePermission()) return null
        val strength = lastSignalStrength
            ?: runCatching { telephonyManager?.signalStrength }.getOrNull()
            ?: return null
        val candidates = runCatching { strength.cellSignalStrengths }.getOrNull().orEmpty()
        val best = candidates
            .mapNotNull { toPrimarySignal(it) }
            .maxWithOrNull(compareBy({ it.level }, { it.dbm }))
            ?: return null
        return best
    }

    private fun toPrimarySignal(signal: CellSignalStrength): PrimarySignal? {
        val dbm = saneDbm(signal.dbm) ?: return null
        return when (signal) {
            is CellSignalStrengthNr -> PrimarySignal(dbm, signal.asuLevel, signal.level, "NR")
            is CellSignalStrengthLte -> PrimarySignal(dbm, signal.asuLevel, signal.level, "LTE")
            is CellSignalStrengthWcdma -> PrimarySignal(dbm, signal.asuLevel, signal.level, "WCDMA")
            is CellSignalStrengthGsm -> PrimarySignal(dbm, signal.asuLevel, signal.level, "GSM")
            else -> PrimarySignal(dbm, signal.asuLevel, signal.level, "UNKNOWN")
        }
    }

    private fun ratLabelFor(signal: PrimarySignal): String = when (signal.rat) {
        "NR" -> "5G"
        "LTE" -> "LTE"
        "WCDMA" -> "3G"
        "GSM" -> "2G"
        else -> "Unknown"
    }

    /** Int.MAX_VALUE / MIN_VALUE mean "unknown" in CellSignalStrength getters. */
    private fun saneDbm(value: Int): Int? =
        if (value == Int.MAX_VALUE || value == Int.MIN_VALUE) null else value

    private fun readSubscriptions(): List<SubscriptionInfo> {
        if (!hasPhoneStatePermission()) return emptyList()
        return runCatching { subscriptionManager?.activeSubscriptionInfoList }.getOrNull().orEmpty()
    }

    private fun buildSimSlots(
        subscriptions: List<SubscriptionInfo>,
        defaultDataSubId: Int,
        defaultVoiceSubId: Int,
        phoneGranted: Boolean
    ): List<SimSlotEntry> {
        if (!phoneGranted) {
            // Without READ_PHONE_STATE the slot list is unreadable, but
            // the per-slot state and the slot count are not gated: show
            // one row per slot with its state and "—" for the rest.
            val tm = telephonyManager ?: return emptyList()
            val count = runCatching { tm.phoneCount }.getOrDefault(0)
            return (0 until count).map { slotIndex ->
                val state = TelephonyMath.simStateLabel(
                    runCatching { tm.getSimState(slotIndex) }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
                )
                SimSlotEntry(
                    id = "sim_slot_$slotIndex",
                    slotLabel = "SIM ${slotIndex + 1}",
                    state = state,
                    carrier = "—",
                    mccMnc = "—",
                    iccid = "Blocked by Android",
                    phoneNumber = "Limited — not requested",
                    isEsim = false
                )
            }
        }
        if (subscriptions.isEmpty()) {
            // Permission granted but no active subscription: still show
            // the physical slots (usually one "No SIM" row).
            val tm = telephonyManager ?: return emptyList()
            val count = runCatching { tm.phoneCount }.getOrDefault(0)
            return (0 until count).map { slotIndex ->
                val state = TelephonyMath.simStateLabel(
                    runCatching { tm.getSimState(slotIndex) }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
                )
                SimSlotEntry(
                    id = "sim_slot_$slotIndex",
                    slotLabel = "SIM ${slotIndex + 1}",
                    state = state,
                    carrier = "—",
                    mccMnc = "—",
                    iccid = "Blocked by Android",
                    phoneNumber = "Limited — not requested",
                    isEsim = false
                )
            }
        }
        return subscriptions.sortedBy { it.simSlotIndex }.map { sub ->
            val stateBase = TelephonyMath.simStateLabel(
                runCatching {
                    telephonyManager?.getSimState(sub.simSlotIndex)
                        ?: TelephonyManager.SIM_STATE_UNKNOWN
                }.getOrDefault(TelephonyManager.SIM_STATE_UNKNOWN)
            )
            val roles = buildList {
                if (sub.subscriptionId == defaultDataSubId) add("Preferred Data")
                if (sub.subscriptionId == defaultVoiceSubId) add("Preferred Voice")
            }
            val state = if (roles.isEmpty()) stateBase else "$stateBase · ${roles.joinToString(" & ")}"
            val mcc = sub.mccString.orEmpty()
            val mnc = sub.mncString.orEmpty()
            SimSlotEntry(
                id = "sim_${sub.subscriptionId}",
                slotLabel = "SIM ${sub.simSlotIndex + 1} · " + if (sub.isEmbedded) "eSIM" else "Physical Nano",
                state = state,
                carrier = sub.carrierName?.toString()?.ifBlank { "—" } ?: "—",
                mccMnc = if (mcc.isBlank() || mnc.isBlank()) "—" else "$mcc / $mnc",
                iccid = "Blocked by Android",
                phoneNumber = "Limited — not requested",
                isEsim = sub.isEmbedded
            )
        }
    }

    private fun readOperatorName(defaultDataSubId: Int): String {
        if (!hasPhoneStatePermission()) return "—"
        val tm = if (defaultDataSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            runCatching { telephonyManager?.createForSubscriptionId(defaultDataSubId) }.getOrNull()
                ?: telephonyManager
        } else {
            telephonyManager
        }
        val name = runCatching { tm?.networkOperatorName }.getOrNull().orEmpty()
        if (name.isBlank()) return "—"
        val mccMnc = runCatching {
            val sub = subscriptionManager?.getActiveSubscriptionInfo(defaultDataSubId)
            val mcc = sub?.mccString.orEmpty()
            val mnc = sub?.mncString.orEmpty()
            if (mcc.isBlank() || mnc.isBlank()) "" else "$mcc$mnc"
        }.getOrDefault("")
        return if (mccMnc.isBlank()) name else "$name ($mccMnc)"
    }

    private fun buildHceDetails(): String {
        val hce = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
        if (!hce) return "Not supported"
        val nfcF = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION_NFCF)
        return if (nfcF) {
            "Host Card Emulation supported · NFC-F"
        } else {
            "Host Card Emulation supported"
        }
    }

    /** Synchronous cached cell list (used until the first async refresh lands). */
    private fun readAllCellInfo(): List<CellInfo> {
        if (!hasFineLocation()) return emptyList()
        return runCatching { telephonyManager?.allCellInfo }.getOrNull().orEmpty()
    }

    private fun mapCellTowers(cells: List<CellInfo>): List<CellTowerEntry> {
        if (!hasFineLocation()) return emptyList()
        val rows = cells.mapNotNull { cell ->
            val identity = cell.cellIdentity
            val signal = cell.cellSignalStrength
            val dbm = saneDbm(signal.dbm) ?: return@mapNotNull null
            val rsrq = when (signal) {
                is CellSignalStrengthNr -> saneDbm(signal.ssRsrq) ?: 0
                is CellSignalStrengthLte -> saneDbm(signal.rsrq) ?: 0
                else -> 0 // WCDMA/GSM have no RSRQ; the UI renders "—".
            }
            when (identity) {
                is CellIdentityNr -> CellTowerEntry(
                    id = "cell_nr_${identity.nci}",
                    isServing = cell.isRegistered,
                    ratLabel = "5G NR",
                    bandLabel = TelephonyMath.formatNrBands(identity.bands),
                    arfcn = identity.nrarfcn,
                    pci = identity.pci,
                    rsrpDbm = dbm,
                    rsrqDb = rsrq
                )
                is CellIdentityLte -> CellTowerEntry(
                    id = "cell_lte_${identity.ci}",
                    isServing = cell.isRegistered,
                    ratLabel = "LTE",
                    bandLabel = TelephonyMath.formatLteBands(identity.bands),
                    arfcn = identity.earfcn,
                    pci = identity.pci,
                    rsrpDbm = dbm,
                    rsrqDb = rsrq
                )
                is CellIdentityWcdma -> CellTowerEntry(
                    id = "cell_wcdma_${identity.cid}",
                    isServing = cell.isRegistered,
                    ratLabel = "WCDMA",
                    bandLabel = "—",
                    arfcn = identity.uarfcn,
                    pci = identity.psc,
                    rsrpDbm = dbm,
                    rsrqDb = 0
                )
                is CellIdentityGsm -> CellTowerEntry(
                    id = "cell_gsm_${identity.cid}",
                    isServing = cell.isRegistered,
                    ratLabel = "GSM",
                    bandLabel = "—",
                    arfcn = identity.arfcn,
                    pci = identity.bsic,
                    rsrpDbm = dbm,
                    rsrqDb = 0
                )
                else -> null
            }
        }
        // Registered first, then strongest RSRP — the same ordering as
        // TelephonyMath.sortCells (unit-tested in W6.0).
        return rows.sortedWith(
            compareByDescending<CellTowerEntry> { it.isServing }
                .thenByDescending { it.rsrpDbm }
        )
    }

    /** "n78 · NR-ARFCN 633332" / "B66 · EARFCN 66486" for the registered cell. */
    private fun bandAndArfcnLabel(cell: CellInfo): String = when (val id = cell.cellIdentity) {
        is CellIdentityNr -> "${TelephonyMath.formatNrBands(id.bands)} · NR-ARFCN ${id.nrarfcn}"
        is CellIdentityLte -> "${TelephonyMath.formatLteBands(id.bands)} · EARFCN ${id.earfcn}"
        is CellIdentityWcdma -> "UARFCN ${id.uarfcn}"
        is CellIdentityGsm -> "ARFCN ${id.arfcn}"
        else -> "—"
    }

    private fun cellIdLabel(cell: CellInfo): String = when (val id = cell.cellIdentity) {
        is CellIdentityNr -> "NCI ${id.nci}"
        is CellIdentityLte -> "CI ${id.ci}"
        is CellIdentityWcdma -> "CID ${id.cid}"
        is CellIdentityGsm -> "CID ${id.cid}"
        else -> "—"
    }

    private fun tacLabel(cell: CellInfo): String = when (val id = cell.cellIdentity) {
        is CellIdentityNr -> "TAC ${id.tac}"
        is CellIdentityLte -> "TAC ${id.tac}"
        is CellIdentityWcdma -> "LAC ${id.lac}"
        is CellIdentityGsm -> "LAC ${id.lac}"
        else -> "—"
    }

    private fun pciLabel(cell: CellInfo): String = when (val id = cell.cellIdentity) {
        is CellIdentityNr -> "PCI ${id.pci}"
        is CellIdentityLte -> "PCI ${id.pci}"
        is CellIdentityWcdma -> "PSC ${id.psc}"
        is CellIdentityGsm -> "BSIC ${id.bsic}"
        else -> "—"
    }

    companion object {
        private const val TAG = "TelephonyTelemetryReader"
        private const val CELL_REFRESH_MIN_MS = 3_000L
    }
}
