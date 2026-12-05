/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.leonlatsch.photok.gallery.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.core.R as CoreR
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerViewModel
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.ui.components.GlassPopupActionButton
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun PhotoQuickPreview(
    photoTile: PhotoTile,
    sourceBounds: Rect?,
    rootBounds: Rect?,
    onDismiss: () -> Unit,
    onOpenFullScreen: (PhotoTile, Rect?) -> Unit,
) {
    val previewViewModel: PhotoQuickPreviewViewModel = hiltViewModel()
    val favoriteIds by previewViewModel.favoritePhotoIds.collectAsStateWithLifecycle()
    val unhideProgress by previewViewModel.unhideProgress.collectAsStateWithLifecycle()
    val viewerViewModel = hiltViewModel<ImageViewerViewModel, ImageViewerViewModel.Factory>(
        creationCallback = { factory -> factory.create(null) },
    )
    val viewerState by viewerViewModel.uiState.collectAsStateWithLifecycle()
    val currentItem = remember(viewerState.items, photoTile.uuid) {
        viewerState.items.firstOrNull { it.photo.uuid == photoTile.uuid }
    }
    val videoItem = currentItem as? ImageViewerItem.Video
    val photo = currentItem?.photo
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isFavorite = photoTile.uuid in favoriteIds
    val progressState = unhideProgress?.takeIf { it.photoUuid == photoTile.uuid }
    val isCompact = progressState != null
    val isUnhiding = isCompact && progressState?.completed == false && progressState?.failed == false

    var videoAspectRatio by remember(photoTile.uuid) { mutableFloatStateOf(9f / 16f) }
    val player = remember(videoItem?.photo?.uuid) {
        videoItem?.let {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(viewerViewModel.mediaSourceFactory)
                .build()
                .apply { volume = 0f }
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspectRatio = (
                        videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio /
                            videoSize.height.toFloat()
                    ).coerceIn(0.35f, 3f)
                }
            }
        }
        player?.addListener(listener)
        onDispose {
            player?.removeListener(listener)
            player?.release()
        }
    }

    LaunchedEffect(player, videoItem?.mediaItem) {
        if (player != null && videoItem != null) {
            player.setMediaItem(videoItem.mediaItem)
            player.prepare()
            player.playWhenReady = true
        }
    }
    LaunchedEffect(player, isCompact) {
        if (isCompact) player?.pause() else player?.play()
    }

    val openProgress = remember { Animatable(0f) }
    var isClosing by remember(photoTile.uuid) { mutableStateOf(false) }
    var showHeartBurst by remember(photoTile.uuid) { mutableStateOf(false) }

    LaunchedEffect(photoTile.uuid) {
        openProgress.snapTo(0f)
        openProgress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 390f))
    }

    fun closePreview(openFullScreen: Boolean) {
        if (isClosing || isUnhiding) return
        isClosing = true
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        scope.launch {
            openProgress.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 460f))
            previewViewModel.clearUnhideProgress(photoTile.uuid)
            if (openFullScreen) onOpenFullScreen(photoTile, sourceBounds) else onDismiss()
        }
    }

    fun addFavoriteAndClose() {
        if (isClosing || isCompact) return
        isClosing = true
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
        if (!isFavorite) previewViewModel.addToFavorites(photoTile.uuid)
        showHeartBurst = true
        scope.launch {
            openProgress.animateTo(0f, tween(durationMillis = 330))
            delay(420L)
            onDismiss()
        }
    }

    BackHandler(enabled = !isUnhiding) {
        closePreview(openFullScreen = false)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val aspectRatio = if (photoTile.type.isVideo) videoAspectRatio else 1f
        val availableWidth = this.maxWidth * 0.88f
        val availableHeight = this.maxHeight * 0.64f
        val expandedWidth = if (availableWidth / availableHeight > aspectRatio) {
            availableHeight * aspectRatio
        } else {
            availableWidth
        }
        val cardWidthTarget = if (isCompact) 132.dp else expandedWidth
        val cardHeightTarget = cardWidthTarget / aspectRatio
        val cardWidth by animateDpAsState(
            cardWidthTarget,
            spring(dampingRatio = 0.82f, stiffness = 360f),
            label = "quick-preview-width",
        )
        val cardHeight by animateDpAsState(
            cardHeightTarget,
            spring(dampingRatio = 0.82f, stiffness = 360f),
            label = "quick-preview-height",
        )
        val progress = openProgress.value
        val rootLeft = rootBounds?.left ?: 0f
        val rootTop = rootBounds?.top ?: 0f
        val rootWidth = rootBounds?.width ?: with(density) { maxWidth.toPx() }
        val sourceWidth = sourceBounds?.width ?: 0f
        val sourceHeight = sourceBounds?.height ?: 0f
        val destinationWidth = with(density) { cardWidth.toPx() }.coerceAtLeast(1f)
        val destinationHeight = with(density) { cardHeight.toPx() }.coerceAtLeast(1f)
        val sourceCenterX = sourceBounds?.center?.x?.minus(rootLeft) ?: rootWidth / 2f
        val sourceCenterY = sourceBounds?.center?.y?.minus(rootTop) ?: rootHeight / 2f
        val startScaleX = if (sourceWidth > 0f) {
            (sourceWidth / destinationWidth).coerceIn(0.05f, 1.5f)
        } else 1f
        val startScaleY = if (sourceHeight > 0f) {
            (sourceHeight / destinationHeight).coerceIn(0.05f, 1.5f)
        } else 1f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.70f * progress))
                .clickable(
                    enabled = !isUnhiding && !isClosing,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { closePreview(openFullScreen = false) },
                ),
        )

        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(cardWidth)
                    .height(cardHeight)
                    .graphicsLayer {
                        scaleX = startScaleX + (1f - startScaleX) * progress
                        scaleY = startScaleY + (1f - startScaleY) * progress
                        translationX = (sourceCenterX - rootWidth / 2f) * (1f - progress)
                        translationY = (sourceCenterY - rootHeight / 2f) * (1f - progress)
                    }
                    .clip(RoundedCornerShape(25.dp))
                    .background(Color.Black)
                    .clickable(
                        enabled = !isCompact && !isClosing,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { closePreview(openFullScreen = true) },
                    ),
            ) {
                val thumbnailRequest = remember(photoTile.uuid, photoTile.type) {
                    EncryptedImageRequestData.Thumbnail(photoTile.uuid, photoTile.type)
                }
                val thumbnailPainter = rememberEncryptedImagePainter(
                    data = thumbnailRequest,
                    placeholder = android.R.color.black,
                    placeholderMemoryCacheKey = thumbnailRequest.memoryCacheKey,
                )
                if (photoTile.type.isVideo && player != null) {
                    ContentFrame(
                        player = player,
                        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                        shutter = {
                            Image(
                                painter = thumbnailPainter,
                                contentDescription = photoTile.fileName,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (!photoTile.type.isVideo && photo != null) {
                    Image(
                        painter = rememberEncryptedImagePainter(
                            data = EncryptedImageRequestData.VaultFile(
                                internalFileName = photo.internalFileName,
                                mimeType = photo.type.mimeType,
                                playAnimation = true,
                            ),
                            placeholder = android.R.color.black,
                        ),
                        contentDescription = photo.fileName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Image(
                        painter = thumbnailPainter,
                        contentDescription = photoTile.fileName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }

            AnimatedVisibility(
                visible = !isCompact && progress > 0.72f,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = cardHeight / 2f + 16.dp),
                enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 3 }),
                exit = fadeOut(tween(110)) + slideOutVertically(targetOffsetY = { it / 4 }),
            ) {
                Row(
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .width(expandedWidth),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassPopupActionButton(
                        onClick = ::addFavoriteAndClose,
                        modifier = Modifier.weight(1f),
                        primary = true,
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(CoreR.string.quick_preview_add_to_favorite),
                            maxLines = 1,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    GlassPopupActionButton(
                        onClick = {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                            photo?.let(previewViewModel::unhide)
                        },
                        modifier = Modifier.weight(1f),
                        enabled = photo != null,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_export),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(CoreR.string.quick_preview_unhide),
                            maxLines = 1,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isCompact,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = cardHeight / 2f + 14.dp),
                enter = fadeIn(tween(160)) + slideInVertically(initialOffsetY = { it / 5 }),
                exit = fadeOut(tween(120)) + slideOutVertically(targetOffsetY = { it / 5 }),
            ) {
                GlassPopupSurface(
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .widthIn(min = 178.dp, max = 244.dp)
                        .animateContentSize(),
                    shape = RoundedCornerShape(22.dp),
                    blurRadius = 14.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            progressState?.completed == true -> Color(0xFF55D99A)
                                            progressState?.failed == true -> MaterialTheme.colorScheme.error
                                            else -> Color(0xFFFFB35C)
                                        }
                                    ),
                            )
                            Text(
                                text = when {
                                    progressState?.completed == true -> stringResource(R.string.common_done)
                                    progressState?.failed == true -> stringResource(R.string.common_error)
                                    else -> stringResource(R.string.export_exporting)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                (progressState?.progress?.times(100f)?.toInt() ?: 0).toString() + "%",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LiquidProgressBar(progressState?.progress ?: 0f)
                        if (progressState?.failed == true) {
                            TextButton(
                                onClick = { photo?.let(previewViewModel::unhide) },
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text(stringResource(R.string.common_try_again))
                            }
                        }
                    }
                }
            }
        }

        HeartBurst(visible = showHeartBurst)
    }
}

