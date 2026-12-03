package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Represents a selectable camera lens / zoom preset discovered natively on the device.
 */
data class CameraLensOption(
    val id: String,
    val label: String,
    val cameraId: String?,
    val cameraSelector: CameraSelector,
    val targetZoomRatio: Float,
    val effectiveMultiplier: Float,
    val hasFlash: Boolean = false,
    val isDefault: Boolean = false
)

/**
 * Native hardware camera capabilities discovered for the current device and facing.
 */
data class DeviceCameraCapabilities(
    val hasBackCamera: Boolean,
    val hasFrontCamera: Boolean,
    val resolvedLensFacing: Int,
    val lenses: List<CameraLensOption>,
    val hasFlashUnit: Boolean
)

/**
 * Pure-Kotlin snapshot of a physical or logical camera's native hardware characteristics.
 */
data class PhysicalCameraDescriptor(
    val cameraId: String,
    val lensFacing: Int,
    val equivalent35mmFocalLength: Float?,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val isLogicalMultiCamera: Boolean,
    val hasFlashUnit: Boolean = false,
    val physicalSubCameraFocalLengths: List<Float> = emptyList()
)

data class ZoomPreset(
    val label: String,
    val zoomRatio: Float,
    val isDefault: Boolean = false,
    val isPhysicalLens: Boolean = false
)

data class PlannedLensSpec(
    val id: String,
    val label: String,
    val cameraId: String,
    val targetZoomRatio: Float,
    val effectiveMultiplier: Float,
    val hasFlash: Boolean,
    val isDefault: Boolean,
    val isPhysicalLens: Boolean
)

object CameraLensHelper {

    private const val FULL_FRAME_35MM_DIAGONAL = 43.2666f
    private const val STANDARD_MAIN_35MM_EQUIVALENT = 26.0f

    /**
     * Computes 35mm-equivalent focal length from Camera2 focal length and physical sensor dimensions.
     */
    fun computeEquivalent35mmFocalLength(
        focalLengthMm: Float?,
        sensorWidthMm: Float?,
        sensorHeightMm: Float?
    ): Float? {
        if (focalLengthMm == null || sensorWidthMm == null || sensorHeightMm == null) return null
        if (focalLengthMm <= 0f || sensorWidthMm <= 0f || sensorHeightMm <= 0f) return null
        val sensorDiagonal = hypot(sensorWidthMm.toDouble(), sensorHeightMm.toDouble()).toFloat()
        if (sensorDiagonal <= 0f) return null
        return focalLengthMm * (FULL_FRAME_35MM_DIAGONAL / sensorDiagonal)
    }

    /**
     * Formats a zoom ratio cleanly for darkroom lens pills (e.g. 0.5x, 0.6x, 1x, 2x, 3x).
     */
    fun formatZoomLabel(ratio: Float): String {
        val safeRatio = ratio.coerceAtLeast(0.1f)
        val tenths = (safeRatio * 10f).roundToInt()
        val whole = tenths / 10
        val decimal = tenths % 10
        return if (decimal == 0) {
            "${whole}x"
        } else {
            String.format(Locale.US, "%d.%dx", whole, decimal)
        }
    }

    /**
     * Computes the horizontal scaleX needed on PreviewView so that the live preview ALWAYS
     * matches the saved photo's horizontal mirror orientation (100% WYSIWYG).
     *
     * Note: CameraX PreviewView natively mirrors front-facing cameras once by default,
     * while ImageCapture saves un-mirrored unless Metadata.isReversedHorizontal = true.
     */
    fun computePreviewScaleX(lensFacing: Int, mirrorEnabled: Boolean): Float {
        val previewNativelyMirrored = lensFacing == CameraSelector.LENS_FACING_FRONT
        return if (mirrorEnabled != previewNativelyMirrored) -1f else 1f
    }

    /**
     * Default mirror preference per camera facing:
     * - Front camera defaults to mirrored (matches natural selfie mirror preview).
     * - Rear camera defaults to un-mirrored (natural world view).
     */
    fun defaultMirrorForFacing(lensFacing: Int): Boolean {
        return lensFacing == CameraSelector.LENS_FACING_FRONT
    }

