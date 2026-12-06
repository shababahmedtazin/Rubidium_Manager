package com.shabab.rubidium.data.real.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Size
import com.shabab.rubidium.data.model.Camera2SupportLevel
import com.shabab.rubidium.data.model.CameraLensSpec
import com.shabab.rubidium.data.model.CameraTelemetry
import com.shabab.rubidium.data.model.LabAvailability
import java.util.Locale
import kotlin.math.roundToInt

/**
 * W5.1 — real Camera module characteristics.
 *
 * Reads [CameraManager.getCameraCharacteristics] for every camera id.
 * No CAMERA permission is needed for characteristics, and no camera
 * device is ever opened here (the preview test opens devices; this
 * reader never does). Results are cached for the process: the
 * characteristics of a camera cannot change while the app runs.
 *
 * Honesty rules (same as the other real readers):
 * - A value Android does not expose reads "—" or is omitted; nothing
 *   is invented. Sensor model names are NOT exposed by Camera2, so
 *   [CameraTelemetry.supportedSensors] lists camera ids with their
 *   role instead of the fake's invented Sony/Samsung part numbers.
 * - A camera id whose characteristics throw [SecurityException] is
 *   skipped and the module availability drops to Limited.
 * - The plate count is the distinct physical cameras when a logical
 *   multi-camera exposes them, else the listed ids — labelled which.
 */
class CameraTelemetryReader(context: Context) {

    private val appContext = context.applicationContext
    private val cameraManager: CameraManager? =
        appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private var cached: CameraTelemetry? = null
    private var cachedTorchId: String? = null
    private var cachedMaxTorchStrength: Int = 1

    /** Back camera with a flash LED, for the module torch switch. */
    fun torchCameraId(): String? {
        read()
        return cachedTorchId
    }

    /** Max torch strength level (>1 means API 33+ strength control). */
    fun maxTorchStrengthLevel(): Int {
        read()
        return cachedMaxTorchStrength
    }

    fun read(): CameraTelemetry {
        cached?.let { return it }
        val built = build()
        cached = built
        return built
    }

