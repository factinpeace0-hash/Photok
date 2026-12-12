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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.LocalPhotokGlassBackdrop
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.glassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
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

private val videoGlassGrainBrush: ShaderBrush by lazy {
    val random = Random(0x4D4F4D)
    val pixels = IntArray(64 * 64) {
        val luminance = random.nextInt(from = 104, until = 256)
        android.graphics.Color.rgb(luminance, luminance, luminance)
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

data class PhotoHeroTransition(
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
    val zoomableState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 4f))
    val zoomFraction = zoomableState.zoomFraction ?: 0f

    LaunchedEffect(zoomFraction) {
        if (zoomFraction > 0.01f) {
            handleUiEvent(ImageViewerUiEvent.UpdateShowControls(false))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(sizeResolver)
            .zoomable(
                onClick = {
                    if (zoomFraction > 0.01f) {
                        handleUiEvent(ImageViewerUiEvent.UpdateShowControls(false))
                    } else {
                        handleUiEvent(ImageViewerUiEvent.ToggleShowControls)
                    }
                },
                state = zoomableState,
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
        val fullResolutionPainter = if (isCurrentItem && showFullResolution) {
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
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.105f),
                    0.22f to Color(0xFF252832).copy(alpha = 0.70f),
                    1f to Color(0xFF090B10).copy(alpha = 0.62f),
                ),
            ),
        )
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val topReflection = Brush.verticalGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.105f),
                    0.16f to Color.White.copy(alpha = 0.045f),
                    0.42f to Color.Transparent,
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = (size.height * 0.62f).coerceAtLeast(1f),
            )
            // One restrained 1dp optical rim: no stacked borders or thick bevel.
            val edgeHighlight = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.19f),
                    0.46f to Color.White.copy(alpha = 0.055f),
                    1f to Color.White.copy(alpha = 0.14f),
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            onDrawBehind {
                drawRect(topReflection)
                // A single reusable, deterministic noise tile creates the frosted surface.
                // It is static: no frame-by-frame random generation and no backdrop sampling.
                drawRect(videoGlassGrainBrush, alpha = 0.085f)
            }
            onDrawWithContent {
                drawContent()
                drawOutline(
                    outline = outline,
                    brush = edgeHighlight,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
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
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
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
                            if (
                                change.pressed &&
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            ) {
                                // A held viewer control owns its drag; do not let the parent
                                // viewer dismiss or the media pager switch pages underneath it.
                                change.consume()
                            }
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

internal enum class VideoSeekDirection(val feedbackLabel: String) {
    Backward("5s"),
    Forward("10s"),
}

internal fun calculateVideoDoubleTapSeekPosition(
    currentPositionMs: Long,
    durationMs: Long,
    direction: VideoSeekDirection,
): Long? {
    if (durationMs <= 0L) return null

    val safePosition = currentPositionMs.coerceIn(0L, durationMs)
    val distance = when (direction) {
        VideoSeekDirection.Backward -> minOf(5_000L, safePosition)
        VideoSeekDirection.Forward -> minOf(10_000L, durationMs - safePosition)
    }
    val targetPosition = when (direction) {
        VideoSeekDirection.Backward -> safePosition - distance
        VideoSeekDirection.Forward -> safePosition + distance
    }

    // Do not show a seek confirmation when the requested direction is already at its boundary.
    return targetPosition.takeIf { it != safePosition }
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
    onFastForwardingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Avoid Vitro's runtime glass shader on the video/TextureView composition.
    // The Mali driver trace on affected devices points into libGLES_mali; video controls
    // use the deterministic Compose-drawn optical surface below instead.
    val viewerBackdrop = LocalPhotokGlassBackdrop.current
    val allowVideoShaderGlass = false
    val photo = item.photo
    val videoThumbnailPainter = rememberEncryptedImagePainter(
        data = EncryptedImageRequestData.Thumbnail(
            uuid = photo.uuid,
            type = photo.type,
            priority = EncryptedImageLoadPriority.IMMEDIATE,
        ),
        placeholder = android.R.color.black,
        priority = EncryptedImageLoadPriority.IMMEDIATE,
    )
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    var systemMusicVolume by remember(audioManager) {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }
    var maximumMusicVolume by remember(audioManager) {
        mutableIntStateOf(audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
    }
    var isLongPressFastForwarding by remember(photo.uuid) { mutableStateOf(false) }
    var seekFeedbackDirection by remember(photo.uuid) { mutableStateOf<VideoSeekDirection?>(null) }
    var seekFeedbackKey by remember(photo.uuid) { mutableIntStateOf(0) }
    var hasMorphedFastForwardIcon by remember(photo.uuid) { mutableStateOf(false) }

    LaunchedEffect(audioManager, isCurrentItem, uiState.inputs.showControls) {
        if (!isCurrentItem || !uiState.inputs.showControls) {
            return@LaunchedEffect
        }
        while (true) {
            systemMusicVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            maximumMusicVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            delay(250L)
        }
    }

    LaunchedEffect(isLongPressFastForwarding) {
        if (isLongPressFastForwarding) {
            hasMorphedFastForwardIcon = false
            delay(120L)
            hasMorphedFastForwardIcon = true
        } else {
            hasMorphedFastForwardIcon = false
        }
    }

    LaunchedEffect(seekFeedbackDirection, seekFeedbackKey) {
        val direction = seekFeedbackDirection ?: return@LaunchedEffect
        val keyAtStart = seekFeedbackKey
        delay(720L)
        if (seekFeedbackKey == keyAtStart && seekFeedbackDirection == direction) {
            seekFeedbackDirection = null
        }
    }

    val volumeFraction = (systemMusicVolume.toFloat() / maximumMusicVolume.toFloat()).coerceIn(0f, 1f)

    ContentFrame(
        player = if (isCurrentItem) player else null,
        // TextureView participates in Compose composition, keeping video visible
        // while glass overlays and controls animate independently.
        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
        shutter = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = videoThumbnailPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = LocalContentColor.current)
                }
            }
        },
        modifier = modifier
            .fillMaxSize()
                        .pointerInput(isCurrentItem, player, uiState.videoPlaybackSpeed, exoPlayerState.availableCommands, isScrubberExpanded) {
                if (!isCurrentItem || player == null) return@pointerInput

                var changedPlaybackSpeedForLongPress = false
                detectTapGestures(
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            if (changedPlaybackSpeedForLongPress) {
                                runCatching { player.setPlaybackSpeed(uiState.videoPlaybackSpeed) }
                                changedPlaybackSpeedForLongPress = false
                                isLongPressFastForwarding = false
                                onFastForwardingChange(false)
                            }
                        }
                    },
                    onTap = {
                        // The zoomable modifier owns the single-tap visibility toggle.
                        // Keep this recognizer focused on double-tap seek and long-press speed.
                    },
                    onDoubleTap = { tapPosition ->
                        if (exoPlayerState.availableCommands.contains(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
                            val direction = if (tapPosition.x < size.width / 2f) {
                                VideoSeekDirection.Backward
                            } else {
                                VideoSeekDirection.Forward
                            }
                            val targetPosition = calculateVideoDoubleTapSeekPosition(
                                currentPositionMs = player.currentPosition,
                                durationMs = player.duration,
                                direction = direction,
                            )
                            if (
                                targetPosition != null &&
                                runCatching { player.seekTo(targetPosition) }.isSuccess
                            ) {
                                seekFeedbackDirection = direction
                                seekFeedbackKey++
                            }
                        }
                    },
                    onLongPress = {
                        if (
                            !isScrubberExpanded &&
                            exoPlayerState.availableCommands.contains(Player.COMMAND_SET_SPEED_AND_PITCH) &&
                            runCatching { player.setPlaybackSpeed(2f) }.isSuccess
                        ) {
                            changedPlaybackSpeedForLongPress = true
                            isLongPressFastForwarding = true
                            onFastForwardingChange(true)
                        }
                    },
                )
            }
            .pointerInput(isCurrentItem, uiState.inputs.showControls) {
                // Media3's TextureView can consume down events before detectTapGestures
                // reaches its default Main-pass recognizer. Observe the Initial pass without
                // consuming it, so a one-finger tap always restores hidden controls.
                if (!isCurrentItem) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    var movedBeyondSlop = false
                    var heldBeyondTapTimeout = false
                    var sawMultiplePointers = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) {
                            sawMultiplePointers = true
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            movedBeyondSlop = true
                        }
                        if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) {
                            heldBeyondTapTimeout = true
                        }
                        if (!change.pressed) break
                    }
                    if (!movedBeyondSlop && !heldBeyondTapTimeout && !sawMultiplePointers) {
                        if (uiState.inputs.showControls) {
                            handleUiEvent(ImageViewerUiEvent.ToggleShowControls)
                        } else {
                            handleUiEvent(ImageViewerUiEvent.UpdateShowControls(true))
                        }
                    }
                }
            }
            .zoomable(
                // The Initial-pass observer above owns single taps so TextureView
                // consumption cannot block the control toggle or cause duplicate toggles.
                onClick = {},
                state = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 4f)),
                gestures = EnabledZoomGestures.ZoomAndPan,
            ),
    )

    val controlsVisible = uiState.inputs.showControls && isCurrentItem && !isLongPressFastForwarding
    TopGradient(visible = controlsVisible && !isScrubberExpanded)
    BottomVideoGradient(visible = controlsVisible && !isScrubberExpanded)

    AnimatedVisibility(
        visible = isLongPressFastForwarding,
        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.78f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f)),
        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.9f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f)),
        modifier = Modifier.align(Alignment.TopCenter).padding(top = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 40.dp),
    ) {
        Box(
            modifier = Modifier
                .height(36.dp)
                .videoOpticalGlassSurface(shape = CircleShape, elevation = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val playIconAlpha by animateFloatAsState(
                    targetValue = if (hasMorphedFastForwardIcon) 0f else 1f,
                    animationSpec = tween(130),
                    label = "speed-pill-play-icon-alpha",
                )
                val fastForwardIconAlpha by animateFloatAsState(
                    targetValue = if (hasMorphedFastForwardIcon) 1f else 0f,
                    animationSpec = tween(150),
                    label = "speed-pill-fast-forward-icon-alpha",
                )
                Box(Modifier.size(15.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_viewer_play),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.graphicsLayer {
                            alpha = playIconAlpha
                            scaleX = 1f - (1f - playIconAlpha) * 0.18f
                            scaleY = scaleX
                        },
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_viewer_fast_forward),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.graphicsLayer {
                            alpha = fastForwardIconAlpha
                            scaleX = 0.82f + fastForwardIconAlpha * 0.18f
                            scaleY = scaleX
                        },
                    )
                }
                Text(
                    text = "2.0X Speed",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }

    AnimatedVisibility(
        visible = seekFeedbackDirection != null && !isLongPressFastForwarding,
        enter = fadeIn(tween(120)) + scaleIn(
            initialScale = 0.84f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        ),
        exit = fadeOut(tween(140)) + scaleOut(
            targetScale = 0.90f,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        ),
        modifier = Modifier
            .align(
                if (seekFeedbackDirection == VideoSeekDirection.Backward) {
                    Alignment.CenterStart
                } else {
                    Alignment.CenterEnd
                },
            )
            .padding(horizontal = 28.dp),
    ) {
        val direction = seekFeedbackDirection ?: VideoSeekDirection.Forward
        Box(
            modifier = Modifier
                .height(36.dp)
                .videoOpticalGlassSurface(shape = CircleShape, elevation = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxHeight().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_viewer_fast_forward),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp).graphicsLayer {
                        scaleX = if (direction == VideoSeekDirection.Backward) -1f else 1f
                    },
                )
                Text(
                    text = direction.feedbackLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }

    val sliderOffset = when {
        LocalConfiguration.current.orientation == ORIENTATION_LANDSCAPE -> 20.dp
        uiState.items.size > 1 -> 128.dp
        else -> 110.dp
    }

    AnimatedVisibility(
        visible = controlsVisible,
        // Fade the transport overlay only; never transform its geometry or video surface.
        enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(220)),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(
                WindowInsets.displayCutout
                    .only(WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            )
            .padding(bottom = sliderOffset)
            .navigationBarsPadding()
            // Keep the scrubber visible during expanded seeking. The transport actions
            // are hidden independently inside VideoTransportBar.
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

        val hapticView = LocalView.current
        val isMuted = uiState.muteVideoPlayer || systemMusicVolume == 0

        VideoTransportBar(
            modifier = Modifier.widthIn(
                max = if (LocalConfiguration.current.orientation == ORIENTATION_LANDSCAPE) 420.dp else 296.dp,
            ).fillMaxWidth(),
            position = {
                if (isCurrentItem) exoPlayerState.position.coerceIn(0L, exoPlayerState.duration.coerceAtLeast(0L)) else 0L
            },
            duration = safeDuration,
            isPlaying = exoPlayerState.isPlaying,
            isScrubbing = exoPlayerState.isScrubbing,
            isExpanded = isScrubberExpanded,
            isMuted = isMuted,
            volumeFraction = volumeFraction,
            playbackSpeedLabel = currentPlaybackSpeed.toViewerPlaybackSpeedLabel(),
            canPlayPause = player != null &&
                exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_PLAY_PAUSE),
            canSeek = player != null &&
                exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
            canSetVolume = exoPlayerState.availableCommands.contains(ExoPlayer.COMMAND_SET_VOLUME),
            onPlayPause = {
                if (exoPlayerState.isPlaying) {
                    player?.pause()
                } else {
                    if (exoPlayerState.playbackState == Player.STATE_ENDED) player?.seekTo(0L)
                    player?.play()
                }
            },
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
            onExpansionStart = onScrubberInteractionStart,
            onExpansionEnd = onScrubberInteractionEnd,
            onMuteToggle = { handleUiEvent(ImageViewerUiEvent.ToggleMuteVideoPlayer) },
            onSpeedClick = {
                handleUiEvent(ImageViewerUiEvent.UpdateVideoPlaybackSpeed(nextPlaybackSpeed))
            },
        )
    }

}

