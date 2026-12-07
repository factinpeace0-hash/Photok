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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

@Composable
fun CloudBackupProgressOverlay(
    onOpenBackupSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CloudBackupProgressViewModel = hiltViewModel(),
) {
    val progress by viewModel.progress.collectAsState()
    val hasRecoverableBackup by viewModel.hasRecoverableBackup.collectAsState()
    val visible = hasRecoverableBackup || progress.stage in setOf(
        CloudBackupProgress.Stage.Preparing,
        CloudBackupProgress.Stage.Uploading,
        CloudBackupProgress.Stage.Paused,
        CloudBackupProgress.Stage.Complete,
    )
    if (!visible) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                when (progress.stage) {
                    CloudBackupProgress.Stage.Preparing -> "Preparing Photok backup"
                    CloudBackupProgress.Stage.Uploading -> "Uploading backup archive"
                    CloudBackupProgress.Stage.Paused -> "Backup paused"
                    CloudBackupProgress.Stage.Complete -> "Backup complete"
                    CloudBackupProgress.Stage.Idle -> "Backup ready to resume"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (progress.stage == CloudBackupProgress.Stage.Idle && hasRecoverableBackup) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = {
                        if (progress.stage == CloudBackupProgress.Stage.Preparing) {
                            if (progress.totalItems > 0) progress.completedItems.toFloat() / progress.totalItems
                            else 0f
                        } else progress.fraction
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                progress.message ?: when (progress.stage) {
                    CloudBackupProgress.Stage.Preparing -> "${progress.completedItems} / ${progress.totalItems} files prepared"
                    CloudBackupProgress.Stage.Uploading -> "${formatProgressBytes(progress.completedBytes)} of ${formatProgressBytes(progress.totalBytes)}"
                    CloudBackupProgress.Stage.Paused -> "Your upload can be resumed from Settings."
                    CloudBackupProgress.Stage.Complete -> "Google Drive confirmed the backup."
                    CloudBackupProgress.Stage.Idle -> "Your previous upload is safely saved on this device."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (progress.stage == CloudBackupProgress.Stage.Paused ||
                (progress.stage == CloudBackupProgress.Stage.Idle && hasRecoverableBackup)
            ) {
                Button(onClick = onOpenBackupSettings) {
                    Text("Resume in Settings")
                }
            } else if (progress.stage == CloudBackupProgress.Stage.Complete) {
                Button(onClick = viewModel::clearCompletedState) {
                    Text("Dismiss")
                }
            }
        }
    }
}

private fun formatProgressBytes(bytes: Long): String {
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
