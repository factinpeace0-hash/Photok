/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package dev.leonlatsch.photok.main.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.gallery.ui.importing.ImportProgressUiState
import dev.leonlatsch.photok.gallery.ui.importing.ImportViewModel
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.ui.components.GlassPopupActionButton
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.theme.AppTheme
import dev.leonlatsch.photok.uicomponnets.base.applyGlassBlurBehind
import kotlinx.coroutines.delay
import javax.inject.Inject

private data class IncomingMedia(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long?,
)

@AndroidEntryPoint
class IncomingShareActivity : FragmentActivity() {

    @Inject
    lateinit var sessionRepository: SessionRepository

    private val importViewModel: ImportViewModel by viewModels()
    private val vaultUnlocked = mutableStateOf<Boolean?>(null)
    private var sharedUris: List<Uri> = emptyList()
    private var mediaItems: List<IncomingMedia> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sharedUris = extractSharedUris(intent)
        if (sharedUris.isEmpty()) {
            finish()
            return
        }
        mediaItems = sharedUris.map(::readMediaInfo)

        configureTranslucentWindow()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (importViewModel.importProgress.value.isRunning) {
                    importViewModel.cancel()
                } else {
                    finish()
                }
            }
        })

        setContent {
            val progress by importViewModel.importProgress.collectAsStateWithLifecycle()
            AppTheme {
                IncomingSharePopup(
                    items = mediaItems,
                    vaultUnlocked = vaultUnlocked.value,
                    progress = progress,
                    onAccept = {
                        if (sessionRepository.get() == null) {
                            vaultUnlocked.value = false
                        } else {
                            importViewModel.startImport(
                                uris = sharedUris,
                                albumUUID = null,
                                importSource = ImportSource.Share,
                            )
                        }
                    },
                    onCancel = {
                        if (progress.isRunning) {
                            importViewModel.cancel()
                        } else {
                            finish()
                        }
                    },
                    onUnlock = ::continueThroughSecureUnlock,
                    onFinished = ::finish,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Never allow a share target to bypass Moment's existing vault session.
        vaultUnlocked.value = sessionRepository.get() != null
    }

    private fun configureTranslucentWindow() {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.18f)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Android 12+ performs the cross-window blur in the system compositor. On devices
        // where it is unavailable, the shared helper falls back to a legible dimmed surface.
        val blurRadiusPx = (26f * resources.displayMetrics.density).toInt()
        window.applyGlassBlurBehind(blurRadiusPx, 0.18f)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun continueThroughSecureUnlock() {
        // Forward the original share intent and its URI grant to the normal locked-app flow.
        // MainActivity handles the share after the user unlocks the vault.
        val unlockIntent = Intent(intent).apply {
            setClass(this@IncomingShareActivity, MainActivity::class.java)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(unlockIntent)
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun extractSharedUris(source: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()

        @Suppress("DEPRECATION")
        when (source.action) {
            Intent.ACTION_SEND -> {
                source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(result::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let(result::addAll)
            }
        }

        source.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index).uri?.let(result::add)
            }
        }
        source.data?.let(result::add)

        return result.toList()
    }

    private fun readMediaInfo(uri: Uri): IncomingMedia {
        var name: String? = null
        var size: Long? = null
        runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) name = cursor.getString(nameIndex)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        return IncomingMedia(
            uri = uri,
            displayName = name?.takeIf(String::isNotBlank)
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
                ?: "Shared media",
            mimeType = runCatching { contentResolver.getType(uri) }.getOrNull().orEmpty(),
            sizeBytes = size,
        )
    }
}

