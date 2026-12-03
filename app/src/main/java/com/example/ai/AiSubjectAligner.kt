package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.media.PhotoAlignment
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

data class SubjectSuggestionResult(
    val question: String,
    val subjects: List<String>
)

data class DetectedSubjectBox(
    val found: Boolean,
    val ymin: Int,
    val xmin: Int,
    val ymax: Int,
    val xmax: Int
)

private const val TAG = "AiSubjectAligner"
private const val MODEL_FAST = "gemini-3.5-flash-lite"
private const val MODEL_FALLBACK = "gemini-3.8-flash"

class AiSubjectAligner(private val context: Context) {

    private val suggestionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "question" to Schema.string(
                    description = "A concise 1-sentence question asking which subject to center in this time-lapse."
                ),
                "subjects" to Schema.array(
                    items = Schema.string(description = "Short 1-3 word subject label"),
                    description = "3 to 5 distinct candidate subjects visible in the photos."
                )
            )
        )
    }

    private val detectionSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "found" to Schema.boolean(
                    description = "True if the requested subject is visible in the image, false otherwise."
                ),
                "ymin" to Schema.integer(description = "Top edge normalized 0..1000"),
                "xmin" to Schema.integer(description = "Left edge normalized 0..1000"),
                "ymax" to Schema.integer(description = "Bottom edge normalized 0..1000"),
                "xmax" to Schema.integer(description = "Right edge normalized 0..1000")
            )
        )
    }

    // Ultra-fast high-volume Gemini 3 model first, with automatic fallback to Gemini 3.8 Flash
    private val fastSuggestionModel by lazy { buildSuggestionModel(MODEL_FAST) }
    private val fallbackSuggestionModel by lazy { buildSuggestionModel(MODEL_FALLBACK) }

    private val fastDetectionModel by lazy { buildDetectionModel(MODEL_FAST) }
    private val fallbackDetectionModel by lazy { buildDetectionModel(MODEL_FALLBACK) }

    private fun buildSuggestionModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = suggestionSchema
                temperature = 0.2f
            }
        )

    private fun buildDetectionModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = detectionSchema
                temperature = 0.0f
            }
        )

    private suspend fun generateWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        requestContent: Content
    ): GenerateContentResponse {
        val primaryError: Exception = try {
            return withTimeout(primaryTimeoutMs) {
                primary.generateContent(requestContent)
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Primary model ($MODEL_FAST) timed out after ${primaryTimeoutMs}ms; falling back to $MODEL_FALLBACK", e)
            e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Primary model ($MODEL_FAST) failed (${e.localizedMessage}); falling back to $MODEL_FALLBACK", e)
            e
        }

        // Brief pause before fallback model to smooth transient spikes
        delay(500L)
        coroutineContext.ensureActive()

        return try {
            withTimeout(fallbackTimeoutMs) {
                fallback.generateContent(requestContent)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Fallback model ($MODEL_FALLBACK) also timed out after ${fallbackTimeoutMs}ms", e)
            throw IllegalStateException("AI analysis timed out. Please try again or use Offline Pixel Align.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback model ($MODEL_FALLBACK) also failed (primary=${primaryError.localizedMessage})", e)
            throw e
        }
    }

    suspend fun suggestSubjects(
        sampleUris: List<Uri>,
        collectionName: String
    ): SubjectSuggestionResult = withContext(Dispatchers.IO) {
        val bitmaps = sampleUris.take(2).mapNotNull { decodeCompactBitmap(it, maxDim = 384) }
        if (bitmaps.isEmpty()) {
            throw IllegalStateException("Could not load photos for AI subject analysis.")
        }

        try {
            val request = content {
                text(
                    "Collection: \"$collectionName\". Look at these sample time-lapse photos and list 3 to 5 " +
                        "short (1-3 word) candidate subjects the user may want centered across every frame " +
                        "(e.g. 'Monstera plant', 'My face', 'Coffee mug'). Also write a concise 1-sentence " +
                        "question asking which subject to center."
                )
                bitmaps.forEach { image(it) }
            }

            val response = generateWithFallback(
                primary = fastSuggestionModel,
                fallback = fallbackSuggestionModel,
                primaryTimeoutMs = 25_000L,
                fallbackTimeoutMs = 35_000L,
                requestContent = request
            )

            val jsonText = response.text ?: throw IllegalStateException("AI returned an empty response.")
            val json = JSONObject(jsonText)
            val question = json.optString("question").ifBlank {
                "Which subject should Lapse center across these photos?"
            }
            val rawArray = json.optJSONArray("subjects")
            val subjects = buildList<String> {
                if (rawArray != null) {
                    for (i in 0 until rawArray.length()) {
                        val item = rawArray.optString(i).trim()
                        if (item.isNotBlank() && none { it.equals(item, ignoreCase = true) }) {
                            add(item)
                        }
                    }
                }
            }
            SubjectSuggestionResult(
                question = question,
                subjects = subjects
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to suggest subjects", e)
            throw e
        } finally {
            bitmaps.forEach { it.recycle() }
        }
    }

    suspend fun detectSubjectBox(
        uri: Uri,
        subject: String
    ): DetectedSubjectBox = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val bitmap = decodeCompactBitmap(uri, maxDim = 480)
            ?: return@withContext DetectedSubjectBox(false, 0, 0, 1000, 1000)

        try {
            val request = content {
                text(
                    "Find the tight bounding box around \"$subject\" in this photo using 0..1000 normalized " +
                        "coordinates (ymin, xmin, ymax, xmax). If not visible, set found to false."
                )
                image(bitmap)
            }

            val response = generateWithFallback(
                primary = fastDetectionModel,
                fallback = fallbackDetectionModel,
                primaryTimeoutMs = 25_000L,
                fallbackTimeoutMs = 35_000L,
                requestContent = request
            )

            val jsonText = response.text ?: return@withContext DetectedSubjectBox(false, 0, 0, 1000, 1000)
            val json = JSONObject(jsonText)
            val found = json.optBoolean("found", false)
            val ymin = json.optInt("ymin", 0).coerceIn(0, 1000)
            val xmin = json.optInt("xmin", 0).coerceIn(0, 1000)
            val ymax = json.optInt("ymax", 1000).coerceIn(0, 1000)
            val xmax = json.optInt("xmax", 1000).coerceIn(0, 1000)

            val validBox = found && (xmax - xmin) >= 20 && (ymax - ymin) >= 20
            DetectedSubjectBox(
                found = validBox,
                ymin = ymin,
                xmin = xmin,
                ymax = ymax,
                xmax = xmax
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Subject detection failed for $uri", e)
            throw e
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeCompactBitmap(uri: Uri, maxDim: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                })
            } ?: return null

            val exifOrientation = readExifOrientation(uri)
            val oriented = com.example.media.CameraLensHelper.applyExifOrientation(decoded, exifOrientation)

            val longest = max(oriented.width, oriented.height)
            if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * ratio).toInt().coerceAtLeast(1),
                    (oriented.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != oriented) oriented.recycle()
                scaled
            } else {
                oriented
            }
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

        /**
         * Computes the median normalized subject size across all matched frames so
         * both zoomed-out and close-up frames normalize cleanly toward a consistent scale.
         */
        fun computeReferenceSubjectSize(boxes: List<DetectedSubjectBox>): Float {
            val sizes = boxes
                .filter { it.found }
                .map { boxSpan(it) }
                .sorted()
            if (sizes.isEmpty()) return 0.45f
            return sizes[sizes.size / 2].coerceIn(0.15f, 0.85f)
        }

        fun boxSpan(box: DetectedSubjectBox): Float {
            val w = (box.xmax - box.xmin).coerceAtLeast(1) / 1000f
            val h = (box.ymax - box.ymin).coerceAtLeast(1) / 1000f
            return max(w, h).coerceIn(0.05f, 1.0f)
        }

        /**
         * Converts a detected normalized bounding box (0..1000) into a non-destructive
         * (offsetXFraction, offsetYFraction, scale) transform that:
         * 1) Matches subject size to [referenceSubjectSize] via auto-zoom
         * 2) Centers the subject at (0.5, 0.5)
         * 3) Ensures frame edges remain filled cleanly without awkward black gaps
         */
        fun computeSubjectAlignment(
            box: DetectedSubjectBox,
            referenceSubjectSize: Float
        ): PhotoAlignment {
            if (!box.found) return PhotoAlignment(0f, 0f, 1f)

            val cx = ((box.xmin + box.xmax) / 2000f).coerceIn(0.05f, 0.95f)
            val cy = ((box.ymin + box.ymax) / 2000f).coerceIn(0.05f, 0.95f)
            val currentSize = boxSpan(box)

            // Normalize subject size across close-up and wide shots
            val sizeMatchScale = (referenceSubjectSize / currentSize).coerceIn(1.0f, 2.2f)

            // Minimum cover scale so centering (cx, cy) onto (0.5, 0.5) keeps edges filled
            val nearestEdge = min(min(cx, 1f - cx), min(cy, 1f - cy)).coerceAtLeast(0.23f)
            val minCoverScale = (0.5f / nearestEdge).coerceIn(1.0f, 2.2f)

            val finalScale = max(sizeMatchScale, minCoverScale).coerceIn(1.0f, 2.2f)

            // In graphicsLayer & Canvas: x' = 0.5 + (cx - 0.5) * scale + offsetX => offsetX = (0.5 - cx) * scale
            val offsetX = ((0.5f - cx) * finalScale).coerceIn(-0.42f, 0.42f)
            val offsetY = ((0.5f - cy) * finalScale).coerceIn(-0.42f, 0.42f)

            return PhotoAlignment(
                offsetXFraction = offsetX,
                offsetYFraction = offsetY,
                scale = finalScale
            )
        }
    }
}
