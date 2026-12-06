package com.shabab.rubidium.ui.lab.tests

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraFilter
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shabab.rubidium.data.model.LabAvailability
import com.shabab.rubidium.data.model.TestStatus
import com.shabab.rubidium.ui.design.RubidiumTheme
import com.shabab.rubidium.ui.design.components.Chip
import com.shabab.rubidium.ui.design.components.InkButton
import com.shabab.rubidium.ui.design.components.InkButtonVariant
import com.shabab.rubidium.ui.design.components.InkSwitch
import com.shabab.rubidium.ui.design.components.Panel
import com.shabab.rubidium.ui.design.components.SignalDot
import com.shabab.rubidium.ui.design.lab.AvailabilityBanner
import com.shabab.rubidium.ui.design.lab.LabPill
import com.shabab.rubidium.ui.design.modifiers.rememberInstrumentHaptic
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private data class CameraUnitDescriptor(
    val cameraId: String,
    val facingLabel: String,
    val lensFacing: Int,
    val hasFlash: Boolean
) {
    val chipLabel: String get() = "ID $cameraId · $facingLabel"
}

private fun enumerateDeviceCameras(context: Context): List<CameraUnitDescriptor> {
    val cm = context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        ?: return emptyList()
    // Meticulous fix: one camera whose characteristics throw (e.g. a
    // blocked id) must not hide every other camera — skip it per id.
    val ids = runCatching { cm.cameraIdList.toList() }.getOrDefault(emptyList())
    return ids.mapNotNull { id ->
        runCatching {
            val chars = cm.getCameraCharacteristics(id)
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
            val facingLabel = when (facing) {
                CameraCharacteristics.LENS_FACING_BACK -> "Back"
                CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                else -> "Camera"
            }
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            CameraUnitDescriptor(
                cameraId = id,
                facingLabel = facingLabel,
                lensFacing = facing,
                hasFlash = hasFlash
            )
        }.getOrNull()
    }
}

