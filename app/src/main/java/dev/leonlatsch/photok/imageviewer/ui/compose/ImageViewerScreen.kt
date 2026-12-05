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

package dev.leonlatsch.photok.imageviewer.ui.compose

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.Player.COMMAND_SET_SPEED_AND_PITCH
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import dev.leonlatsch.photok.gallery.components.PhotoViewerTransitionBounds
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerSystemBarsVisibility
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiEvent
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiState
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerViewModel
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.database.entity.PhotoType
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.ui.findWindow
import dev.leonlatsch.photok.ui.systembars.NavigationBarBackground
import dev.leonlatsch.photok.ui.systembars.StatusBarBackground
import dev.leonlatsch.photok.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun ImageViewerScreen(
    photoUuid: String,
    albumUuid: String?,
) {
    val window = findWindow()
    val navigator = LocalNavigator.current

    CompositionLocalProvider(
        LocalContentColor provides Color.White
    ) {
        val viewModel: ImageViewerViewModel =
            hiltViewModel<ImageViewerViewModel, ImageViewerViewModel.Factory>(
                creationCallback = { factory ->
                    factory.create(albumUuid)
                }
            )

        val uiState by viewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(photoUuid) {
            viewModel.ensurePhotoAvailable(photoUuid)
        }
        val handleUiEvent = viewModel::handleUiEvent

        val context = LocalContext.current

        val player = remember {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(viewModel.mediaSourceFactory)
                .build()
        }
        val playerReleased = remember(player) { AtomicBoolean(false) }

        val exoPlayerState = remember {
            ExoPlayerState()
        }

        LaunchedEffect(player, uiState.loopVideos, exoPlayerState.availableCommands) {
            if (playerReleased.get() ||
                !exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SET_REPEAT_MODE)
            ) {
                return@LaunchedEffect
            }

            player.repeatMode = if (uiState.loopVideos) {
                ExoPlayer.REPEAT_MODE_ONE
            } else {
                ExoPlayer.REPEAT_MODE_OFF
            }
        }

        val pagerState = rememberPagerState { uiState.items.size }
        val viewerScope = rememberCoroutineScope()
        var anchoredPhotoUuid by rememberSaveable(photoUuid) { mutableStateOf(photoUuid) }
        var pagerInitialized by rememberSaveable(photoUuid) { mutableStateOf(false) }

        val itemIndices = remember(uiState.items) {
            buildMap(uiState.items.size) {
                uiState.items.forEachIndexed { index, item ->
                    put(item.photo.uuid, index)
                }
            }
        }

        // The filmstrip follows the pager's live page while the user swipes.
        // Keep the media player tied to the settled page so a half-finished swipe
        // does not repeatedly prepare and replace video sources.
        val currentPageIndex by remember(itemIndices, anchoredPhotoUuid, pagerInitialized, pagerState.currentPage) {
            derivedStateOf {
                if (pagerInitialized) {
                    pagerState.currentPage
                } else {
                    itemIndices[anchoredPhotoUuid] ?: pagerState.currentPage
                }
            }
        }

        val settledPageIndex by remember(itemIndices, anchoredPhotoUuid, pagerInitialized, pagerState.settledPage) {
            derivedStateOf {
                if (pagerInitialized) {
                    pagerState.settledPage
                } else {
                    itemIndices[anchoredPhotoUuid] ?: pagerState.settledPage
                }
            }
        }

        val currentItem by remember(uiState.items, settledPageIndex) {
            derivedStateOf { uiState.items.getOrNull(settledPageIndex) }
        }

        val detailsSheetVisible =
            uiState.inputs.currentDialog == ImageViewerUiState.Dialog.DetailsSheet
        val sourceBounds = remember(photoUuid) { PhotoViewerTransitionBounds.get(photoUuid) }
        var viewerBounds by remember(photoUuid) { mutableStateOf<Rect?>(null) }
        val transitionProgress = remember(photoUuid) { Animatable(0f) }
        var dragOffsetY by remember(photoUuid) { mutableStateOf(0f) }
        var isDraggingViewer by remember(photoUuid) { mutableStateOf(false) }
        var dismissingViewer by remember(photoUuid) { mutableStateOf(false) }
        var entryTransitionCompleted by remember(photoUuid) { mutableStateOf(false) }
        var controlsReady by remember(photoUuid) { mutableStateOf(false) }

        val controlsVisible = uiState.inputs.showControls &&
            controlsReady &&
            !isDraggingViewer &&
            (!dismissingViewer || currentItem is ImageViewerItem.Image)
        val viewerUiState = remember(uiState, controlsVisible) {
            uiState.copy(inputs = uiState.inputs.copy(showControls = controlsVisible))
        }

        DisposableEffect(photoUuid) {
            onDispose { PhotoViewerTransitionBounds.clear(photoUuid) }
        }

        val closeViewer: (String) -> Unit = { source ->
            android.widget.Toast.makeText(
                context,
                "DBG: viewer close requested by $source",
                android.widget.Toast.LENGTH_LONG,
            ).show()
            if (!dismissingViewer) {
                dismissingViewer = true
                viewerScope.launch {
                    transitionProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                    )
                    PhotoViewerTransitionBounds.clear(photoUuid)
                    navigator.goBack()
                }
            }
        }
        val onBackFromViewer: () -> Unit = { closeViewer("controls back button") }

        BackHandler(enabled = uiState.inputs.currentDialog == null) {
            closeViewer("system BackHandler")
        }

        LaunchedEffect(viewerBounds, currentItem?.photo?.uuid) {
            if (
                viewerBounds != null &&
                currentItem?.photo?.uuid == photoUuid &&
                !dismissingViewer &&
                transitionProgress.value < 1f
            ) {
                transitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 270, easing = FastOutSlowInEasing),
                )
                entryTransitionCompleted = true
            }
        }

        // Keep the filmstrip and action controls out of the entry frame budget.
        LaunchedEffect(entryTransitionCompleted, photoUuid) {
            if (entryTransitionCompleted) {
                delay(300L)
                controlsReady = true
            }
        }

        val animatedDragOffsetY by animateFloatAsState(
            targetValue = dragOffsetY,
            animationSpec = if (isDraggingViewer) snap() else tween(
                durationMillis = 180,
                easing = FastOutSlowInEasing,
            ),
            label = "viewer-picker-drag-offset",
        )
        val viewerContentScale by animateFloatAsState(
            targetValue = if (detailsSheetVisible) 0.94f else 1f,
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f),
            label = "viewer-content-details-scale",
        )
        val isCurrentVideo = currentItem is ImageViewerItem.Video

        // Keep low-resolution thumbnails visible while the user is moving quickly.
        // Full-resolution decryption/decoding starts only after the selected page settles.
        var fullResolutionPhotoUuid by rememberSaveable(photoUuid) {
            mutableStateOf<String?>(null)
        }

        LaunchedEffect(currentItem?.photo?.uuid, entryTransitionCompleted) {
            fullResolutionPhotoUuid = null
            if (!entryTransitionCompleted) return@LaunchedEffect
            val targetUuid = currentItem?.photo?.uuid ?: return@LaunchedEffect
            // Keep the lightweight thumbnail visible throughout the source-to-viewer morph.
            delay(100L)
            fullResolutionPhotoUuid = targetUuid
        }

        LaunchedEffect(currentItem?.photo?.uuid, entryTransitionCompleted) {
            val item = currentItem
            if (!playerReleased.get()) player.pause()
            exoPlayerState.position = 0L
            exoPlayerState.duration = 0L

            if (!playerReleased.get() && entryTransitionCompleted && item is ImageViewerItem.Video) {
                // Prepare only after the viewer is open, never during the shared-element morph.
                delay(100L)
                if (playerReleased.get()) return@LaunchedEffect
                player.apply {
                    setMediaItem(item.mediaItem)
                    prepare()
                    playWhenReady = true
                }
            }
        }

        LaunchedEffect(uiState.items, anchoredPhotoUuid, itemIndices) {
            val targetIndex = itemIndices[anchoredPhotoUuid]
                ?: return@LaunchedEffect

            if (!pagerInitialized || pagerState.currentPage != targetIndex) {
                pagerState.scrollToPage(targetIndex)
            }

            pagerInitialized = true
        }

        LaunchedEffect(pagerState.settledPage, pagerInitialized) {
            if (!pagerInitialized) {
                return@LaunchedEffect
            }

            uiState.items.getOrNull(pagerState.settledPage)?.photo?.uuid?.let {
                anchoredPhotoUuid = it
            }
        }




        DisposableEffect(player) {
            val listener = object : Player.Listener {

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!playerReleased.get()) exoPlayerState.isPlaying = isPlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playerReleased.get()) return
                    exoPlayerState.duration = player.duration.coerceAtLeast(0L)
                    exoPlayerState.playbackState = playbackState

                    if (playbackState == Player.STATE_ENDED) {
                        handleUiEvent(ImageViewerUiEvent.UpdateShowControls(true))
                    }
                }

                override fun onEvents(player: Player, events: Player.Events) {
                    if (!playerReleased.get() && !exoPlayerState.isScrubbing) {
                        exoPlayerState.position = player.currentPosition
                    }
                }

                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    super.onAvailableCommandsChanged(availableCommands)
                    if (!playerReleased.get()) exoPlayerState.availableCommands = availableCommands
                }
            }

            player.addListener(listener)

            onDispose {
                if (playerReleased.compareAndSet(false, true)) {
                    runCatching { player.removeListener(listener) }
                    runCatching { player.release() }
                }
            }
        }

        // Stop playback when the app goes to the background.
        // Android 17 blocks background audio for apps without a while-in-use foreground service.
        val lifecycleOwner = LocalLifecycleOwner.current

        DisposableEffect(lifecycleOwner, player) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP && !playerReleased.get()) {
                    runCatching { player.pause() }
                }
            }

            lifecycleOwner.lifecycle.addObserver(observer)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        // Update state.position while playing
        LaunchedEffect(player, exoPlayerState.isScrubbing, exoPlayerState.isPlaying) {
            while (isActive && !playerReleased.get() &&
                !exoPlayerState.isScrubbing && exoPlayerState.isPlaying
            ) {
                val position = runCatching { player.currentPosition }.getOrNull() ?: break
                exoPlayerState.position = position
                delay(50L)
            }
        }

        // Apply mute state to player
        LaunchedEffect(player, uiState.muteVideoPlayer) {
            if (!playerReleased.get()) {
                if (uiState.muteVideoPlayer) {
                    player.mute()
                } else {
                    player.unmute()
                }
            }
        }

        LaunchedEffect(player, uiState.videoPlaybackSpeed, exoPlayerState.availableCommands) {
            if (playerReleased.get() ||
                !exoPlayerState.availableCommands.contains(COMMAND_SET_SPEED_AND_PITCH)
            ) {
                return@LaunchedEffect
            }

            if (uiState.videoPlaybackSpeed > 0f) {
                player.setPlaybackSpeed(uiState.videoPlaybackSpeed)
            }
        }

        // Auto hide controls after 5 seconds of playing
        LaunchedEffect(exoPlayerState.isPlaying, uiState.inputs) {
            if (exoPlayerState.isPlaying && uiState.inputs.showControls && uiState.inputs.currentDialog == null) {
                delay(5000)
                if (isActive) {
                    handleUiEvent(ImageViewerUiEvent.UpdateShowControls(false))
                }
            }
        }


        // Keep screen on while playing
        DisposableEffect(exoPlayerState.isPlaying) {
            if (exoPlayerState.isPlaying) {
                window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            onDispose {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    if (viewerBounds == null) viewerBounds = it.boundsInWindow()
                }
                .pointerInput(photoUuid, dismissingViewer) {
                    var gestureStarted = false
                    detectVerticalDragGestures(
                        onDragStart = {
                            gestureStarted = !dismissingViewer
                            if (gestureStarted) {
                                dragOffsetY = 0f
                                isDraggingViewer = true
                            }
                        },
                        onVerticalDrag = { change, dragAmount ->
                            if (gestureStarted && !dismissingViewer) {
                                change.consume()
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            }
                        },
                        onDragEnd = {
                            if (gestureStarted) {
                                isDraggingViewer = false
                                if (dragOffsetY > size.height * 0.12f) {
                                    closeViewer("vertical drag")
                                } else {
                                    dragOffsetY = 0f
                                }
                            }
                            gestureStarted = false
                        },
                        onDragCancel = {
                            if (gestureStarted && !dismissingViewer) {
                                isDraggingViewer = false
                                dragOffsetY = 0f
                            }
                            gestureStarted = false
                        },
                    )
                }
                .offset { IntOffset(0, animatedDragOffsetY.roundToInt()) }
                .then(
                    if (!isCurrentVideo && animatedDragOffsetY > 0f) {
                        Modifier.graphicsLayer {
                            val dragProgress = (animatedDragOffsetY / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val scale = 1f - dragProgress * 0.12f
                            scaleX = scale
                            scaleY = scale
                        }
                    } else {
                        Modifier
                    }
                ),
        ) {
            // Keep the black viewer backdrop on a graphics layer so morph frames
            // update layer properties instead of recomposing the complete viewer.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = transitionProgress.value * 0.96f
                    }
                    .background(Color.Black),
            )

            val root = viewerBounds
            val source = sourceBounds.takeIf { currentItem?.photo?.uuid == photoUuid }
            val rootWidthPx = root?.width?.coerceAtLeast(1f) ?: 1f
            val rootHeightPx = root?.height?.coerceAtLeast(1f) ?: 1f
            val sourceWidthScale = ((source?.width ?: rootWidthPx * 0.12f) / rootWidthPx).coerceIn(0.01f, 1f)
            val sourceHeightScale = ((source?.height ?: rootHeightPx * 0.12f) / rootHeightPx).coerceIn(0.01f, 1f)
            val sourceCenterX = source?.center?.x?.minus(root?.left ?: 0f) ?: rootWidthPx / 2f
            val sourceCenterY = source?.center?.y?.minus(root?.top ?: 0f) ?: rootHeightPx / 2f

            // Keep live media pages out of the morph graphics layer. Only the lightweight
            // thumbnail animates from the gallery tile; the pager is revealed underneath it.
            // TextureView video surfaces must not remain inside transformed Compose layers.
            Box(modifier = Modifier.fillMaxSize()) {
                if (!isCurrentVideo && (!entryTransitionCompleted || dismissingViewer)) {
                    currentItem?.let { item ->
                        Image(
                            painter = rememberEncryptedImagePainter(
                                data = EncryptedImageRequestData.Thumbnail(
                                    uuid = item.photo.uuid,
                                    type = item.photo.type,
                                ),
                                placeholder = android.R.color.black,
                            ),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                val morph = transitionProgress.value
                                val scaleXFromTile = sourceWidthScale + (1f - sourceWidthScale) * morph
                                val scaleYFromTile = sourceHeightScale + (1f - sourceHeightScale) * morph
                                scaleX = scaleXFromTile
                                scaleY = scaleYFromTile
                                translationX = (sourceCenterX - rootWidthPx / 2f) * (1f - morph)
                                translationY = (sourceCenterY - rootHeightPx / 2f) * (1f - morph)
                                shape = RoundedCornerShape((10f * (1f - morph)).dp)
                                clip = true
                                alpha = 1f - morph
                            },
                            contentScale = ContentScale.Crop,
                        )
                    }
                }

                val detailsScaleModifier = if (detailsSheetVisible && !isCurrentVideo) {
                    Modifier.graphicsLayer {
                        scaleX = viewerContentScale
                        scaleY = viewerContentScale
                    }
                } else {
                    Modifier
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .then(
                            if (!isCurrentVideo && (!entryTransitionCompleted || dismissingViewer)) {
                                // Keep the alpha layer only while the image morph is active.
                                // A persistent graphics layer around live Coil pages can detach
                                // or invalidate their rendered content after the transition.
                                Modifier.graphicsLayer { alpha = transitionProgress.value }
                            } else {
                                Modifier
                            }
                        )
                        .then(detailsScaleModifier),
                    key = { pageIndex -> uiState.items.getOrNull(pageIndex)?.photo?.uuid ?: pageIndex },
                    beyondViewportPageCount = 1,
                ) { pageIndex ->
                    val item = uiState.items.getOrNull(pageIndex) ?: return@HorizontalPager

                    Box {
                        when (item) {
                            is ImageViewerItem.Image -> ImageViewerImagePage(
                                item = item,
                                isCurrentItem = item.photo.uuid == fullResolutionPhotoUuid,
                                uiState = viewerUiState,
                                handleUiEvent = handleUiEvent,
                            )

                            is ImageViewerItem.Video -> ImageViewerVideoPage(
                                item = item,
                                isCurrentItem = item.photo.uuid == currentItem?.photo?.uuid,
                                exoPlayerState = exoPlayerState,
                                player = player,
                                uiState = viewerUiState,
                                handleUiEvent = handleUiEvent,
                            )
                        }
                    }
                }

                if (controlsReady && currentItem != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (!isCurrentVideo) {
                                    Modifier.graphicsLayer { alpha = transitionProgress.value }
                                } else {
                                    Modifier
                                }
                            )
                            .then(detailsScaleModifier),
                    ) {
                        ImageViewerControls(
                            showControls = controlsVisible,
                            currentItem = currentItem,
                            items = uiState.items,
                            currentPageIndex = currentPageIndex,
                            onSelectPage = { index ->
                                viewerScope.launch {
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            onScrubPage = { index ->
                                viewerScope.launch {
                                    pagerState.scrollToPage(index)
                                }
                            },
                            videoPosition = exoPlayerState.position,
                            videoDuration = exoPlayerState.duration,
                            onSeekVideo = player::seekTo,
                            handleUiEvent = handleUiEvent,
                            uiState = viewerUiState,
                            onBack = onBackFromViewer,
                        )
                    }
                }

            }

            currentItem?.let { item ->
                ImageDetailsSheet(
                    visible = detailsSheetVisible,
                    onDismissRequest = {
                        handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(null))
                    },
                    photo = item.photo,
                )
            }
        }

        // Keep native system bars stable. Tying them to the controls invokes Android's
        // slide-in/slide-out animation and changes the insets under the controls.
        StatusBarBackground(Color.Black)
        NavigationBarBackground(Color.Black)
        ImageViewerSystemBarsVisibility(visible = true)
    }
}

@PreviewLightDark
@Composable
private fun ControlsPreview() {
    AppTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Blue)
        ) {
            val previewItem = ImageViewerItem.Image(
                photo = Photo(
                    fileName = "Preview File aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                    importedAt = System.currentTimeMillis(),
                    type = PhotoType.JPEG,
                    size = 512L,
                    lastModified = null,
                )
            )
            ImageViewerControls(
                showControls = true,
                currentItem = previewItem,
                items = listOf(previewItem),
                currentPageIndex = 0,
                onSelectPage = {},
                uiState = ImageViewerUiState(),
                handleUiEvent = {},
                onBack = {},
            )
        }
    }
}