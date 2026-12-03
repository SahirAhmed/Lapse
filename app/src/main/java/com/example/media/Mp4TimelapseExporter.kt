package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.PhotoEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

enum class ExportResolution(val label: String, val maxDimension: Int, val bitrate: Int) {
    HD_720("720p HD", 960, 4_500_000),
    FULL_HD_1080("1080p Full HD", 1440, 8_500_000)
}

data class ExportResult(
    val videoUri: Uri,
    val displayPath: String,
    val frameCount: Int
)

class Mp4TimelapseExporter(private val context: Context) {

    suspend fun exportToMp4(
        collectionFolderName: String,
        photos: List<PhotoEntryEntity>,
        fps: Int,
        resolution: ExportResolution,
        burnDateStamp: Boolean,
        applyAlignment: Boolean = true,
        onProgress: (currentFrame: Int, totalFrames: Int) -> Unit
    ): ExportResult = withContext(Dispatchers.Default) {
        require(photos.size >= 2) { "Need at least 2 photos to export a time-lapse." }

        val safeFps = fps.coerceIn(1, 30)
        val (videoWidth, videoHeight) = determineVideoDimensions(photos.first(), resolution.maxDimension)

        val tempMp4 = File(context.cacheDir, "lapse_export_${System.currentTimeMillis()}.mp4")
        if (tempMp4.exists()) tempMp4.delete()

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC,
                videoWidth,
                videoHeight
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, resolution.bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, safeFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = codec.createInputSurface()
            codec.start()

            muxer = MediaMuxer(tempMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()
            val frameDurationUs = 1_000_000L / safeFps
            var writtenSampleCount = 0L

            val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.US)
            val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = (videoWidth * 0.032f).coerceIn(20f, 44f)
                typeface = Typeface.MONOSPACE
            }
            val stampBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(165, 10, 10, 10)
            }
            val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

            fun drainEncoder(endOfStream: Boolean) {
                val activeCodec = codec ?: return
                val activeMuxer = muxer ?: return
                if (endOfStream) {
                    activeCodec.signalEndOfInputStream()
                }
                val timeoutUs = if (endOfStream) 20_000L else 5_000L
                while (true) {
                    val outputIndex = activeCodec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = activeMuxer.addTrack(activeCodec.outputFormat)
                                activeMuxer.start()
                                muxerStarted = true
                            }
                        }
                        outputIndex >= 0 -> {
                            val encodedData = activeCodec.getOutputBuffer(outputIndex)
                            if (encodedData != null) {
                                val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                if (isConfig) {
                                    bufferInfo.size = 0
                                }
                                if (bufferInfo.size > 0 && muxerStarted && videoTrackIndex >= 0) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    bufferInfo.presentationTimeUs = writtenSampleCount * frameDurationUs
                                    activeMuxer.writeSampleData(videoTrackIndex, encodedData, bufferInfo)
                                    writtenSampleCount++
                                }
                            }
                            activeCodec.releaseOutputBuffer(outputIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            photos.forEachIndexed { index, entry ->
                coroutineContext.ensureActive()
                val frameBitmap = decodeScaledBitmap(Uri.parse(entry.contentUri), videoWidth, videoHeight)
                val canvas = inputSurface.lockCanvas(null)
                try {
                    drawFrame(
                        canvas = canvas,
                        width = videoWidth,
                        height = videoHeight,
                        bitmap = frameBitmap,
                        bitmapPaint = bitmapPaint,
                        offsetXFraction = if (applyAlignment) entry.offsetXFraction else 0f,
                        offsetYFraction = if (applyAlignment) entry.offsetYFraction else 0f,
                        scaleFactor = if (applyAlignment) entry.scale else 1f,
                        burnDateStamp = burnDateStamp,
                        stampText = "${(index + 1).toString().padStart(3, '0')}/${photos.size.toString().padStart(3, '0')} · ${dateFormat.format(Date(entry.capturedAt)).uppercase(Locale.US)}",
                        stampPaint = stampPaint,
                        stampBgPaint = stampBgPaint
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                    frameBitmap?.recycle()
                }
                drainEncoder(endOfStream = false)
                onProgress(index + 1, photos.size)
            }

            drainEncoder(endOfStream = true)
            inputSurface.release()

            if (!muxerStarted || writtenSampleCount == 0L) {
                throw IllegalStateException("Video encoder produced no frames.")
            }

            codec.stop()
            codec.release()
            codec = null

            muxer.stop()
            muxer.release()
            muxer = null

            val (savedUri, displayPath) = publishMp4ToMovies(tempMp4, collectionFolderName)
            ExportResult(
                videoUri = savedUri,
                displayPath = displayPath,
                frameCount = photos.size
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            tempMp4.delete()
        }
    }

    private fun drawFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        bitmap: Bitmap?,
        bitmapPaint: Paint,
        offsetXFraction: Float,
        offsetYFraction: Float,
        scaleFactor: Float,
        burnDateStamp: Boolean,
        stampText: String,
        stampPaint: Paint,
        stampBgPaint: Paint
    ) {
        canvas.drawColor(Color.rgb(10, 10, 10))
        if (bitmap != null) {
            val baseScale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
            val dstW = (bitmap.width * baseScale).toInt()
            val dstH = (bitmap.height * baseScale).toInt()
            val left = (width - dstW) / 2
            val top = (height - dstH) / 2
            val dstRect = Rect(left, top, left + dstW, top + dstH)

            canvas.save()
            canvas.translate(offsetXFraction * dstW, offsetYFraction * dstH)
            canvas.scale(scaleFactor, scaleFactor, width / 2f, height / 2f)
            canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
            canvas.restore()
        }
        if (burnDateStamp) {
            val padX = width * 0.03f
            val padY = height * 0.025f
            val textBounds = Rect()
            stampPaint.getTextBounds(stampText, 0, stampText.length, textBounds)
            val boxLeft = padX
            val boxBottom = height - padY
            val boxTop = boxBottom - textBounds.height() - 24f
            val boxRight = boxLeft + textBounds.width() + 32f
            canvas.drawRoundRect(boxLeft, boxTop, boxRight, boxBottom, 8f, 8f, stampBgPaint)
            canvas.drawText(stampText, boxLeft + 16f, boxBottom - 12f, stampPaint)
        }
    }

    private fun determineVideoDimensions(firstPhoto: PhotoEntryEntity, maxDim: Int): Pair<Int, Int> {
        val uri = Uri.parse(firstPhoto.contentUri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        val exifOrientation = readExifOrientation(uri)
        val swapped = CameraLensHelper.isExifDimensionsSwapped(exifOrientation)
        val rawW = if (swapped) bounds.outHeight else bounds.outWidth
        val rawH = if (swapped) bounds.outWidth else bounds.outHeight

        if (rawW <= 0 || rawH <= 0) {
            return roundTo16(720) to roundTo16(960)
        }

        val ratio = rawW.toFloat() / rawH.toFloat()
        val (targetW, targetH) = if (rawW >= rawH) {
            maxDim to (maxDim / ratio).toInt()
        } else {
            (maxDim * ratio).toInt() to maxDim
        }
        return roundTo16(targetW.coerceIn(320, maxDim)) to roundTo16(targetH.coerceIn(320, maxDim))
    }

    private fun roundTo16(value: Int): Int {
        val rounded = (value / 16) * 16
        return rounded.coerceAtLeast(320)
    }

    private fun decodeScaledBitmap(uri: Uri, targetW: Int, targetH: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= targetW &&
                bounds.outHeight / (sampleSize * 2) >= targetH
            ) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val exifOrientation = readExifOrientation(uri)
            CameraLensHelper.applyExifOrientation(decoded, exifOrientation)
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

    private fun publishMp4ToMovies(sourceFile: File, collectionFolderName: String): Pair<Uri, String> {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "${collectionFolderName}_lapse_$stamp.mp4"
        val relativeDir = "${Environment.DIRECTORY_MOVIES}/Lapse"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, filename)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, relativeDir)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not save video to $relativeDir")

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                } ?: throw IllegalStateException("Could not open video output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            uri to "$relativeDir/$filename"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Lapse")
                .apply { mkdirs() }
            val dest = File(dir, filename)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out)
                }
            }
            Uri.fromFile(dest) to "$relativeDir/$filename"
        }
    }
}