@Composable
private fun HeartBurst(visible: Boolean) {
    val xOffsets = listOf(-74f, -49f, -24f, 6f, 33f, 59f, 83f)
    val yHeights = listOf(160f, 206f, 148f, 226f, 185f, 230f, 170f)
    val rotations = listOf(-18f, 13f, -9f, 21f, -22f, 11f, -6f)

    Box(Modifier.fillMaxSize()) {
        xOffsets.indices.forEach { index ->
            val rise by animateFloatAsState(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(durationMillis = 720, delayMillis = index * 36),
                label = "favorite-heart-rise-$index",
            )
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = Color(0xFFFF426E),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(
                        x = (xOffsets[index] + sin(rise * PI * 2 + index) * 13f).dp,
                        y = (86f - yHeights[index] * rise).dp,
                    )
                    .graphicsLayer {
                        alpha = (1f - rise).coerceIn(0f, 1f)
                        rotationZ = rotations[index] * rise
                        scaleX = 0.75f + rise * 0.45f
                        scaleY = 0.75f + rise * 0.45f
                    },
            )
        }
    }
}

@Composable
private fun LiquidProgressBar(progress: Float) {
    val animatedProgress by animateFloatAsState(
        progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.94f, stiffness = 38f),
        label = "unhide-liquid-progress",
    )
    val waveTransition = rememberInfiniteTransition(label = "unhide-liquid-wave")
    val phase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 1_250, easing = LinearEasing)),
        label = "unhide-liquid-wave-phase",
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(9.dp)
            .clip(CircleShape),
    ) {
        drawRoundRect(
            color = Color.White.copy(alpha = 0.13f),
            cornerRadius = CornerRadius(size.height / 2f),
        )
        val fillWidth = size.width * animatedProgress
        if (fillWidth > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFFF4E83), Color(0xFFFFA266)),
                    startX = 0f,
                    endX = fillWidth.coerceAtLeast(1f),
                ),
                size = androidx.compose.ui.geometry.Size(fillWidth, size.height),
                cornerRadius = CornerRadius(size.height / 2f),
            )
            val wave = Path()
            wave.moveTo(0f, size.height * 0.45f)
            var x = 0f
            while (x <= fillWidth) {
                val y = size.height * 0.45f + sin((x / size.width * PI * 2) + phase) * size.height * 0.18f
                wave.lineTo(x, y.toFloat())
                x += 4f
            }
            drawPath(
                wave,
                Color.White.copy(alpha = 0.55f),
                style = Stroke(width = 1.1.dp.toPx()),
            )
        }
    }
}
