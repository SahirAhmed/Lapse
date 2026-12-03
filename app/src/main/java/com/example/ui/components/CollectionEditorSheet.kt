package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.CollectionEntity
import com.example.ui.theme.JetBrainsMonoFamily

private val FrequencyPresets = listOf(
    1 to "Daily",
    2 to "Every 2d",
    3 to "Every 3d",
    7 to "Weekly",
    14 to "Bi-weekly",
    30 to "Monthly"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CollectionEditorSheet(
    existingCollection: CollectionEntity?,
    previewFolderProvider: (String) -> String,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        description: String,
        reminderEnabled: Boolean,
        intervalDays: Int,
        hour: Int,
        minute: Int
    ) -> Unit,
    onDelete: ((deleteLocalFiles: Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(existingCollection) { mutableStateOf(existingCollection?.name ?: "") }
    var description by remember(existingCollection) { mutableStateOf(existingCollection?.description ?: "") }
    var reminderEnabled by remember(existingCollection) {
        mutableStateOf(existingCollection?.reminderEnabled ?: true)
    }
    var intervalDays by remember(existingCollection) {
        mutableIntStateOf(existingCollection?.intervalDays ?: 1)
    }
    val initialPresetMatch = FrequencyPresets.any { it.first == (existingCollection?.intervalDays ?: 1) }
    var isCustomInterval by remember(existingCollection) { mutableStateOf(!initialPresetMatch) }
    var customDaysText by remember(existingCollection) {
        mutableStateOf((existingCollection?.intervalDays ?: 5).toString())
    }
    var reminderHour by remember(existingCollection) {
        mutableIntStateOf(existingCollection?.reminderHour ?: 9)
    }
    var reminderMinute by remember(existingCollection) {
        mutableIntStateOf(existingCollection?.reminderMinute ?: 0)
    }
    var nameError by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteFilesChecked by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Scheduled either way; permission enables delivery on API 33+ */ }
    )

    fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = if (existingCollection == null) {
                    stringResource(R.string.editor_create_title)
                } else {
                    stringResource(R.string.editor_edit_title)
                },
                style = MaterialTheme.typography.headlineMedium
            )

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    if (nameError && it.isNotBlank()) nameError = false
                },
                label = { Text(stringResource(R.string.editor_name_label)) },
                placeholder = { Text(stringResource(R.string.editor_name_placeholder)) },
                isError = nameError,
                supportingText = if (nameError) {
                    { Text(stringResource(R.string.editor_name_required)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("collection_name_input")
            )

            // Live local folder path preview
            val folderPreview = existingCollection?.let {
                "Pictures/Lapse/${it.folderName}"
            } ?: previewFolderProvider(name.ifBlank { "My_Collection" })

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.editor_folder_preview),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FolderPathBadge(path = folderPreview, modifier = Modifier.fillMaxWidth())
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.editor_desc_label)) },
                placeholder = { Text(stringResource(R.string.editor_desc_placeholder)) },
                maxLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("collection_desc_input")
            )

            HairlineDivider()

            // Reminder section
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.editor_reminder_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.editor_reminder_toggle),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { enabled ->
                            reminderEnabled = enabled
                            if (enabled) maybeRequestNotificationPermission()
                        },
                        modifier = Modifier.testTag("reminder_enabled_switch")
                    )
                }

                if (reminderEnabled) {
                    Text(
                        text = stringResource(R.string.editor_frequency_label),
                        style = MaterialTheme.typography.labelLarge
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FrequencyPresets.forEach { (days, label) ->
                            val selected = !isCustomInterval && intervalDays == days
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    isCustomInterval = false
                                    intervalDays = days
                                },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("freq_chip_$days")
                            )
                        }
                        FilterChip(
                            selected = isCustomInterval,
                            onClick = {
                                isCustomInterval = true
                                val parsed = customDaysText.toIntOrNull()?.coerceIn(1, 365) ?: 5
                                intervalDays = parsed
                            },
                            label = { Text("Custom") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("freq_chip_custom")
                        )
                    }

                    if (isCustomInterval) {
                        OutlinedTextField(
                            value = customDaysText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                customDaysText = digits
                                digits.toIntOrNull()?.let {
                                    intervalDays = it.coerceIn(1, 365)
                                }
                            },
                            label = { Text(stringResource(R.string.editor_custom_days_label)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_days_input")
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showTimePicker = true }
                            .testTag("reminder_time_button"),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.editor_time_label),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            Text(
                                text = LapseFormatters.formatTime(reminderHour, reminderMinute),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMonoFamily
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("editor_cancel_button")
                ) {
                    Text(stringResource(R.string.editor_cancel))
                }
                Button(
                    onClick = {
                        if (name.isBlank()) {
                            nameError = true
                            return@Button
                        }
                        if (reminderEnabled) {
                            maybeRequestNotificationPermission()
                        }
                        val finalDays = if (isCustomInterval) {
                            customDaysText.toIntOrNull()?.coerceIn(1, 365) ?: 1
                        } else {
                            intervalDays.coerceAtLeast(1)
                        }
                        onSave(
                            name.trim(),
                            description.trim(),
                            reminderEnabled,
                            finalDays,
                            reminderHour,
                            reminderMinute
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("editor_save_button")
                ) {
                    Text(
                        text = if (existingCollection == null) {
                            stringResource(R.string.editor_create)
                        } else {
                            stringResource(R.string.editor_save)
                        }
                    )
                }
            }

            if (existingCollection != null && onDelete != null) {
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("editor_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.editor_delete),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = reminderHour,
            initialMinute = reminderMinute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        reminderHour = pickerState.hour
                        reminderMinute = pickerState.minute
                        showTimePicker = false
                    }
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            },
            title = { Text(stringResource(R.string.editor_time_label)) },
            text = { TimePicker(state = pickerState) }
        )
    }

    if (showDeleteConfirm && existingCollection != null && onDelete != null) {
        val localFolderPath = "Pictures/Lapse/${existingCollection.folderName}"
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete \"${existingCollection.name}\"?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "This permanently removes the collection from Lapse and cancels its scheduled reminders.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deleteFilesChecked = !deleteFilesChecked }
                            .testTag("delete_local_folder_option")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Checkbox(
                                checked = deleteFilesChecked,
                                onCheckedChange = { deleteFilesChecked = it },
                                modifier = Modifier.testTag("delete_local_folder_checkbox")
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Also delete local folder & photos",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = localFolderPath,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Text(
                        text = if (deleteFilesChecked) {
                            "Warning: All saved images and the local folder ($localFolderPath) will be permanently deleted from your device. This cannot be undone."
                        } else {
                            "Your saved photos in $localFolderPath will remain on your device."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (deleteFilesChecked) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(deleteFilesChecked)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (deleteFilesChecked) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (deleteFilesChecked) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    modifier = Modifier.testTag("confirm_delete_collection_button")
                ) {
                    Text(if (deleteFilesChecked) "Delete Collection & Folder" else "Delete Collection")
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
