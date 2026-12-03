package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.LapseApplication
import com.example.data.CollectionEntity
import com.example.data.CollectionSummary
import com.example.data.LapseRepository
import com.example.data.PhotoEntryEntity
import com.example.data.SupportEmailSender
import com.example.data.SupportRequest
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.media.ExportResolution
import com.example.media.ExportResult
import com.example.media.Mp4TimelapseExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "LapseViewModel"

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Encoding(val currentFrame: Int, val totalFrames: Int) : ExportUiState
    data class Success(val result: ExportResult) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

sealed interface SubjectAskerUiState {
    data object Idle : SubjectAskerUiState
    data class Suggesting(val collectionId: Long) : SubjectAskerUiState
    data class ReadyToChoose(
        val collectionId: Long,
        val question: String,
        val suggestions: List<String>,
        val savedSubject: String
    ) : SubjectAskerUiState

    data class Aligning(
        val collectionId: Long,
        val subject: String,
        val currentFrame: Int,
        val totalFrames: Int
    ) : SubjectAskerUiState

    data class Error(
        val collectionId: Long,
        val message: String
    ) : SubjectAskerUiState
}

sealed interface SupportUiState {
    data object Idle : SupportUiState
    data object Sending : SupportUiState
    data object Sent : SupportUiState
    data class Error(val message: String) : SupportUiState
}