    /**
     * Builds device-native zoom presets strictly from the camera's actual hardware zoom range
     * and (when available) physical sub-camera optical focal lengths.
     * Avoids inventing arbitrary 3x/5x steps on devices that lack telephoto lenses.
     */
    fun buildNativeZoomPresets(
        minZoom: Float,
        maxZoom: Float,
        isLogicalMultiCamera: Boolean,
        physicalSubCameraFocalLengths: List<Float> = emptyList(),
        primaryFocalLength: Float? = null
    ): List<ZoomPreset> {
        val safeMin = minZoom.coerceAtLeast(0.1f)
        val safeMax = maxZoom.coerceAtLeast(safeMin)
        val presets = mutableListOf<ZoomPreset>()

        // 1. If we have actual physical sub-camera focal lengths (Android 9+ logical multi-cam),
        //    derive exact native optical presets (e.g., 0.5x / 0.6x UW, 1x Main, 3x or 5x Tele).
        val validSubFocals = physicalSubCameraFocalLengths.filter { it in 10f..280f }
        if (validSubFocals.size >= 2) {
            val mainFocal = validSubFocals
                .filter { it in 19f..38f }
                .minByOrNull { abs(it - STANDARD_MAIN_35MM_EQUIVALENT) }
                ?: primaryFocalLength?.takeIf { it in 19f..38f }
                ?: validSubFocals.minBy { abs(it - STANDARD_MAIN_35MM_EQUIVALENT) }

            val opticalTeleRatios = mutableListOf<Float>()

            for (subFocal in validSubFocals) {
                val rawRatio = subFocal / mainFocal
                when {
                    rawRatio < 0.82f && safeMin <= 0.88f -> {
                        // Snap to hardware minZoom if close so HAL triggers the exact ultra-wide sensor
                        val uwZoom = if (abs(rawRatio - safeMin) <= 0.18f) safeMin else rawRatio.coerceIn(safeMin, 0.85f)
                        presets += ZoomPreset(
                            label = formatZoomLabel(uwZoom),
                            zoomRatio = uwZoom,
                            isDefault = false,
                            isPhysicalLens = true
                        )
                    }
                    rawRatio >= 1.65f && rawRatio <= safeMax + 0.25f -> {
                        val snapped = snapOpticalTeleRatio(rawRatio).coerceIn(1.5f, safeMax)
                        opticalTeleRatios += snapped
                        presets += ZoomPreset(
                            label = formatZoomLabel(snapped),
                            zoomRatio = snapped,
                            isDefault = false,
                            isPhysicalLens = true
                        )
                    }
                }
            }

            // Always include 1x main lens as default
            val mainZoom = 1.0f.coerceIn(safeMin, safeMax)
            presets += ZoomPreset(
                label = if (abs(mainZoom - 1.0f) < 0.08f) "1x" else formatZoomLabel(mainZoom),
                zoomRatio = mainZoom,
                isDefault = true,
                isPhysicalLens = true
            )

            // Add 2x sensor-crop step ONLY if the phone supports >= 2x zoom AND doesn't already
            // have an optical telephoto near 2x..3.5x (e.g., dual-cam UW+Main or Pixel Pro 0.5x/1x/2x/5x)
            val hasNearTele = opticalTeleRatios.any { it in 1.7f..3.6f }
            if (safeMax >= 2.0f && !hasNearTele) {
                presets += ZoomPreset(
                    label = "2x",
                    zoomRatio = 2.0f,
                    isDefault = false,
                    isPhysicalLens = false
                )
            }

            return presets
                .sortedBy { it.zoomRatio }
                .distinctBy { it.label }
        }

        // 2. Fallback when physical sub-camera IDs aren't separately listed by HAL:
        //    Use the hardware's reported zoom ratio range conservatively.
        if (safeMin <= 0.88f) {
            presets += ZoomPreset(
                label = formatZoomLabel(safeMin),
                zoomRatio = safeMin,
                isDefault = false,
                isPhysicalLens = true
            )
        }

        val mainZoom = 1.0f.coerceIn(safeMin, safeMax)
        presets += ZoomPreset(
            label = if (abs(mainZoom - 1.0f) < 0.08f) "1x" else formatZoomLabel(mainZoom),
            zoomRatio = mainZoom,
            isDefault = true,
            isPhysicalLens = true
        )

        if (safeMax >= 2.0f) {
            presets += ZoomPreset(
                label = "2x",
                zoomRatio = 2.0f,
                isDefault = false,
                isPhysicalLens = false
            )
        }

        // Only expose higher presets when logical multi-camera zoom ceiling indicates optical telephoto
        if (isLogicalMultiCamera && safeMax >= 6.0f) {
            presets += ZoomPreset(
                label = "3x",
                zoomRatio = 3.0f,
                isDefault = false,
                isPhysicalLens = true
            )
        }
        if (isLogicalMultiCamera && safeMax >= 15.0f) {
            presets += ZoomPreset(
                label = "5x",
                zoomRatio = 5.0f,
                isDefault = false,
                isPhysicalLens = true
            )
        }

        return presets
            .sortedBy { it.zoomRatio }
            .distinctBy { it.label }
    }

