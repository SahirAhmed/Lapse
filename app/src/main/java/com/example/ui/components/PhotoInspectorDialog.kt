package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.PhotoEntryEntity
import com.example.ui.theme.DarkroomBackground
import com.example.ui.theme.DarkroomBone
import com.example.ui.theme.JetBrainsMonoFamily
import java.util.Locale
import kotlin.math.abs

private const val MAX_MANUAL_ZOOM = 6.0f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoInspectorDialog(
    photo: PhotoEntryEntity,
    previousPhoto: PhotoEntryEntity?,
    index: Int,
    totalCount: Int,
    onDismiss: () -> Unit,
    onPreviousFrame: () -> Unit,
    onNextFrame: () -> Unit,
    onAutoAlign: () -> Unit,
    onUpdateAlignment: (offsetX: Float, offsetY: Float, scale: Float, isAligned: Boolean) -> Unit,
    onUpdateDate: (Long) -> Unit,
    onDelete: () -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showGhostOverlay by remember { mutableStateOf(false) }
    var isTouching by remember { mutableStateOf(false) }

    var offsetX by remember(photo.id, photo.offsetXFraction) { mutableFloatStateOf(photo.offsetXFraction) }
    var offsetY by remember(photo.id, photo.offsetYFraction) { mutableFloatStateOf(photo.offsetYFraction) }
    var scale by remember(photo.id, photo.scale) { mutableFloatStateOf(photo.scale.coerceIn(1.0f, MAX_MANUAL_ZOOM)) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    val latestUpdateAlignment by rememberUpdatedState(onUpdateAlignment)
    val isModified = abs(offsetX) > 0.002f || abs(offsetY) > 0.002f || scale > 1.005f || photo.isAligned

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FRAME #${(index + 1).toString().padStart(2, '0')} OF $totalCount",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily)
                        )
                        Text(
                            text = LapseFormatters.formatShortDate(photo.capturedAt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("inspector_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close photo inspector"
                        )
                    }
                }

                // Interactive Pan & Pinch-to-Zoom Frame Viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 5f)
                        .clip(RoundedCornerShape(12.dp))
                        .clipToBounds()
                        .background(DarkroomBackground)
                        .onSizeChanged { previewSize = it }
                        .pointerInput(photo.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                isTouching = true
                                var gestureChanged = false
                                try {
                                    do {
                                        val event = awaitPointerEvent()
                                        val canceled = event.changes.any { it.isConsumed }
                                        if (!canceled) {
                                            val zoomChange = event.calculateZoom()
                                            val panChange = event.calculatePan()
                                            val centroid = event.calculateCentroid(useCurrent = false)

                                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                                val w = previewSize.width.toFloat().coerceAtLeast(1f)
                                                val h = previewSize.height.toFloat().coerceAtLeast(1f)
                                                val oldScale = scale
                                                val newScale = (oldScale * zoomChange).coerceIn(1.0f, MAX_MANUAL_ZOOM)
                                                val factor = newScale / oldScale
                                                val maxOffset = ((newScale - 1f) / 2f + 0.5f).coerceAtMost(3.0f)

                                                val dx = if (centroid != Offset.Unspecified) centroid.x - w / 2f else 0f
                                                val dy = if (centroid != Offset.Unspecified) centroid.y - h / 2f else 0f

                                                val newTx = (offsetX * w) * factor + dx * (1f - factor) + panChange.x
                                                val newTy = (offsetY * h) * factor + dy * (1f - factor) + panChange.y

                                                scale = newScale
                                                offsetX = (newTx / w).coerceIn(-maxOffset, maxOffset)
                                                offsetY = (newTy / h).coerceIn(-maxOffset, maxOffset)
                                                gestureChanged = true

                                                event.changes.forEach { change ->
                                                    if (change.positionChanged()) {
                                                        change.consume()
                                                    }
                                                }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                } finally {
                                    isTouching = false
                                    if (gestureChanged) {
                                        latestUpdateAlignment(offsetX, offsetY, scale, true)
                                    }
                                }
                            }
                        }
                        .testTag("inspector_gesture_canvas")
                ) {
                    // Active Photo with Live Transform
                    AsyncImage(
                        model = photo.contentUri,
                        contentDescription = stringResource(R.string.cd_frame_thumbnail),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = offsetX * previewSize.width
                                translationY = offsetY * previewSize.height
                                scaleX = scale
                                scaleY = scale
                            }
                    )

                    // Optional Ghost Overlay of Previous Frame (with its saved alignment)
                    if (showGhostOverlay && previousPhoto != null) {
                        AsyncImage(
                            model = previousPhoto.contentUri,
                            contentDescription = stringResource(R.string.cd_ghost_overlay),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.36f)
                                .graphicsLayer {
                                    translationX = previousPhoto.offsetXFraction * previewSize.width
                                    translationY = previousPhoto.offsetYFraction * previewSize.height
                                    scaleX = previousPhoto.scale
                                    scaleY = previousPhoto.scale
                                }
                        )
                    }

                    // Minimalist Center Crosshair & Rule-of-Thirds Guide
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val guideAlpha = if (isTouching) 0.45f else 0.18f
                        val gridColor = Color.White.copy(alpha = guideAlpha * 0.55f)
                        val crossColor = Color.White.copy(alpha = guideAlpha)
                        val stroke = 1.dp.toPx()

                        // Subtle thirds
                        drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                        drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), stroke)
                        drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                        drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), stroke)

                        // Center crosshair mark
                        val cx = w / 2f
                        val cy = h / 2f
                        val arm = 14.dp.toPx()
                        drawLine(crossColor, Offset(cx - arm, cy), Offset(cx + arm, cy), stroke * 1.4f)
                        drawLine(crossColor, Offset(cx, cy - arm), Offset(cx, cy + arm), stroke * 1.4f)
                    }

                    // Top-Left Live Zoom Indicator Pill
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = DarkroomBackground.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.22f))
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1fx", scale),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = DarkroomBone,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    // Top-Right Previous-Frame Ghost Toggle (for visual manual lining-up)
                    if (previousPhoto != null) {
                        Surface(
                            onClick = { showGhostOverlay = !showGhostOverlay },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .testTag("inspector_ghost_toggle"),
                            shape = RoundedCornerShape(6.dp),
                            color = if (showGhostOverlay) DarkroomBone else DarkroomBackground.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (showGhostOverlay) Icons.Filled.Layers else Icons.Filled.LayersClear,
                                    contentDescription = stringResource(R.string.cd_toggle_ghost),
                                    modifier = Modifier.size(13.dp),
                                    tint = if (showGhostOverlay) DarkroomBackground else DarkroomBone
                                )
                                Text(
                                    text = "GHOST",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = if (showGhostOverlay) DarkroomBackground else DarkroomBone
                                )
                            }
                        }
                    }

                    // Bottom Gesture Hint Pill
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = DarkroomBackground.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, DarkroomBone.copy(alpha = 0.16f))
                    ) {
                        Text(
                            text = "PINCH TO ZOOM · DRAG TO PAN",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = DarkroomBone.copy(alpha = 0.88f),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Frame Navigation: Previous / Next Photo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPreviousFrame,
                        enabled = index > 0,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("inspector_prev_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("Previous")
                    }
                    OutlinedButton(
                        onClick = onNextFrame,
                        enabled = index < totalCount - 1,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("inspector_next_button")
                    ) {
                        Text("Next")
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }

                // Alignment Actions: Auto-Align + Reset
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAutoAlign,
                        enabled = index > 0,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("inspector_auto_align_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (index == 0) "Anchor Frame" else "Auto-Align")
                    }
                    OutlinedButton(
                        onClick = {
                            offsetX = 0f
                            offsetY = 0f
                            scale = 1f
                            onUpdateAlignment(0f, 0f, 1f, false)
                        },
                        enabled = isModified,
                        modifier = Modifier
                            .weight(0.9f)
                            .height(48.dp)
                            .testTag("inspector_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Reset")
                    }
                }

                // Footer Metadata Actions: Edit Date + Delete Frame
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Edit Date")
                    }
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete Frame")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = photo.capturedAt)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { onUpdateDate(it) }
                        showDatePicker = false
                    }
                ) {
                    Text("Save Date")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete frame #${index + 1}?") },
            text = {
                Text(
                    text = "Warning: Removing frame #${index + 1} from this collection will also permanently delete its saved file from ${photo.relativeFolder}. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("inspector_confirm_delete_button")
                ) {
                    Text("Delete Frame")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
