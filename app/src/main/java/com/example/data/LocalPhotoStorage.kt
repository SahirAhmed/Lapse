package com.example.data

import android.content.ContentValues
import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedPhotoResult(
    val contentUri: String,
    val displayName: String,
    val relativeFolder: String,
    val capturedAt: Long
)

class LocalPhotoStorage(private val context: Context) {

    fun sanitizeFolderName(name: String): String {
        val cleaned = name.trim()
            .replace(Regex("[^A-Za-z0-9_\\- ]"), "")
            .replace(Regex("\\s+"), "_")
            .trim('_')
        return if (cleaned.isNotEmpty()) cleaned.take(48) else "Collection"
    }

    fun relativeFolderPath(folderName: String): String {
        return "${Environment.DIRECTORY_PICTURES}/Lapse/$folderName"
    }

    suspend fun saveCapturedFile(
        sourceFile: File,
        folderName: String,
        sequenceHint: Int,
        capturedAt: Long = System.currentTimeMillis()
    ): SavedPhotoResult = withContext(Dispatchers.IO) {
        val displayName = buildFilename(capturedAt, sequenceHint)
        val relativePath = relativeFolderPath(folderName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.DATE_TAKEN, capturedAt)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create MediaStore entry in $relativePath")

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                } ?: throw IllegalStateException("Could not open MediaStore output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            } finally {
                sourceFile.delete()
            }

            SavedPhotoResult(
                contentUri = uri.toString(),
                displayName = displayName,
                relativeFolder = relativePath,
                capturedAt = capturedAt
            )
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "Lapse/$folderName"
            ).apply { mkdirs() }
            val dest = File(dir, displayName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out)
                }
            }
            sourceFile.delete()
            SavedPhotoResult(
                contentUri = Uri.fromFile(dest).toString(),
                displayName = displayName,
                relativeFolder = relativePath,
                capturedAt = capturedAt
            )
        }
    }

    suspend fun importFromUri(
        sourceUri: Uri,
        folderName: String,
        sequenceHint: Int
    ): SavedPhotoResult = withContext(Dispatchers.IO) {
        val capturedAt = extractTimestampFromUri(sourceUri) ?: System.currentTimeMillis()
        val displayName = buildFilename(capturedAt, sequenceHint)
        val relativePath = relativeFolderPath(folderName)
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.DATE_TAKEN, capturedAt)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create MediaStore entry in $relativePath")

            try {
                resolver.openInputStream(sourceUri)?.use { input ->
                    resolver.openOutputStream(destUri)?.use { out ->
                        input.copyTo(out)
                    } ?: throw IllegalStateException("Could not open destination output stream")
                } ?: throw IllegalStateException("Could not read selected photo")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(destUri, doneValues, null, null)
            } catch (e: Exception) {
                resolver.delete(destUri, null, null)
                throw e
            }

            SavedPhotoResult(
                contentUri = destUri.toString(),
                displayName = displayName,
                relativeFolder = relativePath,
                capturedAt = capturedAt
            )
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "Lapse/$folderName"
            ).apply { mkdirs() }
            val dest = File(dir, displayName)
            resolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Could not read selected photo")

            SavedPhotoResult(
                contentUri = Uri.fromFile(dest).toString(),
                displayName = displayName,
                relativeFolder = relativePath,
                capturedAt = capturedAt
            )
        }
    }

    suspend fun deleteStoredPhoto(
        uriString: String,
        relativeFolder: String? = null,
        displayName: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        var deleted = false
        runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "content") {
                val rows = context.contentResolver.delete(uri, null, null)
                if (rows > 0) deleted = true
            } else if (uri.scheme == "file" && uri.path != null) {
                val file = File(uri.path!!)
                if (!file.exists() || file.delete()) deleted = true
            }
        }

        // Fallback: if direct URI deletion didn't remove a row, clean up by RELATIVE_PATH + DISPLAY_NAME
        if (!deleted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            !relativeFolder.isNullOrBlank() && !displayName.isNullOrBlank()
        ) {
            runCatching {
                val cleanFolder = relativeFolder.trimEnd('/')
                val selection =
                    "(${MediaStore.Images.Media.RELATIVE_PATH} = ? OR ${MediaStore.Images.Media.RELATIVE_PATH} = ?) AND ${MediaStore.Images.Media.DISPLAY_NAME} = ?"
                val args = arrayOf("$cleanFolder/", cleanFolder, displayName)
                val rows = context.contentResolver.delete(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    selection,
                    args
                )
                if (rows > 0) deleted = true
            }
        }

        // Clean up direct filesystem file if present (legacy or app-scoped external storage)
        if (!relativeFolder.isNullOrBlank() && !displayName.isNullOrBlank()) {
            val subPath = relativeFolder.removePrefix("${Environment.DIRECTORY_PICTURES}/").trim('/')
            runCatching {
                val appScopedFile = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                    "$subPath/$displayName"
                )
                if (appScopedFile.exists() && appScopedFile.delete()) deleted = true
            }
            @Suppress("DEPRECATION")
            runCatching {
                val publicFile = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "$subPath/$displayName"
                )
                if (publicFile.exists() && publicFile.delete()) deleted = true
            }
        }

        deleted
    }

    /**
     * Deletes all saved photos belonging to [folderName] and removes the local collection folder
     * (`Pictures/Lapse/<folderName>`) from the device.
     */
    suspend fun deleteCollectionFolder(
        folderName: String,
        trackedPhotos: List<PhotoEntryEntity> = emptyList()
    ): Boolean = withContext(Dispatchers.IO) {
        val relativePath = relativeFolderPath(folderName).trimEnd('/')

        // 1. Delete every tracked photo entry first
        trackedPhotos.forEach { photo ->
            deleteStoredPhoto(
                uriString = photo.contentUri,
                relativeFolder = photo.relativeFolder.ifBlank { relativePath },
                displayName = photo.displayName
            )
        }

        // 2. Delete any remaining app-owned MediaStore entries inside Pictures/Lapse/<folderName>
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val selection =
                    "${MediaStore.Images.Media.RELATIVE_PATH} = ? OR ${MediaStore.Images.Media.RELATIVE_PATH} = ?"
                val args = arrayOf("$relativePath/", relativePath)
                context.contentResolver.delete(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    selection,
                    args
                )
            }
        }

        var folderRemoved = false

        // 3. Remove the local directory itself in public Pictures/Lapse/<folderName> once empty
        @Suppress("DEPRECATION")
        runCatching {
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Lapse/$folderName"
            )
            if (publicDir.exists()) {
                folderRemoved = publicDir.deleteRecursively() || publicDir.delete() || !publicDir.exists()
            } else {
                folderRemoved = true
            }
        }

        // 4. Remove app-scoped external storage directory (API < 29 or fallback storage)
        runCatching {
            val appScopedDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "Lapse/$folderName"
            )
            if (appScopedDir.exists()) {
                if (appScopedDir.deleteRecursively()) folderRemoved = true
            }
        }

        folderRemoved
    }

    private fun extractTimestampFromUri(uri: Uri): Long? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                if (!rawDate.isNullOrBlank()) {
                    val parser = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
                    parser.parse(rawDate)?.time
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun buildFilename(timestamp: Long, sequenceHint: Int): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val seq = sequenceHint.coerceAtLeast(1).toString().padStart(3, '0')
        return "lapse_${fmt.format(Date(timestamp))}_$seq.jpg"
    }
}
