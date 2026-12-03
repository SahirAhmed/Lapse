package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CollectionEntity
import com.example.data.PhotoEntryEntity
import com.example.ui.components.CollectionEditorSheet
import com.example.ui.components.FolderPathBadge
import com.example.ui.components.HairlineDivider
import com.example.ui.components.ImportStagingSheet
import com.example.ui.components.LapseFormatters
import com.example.ui.components.LapseLogoMark
import com.example.ui.components.PhotoInspectorDialog
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreen(
    collection: CollectionEntity?,
    photos: List<PhotoEntryEntity>,
    isBusy: Boolean,
    alignmentProgress: Pair<Int, Int>?,
    statusMessage: String?,
    onClearStatusMessage: () -> Unit,
    previewFolderProvider: (String) -> String,
    onNavigateBack: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenPlayer: () -> Unit,
    onUpdateCollection: (CollectionEntity) -> Unit,
    onDeleteCollection: (deleteLocalFiles: Boolean) -> Unit,
    onImportPhotos: (orderedUris: List<Uri>, prepend: Boolean, autoAlign: Boolean) -> Unit,
    onAutoAlignAll: () -> Unit,
    onAutoAlignPhoto: (PhotoEntryEntity) -> Unit,
    onUpdatePhotoAlignment: (photoId: Long, offsetX: Float, offsetY: Float, scale: Float, isAligned: Boolean) -> Unit,
    onMovePhoto: (fromIndex: Int, toIndex: Int) -> Unit,
    onUpdatePhotoDate: (photoId: Long, newTimestamp: Long) -> Unit,
    onDeletePhoto: (PhotoEntryEntity) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var showEditSheet by remember { mutableStateOf(false) }
    var reorderMode by remember { mutableStateOf(false) }
    var stagedImportUris by remember { mutableStateOf<List<Uri>?>(null) }
    var inspectedPhotoIndex by remember { mutableStateOf<Int?>(null) }
    var photoPendingDelete by remember { mutableStateOf<Pair<Int, PhotoEntryEntity>?>(null) }

    val needTwoMsg = stringResource(R.string.detail_need_two_frames)
    val folderCopiedMsg = stringResource(R.string.detail_folder_copied)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                stagedImportUris = uris
            }
        }
    )

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onClearStatusMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
            ) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = collection?.name ?: "",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val alignedCount = photos.count { it.isAligned }
                        val savedSubject = collection?.focusSubject.orEmpty()
                        val subtitle = when {
                            alignmentProgress != null -> "ALIGNING ${alignmentProgress.first} / ${alignmentProgress.second}..."
                            alignedCount >= 2 && savedSubject.isNotBlank() -> "${photos.size} FRAMES · CENTERED: ${savedSubject.uppercase()}"
                            alignedCount >= 2 -> "${photos.size} FRAMES · AUTO-ALIGNED"
                            else -> "${photos.size} ${if (photos.size == 1) "FRAME" else "FRAMES"}"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { showEditSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("detail_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = stringResource(R.string.cd_edit_collection)
                        )
                    }
                }
                if (isBusy) {
                    val progress = alignmentProgress?.let { (cur, total) ->
                        if (total > 0) cur.toFloat() / total.toFloat() else null
                    }
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    HairlineDivider()
                }
            }
        }
    ) { innerPadding ->
        if (collection == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Loading collection...", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        val folderPath = "Pictures/Lapse/${collection.folderName}"

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Header Metadata & Action Controls
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (collection.description.isNotBlank()) {
                        Text(
                            text = collection.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Local Folder + Reminder Schedule strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FolderPathBadge(
                            path = folderPath,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("detail_folder_badge"),
                            onClick = {
                                clipboard.setText(AnnotatedString(folderPath))
                                scope.launch { snackbarHostState.showSnackbar("$folderCopiedMsg: $folderPath") }
                            }
                        )

                        Surface(
                            onClick = { showEditSheet = true },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag("detail_reminder_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (collection.reminderEnabled) {
                                        Icons.Outlined.NotificationsActive
                                    } else {
                                        Icons.Outlined.NotificationsOff
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = LapseFormatters.formatScheduleBadge(
                                        collection.reminderEnabled,
                                        collection.intervalDays,
                                        collection.reminderHour,
                                        collection.reminderMinute
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (collection.focusSubject.isNotBlank()) {
                        Surface(
                            onClick = onAutoAlignAll,
                            enabled = !isBusy && photos.size >= 2,
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.testTag("detail_focus_subject_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "SUBJECT: ${collection.focusSubject.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Primary Action Buttons: Capture + Import
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenCamera,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_capture_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = stringResource(R.string.cd_capture_photo),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.detail_capture))
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("detail_import_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.cd_import_photos),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.detail_import))
                        }
                    }

                    // Secondary Action Row: Play Lapse + Auto-Align + Reorder
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = {
                                if (photos.size >= 2) {
                                    onOpenPlayer()
                                } else {
                                    scope.launch { snackbarHostState.showSnackbar(needTwoMsg) }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (photos.size >= 2) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (photos.size >= 2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("detail_play_button")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_timelapse),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.detail_play_lapse),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                            }
                        }

                        if (photos.size >= 2) {
                            Surface(
                                onClick = onAutoAlignAll,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(48.dp)
                                    .testTag("detail_auto_align_button")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = stringResource(R.string.detail_auto_align),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = stringResource(R.string.detail_auto_align),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                onClick = { reorderMode = !reorderMode },
                                shape = RoundedCornerShape(10.dp),
                                color = if (reorderMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(48.dp)
                                    .testTag("detail_reorder_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (reorderMode) Icons.Filled.Check else Icons.Filled.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (reorderMode) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (reorderMode) {
                                            stringResource(R.string.detail_done_reorder)
                                        } else {
                                            stringResource(R.string.detail_reorder)
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        color = if (reorderMode) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HairlineDivider(modifier = Modifier.padding(top = 4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (reorderMode) "CONTACT SHEET · REORDER MODE" else "CONTACT SHEET · SEQUENCE ORDER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (photos.isNotEmpty()) {
                            Text(
                                text = LapseFormatters.formatDateSpan(
                                    photos.first().capturedAt,
                                    photos.last().capturedAt
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (photos.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 44.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LapseLogoMark(
                            size = 42.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                        Text(
                            text = stringResource(R.string.detail_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.detail_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
                    ContactSheetFrameTile(
                        photo = photo,
                        index = index,
                        totalCount = photos.size,
                        reorderMode = reorderMode,
                        onClick = { inspectedPhotoIndex = index },
                        onMoveEarlier = { onMovePhoto(index, index - 1) },
                        onMoveLater = { onMovePhoto(index, index + 1) },
                        onDelete = { photoPendingDelete = index to photo }
                    )
                }
            }
        }

        if (showEditSheet) {
            CollectionEditorSheet(
                existingCollection = collection,
                previewFolderProvider = previewFolderProvider,
                onDismiss = { showEditSheet = false },
                onSave = { name, desc, enabled, days, hour, min ->
                    onUpdateCollection(
                        collection.copy(
                            name = name,
                            description = desc,
                            reminderEnabled = enabled,
                            intervalDays = days,
                            reminderHour = hour,
                            reminderMinute = min
                        )
                    )
                    showEditSheet = false
                },
                onDelete = { deleteFiles ->
                    showEditSheet = false
                    onDeleteCollection(deleteFiles)
                }
            )
        }

        stagedImportUris?.let { uris ->
            ImportStagingSheet(
                initialUris = uris,
                folderPath = folderPath,
                hasExistingPhotos = photos.isNotEmpty(),
                onDismiss = { stagedImportUris = null },
                onConfirmImport = { ordered, prepend, autoAlign ->
                    stagedImportUris = null
                    onImportPhotos(ordered, prepend, autoAlign)
                }
            )
        }

        inspectedPhotoIndex?.let { activeIndex ->
            if (activeIndex in photos.indices) {
                PhotoInspectorDialog(
                    photo = photos[activeIndex],
                    previousPhoto = if (activeIndex > 0) photos[activeIndex - 1] else null,
                    index = activeIndex,
                    totalCount = photos.size,
                    onDismiss = { inspectedPhotoIndex = null },
                    onPreviousFrame = {
                        if (activeIndex > 0) {
                            inspectedPhotoIndex = activeIndex - 1
                        }
                    },
                    onNextFrame = {
                        if (activeIndex < photos.lastIndex) {
                            inspectedPhotoIndex = activeIndex + 1
                        }
                    },
                    onAutoAlign = { onAutoAlignPhoto(photos[activeIndex]) },
                    onUpdateAlignment = { ox, oy, sc, aligned ->
                        onUpdatePhotoAlignment(photos[activeIndex].id, ox, oy, sc, aligned)
                    },
                    onUpdateDate = { newMillis ->
                        onUpdatePhotoDate(photos[activeIndex].id, newMillis)
                    },
                    onDelete = {
                        val target = photos[activeIndex]
                        inspectedPhotoIndex = null
                        onDeletePhoto(target)
                    }
                )
            } else {
                inspectedPhotoIndex = null
            }
        }

        photoPendingDelete?.let { (frameIndex, targetPhoto) ->
            AlertDialog(
                onDismissRequest = { photoPendingDelete = null },
                title = { Text("Delete frame #${frameIndex + 1}?") },
                text = {
                    Text(
                        text = "Warning: Removing this image from \"${collection.name}\" will also permanently delete its saved file from ${targetPhoto.relativeFolder}. This cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            photoPendingDelete = null
                            onDeletePhoto(targetPhoto)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("confirm_delete_frame_button")
                    ) {
                        Text("Delete Frame")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { photoPendingDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun ContactSheetFrameTile(
    photo: PhotoEntryEntity,
    index: Int,
    totalCount: Int,
    reorderMode: Boolean,
    onClick: () -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !reorderMode, onClick = onClick)
            .testTag("frame_tile_${photo.id}"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = photo.contentUri,
                    contentDescription = stringResource(R.string.cd_frame_thumbnail),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                ) {
                    Text(
                        text = "#${(index + 1).toString().padStart(2, '0')}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                if (photo.isAligned && !reorderMode) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp),
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = "Auto-aligned frame",
                            modifier = Modifier
                                .padding(3.dp)
                                .size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (reorderMode) {
                    Surface(
                        onClick = onDelete,
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_delete_frame),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }

            if (reorderMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onMoveEarlier,
                        enabled = index > 0,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.cd_move_up),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onMoveLater,
                        enabled = index < totalCount - 1,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.cd_move_down),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = LapseFormatters.formatCompactDate(photo.capturedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
}
