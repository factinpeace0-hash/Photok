/*
 *   Copyright 2020–2026 Leon Latsch
 *
 *   Licensed under the Apache License, Version 2.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 */

package dev.leonlatsch.photok.backup.drive

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.leonlatsch.photok.BuildConfig
import dev.leonlatsch.photok.main.ui.navigation.AppRoute
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.navigation.LocalNavigator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudBackupSheet(
    onDismissRequest: () -> Unit,
    viewModel: CloudBackupViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val photos by viewModel.photos.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val hasRecoverableBackup by viewModel.hasRecoverableBackup.collectAsState()
    val backupError by viewModel.error.collectAsState()
    val downloadedBackup by viewModel.downloadedBackup.collectAsState()
    val isDownloading by viewModel.isDownloading.collectAsState()
    var mode by remember { mutableStateOf(BackupMode.All) }
    var selectedIds by remember(photos) { mutableStateOf(emptySet<String>()) }
    var authorizationError by remember { mutableStateOf<String?>(null) }
    var restoreRequested by remember { mutableStateOf(false) }

    LaunchedEffect(downloadedBackup) {
        downloadedBackup?.let { file ->
            val uri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                file,
            )
            viewModel.clearDownloadedBackup()
            onDismissRequest()
            navigator.navigate(AppRoute.RestoreBackup(uri.toString()))
        }
    }

    val authorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        runCatching {
            GoogleDriveAuthorization().resultFromIntent(context, result.data)
        }.onSuccess { authorization ->
            val token = authorization.accessToken
            if (token.isNullOrBlank()) {
                restoreRequested = false
                authorizationError = "Google did not provide an access token."
            } else if (restoreRequested) {
                restoreRequested = false
                viewModel.downloadLatestBackup(token)
            } else if (hasRecoverableBackup) {
                viewModel.resume(token)
            } else {
                viewModel.start(token, if (mode == BackupMode.All) null else selectedIds)
            }
        }.onFailure { error ->
            restoreRequested = false
            authorizationError = error.localizedMessage ?: "Google Drive authorization was canceled."
        }
    }

    fun continueWithAuthorization(resume: Boolean, restore: Boolean = false) {
        val activity = context as? Activity ?: run {
            restoreRequested = false
            authorizationError = "Could not open Google account selection."
            return
        }
        GoogleDriveAuthorization().authorize(activity)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent == null) {
                        restoreRequested = false
                        authorizationError = "Google authorization could not be started."
                    } else {
                        authorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                        )
                    }
                } else {
                    val token = result.accessToken
                    if (token.isNullOrBlank()) {
                        restoreRequested = false
                        authorizationError = "Google did not provide an access token."
                    } else if (restore) {
                        restoreRequested = false
                        viewModel.downloadLatestBackup(token)
                    } else if (resume) {
                        viewModel.resume(token)
                    } else {
                        viewModel.start(token, if (mode == BackupMode.All) null else selectedIds)
                    }
                }
            }
            .addOnFailureListener { error ->
                restoreRequested = false
                authorizationError = error.localizedMessage ?: "Google Drive authorization failed."
            }
    }

    val selectedPhotos = if (mode == BackupMode.All) photos else photos.filter { it.uuid in selectedIds }
    val totalBytes = selectedPhotos.sumOf { it.size.coerceAtLeast(0L) }
    val canStart = !isDownloading && (hasRecoverableBackup || selectedPhotos.isNotEmpty()) && progress.stage !in setOf(
        CloudBackupProgress.Stage.Preparing,
        CloudBackupProgress.Stage.Uploading,
    )

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "PHOTOK  /  CLOUD BACKUP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Your library,\nkept safe.",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Choose your full library or only the photos and videos you want to keep safe.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "Encryption details",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Your media and backup manifest (original file names, album names and links) are encrypted with your vault key. Google Drive can still see the wrapped vault-key data and its encryption parameters, backup timestamp, aggregate counts, total media size, archive size and opaque UUID-based media entry names.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Incremental backups store only changed media in each new snapshot. Keep older Photok backup snapshots in Google Drive; newer snapshots may need them to restore unchanged files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Card(shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Choose what to back up", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    BackupMode.entries.forEach { option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = mode == option,
                                onClick = { mode = option },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(if (option == BackupMode.All) "All files" else "Selected files", fontWeight = FontWeight.Medium)
                                Text(
                                    if (option == BackupMode.All) "Back up your complete Photok library"
                                    else "Choose specific photos and videos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total data", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatBackupBytes(totalBytes), fontWeight = FontWeight.SemiBold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${selectedPhotos.count { !it.type.isVideo }} photos · ${selectedPhotos.count { it.type.isVideo }} videos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${selectedPhotos.size} files", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (mode == BackupMode.Selected) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Select files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = {
                        selectedIds = if (selectedIds.size == photos.size) emptySet() else photos.map { it.uuid }.toSet()
                    }) {
                        Text(if (selectedIds.size == photos.size) "Clear" else "Select all")
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(photos, key = { it.uuid }) { photo ->
                        BackupFileRow(
                            photo = photo,
                            checked = photo.uuid in selectedIds,
                            onCheckedChange = { checked ->
                                selectedIds = if (checked) selectedIds + photo.uuid else selectedIds - photo.uuid
                            },
                        )
                    }
                }
            }

            if (hasRecoverableBackup || progress.stage in setOf(CloudBackupProgress.Stage.Preparing, CloudBackupProgress.Stage.Uploading, CloudBackupProgress.Stage.Paused, CloudBackupProgress.Stage.Complete)) {
                Card(shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                when (progress.stage) {
                                    CloudBackupProgress.Stage.Preparing -> "Preparing backup"
                                    CloudBackupProgress.Stage.Uploading -> "Uploading to Google Drive"
                                    CloudBackupProgress.Stage.Paused -> "Backup paused"
                                    CloudBackupProgress.Stage.Complete -> "Backup complete"
                                    CloudBackupProgress.Stage.Idle -> "Backup ready to resume"
                                    else -> "Backup"
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (progress.stage == CloudBackupProgress.Stage.Uploading) {
                                Text("${(progress.fraction * 100).toInt()}%")
                            }
                        }
                        if (hasRecoverableBackup && progress.stage == CloudBackupProgress.Stage.Idle) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else LinearProgressIndicator(
                            progress = { if (progress.stage == CloudBackupProgress.Stage.Preparing) {
                                if (progress.totalItems > 0) progress.completedItems.toFloat() / progress.totalItems else 0f
                            } else progress.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            progress.message ?: if (progress.stage == CloudBackupProgress.Stage.Uploading) {
                                "${formatBackupBytes(progress.completedBytes)} of ${formatBackupBytes(progress.totalBytes)}"
                            } else if (progress.stage == CloudBackupProgress.Stage.Preparing) {
                                "${progress.completedItems} of ${progress.totalItems} files prepared"
                            } else "Your backup is stored in Google Drive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            (authorizationError ?: backupError)?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            OutlinedButton(
                onClick = {
                    authorizationError = null
                    viewModel.clearError()
                    restoreRequested = true
                    continueWithAuthorization(resume = false, restore = true)
                },
                enabled = !isDownloading && progress.stage !in setOf(
                    CloudBackupProgress.Stage.Preparing,
                    CloudBackupProgress.Stage.Uploading,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isDownloading) "Downloading & verifying backup…" else "Restore from Google Drive")
            }

            Button(
                onClick = {
                    authorizationError = null
                    viewModel.clearError()
                    val resume = hasRecoverableBackup
                    continueWithAuthorization(resume)
                },
                enabled = canStart,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        hasRecoverableBackup -> "Resume backup"
                        progress.stage == CloudBackupProgress.Stage.Complete -> "Create another backup"
                        else -> "Back up to Google Drive"
                    },
                )
            }
            Spacer(Modifier.size(4.dp))
        }
    }
}

@Composable
private fun BackupFileRow(
    photo: Photo,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = onCheckedChange)
            Column(Modifier.weight(1f)) {
                Text(photo.fileName, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (photo.type.isVideo) "Video · ${formatBackupBytes(photo.size)}" else "Photo · ${formatBackupBytes(photo.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private enum class BackupMode { All, Selected }

private fun formatBackupBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = -1
    do {
        value /= 1024.0
        index++
    } while (value >= 1024.0 && index < units.lastIndex)
    return String.format(java.util.Locale.getDefault(), "%.1f %s", value, units[index])
}

