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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material3.Text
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.LocalPhotokGlassBackdrop
import io.github.itshedimisawi.vitro.glassBackdrop
import io.github.itshedimisawi.vitro.glassEffectContainer
import androidx.compose.foundation.layout.padding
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
import dev.leonlatsch.photok.model.database.entity.internalFileName
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import coil.compose.AsyncImagePainter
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

        // Photos sample the pager. Videos attach the backdrop to their TextureView only,
        // keeping every floating control outside the backdrop source.
        val viewerGlassBackdrop = LocalPhotokGlassBackdrop.current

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

        // Keep one ExoPlayer for the lifetime of the viewer, not one per settled page.
        // Filmstrip scrubbing can cross many videos in a single gesture. Re-keying this
        // player by currentItem UUID still constructed and released an ExoPlayer for every
        // intermediate video even though PR #87 correctly deferred setMediaItem/prepare().
        // That lifecycle churn can race player callbacks and native decoder teardown.
        val hasVideoItems = remember(uiState.items) {
            uiState.items.any { it is ImageViewerItem.Video }
        }
        val player = remember(hasVideoItems) {
            if (hasVideoItems) {
                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(viewModel.mediaSourceFactory)
                    .build()
            } else {
                null
            }
        }
        val playerReleased = remember(player) { AtomicBoolean(player == null) }

        val exoPlayerState = remember {
            ExoPlayerState()
        }

        LaunchedEffect(player, uiState.loopVideos, exoPlayerState.availableCommands) {
            if (playerReleased.get() ||
                !exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SET_REPEAT_MODE)
            ) {
                return@LaunchedEffect
            }

            player?.repeatMode = if (uiState.loopVideos) {
                ExoPlayer.REPEAT_MODE_ONE
            } else {
                ExoPlayer.REPEAT_MODE_OFF
            }
        }

        val detailsSheetVisible =
            uiState.inputs.currentDialog == ImageViewerUiState.Dialog.DetailsSheet
        val sourceBounds = remember(photoUuid) { PhotoViewerTransitionBounds.get(photoUuid) }
        // Snapshot the exact decoded, uncropped thumbnail already rendered by the tapped grid cell.
        val sourceThumbnailBitmap = remember(photoUuid) {
            PhotoViewerTransitionBounds.getThumbnail(photoUuid)
        }
        val heroPhoto = remember(uiState.items, photoUuid) {
            uiState.items.firstOrNull { it.photo.uuid == photoUuid }?.photo
        }
        val heroSizeResolver = rememberEncryptedImageSizeResolver()
        val heroThumbnailPainter = if (
            heroPhoto != null && !heroPhoto.type.isVideo && sourceThumbnailBitmap == null
        ) {
            rememberEncryptedImagePainter(
                data = EncryptedImageRequestData.Thumbnail(
                    uuid = heroPhoto.uuid,
                    type = heroPhoto.type,
                    priority = EncryptedImageLoadPriority.IMMEDIATE,
                ),
                placeholder = android.R.color.black,
                sizeResolver = heroSizeResolver,
                priority = EncryptedImageLoadPriority.IMMEDIATE,
            )
        } else {
            null
        }
        // Decode the selected original only after the entry morph has completed.
        var fullResolutionPhotoUuid by rememberSaveable(photoUuid) {
            mutableStateOf<String?>(null)
        }

        // Do not decrypt/decode the full-resolution original during the hero morph. The
        // thumbnail owns the entire transition; full-resolution loading starts after it settles.
        val heroFullResolutionPainter = if (
            heroPhoto != null && !heroPhoto.type.isVideo && fullResolutionPhotoUuid == photoUuid
        ) {
            rememberEncryptedImagePainter(
                data = EncryptedImageRequestData.VaultFile(
                    internalFileName = heroPhoto.internalFileName,
                    mimeType = heroPhoto.type.mimeType,
                    playAnimation = true,
                    priority = EncryptedImageLoadPriority.IMMEDIATE,
                ),
                placeholder = android.R.color.transparent,
                sizeResolver = heroSizeResolver,
                priority = EncryptedImageLoadPriority.IMMEDIATE,
            )
        } else {
            null
        }
        val heroThumbnailReady = sourceThumbnailBitmap != null ||
            heroThumbnailPainter?.state is AsyncImagePainter.State.Success
        var heroThumbnailPresented by remember(photoUuid) { mutableStateOf(false) }
        LaunchedEffect(heroThumbnailReady) {
            if (heroThumbnailReady && !heroThumbnailPresented) {
                // Guarantee the source thumbnail gets one frame in the very same Image node
                // before a cached/fast original painter is allowed to replace it.
                withFrameNanos { }
                heroThumbnailPresented = true
            }
        }
        val heroAspectRatio = sourceThumbnailBitmap?.let {
            it.width.toFloat() / it.height.coerceAtLeast(1)
        } ?: heroThumbnailPainter?.intrinsicSize?.let { intrinsic ->
            if (intrinsic.width > 0f && intrinsic.height > 0f) {
                intrinsic.width / intrinsic.height
            } else {
                null
            }
        } ?: 1f

        var viewerBounds by remember(photoUuid) { mutableStateOf<Rect?>(null) }
        val transitionProgress = remember(photoUuid) { Animatable(0f) }
        val morphClipPath = remember(photoUuid) { androidx.compose.ui.graphics.Path() }
        var dragOffsetY by remember(photoUuid) { mutableStateOf(0f) }
        var isDraggingViewer by remember(photoUuid) { mutableStateOf(false) }
        var dismissingViewer by remember(photoUuid) { mutableStateOf(false) }
        var entryTransitionCompleted by remember(photoUuid) { mutableStateOf(false) }
        var controlsReady by remember(photoUuid) { mutableStateOf(false) }
        var isFilmstripInteractionActive by remember(photoUuid) { mutableStateOf(false) }
        var swipeControlsTemporarilyHidden by remember(photoUuid) { mutableStateOf(false) }
        var swipeControlRestoreToken by remember(photoUuid) { mutableStateOf(0) }
        // The filmstrip drives the pager too, but that navigation must not be mistaken
        // for a swipe on the media surface (which intentionally hides viewer controls).
        var filmstripNavigationTargetUuid by remember(photoUuid) { mutableStateOf<String?>(null) }
        var isVideoScrubberInteractionActive by remember(currentItem?.photo?.uuid) {
            mutableStateOf(false)
        }
        var isVideoScrubberExpanded by remember(currentItem?.photo?.uuid) {
            mutableStateOf(false)
        }
        var isVideoFastForwarding by remember(currentItem?.photo?.uuid) {
            mutableStateOf(false)
        }

        LaunchedEffect(isVideoScrubberInteractionActive, isVideoScrubberExpanded) {
            if (!isVideoScrubberInteractionActive && isVideoScrubberExpanded) {
                isVideoScrubberExpanded = false
            }
        }

        // A media-surface swipe hides controls only temporarily. Re-keying this effect
        // after another settled swipe restarts the 400ms restore window.
        LaunchedEffect(swipeControlRestoreToken) {
            if (swipeControlRestoreToken > 0) {
                delay(400L)
                swipeControlsTemporarilyHidden = false
            }
        }

        val controlsVisible = uiState.inputs.showControls &&
            !swipeControlsTemporarilyHidden &&
            controlsReady &&
            !pagerState.isScrollInProgress &&
            !isFilmstripInteractionActive &&
            !isVideoFastForwarding &&
            !isDraggingViewer &&
            !dismissingViewer

        // Sampling the full-screen glass backdrop during the hero morph adds an extra
        // render pass to every animation frame. Enable it only after the morph settles.
        val viewerGlassSource = if (
            GLASS_ENABLED &&
            viewerGlassBackdrop != null &&
            currentItem !is ImageViewerItem.Video &&
            entryTransitionCompleted &&
            !pagerState.isScrollInProgress
        ) {
            Modifier.glassBackdrop(viewerGlassBackdrop)
        } else {
            Modifier
        }

        var previousSettledPhotoUuid by remember(photoUuid) { mutableStateOf<String?>(null) }
        LaunchedEffect(currentItem?.photo?.uuid, pagerInitialized) {
            val currentUuid = currentItem?.photo?.uuid ?: return@LaunchedEffect
            if (!pagerInitialized) return@LaunchedEffect
            val previousUuid = previousSettledPhotoUuid
            val wasSelectedFromFilmstrip = filmstripNavigationTargetUuid == currentUuid
            if (wasSelectedFromFilmstrip) {
                filmstripNavigationTargetUuid = null
            }
            if (
                previousUuid != null &&
                previousUuid != currentUuid &&
                !wasSelectedFromFilmstrip &&
                !isFilmstripInteractionActive
            ) {
                // Keep the persisted user toggle untouched: only the swipe presentation
                // is temporary, so manual hide/show and zoom rules retain precedence.
                swipeControlsTemporarilyHidden = true
                swipeControlRestoreToken += 1
            }
            previousSettledPhotoUuid = currentUuid
        }
        val viewerUiState = remember(uiState, controlsVisible) {
            uiState.copy(inputs = uiState.inputs.copy(showControls = controlsVisible))
        }

        DisposableEffect(photoUuid) {
            onDispose { PhotoViewerTransitionBounds.clear(photoUuid) }
        }

        val onBackFromViewer: () -> Unit = {
            if (!dismissingViewer) {
                // A page reached by swiping no longer belongs to the tapped grid cell.
                // Only run the reverse hero morph while the originally tapped photo is current.
                if (currentItem?.photo?.uuid != photoUuid || sourceBounds == null) {
                    navigator.goBack()
                } else {
                    dismissingViewer = true
                    viewerScope.launch {
                        transitionProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
                        )
                        PhotoViewerTransitionBounds.clear(photoUuid)
                        navigator.goBack()
                    }
                }
            }
        }

        // Show the delete result briefly, then close the viewer if its last item was removed.
        LaunchedEffect(uiState.deleteMessage) {
            val message = uiState.deleteMessage ?: return@LaunchedEffect
            delay(1_000L)
            handleUiEvent(ImageViewerUiEvent.ClearDeleteMessage)
            if (message == "deleted" && viewModel.uiState.value.items.isEmpty()) {
                onBackFromViewer()
            }
        }

        // Safety net: if the screen is still here shortly after a close request,
        // reset the flag so the viewer can never stay stuck in a "dismissing" state.
        LaunchedEffect(dismissingViewer) {
            if (dismissingViewer) {
                delay(1200L)
                dismissingViewer = false
                transitionProgress.snapTo(1f)
            }
        }

        BackHandler(enabled = uiState.inputs.currentDialog == null) {
            onBackFromViewer()
        }

        // Entry morph: tile -> full screen with a critically damped spring (no overshoot).
        // Controls become ready only after the morph and photo glass backdrop are settled.
        LaunchedEffect(
            viewerBounds,
            currentItem?.photo?.uuid,
            sourceThumbnailBitmap,
            heroThumbnailPainter?.state,
            pagerInitialized,
        ) {
            val initialMorphImageReady = if (currentItem is ImageViewerItem.Image) {
                heroThumbnailReady
            } else {
                sourceThumbnailBitmap != null || currentItem?.photo?.uuid == photoUuid
            }
            if (
                viewerBounds != null &&
                pagerInitialized &&
                initialMorphImageReady &&
                !dismissingViewer &&
                !entryTransitionCompleted &&
                transitionProgress.value < 1f
            ) {
                // Keep controls out of composition until the hero morph has fully
                // settled. The photo glass backdrop is attached only after this point;
                // rendering controls at 80% lets Vitro initialize them without a source.
                transitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 1f, stiffness = 620f),
                )
                entryTransitionCompleted = true
            }
        }

        // Safety net: the viewer can never stay invisible if the morph could not start.
        LaunchedEffect(photoUuid) {
            delay(1000L)
            if (!entryTransitionCompleted) {
                transitionProgress.snapTo(1f)
                entryTransitionCompleted = true
            }
        }

        LaunchedEffect(entryTransitionCompleted, photoUuid, currentItem?.photo?.uuid) {
            if (entryTransitionCompleted && !controlsReady) {
                // Attach the media backdrop first and let it produce a frame before glass
                // consumers (viewer controls) are composed. This avoids the initial white
                // fallback frame when the entry morph completes.
                if (currentItem !is ImageViewerItem.Video && GLASS_ENABLED && viewerGlassBackdrop != null) {
                    withFrameNanos { }
                }
                withFrameNanos { }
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
        val morphEligible = !isCurrentVideo || MORPH_FOR_VIDEOS
        val photoHeroCandidate = currentItem
        val photoHeroSurfaceActive =
            pagerInitialized &&
                photoHeroCandidate is ImageViewerItem.Image &&
                photoHeroCandidate.photo.uuid == photoUuid &&
                sourceBounds != null &&
                heroThumbnailReady &&
                heroAspectRatio > 0f

        LaunchedEffect(currentItem?.photo?.uuid, entryTransitionCompleted) {
            fullResolutionPhotoUuid = null
            if (!entryTransitionCompleted) return@LaunchedEffect
            fullResolutionPhotoUuid = currentItem?.photo?.uuid
        }

        // Filmstrip scrubbing can move across many pager items in a single gesture.
        // Do not churn ExoPlayer decoders by preparing every intermediate video; the
        // final settled item is prepared once the user's drag has ended.
        LaunchedEffect(player, isFilmstripInteractionActive) {
            if (isFilmstripInteractionActive && !playerReleased.get()) {
                runCatching { player?.pause() }
            }
        }

        LaunchedEffect(player, currentItem?.photo?.uuid, entryTransitionCompleted, isFilmstripInteractionActive) {
            if (isFilmstripInteractionActive) return@LaunchedEffect

            val item = currentItem
            if (!playerReleased.get()) player?.pause()
            exoPlayerState.position = 0L
            exoPlayerState.duration = 0L
            exoPlayerState.isPlaying = false

            if (player != null && !playerReleased.get() && entryTransitionCompleted && item is ImageViewerItem.Video) {
                // Prepare only after the viewer is open and pager navigation has settled.
                delay(100L)
                if (playerReleased.get() || isFilmstripInteractionActive) return@LaunchedEffect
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
            val activePlayer = player
            if (activePlayer == null) {
                onDispose {}
            } else {
            val listener = object : Player.Listener {

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!playerReleased.get()) exoPlayerState.isPlaying = isPlaying
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playerReleased.get()) return
                    exoPlayerState.duration = activePlayer.duration.coerceAtLeast(0L)
                    exoPlayerState.playbackState = playbackState

                    if (playbackState == Player.STATE_ENDED) {
                        handleUiEvent(ImageViewerUiEvent.UpdateShowControls(true))
                    }
                }

                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    super.onAvailableCommandsChanged(availableCommands)
                    if (!playerReleased.get()) exoPlayerState.availableCommands = availableCommands
                }
            }

            activePlayer.addListener(listener)

            onDispose {
                if (playerReleased.compareAndSet(false, true)) {
                    runCatching { activePlayer.removeListener(listener) }
                    runCatching { activePlayer.release() }
                }
            }
            }
        }

        // Stop playback when the app goes to the background.
        // Android 17 blocks background audio for apps without a while-in-use foreground service.
        val lifecycleOwner = LocalLifecycleOwner.current

        DisposableEffect(lifecycleOwner, player) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP && !playerReleased.get()) {
                    runCatching { player?.pause() }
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
                val position = runCatching { player?.currentPosition }.getOrNull() ?: break
                exoPlayerState.position = position
                delay(100L)
            }
        }

        // Apply mute state to player
        LaunchedEffect(player, uiState.muteVideoPlayer) {
            if (!playerReleased.get()) {
                if (uiState.muteVideoPlayer) {
                    player?.mute()
                } else {
                    player?.unmute()
                }
            }
        }

        LaunchedEffect(player, uiState.videoPlaybackSpeed, exoPlayerState.availableCommands) {
            if (playerReleased.get() ||
                !exoPlayerState.availableCommands.contains(COMMAND_SET_SPEED_AND_PITCH)
            ) {
                return@LaunchedEffect
            }

            val activePlaybackSpeed = ViewerPlaybackSpeedOptions.firstOrNull {
                it == uiState.videoPlaybackSpeed
            } ?: 1f
            player?.setPlaybackSpeed(activePlaybackSpeed)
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
                .then(
                    if (GLASS_ENABLED && currentItem is ImageViewerItem.Video) {
                        Modifier.glassEffectContainer(spacing = 8.dp)
                    } else {
                        Modifier
                    }
                )
                .then(heroSizeResolver)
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
                                    onBackFromViewer()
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
            val root = viewerBounds
            val source = sourceBounds
            val rootWidthPx = root?.width?.coerceAtLeast(1f) ?: 1f
            val rootHeightPx = root?.height?.coerceAtLeast(1f) ?: 1f
            val sourceWidthScale = ((source?.width ?: rootWidthPx * 0.12f) / rootWidthPx).coerceIn(0.01f, 1f)
            val sourceHeightScale = ((source?.height ?: rootHeightPx * 0.12f) / rootHeightPx).coerceIn(0.01f, 1f)
            val sourceCenterX = source?.center?.x?.minus(root?.left ?: 0f) ?: rootWidthPx / 2f
            val sourceCenterY = source?.center?.y?.minus(root?.top ?: 0f) ?: rootHeightPx / 2f

            Box(modifier = Modifier.fillMaxSize()) {
                if (
                    morphEligible &&
                    currentItem is ImageViewerItem.Video &&
                    (!entryTransitionCompleted || dismissingViewer)
                ) {
                    // The existing video transition remains isolated from the photo hero.
                    val morphThumbnailModifier = Modifier
                        .wrapContentSize(Alignment.Center, unbounded = true)
                        .size(with(LocalDensity.current) { maxOf(rootWidthPx, rootHeightPx).toDp() })
                        .graphicsLayer {
                            val p = transitionProgress.value.coerceIn(0f, 1f)
                            val side = maxOf(rootWidthPx, rootHeightPx)
                            val s0 = maxOf(sourceWidthScale * rootWidthPx, sourceHeightScale * rootHeightPx) / side
                            val s = s0 + (1f - s0) * p
                            scaleX = s
                            scaleY = s
                            translationX = (sourceCenterX - rootWidthPx / 2f) * (1f - p)
                            translationY = (sourceCenterY - rootHeightPx / 2f) * (1f - p)
                            alpha = 1f - morphPagerAlpha(p)
                        }
                        .drawWithContent {
                            val p = transitionProgress.value.coerceIn(0f, 1f)
                            val side = maxOf(rootWidthPx, rootHeightPx)
                            val s0 = maxOf(sourceWidthScale * rootWidthPx, sourceHeightScale * rootHeightPx) / side
                            val s = s0 + (1f - s0) * p
                            val tileW = sourceWidthScale * rootWidthPx
                            val tileH = sourceHeightScale * rootHeightPx
                            val winW = (tileW + (rootWidthPx - tileW) * p) / s
                            val winH = (tileH + (rootHeightPx - tileH) * p) / s
                            val radius = 10.dp.toPx() * (1f - p) / s
                            val left = (size.width - winW) / 2f
                            val top = (size.height - winH) / 2f
                            morphClipPath.reset()
                            morphClipPath.addRoundRect(
                                RoundRect(
                                    left = left,
                                    top = top,
                                    right = left + winW,
                                    bottom = top + winH,
                                    radiusX = radius,
                                    radiusY = radius,
                                )
                            )
                            clipPath(morphClipPath) { this@drawWithContent.drawContent() }
                        }

                    if (sourceThumbnailBitmap != null) {
                        Image(
                            bitmap = sourceThumbnailBitmap,
                            contentDescription = null,
                            modifier = morphThumbnailModifier,
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        currentItem?.takeIf { it.photo.uuid == photoUuid }?.let { item ->
                            Image(
                                painter = rememberEncryptedImagePainter(
                                    data = EncryptedImageRequestData.Thumbnail(
                                        uuid = item.photo.uuid,
                                        type = item.photo.type,
                                        priority = EncryptedImageLoadPriority.IMMEDIATE,
                                    ),
                                    placeholder = android.R.color.black,
                                    priority = EncryptedImageLoadPriority.IMMEDIATE,
                                ),
                                contentDescription = null,
                                modifier = morphThumbnailModifier,
                                contentScale = ContentScale.Crop,
                            )
                        }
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

                // GLASS SOURCE: black backdrop + media pager only (controls are NOT inside).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(viewerGlassSource),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = transitionProgress.value.coerceIn(0f, 1f) }
                            .background(Color.Black),
                    )

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .then(
                                if (isCurrentVideo && morphEligible && (!entryTransitionCompleted || dismissingViewer)) {
                                    // Temporary layer, only for the existing video morph.
                                    Modifier.graphicsLayer {
                                        alpha = morphPagerAlpha(transitionProgress.value)
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .then(detailsScaleModifier),
                        key = { pageIndex -> uiState.items.getOrNull(pageIndex)?.photo?.uuid ?: pageIndex },
                        // Keep adjacent pages composed; only the settled page receives the shared player.
                        beyondViewportPageCount = 1,
                    ) { pageIndex ->
                        val item = uiState.items.getOrNull(pageIndex) ?: return@HorizontalPager

                        Box {
                            when (item) {
                                is ImageViewerItem.Image -> ImageViewerImagePage(
                                    item = item,
                                    isCurrentItem = item.photo.uuid == currentItem?.photo?.uuid,
                                    showFullResolution = item.photo.uuid == fullResolutionPhotoUuid,
                                    uiState = viewerUiState,
                                    sharedThumbnail = sourceThumbnailBitmap.takeIf {
                                        item.photo.uuid == photoUuid
                                    },
                                    sharedThumbnailPainter = heroThumbnailPainter.takeIf {
                                        item.photo.uuid == photoUuid
                                    },
                                    sharedFullResolutionPainter = heroFullResolutionPainter.takeIf {
                                        item.photo.uuid == photoUuid
                                    },
                                    allowFullResolution = item.photo.uuid != photoUuid || heroThumbnailPresented,
                                    heroTransition = if (
                                        photoHeroSurfaceActive &&
                                        item.photo.uuid == photoUuid &&
                                        root != null &&
                                        source != null
                                    ) {
                                        val progress = transitionProgress.value.coerceIn(0f, 1f)
                                        val startRect = Rect(
                                            left = source.left - root.left,
                                            top = source.top - root.top,
                                            right = source.right - root.left,
                                            bottom = source.bottom - root.top,
                                        )
                                        val targetRect = fitImageRect(
                                            width = rootWidthPx,
                                            height = rootHeightPx,
                                            aspectRatio = heroAspectRatio,
                                        )
                                        PhotoHeroTransition(
                                            startRect = startRect,
                                            targetRect = targetRect,
                                            progress = progress,
                                            cornerRadius = with(LocalDensity.current) {
                                                (12.dp.toPx() * (1f - progress)).coerceAtLeast(0f).toDp()
                                            },
                                        )
                                    } else {
                                        null
                                    },
                                    handleUiEvent = handleUiEvent,
                                )

                                is ImageViewerItem.Video -> ImageViewerVideoPage(
                                    item = item,
                                    isCurrentItem = item.photo.uuid == currentItem?.photo?.uuid,
                                    exoPlayerState = exoPlayerState,
                                    // During filmstrip navigation show the encrypted thumbnail
                                    // instead of attaching a stale player surface to an
                                    // intermediate video page.
                                    player = player.takeUnless { isFilmstripInteractionActive },
                                    uiState = viewerUiState,
                                    handleUiEvent = handleUiEvent,
                                    isScrubberExpanded = isVideoScrubberExpanded,
                                    onScrubberInteractionStart = {
                                        isVideoScrubberExpanded = true
                                        isVideoScrubberInteractionActive = true
                                    },
                                    onScrubberInteractionEnd = {
                                        isVideoScrubberInteractionActive = false
                                    },
                                    onFastForwardingChange = { isVideoFastForwarding = it },
                                )
                            }
                        }
                    }
                }

                if (currentItem != null) {
                    // Fade the entire controls layer, including Vitro's glass-effect
                    // container. Child-only fades leave the container's first fallback
                    // frame exposed as a brief white flash.
                    AnimatedVisibility(
                        visible = controlsReady,
                        enter = fadeIn(
                            animationSpec = tween(
                                durationMillis = 420,
                                easing = FastOutSlowInEasing,
                            ),
                        ),
                        exit = ExitTransition.None,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(detailsScaleModifier),
                        ) {
                            ImageViewerControls(
                                showControls = controlsVisible,
                                currentItem = currentItem,
                                items = uiState.items,
                                currentPageIndex = pagerState.currentPage,
                                onSelectPage = { index ->
                                    viewerScope.launch {
                                        val targetUuid = uiState.items.getOrNull(index)?.photo?.uuid
                                        filmstripNavigationTargetUuid = targetUuid
                                        // A thumbnail tap is a filmstrip interaction too: keep the
                                        // strip mounted while the pager animates, without treating
                                        // the tap as a media-surface swipe or hiding it permanently.
                                        isFilmstripInteractionActive = true
                                        try {
                                            pagerState.animateScrollToPage(index)
                                        } finally {
                                            isFilmstripInteractionActive = false
                                            if (filmstripNavigationTargetUuid == targetUuid &&
                                                pagerState.settledPage != index
                                            ) {
                                                filmstripNavigationTargetUuid = null
                                            }
                                        }
                                    }
                                },
                                onScrubPage = { index ->
                                    val targetUuid = uiState.items.getOrNull(index)?.photo?.uuid
                                    filmstripNavigationTargetUuid = targetUuid
                                    try {
                                        // Live scrubbing can report many indices per second.
                                        // Jump to each selected page instead of stacking/cancelling
                                        // pager animations, which can leave adjacent media in view.
                                        pagerState.scrollToPage(index)
                                    } finally {
                                        // A cancelled gesture must not leave a stale exemption
                                        // that could suppress the next genuine media-swipe hide.
                                        if (filmstripNavigationTargetUuid == targetUuid &&
                                            pagerState.settledPage != index
                                        ) {
                                            filmstripNavigationTargetUuid = null
                                        }
                                    }
                                },
                                videoPosition = { exoPlayerState.position },
                                videoDuration = exoPlayerState.duration,
                                isVideoScrubberExpanded = isVideoScrubberExpanded,
                                keepFilmstripVisible = isFilmstripInteractionActive,
                                onFilmstripInteractionChange = { active ->
                                    isFilmstripInteractionActive = active
                                },
                                handleUiEvent = handleUiEvent,
                                uiState = viewerUiState,
                                onBack = onBackFromViewer,
                                onDelete = { item ->
                                    // Stop and detach the decoder before its encrypted source file is removed.
                                    if (item is ImageViewerItem.Video && player != null && !playerReleased.get()) {
                                        runCatching {
                                            player.pause()
                                            player.stop()
                                            player.clearMediaItems()
                                        }
                                    }
                                    handleUiEvent(ImageViewerUiEvent.ConfirmDelete(item))
                                },
                                )
                            }
                    }
                }

                AnimatedVisibility(
                    visible = uiState.deleteMessage != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 38.dp),
                ) {
                    GlassPopupSurface(
                        shape = RoundedCornerShape(50.dp),
                        interactive = false,
                    ) {
                        Text(
                            text = uiState.deleteMessage.orEmpty(),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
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

// Set to false if a video ever renders black right after the open animation.
private const val MORPH_FOR_VIDEOS = true

// The real media page fades in over the last 20% of the morph (and out over the first 20% on close).
private fun morphPagerAlpha(progress: Float): Float = ((progress - 0.8f) / 0.2f).coerceIn(0f, 1f)

private fun lerpRect(start: Rect, end: Rect, fraction: Float): Rect {
    val progress = fraction.coerceIn(0f, 1f)
    return Rect(
        left = start.left + (end.left - start.left) * progress,
        top = start.top + (end.top - start.top) * progress,
        right = start.right + (end.right - start.right) * progress,
        bottom = start.bottom + (end.bottom - start.bottom) * progress,
    )
}

private fun fitImageRect(width: Float, height: Float, aspectRatio: Float): Rect {
    val ratio = aspectRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
    val containerRatio = width / height.coerceAtLeast(1f)
    val targetWidth: Float
    val targetHeight: Float
    if (containerRatio > ratio) {
        targetHeight = height
        targetWidth = height * ratio
    } else {
        targetWidth = width
        targetHeight = width / ratio
    }
    val left = (width - targetWidth) / 2f
    val top = (height - targetHeight) / 2f
    return Rect(left, top, left + targetWidth, top + targetHeight)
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