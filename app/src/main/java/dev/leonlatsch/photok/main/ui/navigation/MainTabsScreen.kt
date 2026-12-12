/*
 *   Copyright 2020-2026 Leon Latsch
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

package dev.leonlatsch.photok.main.ui.navigation

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
import dev.leonlatsch.photok.BuildConfig
import dev.leonlatsch.photok.backup.ui.restore.RestoreBackupScreen
import dev.leonlatsch.photok.backup.drive.CloudBackupProgressOverlay
import dev.leonlatsch.photok.devsettings.ui.compose.DevSettingsScreen
import dev.leonlatsch.photok.devsettings.ui.compose.PreferencesEditorScreen
import dev.leonlatsch.photok.gallery.albums.detail.ui.compose.AlbumDetailScreen
import dev.leonlatsch.photok.gallery.components.ImportSharedDialog
import dev.leonlatsch.photok.gallery.components.MediaImportPickerSheet
import dev.leonlatsch.photok.gallery.components.ImportProgressOverlay
import dev.leonlatsch.photok.gallery.components.prefetchLatestMediaPickerThumbnails
import dev.leonlatsch.photok.gallery.ui.importing.ImportViewModel
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumsScreen
import dev.leonlatsch.photok.gallery.ui.compose.GalleryScreen
import dev.leonlatsch.photok.imageviewer.ui.compose.ImageViewerScreen
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.pro.navigation.proEntries
import dev.leonlatsch.photok.settings.ui.AboutScreen
import dev.leonlatsch.photok.settings.ui.compose.SettingsScreen
import dev.leonlatsch.photok.settings.ui.compose.ControlBiometricsScreen
import dev.leonlatsch.photok.settings.ui.credits.CreditsScreen
import dev.leonlatsch.photok.settings.ui.thirdparty.OssLicensesScreen
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.LocalPhotokGlassBackdrop
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.rememberGlassBackdrop
import io.github.itshedimisawi.vitro.glassBackdrop
import kotlinx.coroutines.flow.MutableSharedFlow
import timber.log.Timber

private val RoutesWithMenu = listOfNotNull(
    AppRoute.Gallery,
    AppRoute.Albums,
    AppRoute.Settings,
    AppRoute.DevSettings.takeIf { BuildConfig.DEBUG },
)

private val ExpandedMenuHeight = 70.dp
private val MenuBottomSpacing = 8.dp
private const val IMAGE_VIEWER_OVERLAY_METADATA = "dev.leonlatsch.photok.imageViewerOverlay"

// Kill switch for glass controls inside the image viewer (see tabEntry).
private const val VIEWER_GLASS_ENABLED = true

val LocalSelectionModeChanged = compositionLocalOf<(Boolean) -> Unit> { {} }
val LocalImageViewerOverlayVisible = compositionLocalOf { false }
val LocalImageViewerOverlayPhotoUuid = compositionLocalOf<String?> { null }

@Composable
fun MainTabsScreen(homeTab: MainTab) {
    val rootNavigator = LocalNavigator.current

    var selectedTab by rememberSaveable { mutableStateOf(homeTab) }
    var isMediaSelectionActive by rememberSaveable { mutableStateOf(false) }
    var isMediaImportPickerOpen by rememberSaveable { mutableStateOf(false) }
    val hostActivity = LocalActivity.current as? FragmentActivity ?: return
    val importViewModel: ImportViewModel = hiltViewModel(viewModelStoreOwner = hostActivity)
    val importProgress by importViewModel.importProgress.collectAsStateWithLifecycle()
    val appContext = LocalContext.current.applicationContext

    var pendingNonMediaDeletionSucceeded by remember { mutableStateOf(true) }
    var pendingNonMediaDeletionFailureReason by remember { mutableStateOf<String?>(null) }
    var pendingSourceDeleteUris by remember { mutableStateOf<List<Uri>?>(null) }
    var activeSourceDeleteUris by remember { mutableStateOf<List<Uri>?>(null) }
    var legacyDeleteQueue by remember { mutableStateOf<List<Uri>?>(null) }
    var legacyDeleteAwaitingConfirmation by remember { mutableStateOf(false) }
    var legacyDeleteSucceeded by remember { mutableStateOf(true) }
    var legacyDeleteFailureReason by remember { mutableStateOf<String?>(null) }

    val sourceDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (legacyDeleteAwaitingConfirmation) {
            legacyDeleteAwaitingConfirmation = false
            if (result.resultCode != Activity.RESULT_OK) {
                legacyDeleteSucceeded = false
                legacyDeleteFailureReason = legacyDeleteFailureReason
                    ?: "Android's delete permission dialog was declined."
                // The item that raised this confirmation was already removed from the queue
                // before the system intent was launched. Do not skip the next item as well.
            }
        } else {
            val approved = result.resultCode == Activity.RESULT_OK
            val reason = when {
                !approved -> "Android's system delete confirmation was declined."
                !pendingNonMediaDeletionSucceeded -> pendingNonMediaDeletionFailureReason
                else -> null
            }
            if (approved && pendingNonMediaDeletionSucceeded) {
                activeSourceDeleteUris = null
                importViewModel.completeSourceDelete(success = true)
            } else {
                val failedUris = activeSourceDeleteUris
                activeSourceDeleteUris = null
                if (!failedUris.isNullOrEmpty()) {
                    pendingSourceDeleteUris = failedUris
                    Timber.w("MOMENT_IMPORT_DELETE_FALLBACK_FAILED reason=$reason count=${failedUris.size}")
                } else {
                    importViewModel.completeSourceDelete(success = false, reason = reason)
                }
            }
            pendingNonMediaDeletionSucceeded = true
            pendingNonMediaDeletionFailureReason = null
        }
    }

    LaunchedEffect(importViewModel, hostActivity) {
        importViewModel.reviewTrigger.collect {
            importViewModel.requestImportReview(hostActivity)
        }
    }

    // Preserve the original automatic fallback first. The in-app prompt is only shown
    // if this platform-level fallback also fails or the user declines Android's consent.
    val requestPlatformSourceDeletion: (List<Uri>) -> Unit = { sourceUris ->
        val distinctSourceUris = sourceUris.distinct()
        activeSourceDeleteUris = distinctSourceUris
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mediaStoreUris = LinkedHashSet<Uri>()
            val otherUriFailures = mutableListOf<String>()

            sourceUris.distinct().forEach { sourceUri ->
                val mediaStoreUri = resolveMediaStoreUri(appContext, sourceUri)
                Timber.i(
                    "MOMENT_IMPORT_DELETE_URI_MAP sourceUri=$sourceUri " +
                        "mediaStoreUri=${mediaStoreUri ?: "<unresolved>"}",
                )
                if (mediaStoreUri != null) {
                    mediaStoreUris += mediaStoreUri
                } else if (!deleteDocumentUri(appContext, sourceUri)) {
                    otherUriFailures += if (sourceUri.authority == MediaStore.AUTHORITY) {
                        "Could not resolve a typed MediaStore image/video item URI or delete the Files URI directly: $sourceUri."
                    } else {
                        "Could not delete non-MediaStore URI $sourceUri."
                    }
                }
            }

            val otherUrisSucceeded = otherUriFailures.isEmpty()
            val otherUriFailureReason = otherUriFailures.takeIf { it.isNotEmpty() }?.joinToString(" ")
            if (mediaStoreUris.isEmpty()) {
                activeSourceDeleteUris = null
                if (otherUrisSucceeded) {
                    importViewModel.completeSourceDelete(success = true)
                } else {
                    pendingSourceDeleteUris = distinctSourceUris
                    Timber.w(
                        "MOMENT_IMPORT_DELETE_FALLBACK_FAILED reason=${otherUriFailureReason ?: "No supported MediaStore item URI could be resolved."}",
                    )
                }
            } else {
                pendingNonMediaDeletionSucceeded = otherUrisSucceeded
                pendingNonMediaDeletionFailureReason = otherUriFailureReason
                runCatching {
                    val request = MediaStore.createDeleteRequest(
                        appContext.contentResolver,
                        mediaStoreUris.toList(),
                    )
                    Timber.i("MOMENT_IMPORT_DELETE_SYSTEM_REQUEST count=${mediaStoreUris.size} uris=$mediaStoreUris")
                    sourceDeleteLauncher.launch(
                        IntentSenderRequest.Builder(request.intentSender).build(),
                    )
                }.onFailure { error ->
                    pendingNonMediaDeletionSucceeded = true
                    pendingNonMediaDeletionFailureReason = null
                    val reason = "Could not launch Android's system delete confirmation: " +
                        "${error.javaClass.simpleName}: ${error.message ?: "no detail"}"
                    Timber.e(error, "MOMENT_IMPORT_DELETE_SYSTEM_REQUEST_FAILED")
                    val failedUris = activeSourceDeleteUris
                    activeSourceDeleteUris = null
                    if (!failedUris.isNullOrEmpty()) {
                        pendingSourceDeleteUris = failedUris
                    } else {
                        importViewModel.completeSourceDelete(false, reason)
                    }
                }
            }
        } else {
            legacyDeleteSucceeded = true
            legacyDeleteFailureReason = null
            legacyDeleteQueue = distinctSourceUris
            Timber.i("MOMENT_IMPORT_DELETE_LEGACY_QUEUE count=${legacyDeleteQueue?.size}")
        }
    }

    // This collector is owned by MainTabsScreen, not the picker sheet. It remains active
    // while the sheet opens/closes and while the import overlay is displayed.
    LaunchedEffect(importViewModel, appContext) {
        Timber.i("MOMENT_IMPORT_DELETE_COLLECTOR_STARTED")
        importViewModel.sourceDeleteRequests.collect { sourceUris ->
            val distinctUris = sourceUris.distinct()
            Timber.i(
                "MOMENT_IMPORT_DELETE_REQUEST_RECEIVED count=${distinctUris.size} uris=$distinctUris",
            )
            requestPlatformSourceDeletion(distinctUris)
        }
    }
    // Android 9/10 can surface RecoverableSecurityException for a MediaStore delete. Keep the
    // remaining URIs and resume this queue after the system consent activity returns.
    LaunchedEffect(legacyDeleteQueue, legacyDeleteAwaitingConfirmation) {
        val sourceUris = legacyDeleteQueue ?: return@LaunchedEffect
        if (legacyDeleteAwaitingConfirmation) return@LaunchedEffect

        val resolver = appContext.contentResolver
        for (index in sourceUris.indices) {
            val sourceUri = sourceUris[index]
            try {
                val deleted = if (sourceUri.authority == MediaStore.AUTHORITY) {
                    resolver.delete(sourceUri, null, null) > 0
                } else {
                    DocumentFile.fromSingleUri(appContext, sourceUri)?.delete() == true
                }
                if (!deleted) {
                    legacyDeleteSucceeded = false
                    legacyDeleteFailureReason = legacyDeleteFailureReason
                        ?: "ContentResolver/DocumentFile delete returned false for $sourceUri."
                }
            } catch (recoverable: RecoverableSecurityException) {
                // The system intent handles this item itself. Continue with the remaining items
                // after the result; a denied request is marked as a deletion failure.
                legacyDeleteQueue = sourceUris.drop(index + 1)
                legacyDeleteAwaitingConfirmation = true
                runCatching {
                    sourceDeleteLauncher.launch(
                        IntentSenderRequest.Builder(
                            recoverable.userAction.actionIntent.intentSender,
                        ).build(),
                    )
                }.onFailure { error ->
                    Timber.w(error, "Could not launch legacy imported-media deletion consent")
                    legacyDeleteSucceeded = false
                    legacyDeleteFailureReason = "Could not launch Android's delete confirmation: ${error.message ?: "no detail"}"
                    legacyDeleteQueue = sourceUris.drop(index + 1)
                    legacyDeleteAwaitingConfirmation = false
                }
                return@LaunchedEffect
            } catch (error: Exception) {
                legacyDeleteSucceeded = false
                legacyDeleteFailureReason = legacyDeleteFailureReason
                    ?: "${error.javaClass.simpleName}: ${error.message ?: "Could not delete $sourceUri"}"
                Timber.w(error, "Could not delete imported source $sourceUri")
            }
        }

        legacyDeleteQueue = null
        val completedSuccessfully = legacyDeleteSucceeded
        val failureReason = legacyDeleteFailureReason
        if (completedSuccessfully) {
            activeSourceDeleteUris = null
            importViewModel.completeSourceDelete(success = true)
        } else {
            val failedUris = activeSourceDeleteUris
            activeSourceDeleteUris = null
            if (!failedUris.isNullOrEmpty()) {
                pendingSourceDeleteUris = failedUris
                Timber.w("MOMENT_IMPORT_DELETE_FALLBACK_FAILED reason=$failureReason count=${failedUris.size}")
            } else {
                importViewModel.completeSourceDelete(success = false, reason = failureReason)
            }
        }
        legacyDeleteSucceeded = true
        legacyDeleteFailureReason = null
    }

    LaunchedEffect(importProgress.sourceDeletionSummary, importProgress.isCompleted, importProgress.isAborted) {
        val summary = importProgress.sourceDeletionSummary
        if (summary != null && (importProgress.isCompleted || importProgress.isAborted)) {
            val allFilesAccess = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                Environment.isExternalStorageManager()
            val manageMedia = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                MediaStore.canManageMedia(appContext)
            val deviceSummary = "$summary Actual access grants: " +
                "All Files Access=$allFilesAccess, Manage Media=$manageMedia."
            Timber.i("MOMENT_IMPORT_DELETE_DEVICE_SUMMARY $deviceSummary")
            Toast.makeText(appContext, deviceSummary, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(appContext) {
        prefetchLatestMediaPickerThumbnails(appContext)
    }

    val galleryBackStack = rememberNavBackStack(MainTab.Gallery.rootRoute)
    val albumsBackStack = rememberNavBackStack(MainTab.Albums.rootRoute)
    val settingsBackStack = rememberNavBackStack(MainTab.Settings.rootRoute)
    val glassBackdrop = if (GLASS_ENABLED) rememberGlassBackdrop() else null

    val galleryEntries = rememberDecoratedNavEntries(
        backStack = galleryBackStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { key -> tabEntry(MainTab.Gallery, key, glassBackdrop) },
    )
    val albumsEntries = rememberDecoratedNavEntries(
        backStack = albumsBackStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { key -> tabEntry(MainTab.Albums, key, glassBackdrop) },
    )
    val settingsEntries = rememberDecoratedNavEntries(
        backStack = settingsBackStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { key -> tabEntry(MainTab.Settings, key, glassBackdrop) },
    )

    val selectedBackStack = when (selectedTab) {
        MainTab.Gallery -> galleryBackStack
        MainTab.Albums -> albumsBackStack
        MainTab.Settings -> settingsBackStack
    }
    val selectedEntries = when (selectedTab) {
        MainTab.Gallery -> galleryEntries
        MainTab.Albums -> albumsEntries
        MainTab.Settings -> settingsEntries
    }
    val tabNavigator = remember(selectedBackStack, rootNavigator) {
        TabNavigator(selectedBackStack, rootNavigator)
    }
    val currentRoute = selectedBackStack.lastOrNull()

    BackHandler(enabled = selectedTab != homeTab && selectedBackStack.size == 1) {
        selectedTab = homeTab
    }

    ExitConfirmationBackHandler(enabled = selectedTab == homeTab && selectedBackStack.size == 1)

    val navigationBarBottomInset = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    val statusBarTopInset = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()
    val reservedMenuSpace = PaddingValues(
        bottom = ExpandedMenuHeight + navigationBarBottomInset + MenuBottomSpacing,
    )

    var isMenuCompact by rememberSaveable { mutableStateOf(false) }
    val accumulatedScroll = remember { floatArrayOf(0f) }
    val scrollThresholdPx = with(LocalDensity.current) { 12.dp.toPx() }

    val menuScrollConnection = remember(scrollThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val deltaY = consumed.y
                if (deltaY == 0f) return Offset.Zero

                accumulatedScroll[0] += deltaY
                if (accumulatedScroll[0] <= -scrollThresholdPx) {
                    if (!isMenuCompact) isMenuCompact = true
                    accumulatedScroll[0] = 0f
                } else if (accumulatedScroll[0] >= scrollThresholdPx) {
                    if (isMenuCompact) isMenuCompact = false
                    accumulatedScroll[0] = 0f
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(currentRoute, selectedTab) {
        isMenuCompact = false
        accumulatedScroll[0] = 0f
    }

    val scrollToTopRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    CompositionLocalProvider(
        LocalPhotokGlassBackdrop provides glassBackdrop,
        LocalNavigator provides tabNavigator,
        LocalMainMenuPadding provides reservedMenuSpace,
        LocalScrollToTopRequests provides scrollToTopRequests,
        LocalSelectionModeChanged provides { active -> isMediaSelectionActive = active },
        LocalImageViewerOverlayVisible provides (currentRoute is AppRoute.ImageViewer),
        LocalImageViewerOverlayPhotoUuid provides (currentRoute as? AppRoute.ImageViewer)?.photoUuid,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .nestedScroll(menuScrollConnection),
        ) {
                // Recreate NavDisplay per tab so a stale/interrupted scene transition from one tab
                // (observed: first click after leaving Settings) can never keep the old tab on screen.
                key(selectedTab) {
                    NavDisplay(
                        entries = selectedEntries,
                        sceneStrategies = listOf(
                            ImageViewerOverlaySceneStrategy(),
                            SinglePaneSceneStrategy(),
                        ),
                        onBack = tabNavigator::goBack,
                        modifier = Modifier.fillMaxSize(),
                        // Cross-fade whole pages instead of translating two independent
                        // Scaffold top bars through each other during navigation.
                        transitionSpec = {
                            tabTransition(initialState, targetState)
                        },
                        popTransitionSpec = {
                            tabTransition(initialState, targetState)
                        },
                        predictivePopTransitionSpec = {
                            tabTransition(initialState, targetState)
                        },
                    )
                }

            ImportSharedDialog()

            if (currentRoute in RoutesWithMenu || currentRoute is AppRoute.AlbumDetail) {
                AnimatedVisibility(
                    visible = !isMediaSelectionActive,
                    enter = fadeIn(tween(190)) + slideInVertically { it / 2 },
                    exit = fadeOut(tween(140)) + slideOutVertically { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().padding(
                            bottom = navigationBarBottomInset + MenuBottomSpacing + 16.dp,
                        ),
                    ) {
                        val navigationWidth = maxWidth * 0.65f
                        val navigationOffset = 16.dp
                        val importButtonOffset = navigationOffset - navigationWidth / 2 - 8.dp - 28.dp

                        MainMenu(
                            selectedTab = selectedTab,
                            onTabClicked = { tab ->
                                // Reselecting the current tab is intentionally a no-op:
                                // preserve its nested route, scroll position, and transient UI state.
                                if (tab != selectedTab) {
                                    isMenuCompact = false
                                    accumulatedScroll[0] = 0f
                                    selectedTab = tab
                                }
                            },
                            backdrop = glassBackdrop,
                            isCompact = isMenuCompact,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(x = navigationOffset),
                        )

                        ImportNavigationButton(
                            backdrop = glassBackdrop,
                            isCompact = isMenuCompact,
                            onClick = { if (!importProgress.isRunning) isMediaImportPickerOpen = true },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(x = importButtonOffset),
                        )
                    }
                }
            }

            if (isMediaImportPickerOpen) {
                MediaImportPickerSheet(
                    open = true,
                    onDismissRequest = { isMediaImportPickerOpen = false },
                    onImport = { uris ->
                        isMediaImportPickerOpen = false
                        importViewModel.startImport(
                            uris = uris,
                            albumUUID = (currentRoute as? AppRoute.AlbumDetail)?.albumUuid,
                            importSource = ImportSource.InApp,
                        )
                    },
                )
            }

            if (importProgress.totalCount > 0 &&
                (importProgress.isRunning || importProgress.isCompleted || importProgress.isAborted)
            ) {
                ImportProgressOverlay(
                    state = importProgress,
                    backdrop = glassBackdrop,
                    onMinimize = importViewModel::minimizeProgress,
                    onRestore = importViewModel::restoreProgress,
                    onCancel = importViewModel::cancel,
                    onDismiss = importViewModel::clearImportProgress,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            pendingSourceDeleteUris?.let { sourceUris ->
                AlertDialog(
                    onDismissRequest = {
                        pendingSourceDeleteUris = null
                        importViewModel.completeSourceDelete(
                            success = false,
                            reason = "User chose not to allow Moment to delete the original files.",
                        )
                        Timber.i("MOMENT_IMPORT_DELETE_IN_APP_CONSENT_RESULT allowed=false count=${sourceUris.size}")
                    },
                    title = { Text("Original files couldn't be deleted") },
                    text = {
                        Text(
                            "Moment safely imported the encrypted copies, but the automatic deletion " +
                                "and Android's first delete attempt did not complete for ${sourceUris.size} " +
                                "original ${if (sourceUris.size == 1) "file" else "files"}. " +
                                "Would you like to try the Android delete permission again?",
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                pendingSourceDeleteUris = null
                                Timber.i(
                                    "MOMENT_IMPORT_DELETE_IN_APP_CONSENT_RESULT allowed=true count=${sourceUris.size}",
                                )
                                requestPlatformSourceDeletion(sourceUris)
                            },
                        ) { Text("Allow delete") }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                pendingSourceDeleteUris = null
                                importViewModel.completeSourceDelete(
                                    success = false,
                                    reason = "User chose not to allow Moment to delete the original files.",
                                )
                                Timber.i(
                                    "MOMENT_IMPORT_DELETE_IN_APP_CONSENT_RESULT allowed=false count=${sourceUris.size}",
                                )
                            },
                        ) { Text("Not now") }
                    },
                )
            }

            CloudBackupProgressOverlay(
                onOpenBackupSettings = { selectedTab = MainTab.Settings },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = statusBarTopInset + 8.dp,
                        start = 16.dp,
                        end = 16.dp,
                    ),
            )
        }
    }
}


private fun resolveMediaStoreUri(context: Context, sourceUri: Uri): Uri? {
    if (sourceUri.scheme != "content") return null
    val resolver = context.contentResolver

    if (sourceUri.authority == MediaStore.AUTHORITY) {
        val segments = sourceUri.pathSegments
        val filesIndex = segments.indexOf("file")
        val fileId = segments.getOrNull(filesIndex + 1)?.toLongOrNull()
        if (filesIndex >= 0 && fileId != null) {
            val queriedMimeType = runCatching {
                resolver.query(
                    sourceUri,
                    arrayOf(MediaStore.MediaColumns.MIME_TYPE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    val mimeColumn = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    if (mimeColumn >= 0 && cursor.moveToFirst()) cursor.getString(mimeColumn) else null
                }
            }.onFailure { error ->
                Timber.w(error, "Could not query MIME type for Files item URI $sourceUri")
            }.getOrNull()
            val mimeType = runCatching { resolver.getType(sourceUri) }.getOrNull() ?: queriedMimeType

            val typedCollection = when {
                mimeType?.startsWith("image/") == true -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                mimeType?.startsWith("video/") == true -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> null
            }
            if (typedCollection != null) {
                return ContentUris.withAppendedId(typedCollection, fileId)
            }

            val typedCandidates = listOf(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            )
            typedCandidates.forEach { collection ->
                val candidate = ContentUris.withAppendedId(collection, fileId)
                val candidateMime = runCatching {
                    resolver.getType(candidate) ?: resolver.query(
                        candidate,
                        arrayOf(MediaStore.MediaColumns.MIME_TYPE),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        val mimeColumn = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                        if (mimeColumn >= 0 && cursor.moveToFirst()) cursor.getString(mimeColumn) else null
                    }
                }.onFailure { error ->
                    Timber.w(error, "Could not probe typed MediaStore URI $candidate")
                }.getOrNull()
                val matchesCollection = when (collection) {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI -> candidateMime?.startsWith("image/") == true
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI -> candidateMime?.startsWith("video/") == true
                    else -> false
                }
                Timber.i(
                    "MOMENT_IMPORT_DELETE_TYPED_URI_PROBE sourceUri=$sourceUri " +
                        "candidate=$candidate mimeType=${candidateMime ?: "<null>"} matched=$matchesCollection",
                )
                if (matchesCollection) return candidate
            }
            Timber.w("No typed MediaStore image/video row could be resolved for Files URI: $sourceUri")
            return null
        }

        // Typed MediaStore item URIs are already valid targets. Picker-provider URIs are mapped
        // below through MediaStore.getMediaUri instead of being treated as ordinary item URIs.
        if ("images" in segments || "video" in segments) return sourceUri
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    return runCatching {
        MediaStore.getMediaUri(context, sourceUri)
    }.onFailure { error ->
        Timber.d(error, "Could not map source document/picker URI to MediaStore: $sourceUri")
    }.getOrNull()
}

private fun deleteDocumentUri(context: Context, sourceUri: Uri): Boolean = runCatching {
    if (sourceUri.authority == MediaStore.AUTHORITY) {
        context.contentResolver.delete(sourceUri, null, null) > 0
    } else {
        DocumentFile.fromSingleUri(context, sourceUri)?.delete() == true
    }
}.onFailure { error ->
    Timber.w(error, "Could not delete non-MediaStore imported source: $sourceUri")
}.getOrDefault(false)

private fun tabEntry(tab: MainTab, key: NavKey, backdrop: GlassBackdrop?): NavEntry<NavKey> {
    val entry = tabEntryProvider(key)
    return NavEntry(
        key = key,
        contentKey = "${tab.name}:${entry.contentKey}",
        metadata = if (key is AppRoute.ImageViewer) {
            entry.metadata + (IMAGE_VIEWER_OVERLAY_METADATA to true)
        } else {
            entry.metadata
        },
        content = {
            if (key is AppRoute.ImageViewer) {
                // The viewer's glass controls must NOT sample a backdrop that is recorded from a
                // node containing those very controls (and the viewer media). Doing so can make the
                // whole viewer content stop drawing while the glass controls stay visible.
                // So the viewer is not a glass source and its controls use the plain fallback.
                // Viewer gets its OWN backdrop. ImageViewerScreen marks only the media layer as the
                // glass source, so the controls (the glass consumers) are never inside the source.
                // Set VIEWER_GLASS_ENABLED = false to instantly go back to the plain fallback look.
                val viewerBackdrop = if (GLASS_ENABLED && VIEWER_GLASS_ENABLED) rememberGlassBackdrop() else null
                CompositionLocalProvider(LocalPhotokGlassBackdrop provides viewerBackdrop) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        entry.Content()
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (GLASS_ENABLED && backdrop != null) {
                                Modifier.glassBackdrop(backdrop)
                            } else {
                                Modifier
                            },
                        )
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    entry.Content()
                }
            }
        },
    )
}

private fun tabIdentity(scene: Scene<NavKey>): String? =
    scene.entries.firstOrNull()?.contentKey?.toString()?.substringBefore(':')

private fun tabTransition(from: Scene<NavKey>, to: Scene<NavKey>) =
    if (from is ImageViewerOverlayScene<*> || to is ImageViewerOverlayScene<*>) {
        // ImageViewerScreen owns the gallery-tile morph. A second NavDisplay transition
        // would animate the same media and its still-live gallery scene independently.
        EnterTransition.None togetherWith ExitTransition.None
    } else if (tabIdentity(from) != null && tabIdentity(to) != null && tabIdentity(from) != tabIdentity(to)) {
        // Tab roots can contain large encrypted-media grids and glass layers. Remove the old
        // scene immediately and fade in only the new scene, avoiding two expensive pages being
        // composited and scaled at the same time.
        fadeIn(tween(105)) togetherWith ExitTransition.None
    } else {
        fadeIn(tween(125)).togetherWith(fadeOut(tween(100)))
    }

private val tabEntryProvider = entryProvider<NavKey> {
    entry<AppRoute.Gallery> {
        GalleryScreen()
    }
    entry<AppRoute.Albums> {
        AlbumsScreen()
    }
    entry<AppRoute.AlbumDetail> { route ->
        AlbumDetailScreen(albumUuid = route.albumUuid)
    }
    entry<AppRoute.ImageViewer> { route ->
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            ImageViewerScreen(
                photoUuid = route.photoUuid,
                albumUuid = route.albumUuid,
            )
        }
    }
    entry<AppRoute.Settings> {
        SettingsScreen()
    }
    entry<AppRoute.ControlBiometrics> {
        ControlBiometricsScreen()
    }
    entry<AppRoute.About> {
        AboutScreen()
    }
    entry<AppRoute.Credits> {
        CreditsScreen()
    }
    entry<AppRoute.OssLicenses> {
        OssLicensesScreen()
    }
    entry<AppRoute.DevSettings> {
        DevSettingsScreen()
    }
    if (BuildConfig.DEBUG) {
        entry<AppRoute.PreferencesEditor> {
            PreferencesEditorScreen()
        }
    }
    entry<AppRoute.RestoreBackup> { route ->
        RestoreBackupScreen(backupUri = route.backupUri.toUri())
    }
    proEntries()
}


/**
 * Keeps the destination below the image viewer rendered as a live scene.
 * The viewer itself is then composited above that destination and can reveal it during drag.
 */
private data class ImageViewerOverlayScene<T : Any>(
    private val overlayEntry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
) : OverlayScene<T> {
    override val key: Any = overlayEntry.contentKey
    override val entries: List<NavEntry<T>> = listOf(overlayEntry)
    override val overlaidEntries: List<NavEntry<T>> = previousEntries
    override val content: @Composable () -> Unit = { overlayEntry.Content() }
}

private class ImageViewerOverlaySceneStrategy : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(
        entries: List<NavEntry<NavKey>>,
    ): Scene<NavKey>? {
        val overlayEntry = entries.lastOrNull() ?: return null
        if (overlayEntry.metadata[IMAGE_VIEWER_OVERLAY_METADATA] != true || entries.size < 2) return null

        return ImageViewerOverlayScene(
            overlayEntry = overlayEntry,
            previousEntries = entries.dropLast(1),
        )
    }
}
