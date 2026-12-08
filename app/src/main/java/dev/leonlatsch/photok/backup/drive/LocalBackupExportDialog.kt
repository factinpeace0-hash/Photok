package dev.leonlatsch.photok.backup.drive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.leonlatsch.photok.ui.components.GlassPopupActionButton
import dev.leonlatsch.photok.ui.components.GlassPopupDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LocalBackupExportDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    viewModel: CloudBackupViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(visible) {
        if (visible && !isWorking) {
            saved = false
            error = null
        }
    }
    var isWorking by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { destinationUri ->
        if (destinationUri != null) {
            isWorking = true
            isSaving = false
            saved = false
            error = null
            scope.launch {
                var archive: File? = null
                var destinationTouched = true
                try {
                    val generatedArchive = viewModel.createLocalBackup()
                    archive = generatedArchive
                    isSaving = true
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(destinationUri, "w")
                            ?: throw IOException("The selected save location could not be opened.")
                        output.buffered(128 * 1024).use { sink ->
                            generatedArchive.inputStream().buffered(128 * 1024).use { source ->
                                source.copyTo(sink, 128 * 1024)
                            }
                        }
                    }
                    saved = true
                } catch (failure: Exception) {
                    if (destinationTouched) {
                        withContext(Dispatchers.IO) {
                            runCatching { context.contentResolver.delete(destinationUri, null, null) }
                        }
                    }
                    error = failure.localizedMessage ?: "The encrypted backup could not be saved."
                } finally {
                    archive?.delete()
                    isWorking = false
                    isSaving = false
                }
            }
        }
    }

    GlassPopupDialog(
        visible = visible,
        onDismissRequest = { if (!isWorking) onDismissRequest() },
        nativeStyle = false,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Save encrypted backup",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Moment creates a complete encrypted ZIP snapshot of your imported photos, videos, albums and backup metadata. The file is saved to a location you choose on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isWorking) {
                Text(
                    if (isSaving) "Saving encrypted ZIP to your phone…" else "Preparing encrypted backup…",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (saved) {
                Text(
                    "Encrypted backup saved successfully.",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            GlassPopupActionButton(
                onClick = {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    saveLauncher.launch("Moment_Encrypted_Backup_$stamp.zip")
                },
                enabled = !isWorking,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (saved) "Save another backup" else "Choose save location")
            }
            GlassPopupActionButton(
                onClick = onDismissRequest,
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (saved || error != null) "Close" else "Cancel")
            }
        }
    }
}
