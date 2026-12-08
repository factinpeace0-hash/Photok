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

@file:OptIn(ExperimentalLayoutApi::class)

package dev.leonlatsch.photok.imageviewer.ui.compose

import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil.compose.AsyncImagePainter
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiEvent
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiState
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.ui.theme.Dimens
import me.saket.telephoto.zoomable.EnabledZoomGestures
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.zoomable
import java.util.Locale
import kotlin.random.Random
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal data class PhotoHeroTransition(
    val startRect: Rect,
    val targetRect: Rect,
    val progress: Float,
    val cornerRadius: Dp,
)

@Composable
fun BoxScope.ImageViewerImagePage(
    item: ImageViewerItem.Image,
    isCurrentItem: Boolean,
    showFullResolution: Boolean,
    uiState: ImageViewerUiState,
    sharedThumbnail: ImageBitmap? = null,
    sharedThumbnailPainter: AsyncImagePainter? = null,
    sharedFullResolutionPainter: AsyncImagePainter? = null,
    allowFullResolution: Boolean = true,
    heroTransition: PhotoHeroTransition? = null,
    handleUiEvent: (ImageViewerUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val photo = item.photo

    val requestData = remember(photo) {
        EncryptedImageRequestData.VaultFile(
            internalFileName = photo.internalFileName,
            mimeType = photo.type.mimeType,
            playAnimation = true,
        )
    }

    val thumbnailRequestData = remember(photo) {
        EncryptedImageRequestData.Thumbnail(
            uuid = photo.uuid,
            type = photo.type,
        )
    }

    val sizeResolver = rememberEncryptedImageSizeResolver()

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(sizeResolver)
            .zoomable(
                onClick = {
                    handleUiEvent(
                        ImageViewerUiEvent.ToggleShowControls
                    )
                },
                state = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 4f)),
                gestures = EnabledZoomGestures.ZoomAndPan,
            ),
    ) {
        val thumbnailPainter = if (
            !isCurrentItem || (sharedThumbnail == null && sharedThumbnailPainter == null)
        ) {
            rememberEncryptedImagePainter(
                data = thumbnailRequestData,
                placeholder = android.R.color.transparent,
                placeholderMemoryCacheKey = thumbnailRequestData.memoryCacheKey,
                sizeResolver = sizeResolver,
                priority = EncryptedImageLoadPriority.HIGH,
            )
        } else {
            null
        }
        val fullResolutionPainter = if (isCurrentItem) {
            sharedFullResolutionPainter ?: rememberEncryptedImagePainter(
                data = requestData,
                placeholder = android.R.color.transparent,
                sizeResolver = sizeResolver,
                priority = EncryptedImageLoadPriority.IMMEDIATE,
            )
        } else {
            null
        }
        val readyFullResolutionPainter = fullResolutionPainter?.takeIf {
            it.state is AsyncImagePainter.State.Success
        }
        val sharedBitmapPainter = remember(sharedThumbnail) {
            sharedThumbnail?.let(::BitmapPainter)
        }

        // One Image node owns both states. The encrypted original replaces the thumbnail
        // painter in-place; there is no stacked thumbnail/full-resolution crossfade layer.
        val selectedThumbnailPainter = when {
            isCurrentItem && sharedThumbnailPainter != null -> sharedThumbnailPainter
            isCurrentItem && sharedBitmapPainter != null -> sharedBitmapPainter
            else -> thumbnailPainter
        }
        val displayedPainter = when {
            readyFullResolutionPainter != null &&
                (showFullResolution || (allowFullResolution && sharedFullResolutionPainter != null)) ->
                readyFullResolutionPainter
            else -> selectedThumbnailPainter
        }

        if (displayedPainter != null) {
            val imageModifier = if (isCurrentItem && heroTransition != null) {
                val transition = heroTransition
                Modifier
                    .offset {
                        IntOffset(
                            transition.startRect.left.let { left ->
                                (left + (transition.targetRect.left - left) * transition.progress).roundToInt()
                            },
                            transition.startRect.top.let { top ->
                                (top + (transition.targetRect.top - top) * transition.progress).roundToInt()
                            },
                        )
                    }
                    .size(
                        width = with(LocalDensity.current) {
                            (
                                transition.startRect.width +
                                    (transition.targetRect.width - transition.startRect.width) * transition.progress
                                ).coerceAtLeast(1f).toDp()
                        },
                        height = with(LocalDensity.current) {
                            (
                                transition.startRect.height +
                                    (transition.targetRect.height - transition.startRect.height) * transition.progress
                                ).coerceAtLeast(1f).toDp()
                        },
                    )
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(transition.cornerRadius))
            } else {
                Modifier.fillMaxSize()
            }

            Image(
                painter = displayedPainter,
                contentDescription = photo.fileName,
                modifier = imageModifier,
                // At progress 0 the square tile is center-cropped; the container's aspect ratio
                // expands toward the original's fit rect, revealing the uncropped thumbnail edges.
                contentScale = if (heroTransition != null && isCurrentItem) {
                    ContentScale.Crop
                } else {
                    ContentScale.Fit
                },
            )
        }
    }

    TopGradient(visible = uiState.inputs.showControls)
    BottomGradient(visible = uiState.inputs.showControls)
}