    private fun snapOpticalTeleRatio(rawRatio: Float): Float {
        val nearestInt = rawRatio.roundToInt().toFloat()
        return if (abs(rawRatio - nearestInt) <= 0.22f) {
            nearestInt
        } else {
            (rawRatio * 2f).roundToInt() / 2f
        }
    }

    /**
     * Plans the ordered set of device-native lens options for a single camera facing,
     * selecting the primary 1x main camera (never defaulting to ultra-wide/macro)
     * and combining logical multi-camera optical lenses with any discrete physical OEM cameras.
     */
    fun planLensesForFacing(cameras: List<PhysicalCameraDescriptor>): List<PlannedLensSpec> {
        if (cameras.isEmpty()) return emptyList()

        val primary = pickPrimaryCamera(cameras)
        val planned = mutableListOf<PlannedLensSpec>()
        val presets = buildNativeZoomPresets(
            minZoom = primary.minZoomRatio,
            maxZoom = primary.maxZoomRatio,
            isLogicalMultiCamera = primary.isLogicalMultiCamera,
            physicalSubCameraFocalLengths = primary.physicalSubCameraFocalLengths,
            primaryFocalLength = primary.equivalent35mmFocalLength
        )

        for (preset in presets) {
            planned += PlannedLensSpec(
                id = "${primary.cameraId}_${preset.label}",
                label = preset.label,
                cameraId = primary.cameraId,
                targetZoomRatio = preset.zoomRatio,
                effectiveMultiplier = preset.zoomRatio,
                hasFlash = primary.hasFlashUnit,
                isDefault = preset.isDefault,
                isPhysicalLens = preset.isPhysicalLens
            )
        }

        // Inspect discrete physical cameras on the same facing (common on Xiaomi, Motorola, OnePlus)
        val primaryFocal = primary.equivalent35mmFocalLength
        if (primaryFocal != null && primaryFocal > 0f) {
            val secondaryCameras = cameras.filter { it.cameraId != primary.cameraId }
            for (secondary in secondaryCameras) {
                val secFocal = secondary.equivalent35mmFocalLength ?: continue
                if (secFocal < 10f || secFocal > 260f) continue

                val relativeMultiplier = secFocal / primaryFocal
                // Skip duplicate/auxiliary/macro sensors with nearly identical focal length to primary
                if (relativeMultiplier in 0.82f..1.35f) continue

                val isDiscreteUltraWide = relativeMultiplier in 0.35f..0.78f && primary.minZoomRatio >= 0.90f
                val isDiscreteTelephoto = relativeMultiplier in 1.65f..10.0f && !primary.isLogicalMultiCamera

                if (isDiscreteUltraWide || isDiscreteTelephoto) {
                    val snappedMult = if (isDiscreteTelephoto) snapOpticalTeleRatio(relativeMultiplier) else relativeMultiplier
                    val label = formatZoomLabel(snappedMult)
                    val targetZoom = 1.0f.coerceIn(secondary.minZoomRatio, secondary.maxZoomRatio)
                    // Replace a purely digital crop preset with the real optical discrete camera
                    planned.removeAll { it.label == label && !it.isDefault && !it.isPhysicalLens }
                    if (planned.none { it.label == label }) {
                        planned += PlannedLensSpec(
                            id = "${secondary.cameraId}_$label",
                            label = label,
                            cameraId = secondary.cameraId,
                            targetZoomRatio = targetZoom,
                            effectiveMultiplier = snappedMult,
                            hasFlash = secondary.hasFlashUnit,
                            isDefault = false,
                            isPhysicalLens = true
                        )
                    }
                }
            }
        }

        return planned
            .sortedBy { it.effectiveMultiplier }
            .distinctBy { it.label }
    }

