package com.example.data

import android.net.Uri
import com.example.ai.AiSubjectAligner
import com.example.ai.DetectedSubjectBox
import com.example.ai.SubjectSuggestionResult
import com.example.media.PhotoAligner
import com.example.notifications.ReminderScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

data class ImportPhotosOutcome(
    val importedCount: Int,
    val folderPath: String,
    val savedFocusSubject: String,
    val totalPhotosInCollection: Int
)

class LapseRepository(
    private val dao: LapseDao,
    private val storage: LocalPhotoStorage,
    private val reminderScheduler: ReminderScheduler,
    private val photoAligner: PhotoAligner,
    private val aiSubjectAligner: AiSubjectAligner
) {
    val collections: Flow<List<CollectionSummary>> = dao.observeCollectionSummaries()

    fun observeCollection(collectionId: Long): Flow<CollectionEntity?> =
        dao.observeCollection(collectionId)

    fun observePhotos(collectionId: Long): Flow<List<PhotoEntryEntity>> =
        dao.observePhotosForCollection(collectionId)

    fun previewFolderPath(rawName: String): String {
        val sanitized = storage.sanitizeFolderName(rawName)
        return storage.relativeFolderPath(sanitized)
    }

    suspend fun createCollection(
        name: String,
        description: String,
        reminderEnabled: Boolean,
        intervalDays: Int,
        reminderHour: Int,
        reminderMinute: Int
    ): CollectionEntity {
        val existingFolders = dao.getAllFolderNames().map { it.lowercase() }.toSet()
        val baseFolder = storage.sanitizeFolderName(name)
        var uniqueFolder = baseFolder
        var suffix = 2
        while (existingFolders.contains(uniqueFolder.lowercase())) {
            uniqueFolder = "${baseFolder}_$suffix"
            suffix++
        }

        val entity = CollectionEntity(
            name = name.trim(),
            folderName = uniqueFolder,
            description = description.trim(),
            createdAt = System.currentTimeMillis(),
            reminderEnabled = reminderEnabled,
            intervalDays = intervalDays.coerceAtLeast(1),
            reminderHour = reminderHour.coerceIn(0, 23),
            reminderMinute = reminderMinute.coerceIn(0, 59)
        )
        val insertedId = dao.insertCollection(entity)
        val saved = entity.copy(id = insertedId)
        reminderScheduler.scheduleOrCancel(saved)
        return saved
    }

    suspend fun updateCollection(collection: CollectionEntity) {
        dao.updateCollection(collection)
        reminderScheduler.scheduleOrCancel(collection)
    }

    suspend fun deleteCollection(collectionId: Long, deleteLocalFiles: Boolean) {
        reminderScheduler.cancelReminder(collectionId)
        val collection = dao.getCollectionById(collectionId)
        if (deleteLocalFiles && collection != null) {
            val photos = dao.getPhotosForCollectionOnce(collectionId)
            storage.deleteCollectionFolder(
                folderName = collection.folderName,
                trackedPhotos = photos
            )
        }
        dao.deleteCollectionById(collectionId)
    }

    suspend fun saveCapturedPhoto(collectionId: Long, tempFile: File): PhotoEntryEntity {
        val collection = dao.getCollectionById(collectionId)
            ?: throw IllegalArgumentException("Collection not found")
        val nextOrder = dao.getMaxOrderIndex(collectionId) + 1
        val saved = storage.saveCapturedFile(
            sourceFile = tempFile,
            folderName = collection.folderName,
            sequenceHint = nextOrder + 1
        )
        val entry = PhotoEntryEntity(
            collectionId = collectionId,
            contentUri = saved.contentUri,
            displayName = saved.displayName,
            relativeFolder = saved.relativeFolder,
            capturedAt = saved.capturedAt,
            orderIndex = nextOrder
        )
        val id = dao.insertPhoto(entry)
        return entry.copy(id = id)
    }

    suspend fun importOrderedPhotos(
        collectionId: Long,
        orderedUris: List<Uri>,
        prepend: Boolean
    ): ImportPhotosOutcome {
        val collection = dao.getCollectionById(collectionId)
            ?: throw IllegalArgumentException("Collection not found")
        val existingCount = dao.getPhotosForCollectionOnce(collectionId).size

        val importedEntries = orderedUris.mapIndexed { idx, uri ->
            val saved = storage.importFromUri(
                sourceUri = uri,
                folderName = collection.folderName,
                sequenceHint = existingCount + idx + 1
            )
            PhotoEntryEntity(
                collectionId = collectionId,
                contentUri = saved.contentUri,
                displayName = saved.displayName,
                relativeFolder = saved.relativeFolder,
                capturedAt = saved.capturedAt,
                orderIndex = idx
            )
        }

        if (prepend) {
            dao.prependPhotos(collectionId, importedEntries)
        } else {
            dao.appendPhotos(collectionId, importedEntries)
        }

        val totalPhotos = dao.getPhotosForCollectionOnce(collectionId).size
        return ImportPhotosOutcome(
            importedCount = importedEntries.size,
            folderPath = storage.relativeFolderPath(collection.folderName),
            savedFocusSubject = collection.focusSubject,
            totalPhotosInCollection = totalPhotos
        )
    }

    suspend fun suggestSubjectsForCollection(
        collectionId: Long
    ): Pair<SubjectSuggestionResult, String> {
        val collection = dao.getCollectionById(collectionId)
            ?: throw IllegalArgumentException("Collection not found")
        val photos = dao.getPhotosForCollectionOnce(collectionId)
        if (photos.isEmpty()) {
            throw IllegalStateException("Add photos to this collection first.")
        }

        // Sample up to 2 representative frames (first and latest) for snappy visual context
        val sampleIndices = linkedSetOf(0, photos.lastIndex)
        val sampleUris = sampleIndices.map { Uri.parse(photos[it].contentUri) }

        val suggestion = aiSubjectAligner.suggestSubjects(
            sampleUris = sampleUris,
            collectionName = collection.name
        )
        return suggestion to collection.focusSubject
    }

    suspend fun alignCollectionBySubject(
        collectionId: Long,
        subject: String,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Pair<Int, Int> {
        val trimmedSubject = subject.trim()
        require(trimmedSubject.isNotBlank()) { "Please specify a subject to center." }

        val photos = dao.getPhotosForCollectionOnce(collectionId)
        if (photos.size < 2) return 0 to 0

        dao.updateFocusSubject(collectionId, trimmedSubject)

        val semaphore = Semaphore(permits = 2)
        val completed = AtomicInteger(0)
        val detectedBoxes = coroutineScope {
            photos.map { entry ->
                async {
                    semaphore.withPermit {
                        val box = aiSubjectAligner.detectSubjectBox(
                            uri = Uri.parse(entry.contentUri),
                            subject = trimmedSubject
                        )
                        onProgress(completed.incrementAndGet(), photos.size)
                        box
                    }
                }
            }.awaitAll()
        }

        val referenceSize = AiSubjectAligner.computeReferenceSubjectSize(detectedBoxes)
        val anchorUri = Uri.parse(photos.first().contentUri)
        var matchedCount = 0

        photos.forEachIndexed { index, entry ->
            val box = detectedBoxes[index]
            if (box.found) {
                matchedCount++
                val transform = AiSubjectAligner.computeSubjectAlignment(box, referenceSize)
                dao.updatePhotoAlignment(
                    photoId = entry.id,
                    offsetX = transform.offsetXFraction,
                    offsetY = transform.offsetYFraction,
                    scale = transform.scale,
                    isAligned = true
                )
            } else {
                // Graceful fallback to local edge correlation for occluded frames
                val fallback = if (index == 0) {
                    com.example.media.PhotoAlignment(0f, 0f, 1f)
                } else {
                    photoAligner.computeAlignment(anchorUri, Uri.parse(entry.contentUri))
                }
                dao.updatePhotoAlignment(
                    photoId = entry.id,
                    offsetX = fallback.offsetXFraction,
                    offsetY = fallback.offsetYFraction,
                    scale = fallback.scale,
                    isAligned = true
                )
            }
        }

        return photos.size to matchedCount
    }

    suspend fun autoAlignCollectionOffline(
        collectionId: Long,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Int {
        val photos = dao.getPhotosForCollectionOnce(collectionId)
        if (photos.size < 2) return 0

        val anchor = photos.first()
        val anchorUri = Uri.parse(anchor.contentUri)
        dao.updatePhotoAlignment(
            photoId = anchor.id,
            offsetX = 0f,
            offsetY = 0f,
            scale = 1f,
            isAligned = true
        )
        onProgress(1, photos.size)

        for (index in 1 until photos.size) {
            val target = photos[index]
            val alignment = photoAligner.computeAlignment(
                referenceUri = anchorUri,
                targetUri = Uri.parse(target.contentUri)
            )
            dao.updatePhotoAlignment(
                photoId = target.id,
                offsetX = alignment.offsetXFraction,
                offsetY = alignment.offsetYFraction,
                scale = alignment.scale,
                isAligned = true
            )
            onProgress(index + 1, photos.size)
        }
        return photos.size
    }

    suspend fun autoAlignSinglePhoto(collectionId: Long, photo: PhotoEntryEntity) {
        val collection = dao.getCollectionById(collectionId)
        val photos = dao.getPhotosForCollectionOnce(collectionId)
        if (photos.isEmpty()) return

        val focusSubject = collection?.focusSubject.orEmpty()
        if (focusSubject.isNotBlank()) {
            val anchorBox = aiSubjectAligner.detectSubjectBox(Uri.parse(photos.first().contentUri), focusSubject)
            val targetBox = aiSubjectAligner.detectSubjectBox(Uri.parse(photo.contentUri), focusSubject)
            if (targetBox.found) {
                val refSize = if (anchorBox.found) AiSubjectAligner.boxSpan(anchorBox) else AiSubjectAligner.boxSpan(targetBox)
                val transform = AiSubjectAligner.computeSubjectAlignment(targetBox, refSize)
                dao.updatePhotoAlignment(
                    photoId = photo.id,
                    offsetX = transform.offsetXFraction,
                    offsetY = transform.offsetYFraction,
                    scale = transform.scale,
                    isAligned = true
                )
                return
            }
        }

        val anchor = photos.first()
        if (anchor.id == photo.id) {
            dao.updatePhotoAlignment(photo.id, 0f, 0f, 1f, true)
            return
        }
        val alignment = photoAligner.computeAlignment(
            referenceUri = Uri.parse(anchor.contentUri),
            targetUri = Uri.parse(photo.contentUri)
        )
        dao.updatePhotoAlignment(
            photoId = photo.id,
            offsetX = alignment.offsetXFraction,
            offsetY = alignment.offsetYFraction,
            scale = alignment.scale,
            isAligned = true
        )
    }

    suspend fun updatePhotoAlignment(
        photoId: Long,
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        isAligned: Boolean
    ) {
        val safeScale = scale.coerceIn(1.0f, 6.0f)
        val maxOffset = ((safeScale - 1f) / 2f + 0.5f).coerceAtMost(3.0f)
        dao.updatePhotoAlignment(
            photoId = photoId,
            offsetX = offsetX.coerceIn(-maxOffset, maxOffset),
            offsetY = offsetY.coerceIn(-maxOffset, maxOffset),
            scale = safeScale,
            isAligned = isAligned
        )
    }

    suspend fun resetCollectionAlignment(collectionId: Long) {
        dao.resetCollectionAlignment(collectionId)
    }

    suspend fun movePhoto(collectionId: Long, fromIndex: Int, toIndex: Int) {
        val photos = dao.getPhotosForCollectionOnce(collectionId)
        if (fromIndex !in photos.indices || toIndex !in photos.indices || fromIndex == toIndex) return
        dao.swapPhotoOrder(photos[fromIndex], photos[toIndex])
    }

    suspend fun updatePhotoDate(photoId: Long, newTimestamp: Long) {
        dao.updatePhotoTimestamp(photoId, newTimestamp)
    }

    suspend fun deletePhoto(photo: PhotoEntryEntity, deleteLocalFile: Boolean = true) {
        if (deleteLocalFile) {
            storage.deleteStoredPhoto(
                uriString = photo.contentUri,
                relativeFolder = photo.relativeFolder,
                displayName = photo.displayName
            )
        }
        dao.deletePhotoById(photo.id)
        dao.normalizePhotoOrder(photo.collectionId)
    }
}