@Composable
internal fun Modifier.videoOpticalGlassSurface(
    shape: Shape,
    elevation: androidx.compose.ui.unit.Dp,
): Modifier {
    return this
    .shadow(elevation = elevation, shape = shape, clip = false)
    .clip(shape)
    .background(
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.12f),
                Color(0xFF141414).copy(alpha = 0.76f),
                Color.Black.copy(alpha = 0.48f),
            ),
        ),
    )
    .drawWithCache {
        val inset = 1.dp.toPx()
        val innerSize = Size(
            width = (size.width - inset * 2f).coerceAtLeast(0f),
            height = (size.height - inset * 2f).coerceAtLeast(0f),
        )
        val innerOutline = shape.createOutline(innerSize, layoutDirection, this)
        val innerRim = Brush.linearGradient(
            colorStops = arrayOf(
                0f to Color.White.copy(alpha = 0.45f),
                0.24f to Color.White.copy(alpha = 0.04f),
                0.68f to Color.White.copy(alpha = 0.04f),
                1f to Color.White.copy(alpha = 0.22f),
            ),
            start = Offset.Zero,
            end = Offset(innerSize.width, innerSize.height),
        )
        val topSheen = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.White.copy(alpha = 0.16f),
                0.18f to Color.White.copy(alpha = 0.06f),
                0.44f to Color.Transparent,
                1f to Color.Transparent,
            ),
            startY = 0f,
            endY = (size.height * 0.48f).coerceAtLeast(1f),
        )
        // Deterministic, cached grain avoids per-frame random work and bitmap allocation.
        val lightGrain = Path()
        val darkGrain = Path()
        var seed = 0x13579BDFL
        val grainRadius = 0.42.dp.toPx()
        repeat(144) { index ->
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val x = (seed.toFloat() / Int.MAX_VALUE.toFloat()) * size.width
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            val y = (seed.toFloat() / Int.MAX_VALUE.toFloat()) * size.height
            val dot = Rect(x, y, x + grainRadius, y + grainRadius)
            if (index % 2 == 0) lightGrain.addOval(dot) else darkGrain.addOval(dot)
        }
        onDrawBehind {
            drawRect(topSheen)
            drawPath(lightGrain, Color.White.copy(alpha = 0.025f))
            drawPath(darkGrain, Color.Black.copy(alpha = 0.02f))
        }
        onDrawWithContent {
            drawContent()
            withTransform({ translate(left = inset, top = inset) }) {
                drawOutline(
                    outline = innerOutline,
                    brush = innerRim,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
    }
    .border(
        width = 1.dp,
        color = Color.Black.copy(alpha = 0.55f),
        shape = shape,
    )
}


@Composable
internal fun Modifier.videoTouchSpotlight(shape: Shape): Modifier {
    var touchPosition by remember { mutableStateOf(Offset.Unspecified) }
    var isTouching by remember { mutableStateOf(false) }
    val spotlightAlpha by animateFloatAsState(
        targetValue = if (isTouching) 0.16f else 0f,
        animationSpec = tween(durationMillis = if (isTouching) 80 else 250),
        label = "video-glass-touch-spotlight",
    )

    return this
        .clip(shape)
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                touchPosition = down.position
                isTouching = true
                try {
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            pressed = false
                        } else {
                            touchPosition = change.position
                            pressed = change.pressed
                        }
                    }
                } finally {
                    isTouching = false
                }
            }
        }
        .drawWithContent {
            drawContent()
            if (spotlightAlpha > 0f && touchPosition.isSpecified) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = spotlightAlpha),
                            Color.White.copy(alpha = 0f),
                        ),
                        center = touchPosition,
                        radius = 76.dp.toPx(),
                    ),
                )
            }
        }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun BoxScope.ImageViewerVideoPage(
    item: ImageViewerItem.Video,
    isCurrentItem: Boolean,
    exoPlayerState: ExoPlayerState,
    player: Player?,
    uiState: ImageViewerUiState,
    handleUiEvent: (ImageViewerUiEvent) -> Unit,
    isScrubberExpanded: Boolean = false,
    onScrubberInteractionStart: () -> Unit = {},
    onScrubberInteractionEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val photo = item.photo

    ContentFrame(
        player = if (isCurrentItem) player else null,
        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
        shutter = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .background(Color.Black) // Important! Otherwise last frame is background
                    .fillMaxSize()
            ) {
                CircularProgressIndicator(
                    color = LocalContentColor.current,
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .zoomable(
                onClick = {
                    handleUiEvent(ImageViewerUiEvent.ToggleShowControls)
                },
                state = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 4f)),
                gestures = EnabledZoomGestures.ZoomAndPan,
            ),
    )

    TopGradient(visible = uiState.inputs.showControls)
    BottomVideoGradient(visible = uiState.inputs.showControls)

    val sliderOffset = when {
        LocalConfiguration.current.orientation == ORIENTATION_LANDSCAPE -> 20.dp
        uiState.items.size > 1 -> 128.dp
        else -> 110.dp
    }

    AnimatedVisibility(
        visible = uiState.inputs.showControls,
        enter = fadeIn(animationSpec = tween(140)) + scaleIn(
            initialScale = 0.94f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        ),
        exit = fadeOut(animationSpec = tween(120)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(
                WindowInsets.displayCutout
                    .only(WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            )
            .padding(bottom = sliderOffset)
            .navigationBarsPadding()
    ) {
        val safeDuration by remember(isCurrentItem) {
            derivedStateOf {
                if (isCurrentItem) {
                    exoPlayerState.duration.coerceAtLeast(minimumValue = 0L)
                } else {
                    1L
                }
            }
        }

        val currentPlaybackSpeed = ViewerPlaybackSpeedOptions.firstOrNull {
            it == uiState.videoPlaybackSpeed
        } ?: 1f
        val currentPlaybackSpeedIndex = ViewerPlaybackSpeedOptions.indexOf(currentPlaybackSpeed)
        val nextPlaybackSpeed = ViewerPlaybackSpeedOptions[
            (currentPlaybackSpeedIndex + 1) % ViewerPlaybackSpeedOptions.size
        ]
        var wasPlayingWhenStartedScrubbing by remember { mutableStateOf(false) }

        val context = LocalContext.current
        val hapticView = LocalView.current
        val audioManager = remember(context) {
            context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        }
        var systemMusicVolume by remember(audioManager) {
            mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
        }
        var maximumMusicVolume by remember(audioManager) {
            mutableIntStateOf(audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
        }
        LaunchedEffect(audioManager) {
            while (true) {
                systemMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                maximumMusicVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                delay(250L)
            }
        }
        val isMuted = uiState.muteVideoPlayer || systemMusicVolume == 0
        val volumeFraction = (systemMusicVolume.toFloat() / maximumMusicVolume.toFloat()).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .widthIn(
                    max = if (LocalConfiguration.current.orientation == ORIENTATION_LANDSCAPE) 420.dp else 296.dp,
                )
                .fillMaxWidth()
                .height(42.dp)
                .videoOpticalGlassSurface(shape = CircleShape, elevation = 12.dp)
                .videoTouchSpotlight(shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isPlaying = exoPlayerState.isPlaying
                VideoTransportIconButton(
                    icon = if (isPlaying) R.drawable.ic_viewer_pause else R.drawable.ic_viewer_play,
                    contentDescription = stringResource(
                        if (isPlaying) R.string.video_player_pause else R.string.video_player_play
                    ),
                    enabled = player != null &&
                        exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_PLAY_PAUSE),
                    onClick = {
                        if (isPlaying) {
                            player?.pause()
                        } else {
                            if (exoPlayerState.playbackState == Player.STATE_ENDED) {
                                player?.seekTo(0L)
                            }
                            player?.play()
                        }
                    },
                )

                IosVideoScrubber(
                    position = {
                        if (isCurrentItem) exoPlayerState.position.coerceIn(0L, exoPlayerState.duration.coerceAtLeast(0L)) else 0L
                    },
                    duration = safeDuration,
                    enabled = player != null &&
                        exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
                    isScrubbing = exoPlayerState.isScrubbing,
                    onScrubStart = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        wasPlayingWhenStartedScrubbing = exoPlayerState.isPlaying
                        player?.pause()
                        exoPlayerState.isScrubbing = true
                    },
                    onScrub = { exoPlayerState.position = it },
                    onScrubFinished = {
                        player?.seekTo(exoPlayerState.position)
                        if (wasPlayingWhenStartedScrubbing) player?.play()
                        wasPlayingWhenStartedScrubbing = false
                        exoPlayerState.isScrubbing = false
                    },
                    isExpanded = isScrubberExpanded,
                    onExpansionStart = onScrubberInteractionStart,
                    onExpansionEnd = onScrubberInteractionEnd,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                VideoTransportSpeedButton(
                    label = currentPlaybackSpeed.toViewerPlaybackSpeedLabel(),
                    onClick = {
                        handleUiEvent(ImageViewerUiEvent.UpdateVideoPlaybackSpeed(nextPlaybackSpeed))
                    },
                )
                VideoTransportVolumeButton(
                    isMuted = isMuted,
                    volumeFraction = volumeFraction,
                    enabled = exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SET_VOLUME),
                    onClick = { handleUiEvent(ImageViewerUiEvent.ToggleMuteVideoPlayer) },
                )
            }
        }

    }

}

