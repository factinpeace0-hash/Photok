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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.leonlatsch.photok.BuildConfig
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.components.ImportChoice
import dev.leonlatsch.photok.gallery.components.MultiSelectionState
import dev.leonlatsch.photok.gallery.components.PhotoGallery
import dev.leonlatsch.photok.gallery.components.PhotoTile
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.main.ui.navigation.AppRoute
import dev.leonlatsch.photok.ui.components.GlassPopupActionButton
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.GlassPopupWindowBlurEffect
import dev.leonlatsch.photok.ui.components.LocalPhotokGlassBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private enum class BackupAction {
    Connect,
    BackupAll,
    BackupSelected,
    Restore,
    Resume,
}

@Composable
fun CloudBackupSheet(
    visible: Boolean = true,
    onDismissRequest: () -> Unit,
    mode: CloudBackupSheetMode = CloudBackupSheetMode.Create,
    viewModel: CloudBackupViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val authorization = remember { GoogleDriveAuthorization() }

    val photos by viewModel.photos.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val hasRecoverableBackup by viewModel.hasRecoverableBackup.collectAsState()
    val backupError by viewModel.error.collectAsState()
    val downloadedBackup by viewModel.downloadedBackup.collectAsState()
    val isDownloading by viewModel.isDownloading.collectAsState()
    val connectedAccountEmail by viewModel.accountEmail.collectAsState()

    var showPicker by remember { mutableStateOf(false) }
    var authorizationError by remember { mutableStateOf<String?>(null) }
    var authorizationBusy by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf(BackupAction.Connect) }
    var pendingSelectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dialogMounted by remember { mutableStateOf(visible) }

    LaunchedEffect(visible) {
        if (visible) {
            dialogMounted = true
        } else if (dialogMounted) {
            delay(170L)
            dialogMounted = false
        }
    }

    val isTransferring = progress.stage == CloudBackupProgress.Stage.Preparing ||
        progress.stage == CloudBackupProgress.Stage.Uploading
    val totalBytes = photos.sumOf { it.size.coerceAtLeast(0L) }
    val photoCount = photos.count { !it.type.isVideo }
    val videoCount = photos.count { it.type.isVideo }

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

    fun consumeAccessToken(token: String) {
        scope.launch {
            try {
                val email = authorization.getAccountEmail(token)
                viewModel.setConnectedAccountEmail(email)
                authorizationError = null
                when (pendingAction) {
                    BackupAction.Connect -> Unit
                    BackupAction.BackupAll -> viewModel.start(token, null)
                    BackupAction.BackupSelected -> {
                        if (pendingSelectedIds.isEmpty()) {
                            authorizationError = "Select at least one photo or video first."
                        } else {
                            viewModel.start(token, pendingSelectedIds)
                        }
                    }
                    BackupAction.Restore -> viewModel.downloadLatestBackup(token)
                    BackupAction.Resume -> viewModel.resume(token)
                }
            } catch (error: Exception) {
                authorizationError = error.localizedMessage ?: "Google Drive could not be connected."
            } finally {
                authorizationBusy = false
            }
        }
    }

    val authorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        runCatching {
            authorization.resultFromIntent(context, result.data)
        }.onSuccess { authorizationResult ->
            val token = authorizationResult.accessToken
            if (token.isNullOrBlank()) {
                authorizationBusy = false
                authorizationError = "Google did not provide an access token."
            } else {
                consumeAccessToken(token)
            }
        }.onFailure { error ->
            authorizationBusy = false
            authorizationError = error.localizedMessage ?: "Google Drive authorization was canceled."
        }
    }

    fun requestAuthorization(action: BackupAction, selectedIds: Set<String> = emptySet()) {
        if (authorizationBusy || isTransferring || isDownloading) return
        if (hasRecoverableBackup && action in setOf(BackupAction.BackupAll, BackupAction.BackupSelected)) {
            authorizationError = "Resume the unfinished backup before starting another one."
            return
        }
        pendingAction = action
        pendingSelectedIds = selectedIds
        authorizationError = null
        authorizationBusy = true

        val activity = context as? Activity
        if (activity == null) {
            authorizationBusy = false
            authorizationError = "Could not open Google account selection."
            return
        }

        authorization.authorize(activity)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent == null) {
                        authorizationBusy = false
                        authorizationError = "Google account selection could not be opened."
                    } else {
                        authorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                        )
                    }
                } else {
                    val token = result.accessToken
                    if (token.isNullOrBlank()) {
                        authorizationBusy = false
                        authorizationError = "Google did not provide an access token."
                    } else {
                        consumeAccessToken(token)
                    }
                }
            }
            .addOnFailureListener { error ->
                authorizationBusy = false
                authorizationError = error.localizedMessage ?: "Google Drive authorization failed."
            }
    }

    if (dialogMounted) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        GlassPopupWindowBlurEffect(30.dp)
        androidx.compose.runtime.CompositionLocalProvider(
            LocalPhotokGlassBackdrop provides null,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedVisibility(
                    visible = visible,
                    modifier = Modifier.fillMaxWidth(),
                    enter = fadeIn(tween(170)) + scaleIn(
                        initialScale = 0.92f,
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
                    ),
                    exit = fadeOut(tween(130)) + scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(130),
                    ),
                ) {
                GlassPopupSurface(
                    modifier = Modifier
                        .fillMaxWidth(0.90f)
                        .widthIn(max = 560.dp)
                        .height(configuration.screenHeightDp.dp * 0.80f),
                    shape = RoundedCornerShape(30.dp),
                    blurRadius = 30.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "MOMENT  /  GOOGLE DRIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    when {
                                        mode == CloudBackupSheetMode.Restore -> "Restore backup"
                                        showPicker -> "Choose media"
                                        else -> "Create backup"
                                    },
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            GlassPopupActionButton(
                                onClick = {
                                    if (showPicker) showPicker = false else onDismissRequest()
                                },
                            ) {
                                Text(if (showPicker) "Back" else "Close")
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        if (showPicker && mode == CloudBackupSheetMode.Create) {
                            val pickerSelection = remember(photos) {
                                MultiSelectionState(
                                    allItems = photos.map { it.uuid },
                                    keepActiveWhenEmpty = true,
                                ).apply { startSelection() }
                            }
                            val selectedIds = pickerSelection.selectedItems.toSet()
                            val selectedPhotos = photos.filter { it.uuid in selectedIds }

                            Text(
                                "Tap to select. Press and hold any item to preview it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            PhotoGallery(
                                photos = photos.map { photo ->
                                    PhotoTile(
                                        fileName = photo.fileName,
                                        type = photo.type,
                                        uuid = photo.uuid,
                                        importedAt = photo.importedAt,
                                    )
                                },
                                albumName = null,
                                multiSelectionState = pickerSelection,
                                onOpenPhoto = {},
                                onExport = {},
                                onDelete = {},
                                onImportChoice = { _: ImportChoice -> },
                                additionalMultiSelectionActions = {},
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(bottom = 10.dp),
                                showImportButton = false,
                                selectionAction = {
                                    BackupSelectionPill(
                                        selectedPhotos = selectedPhotos,
                                        enabled = !authorizationBusy && !isTransferring && !isDownloading && !hasRecoverableBackup,
                                        onClick = {
                                            requestAuthorization(
                                                BackupAction.BackupSelected,
                                                selectedIds,
                                            )
                                            showPicker = false
                                        },
                                    )
                                },
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AccountConnectionCard(
                                    email = connectedAccountEmail,
                                    busy = authorizationBusy || isTransferring || isDownloading,
                                    onConnect = { requestAuthorization(BackupAction.Connect) },
                                )

                                if (mode == CloudBackupSheetMode.Create) {
                                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Text(
                                        "Back up your Moment library",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "Your imported photos, videos, albums and backup metadata are included. Backups are encrypted before they leave this device.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        GlassPopupActionButton(
                                            onClick = { requestAuthorization(BackupAction.BackupAll) },
                                            enabled = photos.isNotEmpty() && !authorizationBusy && !isTransferring && !isDownloading && !hasRecoverableBackup,
                                            primary = true,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("All files")
                                        }
                                        GlassPopupActionButton(
                                            onClick = { showPicker = true },
                                            enabled = photos.isNotEmpty() && !isTransferring && !isDownloading && !hasRecoverableBackup,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("Selected files")
                                        }
                                    }
                                }

                                SurfaceInfoCard {
                                    Text("Your library", fontWeight = FontWeight.SemiBold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("Files", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(photos.size.toString(), fontWeight = FontWeight.SemiBold)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("Total size", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(formatBackupBytes(totalBytes), fontWeight = FontWeight.SemiBold)
                                    }
                                    Text(
                                        "▣  $photoCount     ▶  $videoCount",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                SurfaceInfoCard {
                                    Text("Private by design", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Media and the backup manifest are encrypted with your vault key before upload. Google Drive stores encrypted snapshots, not your readable photos or album names.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "Incremental snapshots may depend on earlier snapshots. Keep the older Moment backup files in Drive so a full restore can reconstruct unchanged media.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (hasRecoverableBackup) {
                                    GlassPopupActionButton(
                                        onClick = { requestAuthorization(BackupAction.Resume) },
                                        enabled = !authorizationBusy && !isTransferring && !isDownloading,
                                        modifier = Modifier.fillMaxWidth(),
                                        primary = true,
                                    ) {
                                        Text("Resume unfinished backup")
                                    }
                                }

                                }

                                if (mode == CloudBackupSheetMode.Restore) {
                                    SurfaceInfoCard {
                                        Text("Restore from Google Drive", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Moment downloads your latest encrypted backup and reconstructs any required earlier snapshots before opening the existing restore and unlock flow.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    GlassPopupActionButton(
                                        onClick = { requestAuthorization(BackupAction.Restore) },
                                        enabled = !authorizationBusy && !isTransferring && !isDownloading,
                                        modifier = Modifier.fillMaxWidth(),
                                        primary = true,
                                    ) {
                                        Text(if (isDownloading) "Downloading backup…" else "Download & restore")
                                    }
                                }

                                if (progress.stage != CloudBackupProgress.Stage.Idle || hasRecoverableBackup) {
                                    BackupProgressCard(progress = progress, downloading = isDownloading)
                                }

                                (authorizationError ?: backupError)?.let { error ->
                                    Text(
                                        error,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }

                        if (showPicker) {
                            Spacer(Modifier.height(8.dp))
                            (authorizationError ?: backupError)?.let { error ->
                                Text(
                                    error,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            Text(
                                "Only items stored inside Moment are shown here.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
                }
            }
        }
    }
    }
    }

@Composable
private fun AccountConnectionCard(
    email: String?,
    busy: Boolean,
    onConnect: () -> Unit,
) {
    SurfaceInfoCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Google account", fontWeight = FontWeight.SemiBold)
                Text(
                    email ?: "No Google Drive account connected",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GlassPopupActionButton(onClick = onConnect, enabled = !busy) {
                Text(if (email == null) "Connect" else "Reconnect")
            }
        }
    }
}

@Composable
private fun SurfaceInfoCard(
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.34f),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun BackupProgressCard(
    progress: CloudBackupProgress,
    downloading: Boolean,
) {
    SurfaceInfoCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when {
                    downloading -> "Downloading backup"
                    progress.stage == CloudBackupProgress.Stage.Preparing -> "Preparing backup"
                    progress.stage == CloudBackupProgress.Stage.Uploading -> "Uploading to Drive"
                    progress.stage == CloudBackupProgress.Stage.Paused -> "Backup paused"
                    progress.stage == CloudBackupProgress.Stage.Complete -> "Backup complete"
                    else -> "Backup ready to resume"
                },
                fontWeight = FontWeight.SemiBold,
            )
            if (progress.stage == CloudBackupProgress.Stage.Uploading) {
                Text("${(progress.fraction * 100).toInt()}%")
            }
        }
        LinearProgressIndicator(
            progress = {
                when {
                    downloading -> 0f
                    progress.stage == CloudBackupProgress.Stage.Preparing && progress.totalItems > 0 ->
                        progress.completedItems.toFloat() / progress.totalItems
                    progress.stage == CloudBackupProgress.Stage.Uploading -> progress.fraction
                    progress.stage == CloudBackupProgress.Stage.Complete -> 1f
                    else -> 0f
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            progress.message ?: when (progress.stage) {
                CloudBackupProgress.Stage.Preparing ->
                    "${progress.completedItems} of ${progress.totalItems} files prepared"
                CloudBackupProgress.Stage.Uploading ->
                    "${formatBackupBytes(progress.completedBytes)} of ${formatBackupBytes(progress.totalBytes)} uploaded"
                CloudBackupProgress.Stage.Complete -> "Your encrypted backup is stored in Google Drive."
                CloudBackupProgress.Stage.Paused -> "Your upload can be resumed when you reconnect."
                else -> "Your backup is ready."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BackupSelectionPill(
    selectedPhotos: List<Photo>,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val selectedBytes = selectedPhotos.sumOf { it.size.coerceAtLeast(0L) }
    val selectedPhotoCount = selectedPhotos.count { !it.type.isVideo }
    val selectedVideoCount = selectedPhotos.count { it.type.isVideo }
    val interactionSource = remember { MutableInteractionSource() }

    GlassPopupSurface(
        modifier = Modifier
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(22.dp),
        blurRadius = 18.dp,
        interactionSource = interactionSource,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("Backup", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "${selectedPhotos.size} selected · ${formatBackupBytes(selectedBytes)}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_image),
                        contentDescription = "Photos",
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(" $selectedPhotoCount", fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_videocam_filled),
                        contentDescription = "Videos",
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(" $selectedVideoCount", fontSize = 10.sp)
                }
            }
        }
    }
}

private fun formatBackupBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = -1
    do {
        value /= 1024.0
        index++
    } while (value >= 1024.0 && index < units.lastIndex)
    return String.format(Locale.getDefault(), "%.1f %s", value, units[index])
}
