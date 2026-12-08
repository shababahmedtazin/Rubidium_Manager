package com.shabab.rubidium.data.real.display

import android.content.Context
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import java.util.Locale
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import com.shabab.rubidium.data.TestRepository
import com.shabab.rubidium.data.model.DisplayPanelInfo
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.LabSpecEntry
import com.shabab.rubidium.data.model.ResourceState
import com.shabab.rubidium.data.model.ScreenTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/**
 * W4.3 — real display telemetry from Display / DisplayMetrics /
 * WindowMetrics, plus the panel-type estimate from the Hardware tests
 * suite state (panel_type_check writes measuredValues["estimate"]).
 *
 * Nothing here is invented: values Android will not reveal are "—" or
 * "Not supported" / "Not exposed", never plausible-looking numbers.
 * The fake's touch-sampling (240 Hz) and PWM (2,160 Hz) rows are gone —
 * no public API exposes them.
 *
 * Live while collected: a DisplayManager listener re-reads when the
 * system switches refresh rate (e.g. Smooth display 60 ↔ 120 Hz) and a
 * ContentObserver re-reads when the system brightness slider moves.
 */
class DisplayTelemetryReader(
    context: Context,
    private val testRepository: TestRepository? = null
) {
    private val appContext = context.applicationContext

    private fun resolveDisplay(): Display? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            appContext.display?.let { return it }
        }
        val dm = appContext.getSystemService(DisplayManager::class.java)
        return dm?.getDisplay(Display.DEFAULT_DISPLAY)
    }

    /** Panel estimate from the panel_type_check test, if it ever ran. */
    private fun panelEstimateFlow(): Flow<String?> =
        testRepository?.observeSuiteState()?.map { state ->
            state.items.firstOrNull { it.def.id == "panel_type_check" }
                ?.latestResult?.measuredValues?.get("estimate")
        } ?: flowOf(null)

    fun observe(): Flow<ResourceState<ScreenTelemetry>> {
        val displayEvents = callbackFlow {
            val displayManager = appContext.getSystemService(DisplayManager::class.java)
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) {
                    trySend(Unit)
                }

                override fun onDisplayRemoved(displayId: Int) {
                    trySend(Unit)
                }

                override fun onDisplayChanged(displayId: Int) {
                    trySend(Unit)
                }
            }
            displayManager?.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
            val brightnessObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            runCatching {
                appContext.contentResolver.registerContentObserver(
                    Settings.System.CONTENT_URI,
                    true,
                    brightnessObserver
                )
            }.onFailure { Log.w(TAG, "brightness observer failed", it) }
            trySend(Unit)
            awaitClose {
                displayManager?.unregisterDisplayListener(listener)
                runCatching {
                    appContext.contentResolver.unregisterContentObserver(brightnessObserver)
                }
            }
        }
        return combine(displayEvents, panelEstimateFlow()) { _, estimate ->
            ResourceState.Success(readSnapshot(estimate))
        }.flowOn(Dispatchers.IO)
    }

    fun readSnapshot(panelEstimate: String? = null): ScreenTelemetry {
        val display = resolveDisplay()
        val metrics = appContext.resources.displayMetrics
        val config = appContext.resources.configuration
        val mode = display?.mode
        val widthPx = mode?.physicalWidth ?: metrics.widthPixels
        val heightPx = mode?.physicalHeight ?: metrics.heightPixels
        val currentHz = (mode?.refreshRate ?: display?.refreshRate ?: 60f).roundToInt()

        val allModes = (display?.supportedModes ?: emptyArray()).map {
            DisplayModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
        }
        val modes = DisplayMath.dedupeSortModes(allModes)
        val currentResModes = modes.filter { it.widthPx == widthPx && it.heightPx == heightPx }
        val ratesAtCurrentRes = currentResModes.map { it.refreshHz }
        val supportedChips = ratesAtCurrentRes
            .map { it.roundToInt() }
            .distinct()
            .sortedDescending()
            .map { hz -> if (hz == currentHz) "$hz Hz (Active)" else "$hz Hz" }

        val densityDpi = metrics.densityDpi
        val bucket = DisplayMath.densityBucket(densityDpi)
        val bucketDpi = when (bucket) {
            "ldpi" -> 120
            "mdpi" -> 160
            "hdpi" -> 240
            "xhdpi" -> 320
            "xxhdpi" -> 480
            else -> 640
        }
        val size = DisplayMath.physicalSize(widthPx, heightPx, metrics.xdpi, metrics.ydpi)
        val ppiValue = DisplayMath.ppi(widthPx, heightPx, size.diagonalIn)

        val (hdrFormats, hdrMax, hdrAvg, hdrMin) = readHdr(display, mode)

        val isWideGamut = display?.isWideColorGamut == true
        val configWide = config.isScreenWideColorGamut
        val gamuts = buildList {
            add("sRGB")
            if (isWideGamut) add("Wide (P3)")
            if (configWide) add("DCI-P3")
        }
        val activeGamut = when {
            configWide -> "DCI-P3"
            isWideGamut -> "Wide (P3)"
            else -> "sRGB"
        }

        val brightness = readBrightness()
        val cutoutAndInsets = readCutoutAndInsets(display)
        val night = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val fontScale = config.fontScale

        val (panelType, panelExplanation) = panelTypeFromEstimate(panelEstimate)

        val advanced = buildList {
            val bounds = runCatching {
                appContext.getSystemService(WindowManager::class.java)
                    ?.currentWindowMetrics?.bounds
            }.getOrNull()
            if (bounds != null && (bounds.width() != widthPx || bounds.height() != heightPx)) {
                add(
                    LabSpecEntry(
                        "disp_adv_render_res",
                        "Render resolution",
                        "${bounds.height()} × ${bounds.width()} (window metrics)"
                    )
                )
            }
            val rotationDeg = when (display?.rotation) {
                Surface.ROTATION_90 -> 90
                Surface.ROTATION_180 -> 180
                Surface.ROTATION_270 -> 270
                else -> 0
            }
            add(LabSpecEntry("disp_adv_rotation", "Rotation", "$rotationDeg°"))
            val name = display?.name
            if (!name.isNullOrBlank()) {
                add(LabSpecEntry("disp_adv_name", "Display", name))
            }
        }

        return ScreenTelemetry(
            availability = LabAvailability.Available,
            currentRefreshHz = currentHz,
            resolutionPx = "$heightPx × $widthPx px (${DisplayMath.resolutionClassLabel(widthPx)})",
            densityLabel = "$densityDpi dpi · $bucket ($bucketDpi bucket · ${String.format(Locale.US, "%.2f", metrics.density)}×)",
            physicalSizeEstimated = if (size.diagonalIn > 0f) {
                "${String.format(Locale.US, "%.2f", size.diagonalIn)} in diagonal · " +
                    "${String.format(Locale.US, "%.1f", size.widthMm)} × ${String.format(Locale.US, "%.1f", size.heightMm)} mm (Estimated)"
            } else {
                "—"
            },
            adaptiveVrrLabel = DisplayMath.vrrLabel(ratesAtCurrentRes),
            supportedModes = supportedChips.ifEmpty { listOf("$currentHz Hz (Active)") },
            panelTypeEstimated = panelType,
            panelTypeExplanation = panelExplanation,
            colorGamuts = gamuts,
            activeGamut = activeGamut,
            hdrFormats = hdrFormats,
            hdrMaxLuminance = hdrMax,
            hdrAverageLuminance = hdrAvg,
            hdrMinLuminance = hdrMin,
            brightnessRange = brightness,
            cutoutAndInsets = cutoutAndInsets,
            fontScaleLabel = "${String.format(Locale.US, "%.2f", fontScale)}× (System scale)" + if (night) " · Night" else "",
            advancedSpecs = advanced,
            widthPx = widthPx,
            heightPx = heightPx,
            aspectRatioLabel = DisplayMath.aspectLabel(heightPx, widthPx),
            diagonalLabel = if (size.diagonalIn > 0f) {
                "${String.format(Locale.US, "%.2f", size.diagonalIn)} in (${String.format(Locale.US, "%.1f", size.diagonalMm)} mm)"
            } else {
                "—"
            },
            physicalDimensionsMm = if (size.diagonalIn > 0f) {
                "${String.format(Locale.US, "%.1f", size.widthMm)} × ${String.format(Locale.US, "%.1f", size.heightMm)} mm"
            } else {
                "—"
            },
            xDpi = if (metrics.xdpi > 0f) "${String.format(Locale.US, "%.1f", metrics.xdpi)} dpi" else "—",
            yDpi = if (metrics.ydpi > 0f) "${String.format(Locale.US, "%.1f", metrics.ydpi)} dpi" else "—",
            ppi = if (ppiValue > 0f) "${ppiValue.roundToInt()} ppi" else "—",
            displayModeStrings = modes.map { it.label }.ifEmpty { listOf("$heightPx × $widthPx @ $currentHz Hz") },
            wideColorGamutSupported = isWideGamut,
            wideColorGamutLabel = if (isWideGamut) {
                "Supported · DCI-P3 (Wide Color)"
            } else {
                "Not supported"
            },
            edidModel = "Not exposed",
            edidBuildDate = "Not exposed"
        )
    }

    /** Panel card for the Tools → Display screen. */
    fun readPanelInfo(panelEstimate: String? = null): DisplayPanelInfo {
        val snap = readSnapshot(panelEstimate)
        val (panelType, _) = panelTypeFromEstimate(panelEstimate)
        return DisplayPanelInfo(
            resolution = "${snap.heightPx} × ${snap.widthPx} px",
            density = "${appContext.resources.displayMetrics.densityDpi} dpi " +
                "(${DisplayMath.densityBucket(appContext.resources.displayMetrics.densityDpi)})",
            refreshRate = "${snap.currentRefreshHz} Hz" +
                if (snap.adaptiveVrrLabel.startsWith("Variable")) " · VRR" else "",
            hdr = snap.hdrFormats.joinToString(" · "),
            gamut = snap.activeGamut,
            diagonal = if (snap.diagonalLabel == "—") {
                "—"
            } else {
                snap.diagonalLabel.substringBefore(" (") +
                    if (panelType == "—") "" else " · $panelType"
            }
        )
    }

    private fun panelTypeFromEstimate(estimate: String?): Pair<String, String> {
        val explanation = "Android does not expose panel chemistry (OLED vs LCD) " +
            "through public APIs. This estimate comes from the Panel type " +
            "check in Hardware tests (black-level edge glow + brightness " +
            "pulsing), when it has been run — otherwise unknown."
        return when (estimate) {
            "Likely OLED" -> "AMOLED (estimated)" to explanation
            "Likely LCD" -> "LCD (estimated)" to explanation
            else -> "—" to explanation
        }
    }

    @Suppress("DEPRECATION")
    private fun readHdr(
        display: Display?,
        mode: Display.Mode?
    ): Quadruple<List<String>, String, String, String> {
        if (display == null) {
            return Quadruple(listOf("Not supported"), "Not supported", "Not supported", "Not supported")
        }
        val hdrTypes: IntArray = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mode?.supportedHdrTypes ?: display.hdrCapabilities?.supportedHdrTypes ?: intArrayOf()
            } else {
                display.hdrCapabilities?.supportedHdrTypes ?: intArrayOf()
            }
        } catch (e: Exception) {
            Log.w(TAG, "HDR types unreadable", e)
            intArrayOf()
        }
        // IntArray has no mapNotNull in the Kotlin stdlib: map then drop nulls.
        val formats = hdrTypes.map { type ->
            when (type) {
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                else -> null
            }
        }.filterNotNull().distinct()
        if (formats.isEmpty()) {
            return Quadruple(listOf("Not supported"), "Not supported", "Not supported", "Not supported")
        }
        val caps = try {
            display.hdrCapabilities
        } catch (e: Exception) {
            Log.w(TAG, "HDR capabilities unreadable", e)
            null
        }
        val max = caps?.desiredMaxLuminance?.takeIf { it > 0f }
            ?.let { "${String.format(Locale.US, "%.0f", it)} nits peak" } ?: "—"
        val avg = caps?.desiredMaxAverageLuminance?.takeIf { it > 0f }
            ?.let { "${String.format(Locale.US, "%.0f", it)} nits average" } ?: "—"
        val min = caps?.desiredMinLuminance?.takeIf { it > 0f }
            ?.let { "${String.format(Locale.US, "%.1f", it)} nits minimum" } ?: "—"
        return Quadruple(formats, max, avg, min)
    }

    private fun readBrightness(): String {
        val resolver = appContext.contentResolver
        val value = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        if (value < 0) return "—"
        val mode = Settings.System.getInt(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        val auto = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        val pct = (value * 100 / 255)
        return "System 0–255 · $value/255 ($pct%) · ${if (auto) "Auto" else "Manual"}"
    }

    private fun readCutoutAndInsets(display: Display?): String {
        return try {
            val cutout = display?.cutout
            val rects = cutout?.boundingRects.orEmpty()
            val cutoutPart = if (rects.isEmpty()) {
                "No cutout"
            } else {
                val h = rects.maxOfOrNull { it.height() } ?: 0
                val side = when {
                    rects.any { it.top == 0 } -> "Top"
                    rects.any { it.bottom >= (display?.mode?.physicalHeight ?: 0) } -> "Bottom"
                    else -> "Edge"
                }
                "$side cutout (${rects.size} rects, $h px)"
            }
            val insets = runCatching {
                appContext.getSystemService(WindowManager::class.java)
                    ?.currentWindowMetrics?.windowInsets
                    ?.getInsets(
                        android.view.WindowInsets.Type.statusBars() or
                            android.view.WindowInsets.Type.navigationBars()
                    )
            }.getOrNull()
            val statusPx = insets?.top ?: 0
            val navPx = insets?.bottom ?: 0
            "$cutoutPart · Status $statusPx px · Nav $navPx px"
        } catch (e: Exception) {
            Log.w(TAG, "cutout/insets unreadable", e)
            "—"
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        private const val TAG = "DisplayTelemetryReader"
    }
}