@Composable
private fun IncomingSharePopup(
    items: List<IncomingMedia>,
    vaultUnlocked: Boolean?,
    progress: ImportProgressUiState,
    onAccept: () -> Unit,
    onCancel: () -> Unit,
    onUnlock: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(false) }
    var cancelRequested by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { visible = true }
    LaunchedEffect(progress.isCompleted, progress.isAborted) {
        if (progress.isCompleted || progress.isAborted) {
            delay(1_250L)
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                enabled = !progress.isRunning,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(170)) + scaleIn(
                initialScale = 0.91f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f),
            ),
            exit = fadeOut(tween(130)) + scaleOut(
                targetScale = 0.96f,
                animationSpec = tween(130),
            ),
        ) {
            GlassPopupSurface(
                modifier = Modifier
                    .widthIn(max = 370.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                shape = RoundedCornerShape(30.dp),
                blurRadius = 26.dp,
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "MOMENT",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = when {
                                vaultUnlocked == null -> "Preparing"
                                vaultUnlocked == false -> "Vault locked"
                                progress.isRunning -> "Importing"
                                progress.isCompleted -> "Complete"
                                progress.isAborted -> "Cancelled"
                                else -> "Incoming media"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    when (vaultUnlocked) {
                        null -> {
                            Text(
                                text = "Preparing secure import…",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        false -> {
                            Text(
                                text = "Unlock Moment to import",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Your vault is locked. Unlock it first to keep this media protected by Moment’s encryption.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            GlassPopupActionButton(
                                onClick = onUnlock,
                                modifier = Modifier.fillMaxWidth(),
                                primary = true,
                            ) {
                                Text("Unlock Moment", fontWeight = FontWeight.SemiBold)
                            }
                            GlassPopupActionButton(
                                onClick = onCancel,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Cancel")
                            }
                        }

                        true -> {
                            val preview = items.firstOrNull()
                            if (preview != null) {
                                if (preview.mimeType.startsWith("image/") || preview.mimeType.isBlank()) {
                                    AsyncImage(
                                        model = preview.uri,
                                        contentDescription = "Shared media preview",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(150.dp)
                                            .clip(RoundedCornerShape(20.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(104.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = if (preview.mimeType.startsWith("video/")) "VIDEO" else "MEDIA",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Text(
                                text = when {
                                    progress.isCompleted -> "Import complete"
                                    progress.isAborted -> "Import cancelled"
                                    progress.isRunning -> "Securing your media"
                                    else -> "Hide this media in Moment?"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (!progress.isRunning && !progress.isCompleted && !progress.isAborted) {
                                Text(
                                    text = if (items.size == 1) items.first().displayName else "${items.size} files selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = if (progress.isRunning || progress.isCompleted || progress.isAborted) {
                                    "${progress.importedCount} of ${progress.totalCount} imported"
                                } else {
                                    "The original app stays visible while Moment securely imports a private copy."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            if (!progress.isRunning && !progress.isCompleted && !progress.isAborted) {
                                Text(
                                    text = buildString {
                                        append(if (items.size == 1) "1 item" else "${items.size} items")
                                        val totalBytes = items.mapNotNull(IncomingMedia::sizeBytes).sum()
                                        if (totalBytes > 0L) {
                                            append(" · ")
                                            append(Formatter.formatShortFileSize(context, totalBytes))
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                GlassPopupActionButton(
                                    onClick = onAccept,
                                    modifier = Modifier.fillMaxWidth(),
                                    primary = true,
                                ) {
                                    Text("Accept & Hide", fontWeight = FontWeight.SemiBold)
                                }
                                GlassPopupActionButton(
                                    onClick = onCancel,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Cancel")
                                }
                            } else if (progress.isRunning) {
                                if (progress.totalCount > 1) {
                                    LinearProgressIndicator(
                                        progress = { progress.progress },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                Text(
                                    text = if (cancelRequested) "Cancelling safely…" else "Keep Moment open until the import finishes.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                GlassPopupActionButton(
                                    onClick = {
                                        cancelRequested = true
                                        onCancel()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !cancelRequested,
                                ) {
                                    Text(if (cancelRequested) "Cancelling…" else "Cancel import")
                                }
                            } else {
                                Text(
                                    text = if (progress.failuresCount > 0) {
                                        "${progress.failuresCount} item(s) could not be imported."
                                    } else {
                                        "Your media is now in Moment’s encrypted gallery."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