@Composable
private fun VideoTransportIconButton(
    icon: Int,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "video-play-button-press",
    )
    val hapticView = LocalView.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .videoOpticalGlassSurface(shape = CircleShape, elevation = 4.dp)
            .videoTouchSpotlight(shape = CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
            modifier = Modifier.size(19.dp),
        )
    }
}


@Composable
private fun VideoTransportVolumeButton(
    isMuted: Boolean,
    volumeFraction: Float,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "video-volume-button-press",
    )
    val hapticView = LocalView.current
    val tint = Color.White.copy(alpha = if (enabled) 1f else 0.45f)
    val description = stringResource(
        if (isMuted) R.string.video_player_unmute else R.string.video_player_mute,
    )

    Canvas(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .videoOpticalGlassSurface(shape = CircleShape, elevation = 4.dp)
            .videoTouchSpotlight(shape = CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onClick()
                },
            )
            .semantics { contentDescription = description },
    ) {
        val unit = size.minDimension / 29f
        val speaker = Path().apply {
            moveTo(3f * unit, 9f * unit)
            lineTo(7f * unit, 9f * unit)
            lineTo(13f * unit, 4.5f * unit)
            lineTo(13f * unit, 19.5f * unit)
            lineTo(7f * unit, 15f * unit)
            lineTo(3f * unit, 15f * unit)
            close()
        }
        drawPath(speaker, tint)

        if (isMuted || volumeFraction <= 0f) {
            drawLine(
                color = tint,
                start = Offset(16f * unit, 8f * unit),
                end = Offset(21f * unit, 16f * unit),
                strokeWidth = 1.8f * unit,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = tint,
                start = Offset(21f * unit, 8f * unit),
                end = Offset(16f * unit, 16f * unit),
                strokeWidth = 1.8f * unit,
                cap = StrokeCap.Round,
            )
        } else {
            val waves = when {
                volumeFraction < 0.28f -> 1
                volumeFraction < 0.62f -> 2
                else -> 3
            }
            for (index in 0 until waves) {
                val startX = (15f + index * 2.2f) * unit
                val endX = (16.6f + index * 2.5f) * unit
                val halfHeight = (3.2f + index * 2.35f) * unit
                val wave = Path().apply {
                    moveTo(startX, 12f * unit - halfHeight)
                    quadraticTo(
                        endX + halfHeight * 0.55f,
                        12f * unit,
                        startX,
                        12f * unit + halfHeight,
                    )
                }
                drawPath(
                    path = wave,
                    color = tint,
                    style = Stroke(width = 1.65f * unit, cap = StrokeCap.Round),
                )
            }
        }
    }
}

