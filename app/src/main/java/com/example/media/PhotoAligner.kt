package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class PhotoAlignment(
    val offsetXFraction: Float,
    val offsetYFraction: Float,
    val scale: Float
)

/**
 * Pure on-device time-lapse frame aligner.
 * Computes coarse-to-fine Normalized Cross-Correlation (NCC) over a combined
 * luminance + Sobel edge-magnitude map so photos line up reliably even across
 * lighting and weather changes.
 */
class PhotoAligner(private val context: Context) {

    suspend fun computeAlignment(
        referenceUri: Uri,
        targetUri: Uri
    ): PhotoAlignment = withContext(Dispatchers.Default) {
        val refMap = buildFeatureMap(referenceUri) ?: return@withContext PhotoAlignment(0f, 0f, 1f)
        val tgtMap = buildFeatureMap(targetUri) ?: return@withContext PhotoAlignment(0f, 0f, 1f)
        coroutineContext.ensureActive()
        findBestTransform(refMap, tgtMap)
    }

    internal data class FeatureMap(
        val width: Int,
        val height: Int,
        val values: FloatArray
    )

    private fun buildFeatureMap(uri: Uri): FeatureMap? {
        val bitmap = decodeSmallBitmap(uri, GRID_SIZE) ?: return null
        return try {
            bitmapToFeatureMap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    internal fun bitmapToFeatureMap(bitmap: Bitmap): FeatureMap {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val luma = FloatArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            luma[i] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        }

        // Blend Sobel edge magnitude (65%) + normalized luminance (35%)
        // so alignment locks onto structural geometry even across different lighting
        val features = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val gx = -luma[(y - 1) * w + (x - 1)] + luma[(y - 1) * w + (x + 1)] -
                    2f * luma[row + (x - 1)] + 2f * luma[row + (x + 1)] -
                    luma[(y + 1) * w + (x - 1)] + luma[(y + 1) * w + (x + 1)]
                val gy = -luma[(y - 1) * w + (x - 1)] - 2f * luma[(y - 1) * w + x] -
                    luma[(y - 1) * w + (x + 1)] + luma[(y + 1) * w + (x - 1)] +
                    2f * luma[(y + 1) * w + x] + luma[(y + 1) * w + (x + 1)]
                val edge = sqrt(gx * gx + gy * gy).coerceAtMost(1.5f) / 1.5f
                features[row + x] = 0.65f * edge + 0.35f * luma[row + x]
            }
        }
        return FeatureMap(w, h, features)
    }

    private fun decodeSmallBitmap(uri: Uri, targetSize: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= targetSize * 2 &&
                bounds.outHeight / (sampleSize * 2) >= targetSize * 2
            ) {
                sampleSize *= 2
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                })
            } ?: return null

            val exifOrientation = readExifOrientation(uri)
            val oriented = CameraLensHelper.applyExifOrientation(decoded, exifOrientation)

            val scaled = Bitmap.createScaledBitmap(oriented, targetSize, targetSize, true)
            if (scaled != oriented) oriented.recycle()
            scaled
        }.getOrNull()
    }

    private fun readExifOrientation(uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    companion object {
        private const val GRID_SIZE = 128

        internal fun findBestTransform(ref: FeatureMap, tgt: FeatureMap): PhotoAlignment {
            val w = ref.width
            val h = ref.height
            val maxShiftX = (w * 0.22f).toInt().coerceAtLeast(8)
            val maxShiftY = (h * 0.22f).toInt().coerceAtLeast(8)

            var bestScore = Float.NEGATIVE_INFINITY
            var bestDx = 0f
            var bestDy = 0f
            var bestScale = 1.0f

            // Coarse pass: test subtle zoom levels + 4px translation steps
            val coarseScales = floatArrayOf(0.92f, 0.96f, 1.00f, 1.04f, 1.08f)
            for (scale in coarseScales) {
                var dy = -maxShiftY
                while (dy <= maxShiftY) {
                    var dx = -maxShiftX
                    while (dx <= maxShiftX) {
                        val score = computeNcc(ref, tgt, dx.toFloat(), dy.toFloat(), scale, step = 2)
                        if (score > bestScore) {
                            bestScore = score
                            bestDx = dx.toFloat()
                            bestDy = dy.toFloat()
                            bestScale = scale
                        }
                        dx += 4
                    }
                    dy += 4
                }
            }

            // Fine pass: refine around coarse peak at 1px and 0.02 scale steps
            val fineScales = floatArrayOf(
                (bestScale - 0.02f).coerceIn(0.88f, 1.15f),
                bestScale,
                (bestScale + 0.02f).coerceIn(0.88f, 1.15f)
            )
            val centerDx = bestDx.toInt()
            val centerDy = bestDy.toInt()
            for (scale in fineScales) {
                for (dy in (centerDy - 4)..(centerDy + 4)) {
                    for (dx in (centerDx - 4)..(centerDx + 4)) {
                        val score = computeNcc(ref, tgt, dx.toFloat(), dy.toFloat(), scale, step = 1)
                        if (score > bestScore) {
                            bestScore = score
                            bestDx = dx.toFloat()
                            bestDy = dy.toFloat()
                            bestScale = scale
                        }
                    }
                }
            }

            if (bestScore < 0.12f) {
                return PhotoAlignment(0f, 0f, 1f)
            }

            val offsetXFrac = (bestDx / w.toFloat()).coerceIn(-0.22f, 0.22f)
            val offsetYFrac = (bestDy / h.toFloat()).coerceIn(-0.22f, 0.22f)
            val minCoverScale = 1f + 2f * max(abs(offsetXFrac), abs(offsetYFrac))
            val finalScale = max(bestScale, minCoverScale).coerceIn(1.0f, 1.38f)

            return PhotoAlignment(
                offsetXFraction = offsetXFrac,
                offsetYFraction = offsetYFrac,
                scale = finalScale
            )
        }

        private fun computeNcc(
            ref: FeatureMap,
            tgt: FeatureMap,
            dx: Float,
            dy: Float,
            scale: Float,
            step: Int
        ): Float {
            val w = ref.width
            val h = ref.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val marginX = (w * 0.18f).toInt()
            val marginY = (h * 0.18f).toInt()
            val invScale = 1f / scale

            var sumR = 0f
            var sumT = 0f
            var sumRR = 0f
            var sumTT = 0f
            var sumRT = 0f
            var count = 0

            var y = marginY
            while (y < h - marginY) {
                val ty = ((y - cy - dy) * invScale + cy).toInt()
                if (ty in 0 until h) {
                    val refRow = y * w
                    val tgtRow = ty * w
                    var x = marginX
                    while (x < w - marginX) {
                        val tx = ((x - cx - dx) * invScale + cx).toInt()
                        if (tx in 0 until w) {
                            val r = ref.values[refRow + x]
                            val t = tgt.values[tgtRow + tx]
                            sumR += r
                            sumT += t
                            sumRR += r * r
                            sumTT += t * t
                            sumRT += r * t
                            count++
                        }
                        x += step
                    }
                }
                y += step
            }

            if (count < 25) return Float.NEGATIVE_INFINITY
            val n = count.toFloat()
            val num = sumRT - (sumR * sumT / n)
            val varR = (sumRR - (sumR * sumR / n)).coerceAtLeast(1e-5f)
            val varT = (sumTT - (sumT * sumT / n)).coerceAtLeast(1e-5f)
            return num / sqrt(varR * varT)
        }
    }
}