@OptIn(ExperimentalCamera2Interop::class)
private fun selectorForCamera(desc: CameraUnitDescriptor): CameraSelector {
    val fallbackFacing = when (desc.lensFacing) {
        CameraCharacteristics.LENS_FACING_FRONT -> CameraSelector.LENS_FACING_FRONT
        else -> CameraSelector.LENS_FACING_BACK
    }
    return runCatching {
        CameraSelector.Builder()
            .addCameraFilter(
                CameraFilter { infos ->
                    val exact = infos.filter { info ->
                        runCatching { Camera2CameraInfo.from(info).cameraId == desc.cameraId }.getOrDefault(false)
                    }
                    exact.ifEmpty { infos }
                }
            )
            .build()
    }.getOrElse {
        CameraSelector.Builder().requireLensFacing(fallbackFacing).build()
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestLiveScope.CameraPreviewTest() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = RubidiumTheme.colors
    val spacing = RubidiumTheme.spacing
    val sizes = RubidiumTheme.sizes
    val radii = RubidiumTheme.radii
    val typography = RubidiumTheme.typography
    val triggerHaptic = rememberInstrumentHaptic()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val cameras = remember(context) { enumerateDeviceCameras(context) }
    var selectedCameraId by remember(cameras) { mutableStateOf(cameras.firstOrNull()?.cameraId.orEmpty()) }
    val selectedCamera = cameras.firstOrNull { it.cameraId == selectedCameraId } ?: cameras.firstOrNull()

    var torchEnabled by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var previewPixelSize by remember { mutableStateOf(IntSize.Zero) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var capturedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var capturedResolution by remember { mutableStateOf<String?>(null) }

    // W5.2 — white-wall spot test state. The analyser runs on a
    // background executor; frames are sampled at most every 500 ms.
    var spotTestActive by remember { mutableStateOf(false) }
    var spotResult by remember { mutableStateOf<SpotFrameResult?>(null) }
    var spotAnalyzedFrames by remember { mutableStateOf(0) }
    var spotVerdict by remember { mutableStateOf<String?>(null) }
    val spotAnalyzer = remember { SpotAnalyzer() }
    val spotExecutor = remember { Executors.newSingleThreadExecutor() }
    var lastSpotAnalysisMs by remember { mutableStateOf(0L) }

    // Meticulous fix: spot-test state belongs to one lens. Switching
    // lenses mid-test must reset the analysis, or Finish would mark
    // one lens with another lens's spots.
    LaunchedEffect(selectedCameraId) {
        spotTestActive = false
        spotAnalyzer.reset()
        spotResult = null
        spotAnalyzedFrames = 0
        spotVerdict = null
    }

    DisposableEffect(Unit) {
        onDispose { spotExecutor.shutdown() }
    }

    val cameraMarks = remember { mutableStateMapOf<String, TestStatus>() }

    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1_400L)
            focusTapOffset = null
        }
    }

    // Safety: auto-off torch after 60s
    LaunchedEffect(torchEnabled, boundCamera) {
        if (torchEnabled) {
            delay(60_000L)
            torchEnabled = false
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
        }
    }

    LaunchedEffect(cameraMarks.toMap(), cameras.size) {
        if (cameras.isNotEmpty() &&
            cameraMarks.values.any { it == TestStatus.PASS } &&
            cameraMarks.values.none { it == TestStatus.FAIL } &&
            cameraMarks.size >= cameras.size
        ) {
            suggestPass(
                note = "Verified ${cameraMarks.size} camera sensor(s)",
                measuredValues = mapOf("camerasPassed" to cameraMarks.size.toString())
            )
        }
    }

    // Torch & permission lifecycle hygiene
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasCameraPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    torchEnabled = false
                    runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            torchEnabled = false
            spotTestActive = false
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            runCatching { boundProvider?.unbindAll() }
            boundCamera = null
            boundProvider = null
            imageCapture = null
            capturedBitmap = null
        }
    }

    // Bind CameraX whenever camera permission, selectedCamera, or previewViewRef updates
    DisposableEffect(hasCameraPermission, selectedCameraId, previewViewRef, lifecycleOwner, spotTestActive) {
        val pv = previewViewRef
        val camDesc = selectedCamera
        if (hasCameraPermission && pv != null && camDesc != null) {
            val providerFuture = runCatching { ProcessCameraProvider.getInstance(context) }.getOrNull()
            if (providerFuture != null) {
                val mainExecutor = ContextCompat.getMainExecutor(context)
                providerFuture.addListener(
                    {
                        runCatching {
                            val provider = providerFuture.get()
                            boundProvider = provider
                            provider.unbindAll()
                            // W5.2 — a physical id CameraX cannot open must
                            // show Limited, not silently preview another lens.
                            val canOpenSelected = provider.availableCameraInfos.any { info ->
                                runCatching { Camera2CameraInfo.from(info).cameraId == camDesc.cameraId }.getOrDefault(false)
                            }
                            if (!canOpenSelected) {
                                previewError = "Android doesn't let apps open this lens directly"
                                boundCamera = null
                                imageCapture = null
                                return@runCatching
                            }
                            val previewUseCase = Preview.Builder().build().also { p ->
                                p.surfaceProvider = pv.surfaceProvider
                            }
                            val captureUseCase = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                            val useCases = mutableListOf<UseCase>(previewUseCase, captureUseCase)
                            if (spotTestActive) {
                                val analysisUseCase = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                                    .build()
                                analysisUseCase.setAnalyzer(spotExecutor) { image ->
                                    try {
                                        val now = SystemClock.elapsedRealtime()
                                        if (now - lastSpotAnalysisMs >= 500L) {
                                            lastSpotAnalysisMs = now
                                            val plane = image.planes[0]
                                            val buffer = plane.buffer
                                            buffer.rewind()
                                            val bytes = ByteArray(buffer.remaining())
                                            buffer.get(bytes)
                                            val result = spotAnalyzer.analyze(
                                                bytes, image.width, image.height, plane.rowStride
                                            )
                                            spotResult = result
                                            spotAnalyzedFrames += 1
                                        }
                                    } catch (_: Exception) {
                                        // A bad frame must never kill the preview.
                                    } finally {
                                        image.close()
                                    }
                                }
                                useCases += analysisUseCase
                            }
                            val camera = provider.bindToLifecycle(
                                lifecycleOwner,
                                selectorForCamera(camDesc),
                                *useCases.toTypedArray()
                            )
                            // Belt and braces: verify the bound camera is
                            // the selected one (the selector falls back to
                            // any camera when the exact id is unavailable).
                            val boundId = runCatching {
                                Camera2CameraInfo.from(camera.cameraInfo).cameraId
                            }.getOrNull()
                            if (boundId != null && boundId != camDesc.cameraId) {
                                provider.unbindAll()
                                previewError = "Android doesn't let apps open this lens directly"
                                boundCamera = null
                                imageCapture = null
                                return@runCatching
                            }
                            boundCamera = camera
                            imageCapture = captureUseCase
                            previewError = null
                            if (camDesc.hasFlash) {
                                runCatching { camera.cameraControl.enableTorch(torchEnabled) }
                            } else {
                                torchEnabled = false
                            }
                        }.onFailure { err ->
                            previewError = err.message ?: "Camera preview unavailable in this environment"
                        }
                    },
                    mainExecutor
                )
            } else {
                previewError = "CameraX provider unavailable in this runtime"
            }
        }
        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            torchEnabled = false
            // Meticulous fix: this test runs in a Dialog, so
            // LocalLifecycleOwner is the ACTIVITY lifecycle — leaving the
            // test would otherwise leave the camera bound (battery drain,
            // camera-in-use for other apps) until the activity dies.
            runCatching { boundProvider?.unbindAll() }
            boundCamera = null
            boundProvider = null
            imageCapture = null
        }
    }

    LaunchedEffect(hasCameraPermission, cameras) {
        markHardwareUnsupported(hasCameraPermission && cameras.isEmpty())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .testTag("camera_preview_test_body"),
        contentPadding = PaddingValues(
            horizontal = spacing.pagePadding,
            vertical = spacing.gap
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.gap)
    ) {
        if (!hasCameraPermission) {
            item(key = "cam_permission_explainer") {
                Panel(testTag = "camera_permission_explainer") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        SignalDot(color = colors.hardwareHue)
                        Text(
                            text = "Permission required · Camera",
                            style = typography.label,
                            color = colors.muted
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Allow camera access to inspect live viewfinder lenses",
                        style = typography.title,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Rubidium needs CAMERA permission while this test is open to stream each camera sensor, test tap-to-focus, toggle the torch, and capture one temporary preview shot.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = "Privacy: the test shot stays in temporary memory only and is discarded immediately without saving.",
                        style = typography.label,
                        color = colors.ink
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(spacing.sm))
                        LabPill(
                            text = "Needs access · Allow in Settings or Skip",
                            hue = colors.well,
                            testTag = "camera_permission_denied_pill"
                        )
                    }
                    Spacer(Modifier.height(spacing.gap))
                    InkButton(
                        text = "Grant camera permission",
                        testTag = "camera_grant_permission_btn",
                        variant = InkButtonVariant.INK,
                        icon = Icons.Rounded.CameraAlt,
                        onClick = {
                            triggerHaptic(false)
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(spacing.sm))
                        InkButton(
                            text = "Open app settings",
                            testTag = "camera_open_settings_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                triggerHaptic(false)
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else if (cameras.isEmpty()) {
            item(key = "cam_none_banner") {
                AvailabilityBanner(
                    availability = LabAvailability.Unsupported,
                    testTag = "camera_unsupported_banner"
                )
            }
            item(key = "cam_none_panel") {
                Panel(testTag = "camera_none_panel") {
                    Text(
                        text = "No camera hardware detected",
                        style = typography.title,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.gap))
                    InkButton(
                        text = "Record Not supported",
                        testTag = "camera_record_unsupported_btn",
                        variant = InkButtonVariant.INK,
                        onClick = {
                            triggerHaptic(false)
                            completeTest(TestStatus.NOT_SUPPORTED, "No camera IDs exposed")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            item(key = "cam_id_chips") {
                Panel(testTag = "camera_id_selector_panel") {
                    Text(
                        text = "Camera IDs (${cameras.size})",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        cameras.forEach { cam ->
                            val selected = cam.cameraId == selectedCamera?.cameraId
                            Chip(
                                label = cam.chipLabel,
                                selected = selected,
                                selectedColor = colors.hardwareHue,
                                testTag = "camera_id_chip_${cam.cameraId}",
                                onClick = {
                                    triggerHaptic(false)
                                    torchEnabled = false
                                    capturedBitmap = null
                                    capturedResolution = null
                                    selectedCameraId = cam.cameraId
                                }
                            )
                        }
                    }
                }
            }

            if (capturedBitmap != null) {
                item(key = "cam_captured_preview") {
                    Panel(testTag = "camera_captured_panel") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Captured test frame (temporary)",
                                style = typography.panelTitle,
                                color = colors.ink
                            )
                            LabPill(text = "In memory only", hue = colors.well)
                        }
                        Spacer(Modifier.height(spacing.sm))
                        capturedResolution?.let { resolution ->
                            Text(
                                text = "Captured $resolution · in memory only, no file saved",
                                style = typography.label,
                                color = colors.muted,
                                modifier = Modifier.testTag("camera_captured_resolution")
                            )
                            Spacer(Modifier.height(spacing.sm))
                        }
                        Image(
                            bitmap = capturedBitmap!!,
                            contentDescription = "Captured temporary test frame",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(sizes.cameraCapturedHeight)
                                .clip(RoundedCornerShape(radii.inner))
                        )
                        Spacer(Modifier.height(spacing.md))
                        InkButton(
                            text = "Discard & return to live preview",
                            testTag = "camera_discard_btn",
                            variant = InkButtonVariant.INK,
                            icon = Icons.Rounded.DeleteOutline,
                            onClick = {
                                triggerHaptic(false)
                                capturedBitmap = null
                                capturedResolution = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                item(key = "cam_live_viewfinder") {
                    Panel(testTag = "camera_preview_panel") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(sizes.cameraPreviewHeight)
                                .clip(RoundedCornerShape(radii.inner))
                                .background(colors.well)
                                .onSizeChanged { previewPixelSize = it }
                                .pointerInput(boundCamera, previewPixelSize) {
                                    detectTapGestures { offset ->
                                        focusTapOffset = offset
                                        triggerHaptic(false)
                                        val cam = boundCamera
                                        val pv = previewViewRef
                                        if (cam != null && pv != null && previewPixelSize.width > 0 && previewPixelSize.height > 0) {
                                            runCatching {
                                                val factory = pv.meteringPointFactory
                                                val point = factory.createPoint(offset.x, offset.y)
                                                val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
                                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                                    .build()
                                                cam.cameraControl.startFocusAndMetering(action)
                                            }
                                        }
                                    }
                                }
                                .testTag("camera_viewfinder_box")
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    PreviewView(ctx).apply {
                                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                        scaleType = PreviewView.ScaleType.FILL_CENTER
                                        previewViewRef = this
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            if (previewError != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(colors.well)
                                        .padding(spacing.gap),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Camera ${selectedCamera?.chipLabel ?: ""}: ${previewError.orEmpty()}",
                                        style = typography.label,
                                        color = colors.muted,
                                        modifier = Modifier.testTag("camera_preview_status")
                                    )
                                }
                            }

                            // Flat geometric tap-to-focus ring drawn in Canvas (zero offset/glow)
                            val tap = focusTapOffset
                            if (tap != null) {
                                val ringPx = sizes.cameraFocusRingSize
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val side = ringPx.toPx()
                                    val half = side / 2f
                                    drawRoundRect(
                                        color = colors.hardwareHue,
                                        topLeft = Offset(tap.x - half, tap.y - half),
                                        size = Size(side, side),
                                        cornerRadius = CornerRadius(radii.chip.toPx(), radii.chip.toPx()),
                                        style = Stroke(width = sizes.focusRingStroke.toPx())
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = "Tap inside the viewfinder to trigger autofocus.",
                            style = typography.label,
                            color = colors.muted
                        )
                        Spacer(Modifier.height(spacing.md))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Camera torch",
                                    style = typography.panelTitle,
                                    color = colors.ink
                                )
                                Text(
                                    text = if (selectedCamera?.hasFlash == true) {
                                        "LED flash unit available on ID ${selectedCamera.cameraId}"
                                    } else {
                                        "Selected lens has no flash LED"
                                    },
                                    style = typography.label,
                                    color = colors.muted
                                )
                            }
                            InkSwitch(
                                checked = torchEnabled,
                                onCheckedChange = { next ->
                                    if (selectedCamera?.hasFlash == true) {
                                        torchEnabled = next
                                        runCatching { boundCamera?.cameraControl?.enableTorch(next) }
                                    }
                                },
                                enabled = selectedCamera?.hasFlash == true,
                                testTag = "camera_torch_switch",
                                onColor = colors.hardwareHue,
                                contentDescription = "Toggle camera torch"
                            )
                        }

                        Spacer(Modifier.height(spacing.md))
                        InkButton(
                            text = "Capture test frame",
                            testTag = "camera_capture_btn",
                            variant = InkButtonVariant.SIGNAL,
                            hue = colors.hardwareHue,
                            icon = Icons.Rounded.CameraAlt,
                            onClick = {
                                triggerHaptic(false)
                                val cap = imageCapture
                                if (cap != null) {
                                    cap.takePicture(
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                capturedResolution = "${image.width}×${image.height}"
                                                runCatching { image.toBitmap().asImageBitmap() }
                                                    .onSuccess { bmp -> capturedBitmap = bmp }
                                                image.close()
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                previewError = exception.message ?: "Capture failed"
                                            }
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "cam_per_camera_checks") {
                Panel(testTag = "camera_per_camera_panel") {
                    Text(
                        text = "Per-camera status",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.sm))
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        cameras.forEach { cam ->
                            val status = cameraMarks[cam.cameraId] ?: TestStatus.UNTESTED
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                                ) {
                                    TestStatusLed(status = status)
                                    Text(
                                        text = cam.chipLabel,
                                        style = typography.body,
                                        color = colors.ink
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                                    InkButton(
                                        text = "Fail",
                                        testTag = "camera_fail_${cam.cameraId}",
                                        variant = if (status == TestStatus.FAIL) InkButtonVariant.INK else InkButtonVariant.QUIET,
                                        hue = if (status == TestStatus.FAIL) colors.danger else null,
                                        icon = Icons.Rounded.Close,
                                        compact = true,
                                        onClick = {
                                            triggerHaptic(false)
                                            cameraMarks[cam.cameraId] = TestStatus.FAIL
                                        }
                                    )
                                    Spacer(Modifier.width(spacing.xs))
                                    InkButton(
                                        text = "Pass",
                                        testTag = "camera_pass_${cam.cameraId}",
                                        variant = if (status == TestStatus.PASS) InkButtonVariant.SIGNAL else InkButtonVariant.QUIET,
                                        hue = if (status == TestStatus.PASS) colors.cleanHue else null,
                                        icon = Icons.Rounded.CheckCircle,
                                        compact = true,
                                        onClick = {
                                            triggerHaptic(false)
                                            cameraMarks[cam.cameraId] = TestStatus.PASS
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // W5.2 — white-wall spot test (used-phone step 5). Analyses the
            // live viewfinder's Y plane in 16×12 blocks; a block counts as
            // a spot when it stays >12% off the median for 3 frames.
            item(key = "cam_spot_test") {
                val spot = spotResult
                Panel(testTag = "camera_spot_test_panel") {
                    Text(
                        text = "White wall spot test",
                        style = typography.panelTitle,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "Point the selected lens at a plain white wall in even light. Dust or haze on the lens shows up as darker areas.",
                        style = typography.body,
                        color = colors.muted
                    )
                    Spacer(Modifier.height(spacing.sm))
                    if (spotTestActive) {
                        Text(
                            text = if (spot == null || spotAnalyzedFrames == 0) {
                                "Analysing live viewfinder…"
                            } else if (!spot.exposureOk) {
                                "Point at a plain white wall in even light (median luma ${spot.medianLuma.toInt()})"
                            } else {
                                "Spots: ${spot.spotCount} · Median luma ${spot.medianLuma.toInt()} · $spotAnalyzedFrames frames"
                            },
                            style = typography.label,
                            color = colors.muted,
                            modifier = Modifier.testTag("camera_spot_live_readout")
                        )
                        Spacer(Modifier.height(spacing.sm))
                    }
                    spotVerdict?.let { verdict ->
                        Text(
                            text = verdict,
                            style = typography.body,
                            color = colors.ink,
                            modifier = Modifier.testTag("camera_spot_verdict")
                        )
                        Spacer(Modifier.height(spacing.sm))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        InkButton(
                            text = if (spotTestActive) "Stop analysis" else "Start spot test",
                            testTag = "camera_spot_toggle_btn",
                            variant = if (spotTestActive) InkButtonVariant.INK else InkButtonVariant.SIGNAL,
                            hue = if (spotTestActive) null else colors.hardwareHue,
                            onClick = {
                                triggerHaptic(false)
                                if (spotTestActive) {
                                    spotTestActive = false
                                } else {
                                    spotAnalyzer.reset()
                                    spotResult = null
                                    spotAnalyzedFrames = 0
                                    spotVerdict = null
                                    spotTestActive = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        InkButton(
                            text = "Finish & mark",
                            testTag = "camera_spot_finish_btn",
                            variant = InkButtonVariant.QUIET,
                            onClick = {
                                triggerHaptic(false)
                                val camId = selectedCamera?.cameraId ?: return@InkButton
                                val spots = spot?.spotCount ?: 0
                                if (spotAnalyzedFrames < 3) {
                                    spotVerdict = "Run the analysis for a few seconds first."
                                    return@InkButton
                                }
                                // Meticulous fix: with bad exposure the
                                // analyser never counts spots, so spotCount
                                // 0 would be a false Pass on a dark wall.
                                if (spot?.exposureOk == false) {
                                    spotVerdict = "Exposure not suitable — point at a plain white wall in even light, then finish again."
                                    return@InkButton
                                }
                                when {
                                    spots == 0 -> {
                                        cameraMarks[camId] = TestStatus.PASS
                                        spotVerdict = "Pass — no spots, lens looks clean."
                                        suggestPass(
                                            note = "White wall spot test: 0 spots on ID $camId",
                                            measuredValues = mapOf(
                                                "cameraId" to camId,
                                                "spotCount" to "0"
                                            )
                                        )
                                    }
                                    spots <= 2 -> {
                                        cameraMarks[camId] = TestStatus.PASS
                                        spotVerdict = "Check the lens for dust — $spots darker area(s)."
                                        suggestPass(
                                            note = "White wall spot test: $spots spot(s) on ID $camId — check the lens for dust",
                                            measuredValues = mapOf(
                                                "cameraId" to camId,
                                                "spotCount" to spots.toString()
                                            )
                                        )
                                    }
                                    else -> {
                                        cameraMarks[camId] = TestStatus.FAIL
                                        spotVerdict = "Fail — $spots darker areas, lens needs cleaning."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
