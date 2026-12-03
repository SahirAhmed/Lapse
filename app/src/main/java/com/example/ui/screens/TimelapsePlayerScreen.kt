package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.example.R
import com.example.data.CollectionEntity
import com.example.data.PhotoEntryEntity
import com.example.media.ExportResolution
import com.example.ui.ExportUiState
import com.example.ui.components.FolderPathBadge
import com.example.ui.components.HairlineDivider
import com.example.ui.components.LapseFormatters
import com.example.ui.theme.DarkroomBackground
import com.example.ui.theme.DarkroomBone
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val FpsOptions = listOf(2, 4, 8, 12, 16, 24)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimelapsePlayerScreen(
    collection: CollectionEntity?,
    photos: List<PhotoEntryEntity>,
    exportState: ExportUiState,
    onNavigateBack: () -> Unit,
    onAutoAlignAll: () -> Unit,
    onStartExport: (fps: Int, resolution: ExportResolution, burnDateStamp: Boolean, applyAlignment: Boolean) -> Unit,
    onCancelExport: () -> Unit,
    onResetExport: () -> Unit
) {
    val context = LocalContext.current

    var currentIndex by remember(photos.size) { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var fps by remember { mutableIntStateOf(8) }
    var loopEnabled by remember { mutableStateOf(true) }
    var showDateStamp by remember { mutableStateOf(true) }
    var applyAlignment by remember { mutableStateOf(true) }
    var showExportSheet by remember { mutableStateOf(false) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val hasAnyAligned = remember(photos) { photos.any { it.isAligned } }

    // Preload images into Coil memory cache for smooth, stutter-free playback
    LaunchedEffect(photos) {
        val loader = context.imageLoader
        photos.forEach { entry ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(entry.contentUri)
                    .size(1080)
                    .build()
            )
        }
    }

    // Time-lapse frame ticker
    LaunchedEffect(isPlaying, fps, loopEnabled, photos.size) {
        if (!isPlaying || photos.size < 2) return@LaunchedEffect
        val delayMs = (1000L / fps.coerceAtLeast(1)).coerceAtLeast(33L)
        while (isPlaying) {
            delay(delayMs)
            val next = currentIndex + 1
            if (next < photos.size) {
                currentIndex = next
            } else if (loopEnabled) {
                currentIndex = 0
            } else {
                isPlaying = false
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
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
                            .testTag("player_back_button")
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
                            text = collection?.name ?: stringResource(R.string.player_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${fps} FPS · ${photos.size} FRAMES" +
                                if (hasAnyAligned && applyAlignment) " · ALIGNED" else "",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = {
                            isPlaying = false
                            onResetExport()
                            showExportSheet = true
                        },
                        enabled = photos.size >= 2,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(44.dp)
                            .testTag("player_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.player_export_mp4))
                    }
                }
                HairlineDivider()
            }
        }
    ) { innerPadding ->
        if (photos.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.detail_need_two_frames),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val activeIndex = currentIndex.coerceIn(0, photos.lastIndex)
        val currentPhoto = photos[activeIndex]

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Theater Frame Viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clipToBounds()
                    .background(DarkroomBackground)
                    .onSizeChanged { viewportSize = it },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = currentPhoto.contentUri,
                    contentDescription = stringResource(R.string.cd_frame_thumbnail),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (applyAlignment) {
                                translationX = currentPhoto.offsetXFraction * viewportSize.width
                                translationY = currentPhoto.offsetYFraction * viewportSize.height
                                scaleX = currentPhoto.scale
                                scaleY = currentPhoto.scale
                            }
                        }
                        .testTag("player_viewport_image")
                )

                // Live Smart Align & Alignment Toggle Pills in top-right of viewport
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasAnyAligned) {
                        Surface(
                            onClick = {
                                isPlaying = false
                                onAutoAlignAll()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = DarkroomBackground.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.25f)),
                            modifier = Modifier.testTag("player_smart_align_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = stringResource(R.string.detail_auto_align),
                                    modifier = Modifier.size(14.dp),
                                    tint = DarkroomBone
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            if (!hasAnyAligned) {
                                isPlaying = false
                                onAutoAlignAll()
                                applyAlignment = true
                            } else {
                                applyAlignment = !applyAlignment
                            }
                        },
                        modifier = Modifier.testTag("player_align_toggle"),
                        shape = RoundedCornerShape(8.dp),
                        color = if (hasAnyAligned && applyAlignment) {
                            DarkroomBone
                        } else {
                            DarkroomBackground.copy(alpha = 0.78f)
                        },
                        border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (!hasAnyAligned) Icons.Filled.AutoAwesome else Icons.Filled.CenterFocusStrong,
                                contentDescription = stringResource(R.string.player_align_toggle),
                                modifier = Modifier.size(14.dp),
                                tint = if (hasAnyAligned && applyAlignment) DarkroomBackground else DarkroomBone
                            )
                            Text(
                                text = when {
                                    !hasAnyAligned -> "SMART ALIGN"
                                    applyAlignment -> "ALIGNED ON"
                                    else -> "ALIGNED OFF"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = if (hasAnyAligned && applyAlignment) DarkroomBackground else DarkroomBone
                            )
                        }
                    }
                }

                if (showDateStamp) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = DarkroomBackground.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.18f))
                    ) {
                        Text(
                            text = "${(activeIndex + 1).toString().padStart(3, '0')} / ${photos.size.toString().padStart(3, '0')} · ${LapseFormatters.formatShortDate(currentPhoto.capturedAt)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = DarkroomBone,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            HairlineDivider()

            // Playback Controls Dock
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Scrubber + Frame Readout
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "FRAME ${(activeIndex + 1).toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = LapseFormatters.formatShortDate(currentPhoto.capturedAt),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Slider(
                        value = activeIndex.toFloat(),
                        onValueChange = { value ->
                            isPlaying = false
                            currentIndex = value.roundToInt().coerceIn(0, photos.lastIndex)
                        },
                        valueRange = 0f..photos.lastIndex.toFloat(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_scrubber")
                    )
                }

                // Transport Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(
                        onClick = { loopEnabled = !loopEnabled },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_loop_toggle")
                    ) {
                        Icon(
                            imageVector = if (loopEnabled) Icons.Filled.Repeat else Icons.Filled.RepeatOne,
                            contentDescription = stringResource(R.string.cd_toggle_loop),
                            tint = if (loopEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            }
                        )
                    }

                    IconButton(
                        onClick = {
                            isPlaying = false
                            currentIndex = (activeIndex - 1).coerceAtLeast(0)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous frame"
                        )
                    }

                    Surface(
                        onClick = {
                            if (!isPlaying && activeIndex == photos.lastIndex) {
                                currentIndex = 0
                            }
                            isPlaying = !isPlaying
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(60.dp)
                            .testTag("player_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            isPlaying = false
                            currentIndex = (activeIndex + 1).coerceAtMost(photos.lastIndex)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next frame"
                        )
                    }

                    IconButton(
                        onClick = { showDateStamp = !showDateStamp },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_stamp_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Subtitles,
                            contentDescription = stringResource(R.string.player_stamp_toggle),
                            tint = if (showDateStamp) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            }
                        )
                    }
                }

                // Speed (FPS) Selector
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.player_fps_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FpsOptions.forEach { option ->
                            FilterChip(
                                selected = fps == option,
                                onClick = { fps = option },
                                label = {
                                    Text(
                                        text = "${option} FPS",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFamily
                                        )
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("fps_chip_$option")
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExportSheet && collection != null) {
        ExportMp4BottomSheet(
            collection = collection,
            frameCount = photos.size,
            defaultFps = fps,
            defaultBurnDateStamp = showDateStamp,
            defaultApplyAlignment = applyAlignment,
            exportState = exportState,
            onDismiss = {
                if (exportState is ExportUiState.Encoding) {
                    onCancelExport()
                }
                showExportSheet = false
            },
            onStartExport = { chosenFps, resolution, burnStamp, useAlignment ->
                onStartExport(chosenFps, resolution, burnStamp, useAlignment)
            },
            onShareVideo = { uri ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "${collection.name} Time-Lapse")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share Lapse MP4"))
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportMp4BottomSheet(
    collection: CollectionEntity,
    frameCount: Int,
    defaultFps: Int,
    defaultBurnDateStamp: Boolean,
    defaultApplyAlignment: Boolean,
    exportState: ExportUiState,
    onDismiss: () -> Unit,
    onStartExport: (fps: Int, resolution: ExportResolution, burnDateStamp: Boolean, applyAlignment: Boolean) -> Unit,
    onShareVideo: (android.net.Uri) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedResolution by remember { mutableStateOf(ExportResolution.HD_720) }
    var burnDateStamp by remember(defaultBurnDateStamp) { mutableStateOf(defaultBurnDateStamp) }
    var applyAlignment by remember(defaultApplyAlignment) { mutableStateOf(defaultApplyAlignment) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (exportState) {
                is ExportUiState.Idle, is ExportUiState.Error -> {
                    Text(
                        text = stringResource(R.string.export_dialog_title),
                        style = MaterialTheme.typography.headlineMedium
                    )

                    Text(
                        text = "$frameCount frames at $defaultFps FPS (~${String.format("%.1f", frameCount.toFloat() / defaultFps)}s) saved to Movies/Lapse/.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (exportState is ExportUiState.Error) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = exportState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.export_resolution_label),
                        style = MaterialTheme.typography.labelLarge
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExportResolution.entries.forEach { res ->
                            FilterChip(
                                selected = selectedResolution == res,
                                onClick = { selectedResolution = res },
                                label = { Text(res.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.export_apply_alignment),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = applyAlignment,
                            onCheckedChange = { applyAlignment = it }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.export_burn_date),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = burnDateStamp,
                            onCheckedChange = { burnDateStamp = it }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(stringResource(R.string.editor_cancel))
                        }
                        Button(
                            onClick = {
                                onStartExport(defaultFps, selectedResolution, burnDateStamp, applyAlignment)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1.5f)
                                .height(48.dp)
                                .testTag("export_confirm_button")
                        ) {
                            Text(stringResource(R.string.export_start))
                        }
                    }
                }

                is ExportUiState.Encoding -> {
                    Text(
                        text = "Compiling MP4...",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    val progress = if (exportState.totalFrames > 0) {
                        exportState.currentFrame.toFloat() / exportState.totalFrames.toFloat()
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "ENCODING FRAME ${exportState.currentFrame} OF ${exportState.totalFrames}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Cancel Export")
                    }
                }

                is ExportUiState.Success -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = stringResource(R.string.export_success_title),
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }

                    Text(
                        text = "${exportState.result.frameCount} frames compiled into an MP4 video for ${collection.name}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FolderPathBadge(
                        path = exportState.result.displayPath,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(stringResource(R.string.export_done))
                        }
                        Button(
                            onClick = { onShareVideo(exportState.result.videoUri) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp)
                                .testTag("export_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = stringResource(R.string.cd_share_video),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.export_share))
                        }
                    }
                }
            }
        }
    }
}
