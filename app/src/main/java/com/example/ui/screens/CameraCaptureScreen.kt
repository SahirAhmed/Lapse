package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.util.Rational
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CollectionEntity
import com.example.media.CameraLensHelper
import com.example.media.CameraLensOption
import com.example.ui.components.LapseLogoMark
import com.example.ui.theme.DarkroomBackground
import com.example.ui.theme.DarkroomBone
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

private val TimerOptionsSeconds = listOf(0, 3, 5, 10)

@Composable
fun CameraCaptureScreen(
    collection: CollectionEntity?,
    previousPhotoUri: String?,
    nextFrameNumber: Int,
    isSaving: Boolean,
    onNavigateBack: () -> Unit,
    onSaveCapturedFile: (File) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> hasCameraPermission = granted }
    )

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Native device capabilities
    var hasBackCamera by remember { mutableStateOf(true) }
    var hasFrontCamera by remember { mutableStateOf(true) }
    var hasFlashUnit by remember { mutableStateOf(false) }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var availableLenses by remember { mutableStateOf<List<CameraLensOption>>(emptyList()) }
    var selectedLensId by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var liveZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var minZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var maxZoomRatio by remember { mutableFloatStateOf(1.0f) }
    var preferredZoomRatio by remember { mutableStateOf<Float?>(null) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    // Per-facing mirror preferences: rear defaults un-mirrored, front defaults mirrored (selfie mirror)
    var rearMirrorEnabled by remember { mutableStateOf(false) }
    var frontMirrorEnabled by remember { mutableStateOf(true) }
    val mirrorEnabled = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
        frontMirrorEnabled
    } else {
        rearMirrorEnabled
    }
    val previewScaleX = CameraLensHelper.computePreviewScaleX(lensFacing, mirrorEnabled)

    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var timerSeconds by remember { mutableIntStateOf(0) }
    var countdownRemaining by remember { mutableStateOf<Int?>(null) }
    var ghostEnabled by remember(previousPhotoUri) { mutableStateOf(previousPhotoUri != null) }
    var ghostAlpha by remember { mutableFloatStateOf(0.32f) }
    var gridEnabled by remember { mutableStateOf(true) }
    var isCapturing by remember { mutableStateOf(false) }
    var isFlippingForSave by remember { mutableStateOf(false) }
    var showShutterFlash by remember { mutableStateOf(false) }
    var capturedTempFile by remember { mutableStateOf<File?>(null) }
    var reviewMirrored by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    // Shared 4:3 resolution strategy for both Preview and ImageCapture to enforce WYSIWYG framing
    val resolutionSelector = remember {
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()
    }

    // Keep ImageCapture stable across flash toggles so toggling flash never rebinds or resets zoom/lens
    val imageCapture = remember(resolutionSelector) {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(resolutionSelector)
            .setFlashMode(ImageCapture.FLASH_MODE_OFF)
            .build()
    }

    LaunchedEffect(flashMode, hasFlashUnit, imageCapture) {
        imageCapture.flashMode = if (hasFlashUnit) flashMode else ImageCapture.FLASH_MODE_OFF
    }

    // Discover native device cameras, flash availability, and optical lenses
    LaunchedEffect(hasCameraPermission, lensFacing) {
        if (!hasCameraPermission) return@LaunchedEffect
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener(
            {
                runCatching {
                    val provider = cameraProviderFuture.get()
                    val caps = CameraLensHelper.discoverDeviceCapabilities(
                        context = context,
                        cameraProvider = provider,
                        requestedLensFacing = lensFacing
                    )
                    hasBackCamera = caps.hasBackCamera
                    hasFrontCamera = caps.hasFrontCamera
                    if (caps.resolvedLensFacing != lensFacing) {
                        lensFacing = caps.resolvedLensFacing
                    }
                    hasFlashUnit = caps.hasFlashUnit
                    availableLenses = caps.lenses
                    val defaultLens = caps.lenses.firstOrNull { it.isDefault } ?: caps.lenses.firstOrNull()
                    if (selectedLensId == null || caps.lenses.none { it.id == selectedLensId }) {
                        selectedLensId = defaultLens?.id
                        preferredZoomRatio = defaultLens?.targetZoomRatio
                    }
                }.onFailure { err ->
                    cameraError = err.message ?: "Camera unavailable on this device"
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    val activeLens = remember(availableLenses, selectedLensId) {
        availableLenses.firstOrNull { it.id == selectedLensId }
            ?: availableLenses.firstOrNull { it.isDefault }
            ?: availableLenses.firstOrNull()
    }

    // Effective displayed zoom multiplier (accurate across both logical zoom and discrete physical lenses)
    val effectiveDisplayZoom = remember(activeLens, liveZoomRatio) {
        val lens = activeLens ?: return@remember liveZoomRatio
        val baseZoom = lens.targetZoomRatio.coerceAtLeast(0.1f)
        (lens.effectiveMultiplier * (liveZoomRatio / baseZoom)).coerceAtLeast(0.1f)
    }

    // Observe bound camera's live ZoomState so UI reflects both pill taps and pinch-to-zoom
    DisposableEffect(boundCamera, lifecycleOwner) {
        val cam = boundCamera
        if (cam == null) {
            onDispose {}
        } else {
            val observer = Observer<ZoomState> { state ->
                minZoomRatio = state.minZoomRatio
                maxZoomRatio = state.maxZoomRatio
                liveZoomRatio = state.zoomRatio
            }
            cam.cameraInfo.zoomState.observe(lifecycleOwner, observer)
            onDispose {
                cam.cameraInfo.zoomState.removeObserver(observer)
            }
        }
    }

    // Fade out tap-to-focus reticle automatically
    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1000L)
            focusTapOffset = null
        }
    }

    val capturePhotoNow: () -> Unit = {
        if (!isCapturing) {
            isCapturing = true
            showShutterFlash = true
            val outFile = File(
                context.cacheDir,
                "lapse_capture_${System.currentTimeMillis()}.jpg"
            )
            val metadata = ImageCapture.Metadata().apply {
                isReversedHorizontal = mirrorEnabled
            }
            val options = ImageCapture.OutputFileOptions.Builder(outFile)
                .setMetadata(metadata)
                .build()
            imageCapture.takePicture(
                options,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        isCapturing = false
                        reviewMirrored = false
                        capturedTempFile = outFile
                    }

                    override fun onError(exception: ImageCaptureException) {
                        isCapturing = false
                        outFile.delete()
                        cameraError = exception.message ?: "Capture failed"
                    }
                }
            )
        }
    }

    LaunchedEffect(countdownRemaining) {
        val current = countdownRemaining ?: return@LaunchedEffect
        if (current > 0) {
            runCatching {
                val tone = ToneGenerator(AudioManager.STREAM_SYSTEM, 55)
                tone.startTone(
                    if (current == 1) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP,
                    110
                )
                delay(140)
                tone.release()
            }
            delay(860L)
            if (countdownRemaining == current) {
                countdownRemaining = current - 1
            }
        } else {
            countdownRemaining = null
            capturePhotoNow()
        }
    }

    LaunchedEffect(showShutterFlash) {
        if (showShutterFlash) {
            delay(130)
            showShutterFlash = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            countdownRemaining = null
            capturedTempFile?.takeIf { it.exists() }?.delete()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomBackground)
    ) {
        if (!hasCameraPermission) {
            CameraPermissionRationale(
                onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                onBack = onNavigateBack
            )
            return@Box
        }

        val reviewFile = capturedTempFile
        if (reviewFile != null) {
            // Captured Photo Review Stage — identical 4:3 viewfinder geometry + quick Mirror toggle before saving
            val busySaving = isSaving || isFlippingForSave
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DarkroomBackground)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PREVIEW · FRAME #${nextFrameNumber.toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = DarkroomBone
                        )
                        if (collection != null) {
                            Text(
                                text = "Pictures/Lapse/${collection.folderName}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = DarkroomBone.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Review-stage Mirror / Flip toggle
                    Surface(
                        onClick = { reviewMirrored = !reviewMirrored },
                        enabled = !busySaving,
                        shape = RoundedCornerShape(24.dp),
                        color = if (reviewMirrored) DarkroomBone else DarkroomBone.copy(alpha = 0.14f),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("camera_review_mirror_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Flip,
                                contentDescription = stringResource(R.string.cd_toggle_mirror),
                                modifier = Modifier.size(18.dp),
                                tint = if (reviewMirrored) DarkroomBackground else DarkroomBone
                            )
                            Text(
                                text = stringResource(R.string.camera_mirror),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = if (reviewMirrored) DarkroomBackground else DarkroomBone
                            )
                        }
                    }
                }

                ViewfinderFrameBox(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AsyncImage(
                        model = Uri.fromFile(reviewFile),
                        contentDescription = stringResource(R.string.cd_frame_thumbnail),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = if (reviewMirrored) -1f else 1f
                            }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkroomBackground)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            reviewFile.delete()
                            reviewMirrored = false
                            capturedTempFile = null
                        },
                        enabled = !busySaving,
                        border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkroomBone),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("camera_retake_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.camera_retake))
                    }

                    Button(
                        onClick = {
                            val fileToSave = reviewFile
                            val shouldFlipPixels = reviewMirrored
                            if (shouldFlipPixels) {
                                isFlippingForSave = true
                                coroutineScope.launch {
                                    withContext(Dispatchers.IO) {
                                        CameraLensHelper.flipJpegHorizontallyInPlace(fileToSave)
                                    }
                                    isFlippingForSave = false
                                    reviewMirrored = false
                                    capturedTempFile = null
                                    onSaveCapturedFile(fileToSave)
                                }
                            } else {
                                reviewMirrored = false
                                capturedTempFile = null
                                onSaveCapturedFile(fileToSave)
                            }
                        },
                        enabled = !busySaving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DarkroomBone,
                            contentColor = DarkroomBackground
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(52.dp)
                            .testTag("camera_save_button")
                    ) {
                        if (busySaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = DarkroomBackground,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.camera_use_photo))
                        }
                    }
                }
            }
            return@Box
        }

        // Live CameraX PreviewView using TextureView (COMPATIBLE) so horizontal preview mirroring works
        // reliably across all Android GPUs while keeping exact 4:3 UseCaseGroup ViewPort framing.
        val previewView = remember {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }

        // Keep PreviewView horizontal scale synced with mirror preference
        LaunchedEffect(previewView, previewScaleX) {
            previewView.scaleX = previewScaleX
        }

        val activeCameraId = activeLens?.cameraId
        val activeSelector = activeLens?.cameraSelector

        // Bind Preview + ImageCapture together inside a single UseCaseGroup with previewView.viewPort.
        // Only rebinds when facing or physical cameraId changes — switching logical zoom presets
        // calls cameraControl.setZoomRatio() directly with zero flicker!
        LaunchedEffect(lensFacing, activeCameraId, activeSelector != null) {
            val selector = activeSelector ?: return@LaunchedEffect
            val targetLens = activeLens ?: return@LaunchedEffect
            cameraError = null
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener(
                {
                    previewView.post {
                        runCatching {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder()
                                .setResolutionSelector(resolutionSelector)
                                .build()
                                .also { it.surfaceProvider = previewView.surfaceProvider }

                            val rotation = previewView.display?.rotation ?: Surface.ROTATION_0
                            val viewPort = previewView.viewPort ?: ViewPort.Builder(
                                if (previewView.width > previewView.height) Rational(4, 3) else Rational(3, 4),
                                rotation
                            ).setScaleType(ViewPort.FILL_CENTER).build()

                            val useCaseGroup = UseCaseGroup.Builder()
                                .addUseCase(preview)
                                .addUseCase(imageCapture)
                                .setViewPort(viewPort)
                                .build()

                            cameraProvider.unbindAll()
                            val camera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                useCaseGroup
                            )
                            boundCamera = camera
                            hasFlashUnit = camera.cameraInfo.hasFlashUnit()

                            val zoomInfo = camera.cameraInfo.zoomState.value
                            val minZ = zoomInfo?.minZoomRatio ?: 1.0f
                            val maxZ = zoomInfo?.maxZoomRatio ?: 1.0f
                            minZoomRatio = minZ
                            maxZoomRatio = maxZ

                            val desiredZoom = (preferredZoomRatio ?: targetLens.targetZoomRatio)
                                .coerceIn(minZ, maxZ)
                            liveZoomRatio = desiredZoom
                            camera.cameraControl.setZoomRatio(desiredZoom)
                        }.onFailure { err ->
                            cameraError = err.message ?: "Camera unavailable on this device"
                        }
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkroomBackground)
        ) {
            // Top Bar Controls — only exposes capabilities natively supported by the active device camera
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkroomBackground)
                    .statusBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        countdownRemaining = null
                        onNavigateBack()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("camera_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = DarkroomBone
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = collection?.name ?: "Lapse Camera",
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkroomBone,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val zoomBadge = CameraLensHelper.formatZoomLabel(effectiveDisplayZoom).uppercase()
                    Text(
                        text = buildString {
                            append("#${nextFrameNumber.toString().padStart(2, '0')}")
                            append(" · $zoomBadge")
                            if (mirrorEnabled) append(" · MIRROR")
                            if (timerSeconds > 0) append(" · ${timerSeconds}S")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = DarkroomBone.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Mirror Photo toggle (WYSIWYG live preview + saved photo)
                    IconButton(
                        onClick = {
                            if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                                frontMirrorEnabled = !frontMirrorEnabled
                            } else {
                                rearMirrorEnabled = !rearMirrorEnabled
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("camera_mirror_toggle")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (mirrorEnabled) DarkroomBone else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Flip,
                                contentDescription = stringResource(R.string.cd_toggle_mirror),
                                modifier = Modifier.size(20.dp),
                                tint = if (mirrorEnabled) DarkroomBackground else DarkroomBone.copy(alpha = 0.65f)
                            )
                        }
                    }

                    // Timer selector (Off -> 3s -> 5s -> 10s)
                    Surface(
                        onClick = {
                            countdownRemaining = null
                            val nextIdx = (TimerOptionsSeconds.indexOf(timerSeconds) + 1) % TimerOptionsSeconds.size
                            timerSeconds = TimerOptionsSeconds[nextIdx]
                        },
                        shape = RoundedCornerShape(24.dp),
                        color = if (timerSeconds > 0) DarkroomBone else Color.Transparent,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("camera_timer_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (timerSeconds > 0) 10.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (timerSeconds > 0) Icons.Filled.Timer else Icons.Filled.TimerOff,
                                contentDescription = stringResource(R.string.cd_toggle_timer),
                                modifier = Modifier.size(20.dp),
                                tint = if (timerSeconds > 0) DarkroomBackground else DarkroomBone.copy(alpha = 0.65f)
                            )
                            if (timerSeconds > 0) {
                                Text(
                                    text = "${timerSeconds}s",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = DarkroomBackground
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { gridEnabled = !gridEnabled },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("camera_grid_toggle")
                    ) {
                        Icon(
                            imageVector = if (gridEnabled) Icons.Filled.GridOn else Icons.Filled.GridOff,
                            contentDescription = stringResource(R.string.cd_toggle_grid),
                            tint = if (gridEnabled) DarkroomBone else DarkroomBone.copy(alpha = 0.45f)
                        )
                    }

                    // Flash toggle — only shown when the active native camera has a physical flash unit
                    if (hasFlashUnit) {
                        IconButton(
                            onClick = {
                                flashMode = when (flashMode) {
                                    ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                    ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                                    else -> ImageCapture.FLASH_MODE_AUTO
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("camera_flash_toggle")
                        ) {
                            Icon(
                                imageVector = when (flashMode) {
                                    ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn
                                    ImageCapture.FLASH_MODE_OFF -> Icons.Filled.FlashOff
                                    else -> Icons.Filled.FlashAuto
                                },
                                contentDescription = stringResource(R.string.cd_toggle_flash),
                                tint = DarkroomBone
                            )
                        }
                    }
                }
            }

            // Centered 4:3 WYSIWYG Viewfinder Area (Live Preview + Ghost Overlay + Grid + Lens Switcher)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                ViewfinderFrameBox(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Live CameraX Preview with Pinch-to-Zoom & Native AF Tap-to-Focus
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(boundCamera, minZoomRatio, maxZoomRatio) {
                                detectTransformGestures { _, _, zoomChange, _ ->
                                    val cam = boundCamera ?: return@detectTransformGestures
                                    if (zoomChange != 1f && maxZoomRatio > minZoomRatio + 0.05f) {
                                        val current = cam.cameraInfo.zoomState.value?.zoomRatio ?: liveZoomRatio
                                        val updated = (current * zoomChange).coerceIn(minZoomRatio, maxZoomRatio)
                                        preferredZoomRatio = updated
                                        cam.cameraControl.setZoomRatio(updated)
                                    }
                                }
                            }
                            .pointerInput(boundCamera, previewView, previewScaleX) {
                                detectTapGestures { tapOffset ->
                                    val cam = boundCamera ?: return@detectTapGestures
                                    runCatching {
                                        val mappedX = if (previewScaleX < 0f && previewView.width > 0) {
                                            (previewView.width - tapOffset.x).coerceIn(0f, previewView.width.toFloat())
                                        } else {
                                            tapOffset.x
                                        }
                                        val point = previewView.meteringPointFactory.createPoint(
                                            mappedX,
                                            tapOffset.y
                                        )
                                        val action = FocusMeteringAction.Builder(point)
                                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                            .build()
                                        if (cam.cameraInfo.isFocusMeteringSupported(action)) {
                                            focusTapOffset = tapOffset
                                            cam.cameraControl.startFocusAndMetering(action)
                                        }
                                    }
                                }
                            }
                    ) {
                        AndroidView(
                            factory = { previewView },
                            update = { view ->
                                if (view.scaleX != previewScaleX) {
                                    view.scaleX = previewScaleX
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Toggleable Ghost Overlay of Previous Photo (aligned 1:1 with the 4:3 viewfinder)
                        if (ghostEnabled && previousPhotoUri != null) {
                            AsyncImage(
                                model = previousPhotoUri,
                                contentDescription = stringResource(R.string.cd_ghost_overlay),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(ghostAlpha)
                                    .testTag("camera_ghost_overlay")
                            )
                        }

                        // Optional Subtle 3x3 Alignment Grid
                        if (gridEnabled) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val stroke = 1.dp.toPx()
                                val lineColor = Color.White.copy(alpha = 0.24f)
                                val w = size.width
                                val h = size.height
                                drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                                drawLine(lineColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), stroke)
                                drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                                drawLine(lineColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), stroke)
                            }
                        }

                        // Tap-to-Focus Minimalist Reticle (only displayed when native camera supports AF/AE)
                        focusTapOffset?.let { pos ->
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val boxSize = 56.dp.toPx()
                                val half = boxSize / 2f
                                drawRect(
                                    color = DarkroomBone.copy(alpha = 0.85f),
                                    topLeft = Offset(pos.x - half, pos.y - half),
                                    size = Size(boxSize, boxSize),
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                            }
                        }

                        // Shutter Flash Feedback
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showShutterFlash,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.White.copy(alpha = 0.65f))
                            )
                        }
                    }
                }

                // Centered Countdown Timer Overlay
                countdownRemaining?.takeIf { it > 0 }?.let { secondsLeft ->
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .testTag("camera_countdown_overlay"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = DarkroomBackground.copy(alpha = 0.72f),
                            border = BorderStroke(2.dp, DarkroomBone.copy(alpha = 0.85f)),
                            modifier = Modifier.size(156.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AnimatedContent(
                                    targetState = secondsLeft,
                                    transitionSpec = {
                                        (fadeIn() + scaleIn(initialScale = 0.75f)) togetherWith
                                            (fadeOut() + scaleOut(targetScale = 1.15f))
                                    },
                                    label = "camera_countdown_number"
                                ) { tick ->
                                    Text(
                                        text = tick.toString(),
                                        style = MaterialTheme.typography.displayLarge.copy(
                                            fontFamily = SpaceGroteskFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 84.sp,
                                            lineHeight = 88.sp
                                        ),
                                        color = DarkroomBone
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = { countdownRemaining = null },
                            shape = RoundedCornerShape(20.dp),
                            color = DarkroomBackground.copy(alpha = 0.82f),
                            border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("camera_countdown_cancel")
                        ) {
                            Text(
                                text = stringResource(R.string.camera_timer_cancel_hint),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = DarkroomBone,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Camera Error Banner
                if (cameraError != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = DarkroomBackground.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = cameraError!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DarkroomBone,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }

                // Device-Native Multi-Camera / Zoom Lens Selector Bar
                if (availableLenses.size > 1 && countdownRemaining == null) {
                    LensSelectorBar(
                        lenses = availableLenses,
                        activeCameraId = activeCameraId,
                        liveZoomRatio = liveZoomRatio,
                        effectiveDisplayZoom = effectiveDisplayZoom,
                        onSelectLens = { option ->
                            val sameCamera = option.cameraId != null && option.cameraId == activeLens?.cameraId
                            selectedLensId = option.id
                            preferredZoomRatio = option.targetZoomRatio
                            if (sameCamera) {
                                val clamped = option.targetZoomRatio.coerceIn(minZoomRatio, maxZoomRatio)
                                liveZoomRatio = clamped
                                boundCamera?.cameraControl?.setZoomRatio(clamped)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                    )
                }
            }

            // Bottom Camera Control Dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DarkroomBackground)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Ghost Overlay Opacity Slider (visible when previous photo exists and ghost is ON)
                if (previousPhotoUri != null && ghostEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "${stringResource(R.string.camera_ghost_label)} ${(ghostAlpha * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = DarkroomBone
                        )
                        Slider(
                            value = ghostAlpha,
                            onValueChange = { ghostAlpha = it },
                            valueRange = 0.10f..0.75f,
                            colors = SliderDefaults.colors(
                                thumbColor = DarkroomBone,
                                activeTrackColor = DarkroomBone,
                                inactiveTrackColor = DarkroomBone.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("camera_ghost_slider")
                        )
                    }
                }

                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Ghost Overlay Toggle Pill (left)
                    Surface(
                        onClick = {
                            if (previousPhotoUri != null) {
                                ghostEnabled = !ghostEnabled
                            }
                        },
                        enabled = previousPhotoUri != null,
                        shape = RoundedCornerShape(24.dp),
                        color = when {
                            previousPhotoUri == null -> DarkroomBone.copy(alpha = 0.08f)
                            ghostEnabled -> DarkroomBone
                            else -> DarkroomBone.copy(alpha = 0.16f)
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .height(48.dp)
                            .testTag("camera_ghost_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (ghostEnabled && previousPhotoUri != null) {
                                    Icons.Filled.Layers
                                } else {
                                    Icons.Filled.LayersClear
                                },
                                contentDescription = stringResource(R.string.cd_toggle_ghost),
                                modifier = Modifier.size(18.dp),
                                tint = when {
                                    previousPhotoUri == null -> DarkroomBone.copy(alpha = 0.35f)
                                    ghostEnabled -> DarkroomBackground
                                    else -> DarkroomBone
                                }
                            )
                            Text(
                                text = stringResource(R.string.camera_ghost_label),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = when {
                                    previousPhotoUri == null -> DarkroomBone.copy(alpha = 0.35f)
                                    ghostEnabled -> DarkroomBackground
                                    else -> DarkroomBone
                                }
                            )
                        }
                    }

                    // Minimalist Monochrome Shutter Button (dead-center on screen)
                    val isCountingDown = countdownRemaining != null
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(3.dp, DarkroomBone, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(if (isCapturing) DarkroomBone.copy(alpha = 0.5f) else DarkroomBone)
                            .clickable(enabled = !isCapturing) {
                                when {
                                    isCountingDown -> countdownRemaining = null
                                    timerSeconds > 0 -> countdownRemaining = timerSeconds
                                    else -> capturePhotoNow()
                                }
                            }
                            .testTag("camera_shutter_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isCapturing -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = DarkroomBackground,
                                    strokeWidth = 2.dp
                                )
                            }
                            isCountingDown -> {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Cancel timer",
                                    tint = DarkroomBackground,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            timerSeconds > 0 -> {
                                Text(
                                    text = "${timerSeconds}s",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = DarkroomBackground
                                )
                            }
                        }
                    }

                    // Flip Front/Back Camera (right) — enabled only when the native device has both cameras
                    val canFlipCamera = hasBackCamera && hasFrontCamera
                    if (canFlipCamera) {
                        Surface(
                            onClick = {
                                countdownRemaining = null
                                selectedLensId = null
                                preferredZoomRatio = null
                                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                    CameraSelector.LENS_FACING_FRONT
                                } else {
                                    CameraSelector.LENS_FACING_BACK
                                }
                            },
                            shape = CircleShape,
                            color = DarkroomBone.copy(alpha = 0.16f),
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(48.dp)
                                .testTag("camera_flip_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Cameraswitch,
                                    contentDescription = stringResource(R.string.cd_flip_camera),
                                    tint = DarkroomBone,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Centers a crisp 4:3 sensor-proportioned viewfinder frame (3:4 in portrait, 4:3 in landscape)
 * inside the available space so Live Preview, Ghost Overlay, Grid, and Captured JPEG match 1:1.
 */
@Composable
private fun ViewfinderFrameBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val isLandscape = maxWidth > maxHeight
        val targetAspect = if (isLandscape) 4f / 3f else 3f / 4f
        val availableAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else targetAspect

        val frameWidth = if (availableAspect > targetAspect) {
            min(maxWidth, maxHeight * targetAspect)
        } else {
            maxWidth
        }
        val frameHeight = if (availableAspect > targetAspect) {
            maxHeight
        } else {
            min(maxHeight, maxWidth / targetAspect)
        }

        Box(
            modifier = Modifier
                .width(frameWidth)
                .height(frameHeight)
                .clip(RoundedCornerShape(4.dp))
                .border(1.dp, DarkroomBone.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                .background(Color.Black)
        ) {
            content()
        }
    }
}

/**
 * Minimalist darkroom lens selector capsule (e.g. 0.5x · 1x · 2x · 3x) with 48dp accessible touch targets.
 */
@Composable
private fun LensSelectorBar(
    lenses: List<CameraLensOption>,
    activeCameraId: String?,
    liveZoomRatio: Float,
    effectiveDisplayZoom: Float,
    onSelectLens: (CameraLensOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val matchingPresetId = remember(lenses, activeCameraId, liveZoomRatio) {
        val sameCameraLenses = lenses.filter { it.cameraId == activeCameraId }
        val candidates = sameCameraLenses.ifEmpty { lenses }
        val closest = candidates.minByOrNull { abs(it.targetZoomRatio - liveZoomRatio) }
        if (closest != null && abs(closest.targetZoomRatio - liveZoomRatio) <= (closest.targetZoomRatio * 0.18f).coerceAtLeast(0.12f)) {
            closest.id
        } else {
            null
        }
    }

    val liveZoomLabel = CameraLensHelper.formatZoomLabel(effectiveDisplayZoom)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AnimatedVisibility(
            visible = matchingPresetId == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DarkroomBackground.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.28f))
            ) {
                Text(
                    text = liveZoomLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = DarkroomBone,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = DarkroomBackground.copy(alpha = 0.74f),
            border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.22f)),
            modifier = Modifier.testTag("camera_lens_selector_bar")
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                lenses.forEach { option ->
                    val isSelected = option.id == matchingPresetId
                    val accessibilityLabel = stringResource(R.string.cd_select_lens, option.label)
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .widthIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable { onSelectLens(option) }
                            .semantics { contentDescription = accessibilityLabel }
                            .testTag("camera_lens_${option.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .widthIn(min = 38.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(
                                    if (isSelected) DarkroomBone else Color.Transparent
                                )
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected) DarkroomBackground else DarkroomBone.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionRationale(
    onRequestPermission: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LapseLogoMark(size = 48.dp, color = DarkroomBone)
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.camera_permission_title),
            style = MaterialTheme.typography.headlineMedium,
            color = DarkroomBone,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.camera_permission_body),
            style = MaterialTheme.typography.bodyLarge,
            color = DarkroomBone.copy(alpha = 0.72f),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = DarkroomBone,
                contentColor = DarkroomBackground
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("camera_grant_permission_button")
        ) {
            Text(stringResource(R.string.camera_permission_grant))
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onBack,
            border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.35f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = DarkroomBone),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("Go Back")
        }
    }
}