class LapseViewModel(
    private val repository: LapseRepository,
    private val themePreferences: ThemePreferences,
    private val mp4Exporter: Mp4TimelapseExporter,
    private val supportEmailSender: SupportEmailSender
) : ViewModel() {

    val collections: StateFlow<List<CollectionSummary>> = repository.collections
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val themeMode: StateFlow<ThemeMode> = themePreferences.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ThemeMode.SYSTEM
        )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _alignmentProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val alignmentProgress: StateFlow<Pair<Int, Int>?> = _alignmentProgress.asStateFlow()

    private val _subjectAskerState = MutableStateFlow<SubjectAskerUiState>(SubjectAskerUiState.Idle)
    val subjectAskerState: StateFlow<SubjectAskerUiState> = _subjectAskerState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _supportState = MutableStateFlow<SupportUiState>(SupportUiState.Idle)
    val supportState: StateFlow<SupportUiState> = _supportState.asStateFlow()

    private var exportJob: Job? = null
    private var aiAlignJob: Job? = null

    fun observeCollection(collectionId: Long): Flow<CollectionEntity?> =
        repository.observeCollection(collectionId)

    fun observePhotos(collectionId: Long): Flow<List<PhotoEntryEntity>> =
        repository.observePhotos(collectionId)

    fun previewFolderPath(rawName: String): String = repository.previewFolderPath(rawName)

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun cycleThemeMode() {
        viewModelScope.launch {
            themePreferences.setThemeMode(themeMode.value.next())
        }
    }

    fun createCollection(
        name: String,
        description: String,
        reminderEnabled: Boolean,
        intervalDays: Int,
        reminderHour: Int,
        reminderMinute: Int,
        onCreated: (CollectionEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.createCollection(
                    name = name,
                    description = description,
                    reminderEnabled = reminderEnabled,
                    intervalDays = intervalDays,
                    reminderHour = reminderHour,
                    reminderMinute = reminderMinute
                )
            }.onSuccess { created ->
                _statusMessage.value = "Created Pictures/Lapse/${created.folderName}"
                onCreated(created)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Could not create collection"
            }
        }
    }

    fun updateCollection(collection: CollectionEntity) {
        viewModelScope.launch {
            runCatching {
                repository.updateCollection(collection)
            }.onSuccess {
                _statusMessage.value = "Updated ${collection.name}"
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Could not update collection"
            }
        }
    }

    fun deleteCollection(
        collectionId: Long,
        deleteLocalFiles: Boolean,
        onDeleted: () -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                repository.deleteCollection(collectionId, deleteLocalFiles)
            }.onSuccess {
                _statusMessage.value = if (deleteLocalFiles) {
                    "Collection and local folder deleted"
                } else {
                    "Collection removed (local folder kept)"
                }
                onDeleted()
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Could not delete collection"
            }
        }
    }

    fun saveCapturedPhoto(
        collectionId: Long,
        tempFile: File,
        onSaved: (PhotoEntryEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                repository.saveCapturedPhoto(collectionId, tempFile)
            }.onSuccess { entry ->
                _statusMessage.value = "Saved to ${entry.relativeFolder}"
                onSaved(entry)
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Could not save captured photo"
            }
            _isBusy.value = false
        }
    }

    fun importOrderedPhotos(
        collectionId: Long,
        orderedUris: List<Uri>,
        prepend: Boolean,
        autoAlign: Boolean = true,
        onComplete: () -> Unit = {}
    ) {
        if (orderedUris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val outcome = repository.importOrderedPhotos(
                    collectionId = collectionId,
                    orderedUris = orderedUris,
                    prepend = prepend
                )
                _statusMessage.value =
                    "Imported ${outcome.importedCount} photo${if (outcome.importedCount == 1) "" else "s"} to ${outcome.folderPath}"
                onComplete()

                if (autoAlign && outcome.totalPhotosInCollection >= 2) {
                    if (outcome.savedFocusSubject.isNotBlank()) {
                        alignCollectionBySubject(collectionId, outcome.savedFocusSubject)
                    } else {
                        openAiSubjectAsker(collectionId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                _statusMessage.value = e.localizedMessage ?: "Could not import selected photos"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun openAiSubjectAsker(collectionId: Long) {
        aiAlignJob?.cancel()
        _subjectAskerState.value = SubjectAskerUiState.Suggesting(collectionId)
        aiAlignJob = viewModelScope.launch {
            try {
                val (suggestion, savedSubject) = repository.suggestSubjectsForCollection(collectionId)
                _subjectAskerState.value = SubjectAskerUiState.ReadyToChoose(
                    collectionId = collectionId,
                    question = suggestion.question,
                    suggestions = suggestion.subjects,
                    savedSubject = savedSubject
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI subject suggestion failed", e)
                _subjectAskerState.value = SubjectAskerUiState.Error(
                    collectionId = collectionId,
                    message = e.localizedMessage ?: "AI could not inspect your photos right now."
                )
            }
        }
    }

    fun alignCollectionBySubject(collectionId: Long, subject: String) {
        val cleanSubject = subject.trim()
        if (cleanSubject.isBlank()) return

        aiAlignJob?.cancel()
        _isBusy.value = true
        _subjectAskerState.value = SubjectAskerUiState.Aligning(
            collectionId = collectionId,
            subject = cleanSubject,
            currentFrame = 0,
            totalFrames = 1
        )
        aiAlignJob = viewModelScope.launch {
            try {
                val (total, matched) = repository.alignCollectionBySubject(
                    collectionId = collectionId,
                    subject = cleanSubject,
                    onProgress = { current, totalCount ->
                        _alignmentProgress.value = current to totalCount
                        _subjectAskerState.value = SubjectAskerUiState.Aligning(
                            collectionId = collectionId,
                            subject = cleanSubject,
                            currentFrame = current,
                            totalFrames = totalCount
                        )
                    }
                )
                _subjectAskerState.value = SubjectAskerUiState.Idle
                _statusMessage.value = if (total >= 2) {
                    "Centered \"$cleanSubject\" across $matched of $total frames"
                } else {
                    "Add at least 2 photos to align"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI subject alignment failed", e)
                _subjectAskerState.value = SubjectAskerUiState.Error(
                    collectionId = collectionId,
                    message = e.localizedMessage ?: "AI alignment failed. Please try again."
                )
            } finally {
                _alignmentProgress.value = null
                _isBusy.value = false
            }
        }
    }

    fun runOfflinePixelAlign(collectionId: Long) {
        aiAlignJob?.cancel()
        _subjectAskerState.value = SubjectAskerUiState.Idle
        viewModelScope.launch {
            _isBusy.value = true
            _alignmentProgress.value = 0 to 1
            runCatching {
                repository.autoAlignCollectionOffline(collectionId) { current, total ->
                    _alignmentProgress.value = current to total
                }
            }.onSuccess { alignedCount ->
                _statusMessage.value = if (alignedCount >= 2) {
                    "Aligned $alignedCount frames (offline pixel match)"
                } else {
                    "Add at least 2 photos to auto-align"
                }
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Offline alignment failed"
            }
            _alignmentProgress.value = null
            _isBusy.value = false
        }
    }

    fun dismissAiSubjectAsker() {
        aiAlignJob?.cancel()
        aiAlignJob = null
        _alignmentProgress.value = null
        _isBusy.value = false
        _subjectAskerState.value = SubjectAskerUiState.Idle
    }

    fun autoAlignSinglePhoto(collectionId: Long, photo: PhotoEntryEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                repository.autoAlignSinglePhoto(collectionId, photo)
                _statusMessage.value = "Frame lined up & centered"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Single frame alignment failed", e)
                _statusMessage.value = e.localizedMessage ?: "Could not align frame"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun updatePhotoAlignment(
        photoId: Long,
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        isAligned: Boolean
    ) {
        viewModelScope.launch {
            repository.updatePhotoAlignment(photoId, offsetX, offsetY, scale, isAligned)
        }
    }

    fun resetCollectionAlignment(collectionId: Long) {
        viewModelScope.launch {
            repository.resetCollectionAlignment(collectionId)
            _statusMessage.value = "Alignment reset to original framing"
        }
    }

    fun movePhoto(collectionId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.movePhoto(collectionId, fromIndex, toIndex)
        }
    }

    fun updatePhotoDate(photoId: Long, newTimestamp: Long) {
        viewModelScope.launch {
            repository.updatePhotoDate(photoId, newTimestamp)
            _statusMessage.value = "Frame date updated"
        }
    }

    fun deletePhoto(photo: PhotoEntryEntity, deleteLocalFile: Boolean = true) {
        viewModelScope.launch {
            repository.deletePhoto(photo, deleteLocalFile)
            _statusMessage.value = "Frame and local file deleted"
        }
    }

    fun startMp4Export(
        collection: CollectionEntity,
        photos: List<PhotoEntryEntity>,
        fps: Int,
        resolution: ExportResolution,
        burnDateStamp: Boolean,
        applyAlignment: Boolean = true
    ) {
        exportJob?.cancel()
        _exportState.value = ExportUiState.Encoding(0, photos.size)
        exportJob = viewModelScope.launch {
            runCatching {
                mp4Exporter.exportToMp4(
                    collectionFolderName = collection.folderName,
                    photos = photos,
                    fps = fps,
                    resolution = resolution,
                    burnDateStamp = burnDateStamp,
                    applyAlignment = applyAlignment,
                    onProgress = { current, total ->
                        _exportState.value = ExportUiState.Encoding(current, total)
                    }
                )
            }.onSuccess { result ->
                _exportState.value = ExportUiState.Success(result)
            }.onFailure { err ->
                _exportState.value = ExportUiState.Error(
                    err.message ?: "Export failed. Please try again."
                )
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _exportState.value = ExportUiState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportUiState.Idle
    }

    fun sendSupportMessage(request: SupportRequest) {
        if (_supportState.value is SupportUiState.Sending) return
        viewModelScope.launch {
            _supportState.value = SupportUiState.Sending
            supportEmailSender.sendSupportEmail(request)
                .onSuccess {
                    _supportState.value = SupportUiState.Sent
                }
                .onFailure { err ->
                    _supportState.value = SupportUiState.Error(
                        err.message ?: "Unable to send your message right now. Please try again."
                    )
                }
        }
    }

    fun resetSupportState() {
        _supportState.value = SupportUiState.Idle
    }

    class Factory(private val app: LapseApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LapseViewModel(
                repository = app.repository,
                themePreferences = app.themePreferences,
                mp4Exporter = app.mp4Exporter,
                supportEmailSender = app.supportEmailSender
            ) as T
        }
    }
}