@Composable
internal fun VideoTransportBar(
    position: () -> Long,
    duration: Long,
    isPlaying: Boolean,
    isScrubbing: Boolean,
    isExpanded: Boolean,
    isMuted: Boolean,
    volumeFraction: Float,
    playbackSpeedLabel: String,
    canPlayPause: Boolean,
    canSeek: Boolean,
    canSetVolume: Boolean,
    onPlayPause: () -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onExpansionStart: () -> Unit = {},
    onExpansionEnd: () -> Unit = {},
    onMuteToggle: () -> Unit,
    onSpeedClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewerBackdrop = LocalPhotokGlassBackdrop.current
    Box(
        modifier = modifier
            .height(42.dp)
            .then(
                if (GLASS_ENABLED && allowVideoShaderGlass && viewerBackdrop != null) {
                    Modifier.glassEffect(viewerBackdrop, Glass.Clear.dimmed(0.28f), CircleShape)
                } else {
                    Modifier.videoOpticalGlassSurface(shape = CircleShape, elevation = 12.dp)
                },
            )
            .videoTouchSpotlight(shape = CircleShape),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isExpanded) {
                VideoTransportIconButton(
                    icon = if (isPlaying) R.drawable.ic_viewer_pause else R.drawable.ic_viewer_play,
                    contentDescription = stringResource(
                        if (isPlaying) R.string.video_player_pause else R.string.video_player_play,
                    ),
                    enabled = canPlayPause,
                    onClick = onPlayPause,
                )
            }
            IosVideoScrubber(
                position = position,
                duration = duration.coerceAtLeast(0L),
                enabled = canSeek && duration > 0L,
                isScrubbing = isScrubbing,
                onScrubStart = onScrubStart,
                onScrub = onScrub,
                onScrubFinished = onScrubFinished,
                isExpanded = isExpanded,
                onExpansionStart = onExpansionStart,
                onExpansionEnd = onExpansionEnd,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            )
            if (!isExpanded) {
                VideoTransportSpeedButton(
                    label = playbackSpeedLabel,
                    onClick = onSpeedClick,
                )
                VideoTransportVolumeButton(
                    isMuted = isMuted,
                    volumeFraction = volumeFraction,
                    enabled = canSetVolume,
                    onClick = onMuteToggle,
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
    val pressScaleX by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "video-play-button-press-x",
    )
    val pressScaleY by animateFloatAsState(
        targetValue = if (isPressed) 1.055f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "video-play-button-press-y",
    )
    val hapticView = LocalView.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { scaleX = pressScaleX; scaleY = pressScaleY }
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
internal fun VideoTransportVolumeButton(
    isMuted: Boolean,
    volumeFraction: Float,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleX by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "video-volume-button-press-x",
    )
    val pressScaleY by animateFloatAsState(
        targetValue = if (isPressed) 1.055f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "video-volume-button-press-y",
    )
    val hapticView = LocalView.current
    val tint = Color.White.copy(alpha = if (enabled) 1f else 0.45f)
    val description = stringResource(
        if (isMuted) R.string.video_player_unmute else R.string.video_player_mute,
    )

    Canvas(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { scaleX = pressScaleX; scaleY = pressScaleY }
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
        translate(left = 1.5f * unit, top = 2.5f * unit) {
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
}
@Composable
internal fun VideoTransportSpeedButton(
    label: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleX by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "video-speed-button-press-x",
    )
    val pressScaleY by animateFloatAsState(
        targetValue = if (isPressed) 1.055f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "video-speed-button-press-y",
    )
    val hapticView = LocalView.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { scaleX = pressScaleX; scaleY = pressScaleY }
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
internal fun IosVideoScrubber(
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
    var anchorPosition by remember { mutableStateOf(0L) }
    val hapticView = LocalView.current
    val glassHeight by animateDpAsState(
        targetValue = if (isExpanded) 36.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "video-scrubber-glass-height",
    )
    val touchAreaHeight by animateDpAsState(
        targetValue = if (isExpanded) 40.dp else 32.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
        label = "video-scrubber-touch-area-height",
    )
    val progressBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.92f),
                Color.White.copy(alpha = 0.98f),
            ),
        )
    }
    val trackThickness by animateFloatAsState(
        targetValue = if (isScrubbing || isExpanded) 10f else 6.5f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 260f),
        label = "video-seekbar-thickness",
    )

    Box(
        modifier = modifier
            .height(touchAreaHeight)
            .pointerInput(duration, enabled, hapticView) {
                if (!enabled || duration <= 0L) return@pointerInput
                awaitEachGesture {
                    // This scrubber is nested inside the video transport surface, whose
                    // touch-spotlight observer also watches pointer input. Observe the Initial
                    // pass and accept an already-observed down so parent gesture observation
                    // cannot starve the seek gesture.
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    try {
                        anchorPosition = position().coerceIn(0L, duration)
                        onExpansionStart()
                        var horizontalDragStarted = false
                        var releasedNormally = false
                        var previousScrubPosition = anchorPosition
                        var anchorHapticSent = false
                        var movedAwayFromAnchor = false

                        fun seekAt(x: Float) {
                            val trackWidth = size.width.coerceAtLeast(1)
                            val fraction = (x / trackWidth.toFloat()).coerceIn(0f, 1f)
                            val nextPosition = (duration * fraction).toLong().coerceIn(0L, duration)
                            onScrub(nextPosition)
                            val crossedAnchor =
                                (previousScrubPosition < anchorPosition && nextPosition >= anchorPosition) ||
                                    (previousScrubPosition > anchorPosition && nextPosition <= anchorPosition)
                            val anchorToleranceMs = (duration / 1_000L).coerceIn(80L, 180L)
                            val reachedAnchor = kotlin.math.abs(nextPosition - anchorPosition) <=
                                anchorToleranceMs
                            if (nextPosition != anchorPosition) movedAwayFromAnchor = true
                            if (!anchorHapticSent && movedAwayFromAnchor && previousScrubPosition != anchorPosition && (crossedAnchor || reachedAnchor)) {
                                hapticView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                anchorHapticSent = true
                            }
                            previousScrubPosition = nextPosition
                        }

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                releasedNormally = true
                                break
                            }

                            val deltaX = change.position.x - down.position.x
                            val deltaY = change.position.y - down.position.y
                            if (
                                !horizontalDragStarted &&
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
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(glassHeight)
                .videoOpticalGlassSurface(shape = CircleShape, elevation = 4.dp),
        ) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.fillMaxSize()) {
                val inset = 3.dp.toPx()
                val trackWidth = (size.width - inset * 2f).coerceAtLeast(0f)
                val trackHeight = (size.height - inset * 2f).coerceAtLeast(0f)
                val currentPosition = position()
                val fraction = if (duration > 0L) {
                    (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val trackThicknessPx = trackThickness.dp.toPx().coerceAtMost(trackHeight)
                val top = (size.height - trackThicknessPx) / 2f
                val centerY = top + trackThicknessPx / 2f
                val corner = CornerRadius(trackThicknessPx / 2f)
                val trackTopLeft = Offset(inset, top)
                val trackSize = Size(trackWidth, trackThicknessPx)

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.22f),
                    topLeft = trackTopLeft,
                    size = trackSize,
                    cornerRadius = corner,
                )

                val fillWidth = trackWidth * fraction
                if (fillWidth > 0f) {
                    drawRoundRect(
                        brush = progressBrush,
                        topLeft = trackTopLeft,
                        size = Size(fillWidth, trackThicknessPx),
                        cornerRadius = corner,
                    )
                }

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.20f),
                    topLeft = trackTopLeft,
                    size = trackSize,
                    cornerRadius = corner,
                    style = Stroke(width = 1.dp.toPx()),
                )

                val thumbX = (inset + fillWidth).coerceIn(inset, inset + trackWidth)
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

                if (isExpanded) {
                    val anchorX = (
                        inset + trackWidth * (anchorPosition.toFloat() / duration.coerceAtLeast(1L).toFloat())
                    ).coerceIn(inset, inset + trackWidth)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.95f),
                        radius = 3.6.dp.toPx(),
                        center = Offset(anchorX, centerY),
                    )
                    drawCircle(
                        color = Color(0xFFFF3B30),
                        radius = 2.35.dp.toPx(),
                        center = Offset(anchorX, centerY),
                    )
                }
                }
                if (isExpanded) {
                    Text(
                        text = "${formatVideoScrubberTime(position())} / ${formatVideoScrubberTime(duration)}",
                        color = Color.White.copy(alpha = 0.96f),
                        fontSize = 9.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 3.dp, end = 9.dp),
                    )
                }
            }
        }
    }
}

private fun formatVideoScrubberTime(positionMs: Long): String {
    val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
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
        enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(260)),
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
        enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(260)),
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
        enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(260)),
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