    private fun build(): CameraTelemetry {
        val manager = cameraManager
            ?: return CameraTelemetry(
                availability = LabAvailability.Unsupported,
                logicalCameraCount = 0,
                headlineSummary = "No camera service",
                lenses = emptyList()
            )
        val ids = runCatching { manager.cameraIdList.toList() }.getOrNull()
            ?: return CameraTelemetry(
                availability = LabAvailability.Limited("Camera list unavailable"),
                logicalCameraCount = 0,
                headlineSummary = "Camera list unavailable",
                lenses = emptyList()
            )
        if (ids.isEmpty()) {
            return CameraTelemetry(
                availability = LabAvailability.Unsupported,
                logicalCameraCount = 0,
                headlineSummary = "No cameras on this device",
                lenses = emptyList()
            )
        }

        val builtLenses = mutableListOf<BuiltLens>()
        val physicalIds = linkedSetOf<String>()
        val blockedIds = mutableListOf<String>()
        val logicalIdByPhysical = mutableMapOf<String, String>()
        var torchId: String? = null
        var maxTorchStrength = 1

        for (id in ids) {
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
            if (chars == null) {
                blockedIds += id
                continue
            }
            val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.toSet() ?: emptySet()
            val isLogical = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA in capabilities
            val physical = if (isLogical) {
                runCatching { chars.physicalCameraIds.toList() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            physical.forEach { logicalIdByPhysical[it] = id }
            physicalIds += physical

            val lens = buildLens(id, chars, isLogical, physical, logicalIdByPhysical)
            builtLenses += lens

            // Torch: first back camera with a flash LED.
            if (torchId == null && lens.spec.hasTorchHardware && lens.spec.facing.contains("Back")) {
                torchId = id
                maxTorchStrength = runCatching {
                    chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                }.getOrDefault(1).coerceAtLeast(1)
            }

            // Physical children, right after their logical parent.
            for (physicalId in physical) {
                val pChars = runCatching { manager.getCameraCharacteristics(physicalId) }.getOrNull()
                if (pChars == null) {
                    blockedIds += physicalId
                    continue
                }
                builtLenses += buildLens(physicalId, pChars, isLogical = false, physicalIds = emptyList(), logicalIdByPhysical)
            }
        }

        cachedTorchId = torchId
        cachedMaxTorchStrength = maxTorchStrength

        // Second pass: logical lenses get their child roles and MP
        // breakdown from the physical children just built.
        val byCameraId = builtLenses.associateBy { it.spec.camera2Id }
        val lenses = builtLenses.map { built ->
            if (!built.isLogical || built.physicalIds.isEmpty()) {
                built.spec
            } else {
                val children = built.physicalIds.mapNotNull { byCameraId[it] }
                val roles = children.joinToString(" + ") { it.role.label }
                val breakdown = children.joinToString(" + ") { child ->
                    "${child.spec.summaryResolutionMp} ${child.role.label}"
                }
                built.spec.copy(
                    moduleType = "Logical multi-camera ($roles)",
                    multiLensMpBreakdown = breakdown.ifEmpty { "—" },
                    multiCameraInfo = "Logical multi-camera ID ${built.spec.camera2Id} · Physical sensors: " +
                        built.physicalIds.joinToString(", ") { pid ->
                            val child = byCameraId[pid]
                            if (child != null) "$pid (${child.role.label} ${child.spec.summaryFocalLength})" else pid
                        }
                )
            }
        }

        val distinctPhysical = physicalIds.size
        val logicalCount = ids.size
        val (count, headline) = if (distinctPhysical > 0) {
            distinctPhysical to "$distinctPhysical physical cameras · $logicalCount logical Camera2 IDs (${ids.joinToString(", ")})"
        } else {
            logicalCount to "$logicalCount logical Camera2 IDs (${ids.joinToString(", ")})"
        }
        val availability = if (blockedIds.isNotEmpty()) {
            LabAvailability.Limited("Camera ${blockedIds.joinToString(", ")} blocked")
        } else {
            LabAvailability.Available
        }
        val supportedSensors = builtLenses.map { built ->
            "ID ${built.spec.camera2Id} · ${built.role.label}"
        }
        return CameraTelemetry(
            availability = availability,
            logicalCameraCount = count,
            headlineSummary = headline,
            lenses = lenses,
            supportedSensors = supportedSensors
        )
    }

    private data class BuiltLens(
        val spec: CameraLensSpec,
        val role: CameraMath.CameraRole,
        val isLogical: Boolean,
        val physicalIds: List<String>
    )

    private fun buildLens(
        id: String,
        chars: CameraCharacteristics,
        isLogical: Boolean,
        physicalIds: List<String>,
        logicalIdByPhysical: Map<String, String>
    ): BuiltLens {
        val facingInt = chars.get(CameraCharacteristics.LENS_FACING)
            ?: CameraCharacteristics.LENS_FACING_BACK
        val facing = when (facingInt) {
            CameraCharacteristics.LENS_FACING_FRONT -> CameraMath.Facing.FRONT
            CameraCharacteristics.LENS_FACING_EXTERNAL -> CameraMath.Facing.EXTERNAL
            else -> CameraMath.Facing.BACK
        }
        val facingLabel = when (facing) {
            CameraMath.Facing.FRONT -> "Front"
            CameraMath.Facing.EXTERNAL -> "External"
            CameraMath.Facing.BACK -> "Back"
        }

        // --- Sensor ---
        val pixelArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val maxPixelArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)
            ?: pixelArray
        val physicalSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val defaultMp = if (pixelArray != null) CameraMath.megapixels(pixelArray.width, pixelArray.height) else Double.NaN
        val maxMp = if (maxPixelArray != null) CameraMath.megapixels(maxPixelArray.width, maxPixelArray.height) else defaultMp
        val isBinned = maxMp.isFinite() && defaultMp.isFinite() && maxMp > defaultMp + 0.5
        val diagonalMm = if (physicalSize != null) CameraMath.sensorDiagonalMm(physicalSize.width, physicalSize.height) else Double.NaN
        val crop = if (diagonalMm.isFinite()) CameraMath.cropFactor(diagonalMm) else Double.NaN
        val pixelUm = if (physicalSize != null && pixelArray != null) {
            CameraMath.pixelSizeUm(physicalSize.width, pixelArray.width)
        } else Double.NaN
        val binnedPixelUm = if (isBinned && physicalSize != null && maxPixelArray != null) {
            CameraMath.pixelSizeUm(physicalSize.width, maxPixelArray.width)
        } else null

        // --- Lens ---
        val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        val focalMm = focalLengths?.firstOrNull()
        val eqFocal = if (focalMm != null && crop.isFinite()) CameraMath.equivalentFocalMm(focalMm, crop) else null
        val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
        val minFocusDiopters = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
        val role = CameraMath.classifyRole(facing, eqFocal, minFocusDiopters)
        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.toSet() ?: emptySet()
        val hasOis = CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON in oisModes
        val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)?.toSet() ?: emptySet()
        val hasEis = CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON in eisModes ||
            CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION in eisModes

        val sensorSizeLabel = if (physicalSize != null && diagonalMm.isFinite()) {
            val inchDenom = CameraMath.inchTypeDenominator(diagonalMm)
            "1/%.2f\" (%.2f × %.2f mm)".format(Locale.US, inchDenom, physicalSize.width, physicalSize.height)
        } else "—"

        val pixelLabel = when {
            !pixelUm.isFinite() -> "—"
            binnedPixelUm != null -> "%.2f µm (%.2f µm 4-in-1 binned)".format(Locale.US, pixelUm, binnedPixelUm)
            else -> "%.2f µm".format(Locale.US, pixelUm)
        }
        val aovDiag = if (diagonalMm.isFinite() && focalMm != null) CameraMath.angleOfViewDeg(diagonalMm, focalMm.toDouble()) else Double.NaN
        val aovHoriz = if (physicalSize != null && focalMm != null) CameraMath.angleOfViewDeg(physicalSize.width.toDouble(), focalMm.toDouble()) else Double.NaN
        val aovLabel = when {
            aovDiag.isFinite() && aovHoriz.isFinite() -> "%.1f° diagonal · %.1f° horizontal".format(Locale.US, aovDiag, aovHoriz)
            aovDiag.isFinite() -> "%.1f° diagonal".format(Locale.US, aovDiag)
            else -> "—"
        }

        // --- Capture ---
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toList() ?: emptyList()
        val flashAvailable = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val aeModes = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)?.toList() ?: emptyList()
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exposureRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
        val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet() ?: emptySet()
        val hasRaw = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW in capabilities
        val maxFaces = chars.get(CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT) ?: 0
        val faceModes = chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)?.toList() ?: emptyList()
        val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
        val zoomRange = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        val sceneModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES)?.toSet() ?: emptySet()
        val hasHdrScene = CameraMetadata.CONTROL_SCENE_MODE_HDR in sceneModes
        val hasTenBit = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT in capabilities
        val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList() ?: emptyList()
        val levelInt = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
            ?: CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED
        val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION)
        val cfa = chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)

        val hdrModes = buildList {
            if (hasHdrScene) add("HDR scene mode")
            if (hasTenBit) add("10-bit dynamic range")
            if (isEmpty()) add("—")
        }.joinToString(" · ")

        val formatsLabel = formatImageFormats(streamMap)
        val videoLabel = formatVideoSizes(streamMap, fpsRanges)
        val evLabel = if (evRange != null && evStep != null) {
            CameraMath.formatEvRange(evRange.lower, evRange.upper, evStep.numerator, evStep.denominator)
        } else "—"

        val facingText = if (isLogical) "ID $id (Logical) · $facingLabel" else "ID $id (Physical) · $facingLabel"
        val chipLabel = when {
            isLogical && facing == CameraMath.Facing.BACK -> "ID $id · Back ${role.label.lowercase(Locale.US)}"
            isLogical -> "ID $id · $facingLabel"
            else -> "ID $id · ${role.label}"
        }
        // Logical-lens child roles / MP breakdown are filled in by the
        // second pass in build(), once the physical children exist.
        val moduleType = if (isLogical) {
            "Logical multi-camera (${physicalIds.size} physical)"
        } else {
            val parent = logicalIdByPhysical[id]
            "Physical sub-camera (${role.label})" + if (parent != null) " · Member of ID $parent" else ""
        }
        val multiCameraInfo = if (isLogical && physicalIds.isNotEmpty()) {
            "Logical multi-camera ID $id · Physical sensors: ${physicalIds.joinToString(", ")}"
        } else if (!isLogical && logicalIdByPhysical[id] != null) {
            "Physical camera ID $id · Mapped under Logical ID ${logicalIdByPhysical[id]}"
        } else {
            "Single camera ID $id"
        }
        val mpBreakdown = if (defaultMp.isFinite()) "%.1f MP".format(Locale.US, defaultMp) else "—"

        val spec = CameraLensSpec(
            id = "cam_$id",
            chipLabel = chipLabel,
            camera2Id = id,
            summaryResolutionMp = if (defaultMp.isFinite()) CameraMath.formatMp(defaultMp) else "—",
            summaryAperture = apertures?.firstOrNull()?.let { CameraMath.formatAperture(it) } ?: "—",
            summaryFocalLength = if (eqFocal != null) "${eqFocal.roundToInt()} mm eq" else "—",
            sensorResolution = if (pixelArray != null && defaultMp.isFinite()) {
                "${pixelArray.width} × ${pixelArray.height} px (${CameraMath.formatMp(defaultMp)})"
            } else "—",
            pixelSize = pixelLabel,
            sensorSize = sensorSizeLabel,
            cropFactor = if (crop.isFinite()) "%.2f× (35 mm equivalent)".format(Locale.US, crop) else "—",
            focalLengthsWith35mmEq = formatFocalLengths(focalLengths, crop),
            apertures = apertures?.joinToString(", ") { CameraMath.formatAperture(it) } ?: "—",
            minFocusDistance = if (minFocusDiopters != null) {
                val cm = CameraMath.minFocusCm(minFocusDiopters)
                if (cm != null) "%.1f cm".format(Locale.US, cm) else "Fixed focus"
            } else "—",
            stabilizationOisEis = when {
                hasOis && hasEis -> "Hardware OIS + EIS"
                hasOis -> "Hardware OIS"
                hasEis -> "EIS"
                else -> "No stabilization"
            },
            afModes = if (afModes.isEmpty()) "—" else afModes.joinToString(", ") { afModeName(it) },
            // Meticulous fix: the old code fell back to an invented
            // OFF/SINGLE/TORCH list when the AE modes were empty. Flash
            // modes are derived from the flash-related AE modes only;
            // OFF is always available (FLASH_MODE_OFF).
            flashModes = if (!flashAvailable) "No flash" else {
                val flashAeModes = aeModes.filter {
                    it == CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH ||
                        it == CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH ||
                        it == CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH_REDEYE
                }.map { aeModeName(it) }
                (listOf("OFF") + flashAeModes).distinct().joinToString(", ")
            },
            hasTorchHardware = flashAvailable,
            isoRange = if (isoRange != null) "ISO ${isoRange.lower} – ${isoRange.upper}" else "—",
            exposureTimeRange = if (exposureRange != null) {
                CameraMath.formatExposureRange(exposureRange.lower, exposureRange.upper)
            } else "—",
            rawSupport = if (hasRaw) "RAW_SENSOR" else "Not supported",
            // Meticulous fix: the old code hardcoded "OFF, SIMPLE, FULL"
            // whenever maxFaces > 0. The modes are now read from
            // STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES.
            faceDetectionModes = if (faceModes.isEmpty()) "Not supported"
            else faceModes.joinToString(", ") { faceDetectModeName(it) } +
                if (maxFaces > 0) " (Up to $maxFaces faces)" else "",
            supportedImageFormatsAndSizes = formatsLabel,
            videoResolutionsAndFps = videoLabel,
            hdrModes = hdrModes,
            supportLevel = when (levelInt) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> Camera2SupportLevel.LEGACY
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> Camera2SupportLevel.LIMITED
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> Camera2SupportLevel.FULL
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> Camera2SupportLevel.LEVEL_3
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> Camera2SupportLevel.EXTERNAL
                else -> Camera2SupportLevel.LIMITED
            },
            multiCameraInfo = multiCameraInfo,
            facing = facingText,
            defaultResolution = if (pixelArray != null && defaultMp.isFinite()) {
                "${pixelArray.width} × ${pixelArray.height} (${CameraMath.formatMp(defaultMp)})"
            } else "—",
            maxResolution = if (maxPixelArray != null && maxMp.isFinite()) {
                "${maxPixelArray.width} × ${maxPixelArray.height} (${CameraMath.formatMp(maxMp)})"
            } else "—",
            moduleType = moduleType,
            multiLensMpBreakdown = mpBreakdown,
            physicalFocalLength = focalMm?.let { CameraMath.formatFocalMm(it) } ?: "—",
            focalLength35mmEq = if (eqFocal != null) "${eqFocal.roundToInt()} mm" else "—",
            sensorDimensions = if (physicalSize != null) {
                "%.2f × %.2f mm ($sensorSizeLabel)".format(Locale.US, physicalSize.width, physicalSize.height)
            } else "—",
            sensorDiagonal = if (diagonalMm.isFinite()) "%.2f mm".format(Locale.US, diagonalMm) else "—",
            pixelSizeNativeAndBinned = pixelLabel,
            maxZoomRatio = formatZoom(maxZoom, zoomRange),
            angleOfView = aovLabel,
            colorFilterArrayPattern = CameraMath.cfaName(cfa),
            oisSupport = when {
                hasOis && hasEis -> "Supported (Hardware OIS + EIS)"
                hasOis -> "Supported (Hardware OIS)"
                hasEis -> "Supported (EIS only)"
                else -> "Not supported"
            },
            sensorOrientation = if (orientation != null) "$orientation°" else "—",
            flashSupport = if (flashAvailable) "Supported (OFF, SINGLE, TORCH)" else "Not supported"
        )
        return BuiltLens(spec = spec, role = role, isLogical = isLogical, physicalIds = physicalIds)
    }

    private fun formatFocalLengths(focalLengths: FloatArray?, crop: Double): String {
        if (focalLengths == null || focalLengths.isEmpty()) return "—"
        return focalLengths.joinToString(", ") { f ->
            val eq = if (crop.isFinite()) CameraMath.equivalentFocalMm(f, crop) else null
            if (eq != null) "%.2f mm (%d mm 35mm eq)".format(Locale.US, f, eq.roundToInt()) else "%.2f mm".format(Locale.US, f)
        }
    }

    private fun formatZoom(maxZoom: Float?, zoomRange: Range<Float>?): String {
        if (maxZoom == null) return "—"
        val min = zoomRange?.lower ?: 1.0f
        return "%.1f× (%.1f× – %.1f×)".format(Locale.US, maxZoom, min, maxZoom)
    }

    private fun formatImageFormats(streamMap: android.hardware.camera2.params.StreamConfigurationMap?): String {
        if (streamMap == null) return "—"
        val formats = runCatching { streamMap.outputFormats?.toList() ?: emptyList() }.getOrDefault(emptyList())
        if (formats.isEmpty()) return "—"
        // Prefer the formats the module UI lists, in a stable order.
        val preferred = listOf(
            ImageFormat.JPEG to "JPEG",
            ImageFormat.YUV_420_888 to "YUV_420_888",
            ImageFormat.RAW_SENSOR to "RAW_SENSOR",
            ImageFormat.RAW10 to "RAW10",
            ImageFormat.RAW12 to "RAW12"
        )
        val shown = preferred.filter { (format, _) -> format in formats }
        val extra = formats.filter { f -> preferred.none { it.first == f } }
        val parts = shown.map { (format, name) ->
            val sizes = runCatching { streamMap.getOutputSizes(format)?.toList() ?: emptyList() }.getOrDefault(emptyList())
            val largest = sizes.sortedByDescending { it.width * it.height }.take(3)
            if (largest.isEmpty()) name else "$name (${largest.joinToString(", ") { "${it.width}×${it.height}" }})"
        }.toMutableList()
        if (extra.isNotEmpty()) parts += extra.map { "0x${it.toString(16)}" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                if (ImageFormat.JPEG_R in formats) {
                    val sizes = streamMap.getOutputSizes(ImageFormat.JPEG_R)?.toList() ?: emptyList()
                    val largest = sizes.sortedByDescending { it.width * it.height }.take(2)
                    parts += if (largest.isEmpty()) "JPEG_R" else "JPEG_R (${largest.joinToString(", ") { "${it.width}×${it.height}" }})"
                }
                if (ImageFormat.HEIC in formats) parts += "HEIC"
            }
        }
        return parts.joinToString(", ").ifEmpty { "—" }
    }

    private fun formatVideoSizes(
        streamMap: android.hardware.camera2.params.StreamConfigurationMap?,
        fpsRanges: List<Range<Int>>
    ): String {
        if (streamMap == null) return "—"
        val videoSizes = runCatching {
            streamMap.getOutputSizes(MediaRecorder::class.java)?.toList() ?: emptyList()
        }.getOrDefault(emptyList())
        if (videoSizes.isEmpty()) return "—"
        val largest = videoSizes.sortedByDescending { it.width * it.height }.take(3)
        val sizeLabels = largest.joinToString(" · ") { sizeLabel(it) }
        val fpsLabel = if (fpsRanges.isEmpty()) "" else {
            val maxFps = fpsRanges.maxOf { it.upper }
            val minFps = fpsRanges.minOf { it.lower }
            " · $minFps–$maxFps fps"
        }
        val highSpeed = runCatching { streamMap.highSpeedVideoSizes?.toList() ?: emptyList() }.getOrDefault(emptyList())
        val hsLabel = if (highSpeed.isNotEmpty()) {
            val hs = highSpeed.sortedByDescending { it.width * it.height }.first()
            " · High-speed ${sizeLabel(hs)}"
        } else ""
        return sizeLabels + fpsLabel + hsLabel
    }

    private fun sizeLabel(size: Size): String = when {
        size.width >= 3840 -> "4K"
        size.width >= 1920 -> "1080p"
        size.width >= 1280 -> "720p"
        size.width >= 854 -> "480p"
        else -> "${size.width}×${size.height}"
    }

    private fun afModeName(mode: Int): String = when (mode) {
        CameraMetadata.CONTROL_AF_MODE_OFF -> "OFF"
        CameraMetadata.CONTROL_AF_MODE_AUTO -> "AUTO"
        CameraMetadata.CONTROL_AF_MODE_MACRO -> "MACRO"
        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO -> "CONTINUOUS_VIDEO"
        CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE -> "CONTINUOUS_PICTURE"
        CameraMetadata.CONTROL_AF_MODE_EDOF -> "EDOF"
        else -> "MODE_$mode"
    }

    private fun faceDetectModeName(mode: Int): String = when (mode) {
        CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF -> "OFF"
        CameraMetadata.STATISTICS_FACE_DETECT_MODE_SIMPLE -> "SIMPLE"
        CameraMetadata.STATISTICS_FACE_DETECT_MODE_FULL -> "FULL"
        else -> "MODE_$mode"
    }

    private fun aeModeName(mode: Int): String = when (mode) {
        CameraMetadata.CONTROL_AE_MODE_OFF -> "OFF"
        CameraMetadata.CONTROL_AE_MODE_ON -> "ON"
        CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH -> "ON_AUTO_FLASH"
        CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH -> "ON_ALWAYS_FLASH"
        CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH_REDEYE -> "ON_AUTO_FLASH_REDEYE"
        CameraMetadata.CONTROL_AE_MODE_ON_EXTERNAL_FLASH -> "ON_EXTERNAL_FLASH"
        else -> "MODE_$mode"
    }
}
