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
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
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
import androidx.compose.material3.MaterialTheme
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
    var legacyDeleteQueue by remember { mutableStateOf<List<Uri>?>(null) }
    var legacyDeletePendingUri by remember { mutableStateOf<Uri?>(null) }
    var legacyDeleteAwaitingConfirmation by remember { mutableStateOf(false) }
    var legacyDeleteSucceeded by remember { mutableStateOf(true) }

    val sourceDeleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (legacyDeleteAwaitingConfirmation) {
            legacyDeleteAwaitingConfirmation = false
            legacyDeletePendingUri = null
            if (result.resultCode != Activity.RESULT_OK) {
                legacyDeleteSucceeded = false
                // A denied request must not immediately open the same confirmation again.
                // Skip that item and continue processing the rest of this import batch.
                legacyDeleteQueue = legacyDeleteQueue?.drop(1)
            }
            // When approved, leave the failed URI at the head of the queue so the effect retries
            // the now-authorized delete before moving on to the remaining items.
        } else {
            importViewModel.completeSourceDelete(
                result.resultCode == Activity.RESULT_OK && pendingNonMediaDeletionSucceeded,
            )
            pendingNonMediaDeletionSucceeded = true
        }
    }

    LaunchedEffect(importViewModel, hostActivity) {
        importViewModel.reviewTrigger.collect {
            importViewModel.requestImportReview(hostActivity)
        }
    }

    // The Compose import path uses the same deferred source-delete flow as the legacy process
    // dialog. Without this collector, ImportViewModel.postProcess() waits forever and the
    // progress overlay never reaches its completed state.
    LaunchedEffect(importViewModel, appContext) {
        importViewModel.sourceDeleteRequests.collect { sourceUris ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val mediaStoreUris = LinkedHashSet<Uri>()
                var otherUrisSucceeded = true

                sourceUris.distinct().forEach { sourceUri ->
                    val mediaStoreUri = resolveMediaStoreUri(appContext, sourceUri)
                    if (mediaStoreUri != null) {
                        mediaStoreUris += mediaStoreUri
                    } else if (!deleteDocumentUri(appContext, sourceUri)) {
                        otherUrisSucceeded = false
                    }
                }

                if (mediaStoreUris.isEmpty()) {
                    importViewModel.completeSourceDelete(otherUrisSucceeded)
                } else {
                    pendingNonMediaDeletionSucceeded = otherUrisSucceeded
                    runCatching {
                        val request = MediaStore.createDeleteRequest(
                            appContext.contentResolver,
                            mediaStoreUris.toList(),
                        )
                        sourceDeleteLauncher.launch(
                            IntentSenderRequest.Builder(request.intentSender).build(),
                        )
                    }.onFailure { error ->
                        pendingNonMediaDeletionSucceeded = true
                        Timber.e(error, "Could not launch the system delete request for imported media")
                        importViewModel.completeSourceDelete(false)
                    }
                }
            } else {
                legacyDeleteSucceeded = true
                legacyDeleteQueue = sourceUris.distinct()
            }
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
                if (!deleted) legacyDeleteSucceeded = false
            } catch (recoverable: RecoverableSecurityException) {
                // Keep the item that raised the recoverable exception at the head of the queue.
                // Approval retries it; denial advances past it in the result callback above.
                legacyDeleteQueue = sourceUris.drop(index)
                legacyDeletePendingUri = sourceUri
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
                    legacyDeleteQueue = sourceUris.drop(index + 1)
                    legacyDeletePendingUri = null
                    legacyDeleteAwaitingConfirmation = false
                }
                return@LaunchedEffect
            } catch (error: Exception) {
                legacyDeleteSucceeded = false
                Timber.w(error, "Could not delete imported source $sourceUri")
            }
        }

        legacyDeleteQueue = null
        importViewModel.completeSourceDelete(legacyDeleteSucceeded)
        legacyDeleteSucceeded = true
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
    if (sourceUri.authority == MediaStore.AUTHORITY) return sourceUri
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null

    return runCatching {
        MediaStore.getMediaUri(context, sourceUri)
    }.onFailure { error ->
        Timber.d(error, "Could not map source document URI to MediaStore: $sourceUri")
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