@Composable
private fun VideoTransportSpeedButton(
    label: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "video-speed-button-press",
    )
    val hapticView = LocalView.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .videoOpticalGlassSurface(shape = CircleShape, elevation = 4.dp)
            .videoTouchSpotlight(shape = CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun IosVideoScrubber(
    position: () -> Long,
    duration: Long,
    enabled: Boolean,
    isScrubbing: Boolean,
    isExpanded: Boolean,
    onExpansionStart: () -> Unit,
    onExpansionEnd: () -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Build one tiny, deterministic grain tile per composition lifetime. The shader is
    // cached and reused; it does not sample or blur the video surface.
    val grainBrush = remember {
        val random = Random(0x4D4F4D)
        val pixels = IntArray(64 * 64) {
            val alpha = random.nextInt(from = 80, until = 201)
            android.graphics.Color.argb(alpha, 255, 255, 255)
        }
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, 64, 0, 0, 64, 64)
        }
        ShaderBrush(
            ImageShader(
                image = bitmap.asImageBitmap(),
                tileModeX = TileMode.Repeated,
                tileModeY = TileMode.Repeated,
            )
        )
    }
    val glassSheen = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.12f),
                Color.White.copy(alpha = 0.025f),
                Color.Transparent,
            )
        )
    }
    val glassEdge = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.055f),
            )
        )
    }
    val progressBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(Color(0xFFF7FAFF), Color(0xFFBBD7FF))
        )
    }

    val trackThickness by animateFloatAsState(
        targetValue = if (isScrubbing || isExpanded) 10f else 6.5f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 260f),
        label = "video-seekbar-thickness",
    )

    Canvas(
        modifier = modifier
            .height(32.dp)
            .pointerInput(duration, enabled) {
                if (!enabled || duration <= 0L) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    try {
                        onExpansionStart()
                        var horizontalDragStarted = false
                        var releasedNormally = false

                        fun seekAt(x: Float) {
                            val trackWidth = size.width.coerceAtLeast(1)
                            val fraction = (x / trackWidth.toFloat()).coerceIn(0f, 1f)
                            onScrub((duration * fraction).toLong().coerceIn(0L, duration))
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                releasedNormally = true
                                break
                            }

                            val deltaX = change.position.x - down.position.x
                            val deltaY = change.position.y - down.position.y
                            if (!horizontalDragStarted &&
                                kotlin.math.abs(deltaX) > viewConfiguration.touchSlop &&
                                kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY)
                            ) {
                                horizontalDragStarted = true
                                onScrubStart()
                                seekAt(down.position.x)
                            }

                            if (horizontalDragStarted) {
                                seekAt(change.position.x)
                                change.consume()
                            } else if (kotlin.math.abs(deltaY) > viewConfiguration.touchSlop) {
                                break
                            }
                        }

                        if (horizontalDragStarted) {
                            onScrubFinished()
                        } else if (releasedNormally) {
                            onScrubStart()
                            seekAt(down.position.x)
                            onScrubFinished()
                        }
                    } finally {
                        onExpansionEnd()
                    }
                }
            },
    ) {
        val currentPosition = position()
        val fraction = if (duration > 0L) {
            (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val h = trackThickness.dp.toPx()
        val top = (size.height - h) / 2f
        val centerY = size.height / 2f
        val radius = CornerRadius(h / 2f)
        val trackTopLeft = Offset(0f, top)
        val trackSize = Size(size.width, h)

        // Layer 1: dark translucent tint, allowing a restrained hint of the video through.
        drawRoundRect(
            color = Color(0xFF17191E).copy(alpha = 0.82f),
            topLeft = trackTopLeft,
            size = trackSize,
            cornerRadius = radius,
        )

        // Layer 2: cached repeating grain. No RenderEffect, backdrop capture, or live blur.
        drawRoundRect(
            brush = grainBrush,
            topLeft = trackTopLeft,
            size = trackSize,
            alpha = 0.055f,
            cornerRadius = radius,
        )

        // Soft top reflection and a fine gradient edge complete the frosted-glass surface.
        drawRoundRect(
            brush = glassSheen,
            topLeft = trackTopLeft,
            size = trackSize,
            cornerRadius = radius,
        )
        drawRoundRect(
            brush = glassEdge,
            topLeft = trackTopLeft,
            size = trackSize,
            cornerRadius = radius,
            style = Stroke(width = 1.dp.toPx()),
        )

        // Playback progress remains a simple fill draw, independent of the grain shader.
        val inset = 1.5.dp.toPx()
        val usableWidth = (size.width - inset * 2f).coerceAtLeast(0f)
        val fillWidth = usableWidth * fraction
        if (fillWidth > 0f) {
            drawRoundRect(
                brush = progressBrush,
                topLeft = Offset(inset, top + 0.5.dp.toPx()),
                size = Size(fillWidth, (h - 1.dp.toPx()).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(h / 2f),
            )
        }

        // Small glass thumb gives a clear drag target without a costly blur or shadow.
        val thumbX = (inset + fillWidth).coerceIn(inset, size.width - inset)
        val thumbRadius = if (isScrubbing || isExpanded) 5.2.dp.toPx() else 4.1.dp.toPx()
        drawCircle(
            color = Color.White.copy(alpha = 0.22f),
            radius = thumbRadius + 2.2.dp.toPx(),
            center = Offset(thumbX, centerY),
        )
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = Offset(thumbX, centerY),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.TopGradient(visible: Boolean) {
    val statusBarsHeight = WindowInsets
        .statusBarsIgnoringVisibility
        .asPaddingValues()
        .calculateTopPadding()


    val brush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.6f),
                Color.Transparent,
            )
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(140)),
        exit = fadeOut(animationSpec = tween(120)),
        modifier = Modifier.align(Alignment.TopCenter)

    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(TopAppBarDefaults.TopAppBarExpandedHeight + statusBarsHeight + 40.dp)
                .background(brush)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.BottomGradient(visible: Boolean) {
    val navBarHeight = WindowInsets
        .navigationBarsIgnoringVisibility
        .asPaddingValues()
        .calculateBottomPadding()

    val brush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color.Black.copy(alpha = 0.6f),
            )
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(140)),
        exit = fadeOut(animationSpec = tween(120)),
        modifier = Modifier.align(Alignment.BottomCenter)

    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp + navBarHeight + 40.dp)
                .background(brush)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.BottomVideoGradient(visible: Boolean) {
    val navBarHeight = WindowInsets
        .navigationBarsIgnoringVisibility
        .asPaddingValues()
        .calculateBottomPadding()

    val brush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color.Black.copy(alpha = 0.4f),
                Color.Black.copy(alpha = 0.6f),
            )
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(140)),
        exit = fadeOut(animationSpec = tween(120)),
        modifier = Modifier.align(Alignment.BottomCenter)

    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp + navBarHeight + 180.dp)
                .background(brush)
        )
    }
}

fun Long.toVideoTime(): String {
    val totalSeconds = this / 1_000

    val seconds = (totalSeconds % 60)
    val minutes = (totalSeconds / 60) % 60
    val hours = (totalSeconds / 3_600)

    return when {
        hours > 0 -> String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        else -> String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}
