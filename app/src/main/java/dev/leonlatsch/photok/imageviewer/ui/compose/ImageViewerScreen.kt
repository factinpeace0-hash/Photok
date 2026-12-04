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
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerSystemBarsVisibility
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiEvent
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiState
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerViewModel
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.database.entity.PhotoType
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.ui.findWindow
import dev.leonlatsch.photok.ui.systembars.NavigationBarBackground
import dev.leonlatsch.photok.ui.systembars.StatusBarBackground
import dev.leonlatsch.photok.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
        val handleUiEvent = viewModel::handleUiEvent

        val context = LocalContext.current

        val player = remember {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(viewModel.mediaSourceFactory)
                .build()
        }

        val exoPlayerState = remember {
            ExoPlayerState()
        }

        LaunchedEffect(player, uiState.loopVideos, exoPlayerState.availableCommands) {
            if (!exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SET_REPEAT_MODE)) {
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
        var viewerEntered by remember(photoUuid) { mutableStateOf(false) }
        LaunchedEffect(photoUuid) {
            delay(16L)
            viewerEntered = true
        }
        val viewerEnterScale by animateFloatAsState(
            targetValue = if (viewerEntered) 1f else 0.965f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            label = "viewer-enter-scale",
        )
        val viewerEnterAlpha by animateFloatAsState(
            targetValue = if (viewerEntered) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
            label = "viewer-enter-alpha",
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

        LaunchedEffect(currentItem?.photo?.uuid) {
            fullResolutionPhotoUuid = null
            val targetUuid = currentItem?.photo?.uuid ?: return@LaunchedEffect
            delay(100L)
            fullResolutionPhotoUuid = targetUuid
        }

        LaunchedEffect(currentItem?.photo?.uuid) {
            val item = currentItem
            player.pause()
            exoPlayerState.position = 0L
            exoPlayerState.duration = 0L

            if (item is ImageViewerItem.Video) {
                // Avoid preparing a new encrypted video source for every thumbnail
                // crossed during a fast filmstrip scrub.
                delay(100L)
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
                    exoPlayerState.isPlaying = isPlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    exoPlayerState.duration = player.duration.coerceAtLeast(0L)
                    exoPlayerState.playbackState = playbackState

                    if (playbackState == Player.STATE_ENDED) {
                        handleUiEvent(ImageViewerUiEvent.UpdateShowControls(true))
                    }
                }

                override fun onEvents(player: Player, events: Player.Events) {
                    if (!exoPlayerState.isScrubbing) {
                        exoPlayerState.position = player.currentPosition
                    }
                }

                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    super.onAvailableCommandsChanged(availableCommands)
                    exoPlayerState.availableCommands = availableCommands
                }
            }

            player.addListener(listener)

            onDispose {
                player.removeListener(listener)
                player.release()
            }
        }

        // Stop playback when the app goes to the background.
        // Android 17 blocks background audio for apps without a while-in-use foreground service.
        val lifecycleOwner = LocalLifecycleOwner.current

        DisposableEffect(lifecycleOwner, player) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    player.pause()
                }
            }

            lifecycleOwner.lifecycle.addObserver(observer)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        // Update state.position while playing
        LaunchedEffect(player, exoPlayerState.isScrubbing, exoPlayerState.isPlaying) {
            while (isActive && !exoPlayerState.isScrubbing && exoPlayerState.isPlaying) {
                exoPlayerState.position = player.currentPosition
                delay(50L)
            }
        }

        // Apply mute state to player
        LaunchedEffect(player, uiState.muteVideoPlayer) {
            if (uiState.muteVideoPlayer) {
                player.mute()
            } else {
                player.unmute()
            }
        }

        LaunchedEffect(player, uiState.videoPlaybackSpeed, exoPlayerState.availableCommands) {
            if (!exoPlayerState.availableCommands.contains(COMMAND_SET_SPEED_AND_PITCH)) {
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

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isCurrentVideo) {
                            Modifier
                        } else {
                            Modifier.graphicsLayer {
                                scaleX = viewerContentScale * viewerEnterScale
                                scaleY = viewerContentScale * viewerEnterScale
                                alpha = viewerEnterAlpha
                                shape = RoundedCornerShape(28.dp)
                                clip = detailsSheetVisible
                            }
                        }
                    ),
            ) {
                HorizontalPager(
                    state = pagerState,
                    key = { pageIndex -> uiState.items.getOrNull(pageIndex)?.photo?.uuid ?: pageIndex },
                    beyondViewportPageCount = 1,
                ) { pageIndex ->
                    val item = uiState.items[pageIndex]

                    Box {
                        when (item) {
                            is ImageViewerItem.Image -> ImageViewerImagePage(
                                item = item,
                                isCurrentItem = item.photo.uuid == fullResolutionPhotoUuid,
                                uiState = uiState,
                                handleUiEvent = handleUiEvent,
                            )

                            is ImageViewerItem.Video -> ImageViewerVideoPage(
                                item = item,
                                isCurrentItem = item.photo.uuid == currentItem?.photo?.uuid,
                                exoPlayerState = exoPlayerState,
                                player = player,
                                uiState = uiState,
                                handleUiEvent = handleUiEvent,
                            )
                        }
                    }
                }

                ImageViewerControls(
                    showControls = uiState.inputs.showControls,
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
                    uiState = uiState,
                    onBack = navigator::goBack,
                )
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

        StatusBarBackground(Color.Black)
        NavigationBarBackground(Color.Black)
        ImageViewerSystemBarsVisibility(visible = uiState.inputs.showControls)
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