    private fun pickPrimaryCamera(cameras: List<PhysicalCameraDescriptor>): PhysicalCameraDescriptor {
        val logicalCameras = cameras.filter { it.isLogicalMultiCamera }
        if (logicalCameras.isNotEmpty()) {
            return logicalCameras.maxWith(
                compareBy<PhysicalCameraDescriptor> { it.minZoomRatio < 0.95f }
                    .thenBy { it.physicalSubCameraFocalLengths.size }
                    .thenBy { it.maxZoomRatio }
                    .thenByDescending { focalDistanceFromMain(it.equivalent35mmFocalLength) }
            )
        }

        val standardWideCandidates = cameras.filter {
            val eq = it.equivalent35mmFocalLength
            eq != null && eq in 19f..38f
        }
        if (standardWideCandidates.isNotEmpty()) {
            return standardWideCandidates.minBy { focalDistanceFromMain(it.equivalent35mmFocalLength) }
        }

        val withFocal = cameras.filter { it.equivalent35mmFocalLength != null }
        if (withFocal.isNotEmpty()) {
            return withFocal.minBy { focalDistanceFromMain(it.equivalent35mmFocalLength) }
        }

        return cameras.first()
    }

    private fun focalDistanceFromMain(eq35mm: Float?): Float {
        return if (eq35mm == null) 999f else abs(eq35mm - STANDARD_MAIN_35MM_EQUIVALENT)
    }

    /**
     * Queries the native device's camera hardware via CameraX + Camera2 Manager for [requestedLensFacing],
     * resolving available facings, true flash hardware, and device-native optical lenses.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun discoverDeviceCapabilities(
        context: Context,
        cameraProvider: ProcessCameraProvider,
        requestedLensFacing: Int
    ): DeviceCameraCapabilities {
        val hasBack = runCatching {
            cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
        }.getOrDefault(false)
        val hasFront = runCatching {
            cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
        }.getOrDefault(false)

        val resolvedFacing = when {
            requestedLensFacing == CameraSelector.LENS_FACING_BACK && hasBack -> CameraSelector.LENS_FACING_BACK
            requestedLensFacing == CameraSelector.LENS_FACING_FRONT && hasFront -> CameraSelector.LENS_FACING_FRONT
            hasBack -> CameraSelector.LENS_FACING_BACK
            hasFront -> CameraSelector.LENS_FACING_FRONT
            else -> requestedLensFacing
        }

        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

        val descriptors = cameraProvider.availableCameraInfos.mapNotNull { info ->
            runCatching {
                val c2Info = Camera2CameraInfo.from(info)
                val c2Facing = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                val matchesFacing = when (resolvedFacing) {
                    CameraSelector.LENS_FACING_BACK -> c2Facing == CameraCharacteristics.LENS_FACING_BACK
                    CameraSelector.LENS_FACING_FRONT -> c2Facing == CameraCharacteristics.LENS_FACING_FRONT
                    else -> false
                }
                if (!matchesFacing) return@mapNotNull null

                val cameraId = c2Info.cameraId
                val characteristics = runCatching {
                    cameraManager?.getCameraCharacteristics(cameraId)
                }.getOrNull()

                val focalLengths = c2Info.getCameraCharacteristic(
                    CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS
                )
                val sensorSize = c2Info.getCameraCharacteristic(
                    CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE
                )
                val capabilities = c2Info.getCameraCharacteristic(
                    CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES
                )
                val isLogical = capabilities?.contains(
                    CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA
                ) == true

                val hasFlash = info.hasFlashUnit() ||
                    (c2Info.getCameraCharacteristic(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true)

                // Read zoom range from both CameraX ZoomState AND Camera2 characteristics so
                // native hardware zoom limits (like 0.5x/0.6x) are never missed before binding.
                val zoom = info.zoomState.value
                val rangeMin = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    characteristics?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower
                } else null
                val rangeMax = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    characteristics?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper
                } else null
                val maxDigital = characteristics?.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)

                val minZoom = listOfNotNull(zoom?.minZoomRatio, rangeMin)
                    .minOrNull()?.coerceAtLeast(0.1f) ?: 1.0f
                val maxZoom = listOfNotNull(zoom?.maxZoomRatio, rangeMax, maxDigital)
                    .maxOrNull()?.coerceAtLeast(minZoom) ?: 1.0f

                // Inspect physical sub-cameras inside logical multi-cameras (API 28+)
                val subCameraFocals = mutableListOf<Float>()
                if (isLogical && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && characteristics != null && cameraManager != null) {
                    for (physId in characteristics.physicalCameraIds) {
                        runCatching {
                            val physChars = cameraManager.getCameraCharacteristics(physId)
                            val physFocal = physChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                            val physSensor = physChars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                            computeEquivalent35mmFocalLength(
                                focalLengthMm = physFocal,
                                sensorWidthMm = physSensor?.width,
                                sensorHeightMm = physSensor?.height
                            )?.let { subCameraFocals += it }
                        }
                    }
                }

                PhysicalCameraDescriptor(
                    cameraId = cameraId,
                    lensFacing = resolvedFacing,
                    equivalent35mmFocalLength = computeEquivalent35mmFocalLength(
                        focalLengthMm = focalLengths?.firstOrNull(),
                        sensorWidthMm = sensorSize?.width,
                        sensorHeightMm = sensorSize?.height
                    ),
                    minZoomRatio = minZoom,
                    maxZoomRatio = maxZoom,
                    isLogicalMultiCamera = isLogical,
                    hasFlashUnit = hasFlash,
                    physicalSubCameraFocalLengths = subCameraFocals
                )
            }.getOrNull()
        }

        val planned = planLensesForFacing(descriptors)
        val lenses = if (planned.isEmpty()) {
            val fallbackSelector = CameraSelector.Builder()
                .requireLensFacing(resolvedFacing)
                .build()
            listOf(
                CameraLensOption(
                    id = "default_1x",
                    label = "1x",
                    cameraId = null,
                    cameraSelector = fallbackSelector,
                    targetZoomRatio = 1.0f,
                    effectiveMultiplier = 1.0f,
                    hasFlash = false,
                    isDefault = true
                )
            )
        } else {
            planned.map { spec ->
                CameraLensOption(
                    id = spec.id,
                    label = spec.label,
                    cameraId = spec.cameraId,
                    cameraSelector = selectorForCameraId(resolvedFacing, spec.cameraId),
                    targetZoomRatio = spec.targetZoomRatio,
                    effectiveMultiplier = spec.effectiveMultiplier,
                    hasFlash = spec.hasFlash,
                    isDefault = spec.isDefault
                )
            }
        }

        return DeviceCameraCapabilities(
            hasBackCamera = hasBack,
            hasFrontCamera = hasFront,
            resolvedLensFacing = resolvedFacing,
            lenses = lenses,
            hasFlashUnit = lenses.any { it.hasFlash }
        )
    }

    /**
     * Builds a CameraSelector that targets a specific physical/logical Camera2 [cameraId],
     * falling back gracefully if unavailable.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun selectorForCameraId(lensFacing: Int, cameraId: String): CameraSelector {
        return CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .addCameraFilter { cameraInfos ->
                val matched = cameraInfos.filter { info ->
                    runCatching { Camera2CameraInfo.from(info).cameraId == cameraId }
                        .getOrDefault(false)
                }
                matched.ifEmpty { cameraInfos }
            }
            .build()
    }

    /**
     * Returns true when an EXIF orientation swaps image width and height.
     */
    fun isExifDimensionsSwapped(orientation: Int): Boolean {
        return orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
    }

    /**
     * Applies any of the 8 standard EXIF orientation transforms (including horizontal/vertical mirror tags)
     * to [bitmap], returning a properly oriented bitmap.
     */
    fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed != bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    /**
     * Physically flips a captured JPEG horizontally in-place (baking any existing EXIF orientation first
     * and normalizing EXIF orientation to NORMAL so all apps, galleries, and exporters show it identically).
     */
    fun flipJpegHorizontallyInPlace(file: File): Boolean {
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return false
            val upright = applyExifOrientation(decoded, orientation)
            val flipMatrix = Matrix().apply { postScale(-1f, 1f) }
            val flipped = Bitmap.createBitmap(
                upright,
                0,
                0,
                upright.width,
                upright.height,
                flipMatrix,
                true
            )
            if (flipped != upright) upright.recycle()

            FileOutputStream(file).use { out ->
                flipped.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            flipped.recycle()

            ExifInterface(file.absolutePath).apply {
                setAttribute(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL.toString()
                )
                saveAttributes()
            }
            true
        }.getOrDefault(false)
    }
}
