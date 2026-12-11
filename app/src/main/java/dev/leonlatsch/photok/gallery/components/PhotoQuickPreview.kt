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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import java.util.concurrent.atomic.AtomicBoolean
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import coil.compose.AsyncImagePainter
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.core.R as CoreR
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.imageviewer.ui.compose.VideoTransportBar
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.ConfirmationDialog
import dev.leonlatsch.photok.ui.components.LocalPhotokGlassBackdrop
import dev.leonlatsch.photok.ui.systembars.NavigationBarBackground
import dev.leonlatsch.photok.ui.systembars.StatusBarBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun PhotoQuickPreview(
    photoTile: PhotoTile,
    sourceBounds: Rect?,
    onDismiss: () -> Unit,
    onOpenFullScreen: (PhotoTile, Rect?) -> Unit,
) {
    val previewViewModel: PhotoQuickPreviewViewModel = hiltViewModel()
    val favoriteIds by previewViewModel.favoritePhotoIds.collectAsStateWithLifecycle()
    val unhideProgress by previewViewModel.unhideProgress.collectAsStateWithLifecycle()
    val deleteProgress by previewViewModel.deleteProgress.collectAsStateWithLifecycle()
    val photo by previewViewModel.currentPhoto.collectAsStateWithLifecycle()
    val videoItem = photo?.takeIf { it.type.isVideo }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isFavorite = photoTile.uuid in favoriteIds
    val progressState = unhideProgress?.takeIf { it.photoUuid == photoTile.uuid }
    val deleteState = deleteProgress?.takeIf { it.photoUuid == photoTile.uuid }
    val isCompact = progressState != null || deleteState != null
    val isUnhiding = progressState != null && !progressState.completed && !progressState.failed
    val isDeleting = deleteState?.deleting == true

    LaunchedEffect(photoTile.uuid) {
        previewViewModel.ensurePhotoAvailable(photoTile.uuid)
    }

    var videoAspectRatio by remember(photoTile.uuid) { mutableFloatStateOf(9f / 16f) }
    var fullResolutionPreviewReady by remember(photoTile.uuid) { mutableStateOf(false) }
    // Do not allocate a decoder/player while the preview window is still opening.
    // The thumbnail remains visible until the opening morph has completed.
    val player = remember(photoTile.uuid, photoTile.type.isVideo, fullResolutionPreviewReady) {
        if (photoTile.type.isVideo && fullResolutionPreviewReady) {
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(previewViewModel.mediaSourceFactory)
                .build()
                .apply { volume = 0f }
        } else {
            null
        }
    }
    val playerReleased = remember(player) { AtomicBoolean(false) }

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
            if (playerReleased.compareAndSet(false, true)) {
                runCatching { player?.removeListener(listener) }
                runCatching { player?.release() }
            }
        }
    }

    LaunchedEffect(player, videoItem?.internalFileName, fullResolutionPreviewReady) {
        val selectedVideo = videoItem
        if (!playerReleased.get() && fullResolutionPreviewReady && player != null && selectedVideo != null) {
            player.setMediaItem(previewViewModel.createMediaItem(selectedVideo))
            player.prepare()
            player.playWhenReady = true
        }
    }

    val openProgress = remember(photoTile.uuid) { Animatable(0f) }
    val delayedActionsVisible by remember(photoTile.uuid) {
        derivedStateOf { openProgress.value > 0.90f }
    }
    var dialogBounds by remember(photoTile.uuid) { mutableStateOf<Rect?>(null) }
    var isClosing by remember(photoTile.uuid) { mutableStateOf(false) }
    var openingAnimationCompleted by remember(photoTile.uuid) { mutableStateOf(false) }
    var showHeartBurst by remember(photoTile.uuid) { mutableStateOf(false) }
    var showDeleteConfirmation by remember(photoTile.uuid) { mutableStateOf(false) }
    var isFinishingUnhide by remember(photoTile.uuid) { mutableStateOf(false) }

    LaunchedEffect(dialogBounds, photoTile.uuid) {
        val bounds = dialogBounds ?: return@LaunchedEffect
        if (bounds.width > 0f && bounds.height > 0f && openProgress.value == 0f) {
            openProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 390f),
            )
            delay(80L)
            if (!isClosing) {
                openingAnimationCompleted = true
                fullResolutionPreviewReady = true
            }
        }
    }

    LaunchedEffect(progressState?.completed) {
        if (progressState?.completed == true && !isClosing) {
            delay(520L)
            isFinishingUnhide = true
            delay(380L)
            previewViewModel.clearUnhideProgress(photoTile.uuid)
            previewViewModel.clearDeleteProgress(photoTile.uuid)
            onDismiss()
        }
    }

    LaunchedEffect(deleteState?.completed) {
        if (deleteState?.completed == true && !isClosing) {
            delay(520L)
            isFinishingUnhide = true
            delay(380L)
            previewViewModel.clearDeleteProgress(photoTile.uuid)
            onDismiss()
        }
    }

    val finishAlpha by animateFloatAsState(
        targetValue = if (isFinishingUnhide) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "unhide-popup-finish-fade",
    )

    fun closePreview(openFullScreen: Boolean) {
        if (isClosing || isUnhiding || isDeleting || isFinishingUnhide || showHeartBurst) return
        isClosing = true
        haptic.performHapticFeedback(
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
        )
        scope.launch {
            openProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 210),
            )
            previewViewModel.clearUnhideProgress(photoTile.uuid)
            previewViewModel.clearDeleteProgress(photoTile.uuid)
            if (openFullScreen) onOpenFullScreen(photoTile, sourceBounds) else onDismiss()
        }
    }

    fun addFavoriteAndClose() {
        if (isClosing || isCompact || isFinishingUnhide) return
        isClosing = true
        haptic.performHapticFeedback(
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm,
        )
        if (!isFavorite) previewViewModel.addToFavorites(photoTile.uuid)
        showHeartBurst = true
        scope.launch {
            openProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 330),
            )
            delay(1_350L)
            previewViewModel.clearUnhideProgress(photoTile.uuid)
            onDismiss()
        }
    }

    fun startUnhide() {
        val target = photo ?: return
        if (isCompact || isClosing || isFinishingUnhide) return
        haptic.performHapticFeedback(
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm,
        )
        previewViewModel.unhide(target)
    }

    fun confirmDelete() {
        val target = photo ?: return
        if (isCompact || isClosing || isFinishingUnhide) return
        haptic.performHapticFeedback(
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm,
        )
        previewViewModel.delete(target)
    }

    BackHandler(enabled = true) {
        if (!isUnhiding && !isDeleting && !isClosing && !isFinishingUnhide && !showHeartBurst) {
            closePreview(openFullScreen = false)
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isUnhiding && !isDeleting && !isClosing && !isFinishingUnhide && !showHeartBurst) {
                closePreview(openFullScreen = false)
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // A Dialog is a separate Android window. Do not let Vitro sample the activity's
        // live backdrop across windows; dialog surfaces must use their safe glass fallback.
        CompositionLocalProvider(LocalPhotokGlassBackdrop provides null) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { dialogBounds = it.boundsInWindow() },
            ) {
            val root = dialogBounds
            val rootLeft = root?.left ?: 0f
            val rootTop = root?.top ?: 0f
            val rootWidth = root?.width?.coerceAtLeast(1f)
                ?: with(LocalDensity.current) { maxWidth.toPx() }
            val rootHeight = root?.height?.coerceAtLeast(1f)
                ?: with(LocalDensity.current) { maxHeight.toPx() }
            val sourceWidth = sourceBounds?.width ?: 0f
            val sourceHeight = sourceBounds?.height ?: 0f

            StatusBarBackground(Color.Black.copy(alpha = 0.78f))
            NavigationBarBackground(Color.Black.copy(alpha = 0.78f))

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = openProgress.value * (1f - finishAlpha).coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable(
                        enabled = !isUnhiding && !isDeleting && !isClosing && !isFinishingUnhide && !showHeartBurst,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { closePreview(openFullScreen = false) },
                    ),
            )

            // 56% of the available width mirrors the reference frame; the 9:16 ratio stays fixed
            // regardless of the aspect ratio of the selected photo or video.
            val portraitFrameWidth = minOf(
                maxWidth * 0.56f,
                maxHeight * 0.62f * (9f / 16f),
            )
            val portraitFrameHeight = portraitFrameWidth * (16f / 9f)
            val compactPanelWidth = minOf(188.dp, (maxWidth - 32.dp).coerceAtLeast(150.dp))
            val compactMediaWidth = minOf(76.dp, compactPanelWidth - 44.dp)
            val compactMediaHeight = compactMediaWidth * (16f / 9f)
            val compactPanelHeight = if (progressState?.failed == true || deleteState?.failed == true) 258.dp else 226.dp
            val normalActionPopupHeight = 156.dp

            val panelWidth by animateDpAsState(
                targetValue = if (isCompact) compactPanelWidth else portraitFrameWidth,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                label = "preview-panel-width",
            )
            val panelHeight by animateDpAsState(
                targetValue = if (isCompact) compactPanelHeight
                else portraitFrameHeight + 12.dp + normalActionPopupHeight,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                label = "preview-panel-height",
            )
            val mediaWidth by animateDpAsState(
                targetValue = if (isCompact) compactMediaWidth else portraitFrameWidth,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                label = "preview-media-width",
            )
            val mediaHeight by animateDpAsState(
                targetValue = if (isCompact) compactMediaHeight else portraitFrameHeight,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                label = "preview-media-height",
            )

            val sourceCenterX = sourceBounds?.center?.x?.minus(rootLeft) ?: rootWidth / 2f
            val sourceCenterY = sourceBounds?.center?.y?.minus(rootTop) ?: rootHeight / 2f
            val frameCenterOffsetY = with(LocalDensity.current) {
                ((normalActionPopupHeight + 12.dp) / 2f).toPx()
            }
            val targetFrameCenterY = rootHeight / 2f - frameCenterOffsetY
            val destinationWidth = with(LocalDensity.current) { portraitFrameWidth.toPx() }.coerceAtLeast(1f)
            val destinationHeight = with(LocalDensity.current) { portraitFrameHeight.toPx() }.coerceAtLeast(1f)
            val startScaleX = if (sourceWidth > 0f) {
                (sourceWidth / destinationWidth).coerceIn(0.05f, 1.5f)
            } else 1f
            val startScaleY = if (sourceHeight > 0f) {
                (sourceHeight / destinationHeight).coerceIn(0.05f, 1.5f)
            } else 1f

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(panelWidth)
                    .height(panelHeight)
                    .graphicsLayer { alpha = 1f - finishAlpha },
            ) {
                AnimatedVisibility(
                    visible = isCompact,
                    modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(tween(220)) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
                    ),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
                ) {
                    GlassPopupSurface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(25.dp),
                        blurRadius = 30.dp,
                    ) {}
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = if (isCompact) 12.dp else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .width(mediaWidth)
                            .height(mediaHeight)
                            .graphicsLayer {
                                if (!isCompact) {
                                    val scaleXValue = startScaleX + (1f - startScaleX) * openProgress.value
                                    val scaleYValue = startScaleY + (1f - startScaleY) * openProgress.value
                                    this.scaleX = scaleXValue
                                    this.scaleY = scaleYValue
                                    translationX = (sourceCenterX - rootWidth / 2f) * (1f - openProgress.value)
                                    translationY = (sourceCenterY - targetFrameCenterY) * (1f - openProgress.value)
                                }
                            }
                            .clip(RoundedCornerShape(27.dp))
                            .background(Color.Black)
                            .border(
                                width = 0.7.dp,
                                color = Color.White.copy(alpha = 0.52f),
                                shape = RoundedCornerShape(27.dp),
                            )
                            .clickable(
                                enabled = !isCompact && !isClosing && openingAnimationCompleted,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { closePreview(openFullScreen = true) },
                            ),
                    ) {
                        PreviewMediaContent(
                            photoTile = photoTile,
                            photo = photo,
                            player = player,
                            videoAspectRatio = videoAspectRatio,
                            isCompact = isCompact,
                            allowFullResolution = fullResolutionPreviewReady,
                        )
                    }

                    if (isCompact) {
                        Spacer(Modifier.height(9.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                deleteState?.completed == true || progressState?.completed == true -> Color(0xFF55D99A)
                                                deleteState?.failed == true || progressState?.failed == true -> MaterialTheme.colorScheme.error
                                                else -> Color(0xFFFFB35C)
                                            },
                                        ),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        deleteState?.completed == true || progressState?.completed == true -> stringResource(CoreR.string.common_done)
                                        deleteState?.failed == true || progressState?.failed == true -> stringResource(R.string.common_error)
                                        deleteState != null -> stringResource(CoreR.string.delete_deleting)
                                        else -> stringResource(R.string.export_exporting)
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "${if (deleteState != null) if (deleteState.completed) 100 else 0 else (progressState?.progress?.times(100f)?.toInt() ?: 0)}%",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            LiquidProgressBar(
                                progress = if (deleteState != null) if (deleteState.completed) 1f else 0f else progressState?.progress ?: 0f,
                                indeterminate = deleteState?.deleting == true,
                            )

                            if (progressState?.failed == true || deleteState?.failed == true) {
                                TextButton(
                                    onClick = {
                                        if (deleteState?.failed == true) photo?.let(previewViewModel::delete)
                                        else photo?.let(previewViewModel::unhide)
                                    },
                                    modifier = Modifier.align(Alignment.End),
                                ) {
                                    Text(stringResource(R.string.common_try_again))
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(12.dp))
                        AnimatedVisibility(
                            visible = openingAnimationCompleted && !isFinishingUnhide,
                            enter = fadeIn(tween(180)) + slideInVertically(
                                initialOffsetY = { it / 4 },
                                animationSpec = tween(230),
                            ),
                            exit = fadeOut(tween(120)) + slideOutVertically(
                                targetOffsetY = { it / 5 },
                                animationSpec = tween(130),
                            ),
                        ) {
                            GlassPopupSurface(
                                modifier = Modifier.width(minOf(portraitFrameWidth * 0.92f, 238.dp)),
                                shape = RoundedCornerShape(21.dp),
                                blurRadius = 30.dp,
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    AnimatedVisibility(
                                        visible = openingAnimationCompleted,
                                        enter = fadeIn(tween(180, delayMillis = 70)) + slideInVertically(
                                            initialOffsetY = { it / 3 },
                                            animationSpec = tween(230, delayMillis = 70),
                                        ),
                                    ) {
                                        PreviewActionRow(
                                            label = stringResource(CoreR.string.quick_preview_add_to_favorite),
                                            onClick = ::addFavoriteAndClose,
                                            icon = {
                                                Text(
                                                    "♡",
                                                    fontSize = 22.sp,
                                                    color = Color(0xFFFF6B91),
                                                    lineHeight = 22.sp,
                                                )
                                            },
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .height(0.7.dp)
                                            .background(Color.White.copy(alpha = 0.16f)),
                                    )

                                    AnimatedVisibility(
                                        visible = delayedActionsVisible,
                                        enter = fadeIn(tween(180, delayMillis = 210)) + slideInVertically(
                                            initialOffsetY = { it / 3 },
                                            animationSpec = tween(230, delayMillis = 210),
                                        ),
                                    ) {
                                        PreviewActionRow(
                                            label = stringResource(CoreR.string.quick_preview_unhide),
                                            onClick = ::startUnhide,
                                            enabled = photo != null,
                                            icon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_export),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                    tint = Color.White.copy(alpha = 0.92f),
                                                )
                                            },
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .height(0.7.dp)
                                            .background(Color.White.copy(alpha = 0.16f)),
                                    )

                                    AnimatedVisibility(
                                        visible = delayedActionsVisible,
                                        enter = fadeIn(tween(180, delayMillis = 350)) + slideInVertically(
                                            initialOffsetY = { it / 3 },
                                            animationSpec = tween(230, delayMillis = 350),
                                        ),
                                    ) {
                                        PreviewActionRow(
                                            label = stringResource(CoreR.string.common_delete),
                                            onClick = { showDeleteConfirmation = true },
                                            enabled = photo != null,
                                            icon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_viewer_trash),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.error,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ConfirmationDialog(
                show = showDeleteConfirmation,
                onDismissRequest = { showDeleteConfirmation = false },
                text = stringResource(CoreR.string.delete_are_you_sure_this),
                onConfirm = ::confirmDelete,
            )

            HeartBurst(visible = showHeartBurst)
            }
        }
    }
}

@Composable
private fun PreviewMediaContent(
    photoTile: PhotoTile,
    photo: dev.leonlatsch.photok.model.database.entity.Photo?,
    player: ExoPlayer?,
    videoAspectRatio: Float,
    isCompact: Boolean,
    allowFullResolution: Boolean,
) {
    val thumbnailRequest = remember(photoTile.uuid, photoTile.type) {
        EncryptedImageRequestData.Thumbnail(photoTile.uuid, photoTile.type)
    }
    val fullResolutionSizeResolver = rememberEncryptedImageSizeResolver()
    val thumbnailPainter = rememberEncryptedImagePainter(
        data = thumbnailRequest,
        placeholder = android.R.color.black,
        placeholderMemoryCacheKey = thumbnailRequest.memoryCacheKey,
        priority = EncryptedImageLoadPriority.IMMEDIATE,
    )
    var currentPositionMs by remember(player) { mutableStateOf(0L) }
    var seekPositionMs by remember(player) { mutableStateOf(0L) }
    var isSeeking by remember(player) { mutableStateOf(false) }
    var isScrubberExpanded by remember(player) { mutableStateOf(false) }
    var wasPlayingBeforeScrub by remember(player) { mutableStateOf(false) }
    var isPreviewPlaying by remember(player) { mutableStateOf(false) }
    var isPreviewMuted by remember(player) { mutableStateOf(true) }
    var previewPlaybackSpeed by remember(player) { mutableFloatStateOf(1f) }
    val videoDurationMs = player?.duration?.takeIf { it > 0L } ?: 0L

    LaunchedEffect(player, isCompact) {
        if (isCompact) return@LaunchedEffect
        val activePlayer = player ?: return@LaunchedEffect
        while (true) {
            if (!isSeeking) currentPositionMs = activePlayer.currentPosition.coerceAtLeast(0L)
            isPreviewPlaying = activePlayer.isPlaying
            delay(100L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(fullResolutionSizeResolver)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (photoTile.type.isVideo && player != null) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val frameAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
                val mediaWidth = if (videoAspectRatio > frameAspect) {
                    maxWidth
                } else {
                    maxHeight * videoAspectRatio
                }
                val mediaHeight = mediaWidth / videoAspectRatio.coerceAtLeast(0.1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(mediaWidth)
                        .height(mediaHeight),
                ) {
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
                    // Always render the transport surface for a ready video preview.
                    // Some decoders report duration as 0 until metadata is ready; hiding the
                    // entire bar here made it appear randomly absent for those files.
                    if (!isCompact && allowFullResolution) {
                        val nextPreviewSpeed = when (previewPlaybackSpeed) {
                            1f -> 1.25f
                            1.25f -> 1.5f
                            1.5f -> 2f
                            else -> 1f
                        }
                        VideoTransportBar(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 9.dp, vertical = 10.dp)
                                .fillMaxWidth(0.94f),
                            position = { if (isSeeking) seekPositionMs else currentPositionMs },
                            duration = videoDurationMs,
                            isPlaying = isPreviewPlaying,
                            isScrubbing = isSeeking,
                            // Match the fullscreen viewer: expand the shared scrubber as soon
                            // as the pointer goes down, before horizontal drag crosses touch slop.
                            isExpanded = isScrubberExpanded,
                            isMuted = isPreviewMuted,
                            volumeFraction = if (isPreviewMuted) 0f else 1f,
                            playbackSpeedLabel = previewPlaybackSpeed.toString().removeSuffix(".0") + "x",
                            canPlayPause = true,
                            canSeek = videoDurationMs > 0L && player.isCurrentMediaItemSeekable,
                            canSetVolume = true,
                            onPlayPause = {
                                if (player.isPlaying) player.pause() else player.play()
                            },
                            onScrubStart = {
                                wasPlayingBeforeScrub = player.isPlaying
                                player.pause()
                                isSeeking = true
                            },
                            onScrub = { position ->
                                seekPositionMs = position
                            },
                            onScrubFinished = {
                                if (videoDurationMs > 0L && player.isCurrentMediaItemSeekable) {
                                    val safePosition = seekPositionMs.coerceIn(0L, videoDurationMs)
                                    player.seekTo(safePosition)
                                    currentPositionMs = safePosition
                                }
                                isSeeking = false
                                if (wasPlayingBeforeScrub) player.play()
                                wasPlayingBeforeScrub = false
                            },
                            onExpansionStart = { isScrubberExpanded = true },
                            onExpansionEnd = { isScrubberExpanded = false },
                            onMuteToggle = {
                                isPreviewMuted = !isPreviewMuted
                                player.volume = if (isPreviewMuted) 0f else 1f
                            },
                            onSpeedClick = {
                                previewPlaybackSpeed = nextPreviewSpeed
                                player.setPlaybackSpeed(nextPreviewSpeed)
                            },
                        )
                    }
                }
            }
        } else if (!photoTile.type.isVideo && photo != null && !isCompact && allowFullResolution) {
            val fullResolutionPainter = rememberEncryptedImagePainter(
                data = EncryptedImageRequestData.VaultFile(
                    internalFileName = photo.internalFileName,
                    mimeType = photo.type.mimeType,
                    playAnimation = true,
                ),
                placeholder = android.R.color.transparent,
                sizeResolver = fullResolutionSizeResolver,
                priority = EncryptedImageLoadPriority.IMMEDIATE,
            )

            // Keep the thumbnail on screen while the full-resolution image is still decrypting
            // and decoding. Swapping straight to a painter with a black placeholder caused the
            // preview to flash black. The full image is drawn on top only once it is ready.
            Image(
                painter = thumbnailPainter,
                contentDescription = photoTile.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            if (fullResolutionPainter.state is AsyncImagePainter.State.Success) {
                Image(
                    painter = fullResolutionPainter,
                    contentDescription = photo.fileName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
        } else {
            Image(
                painter = thumbnailPainter,
                contentDescription = photoTile.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
private fun PreviewActionRow(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(45.dp)
            .clip(RoundedCornerShape(15.dp))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        icon()
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
        )
    }
}

@Composable
private fun HeartBurst(visible: Boolean) {
    val xFractions = listOf(
        -0.42f, -0.34f, -0.26f, -0.18f, -0.10f, -0.02f, 0.06f, 0.14f,
        0.22f, 0.30f, 0.38f, -0.37f, -0.20f, -0.03f, 0.17f, 0.35f,
    )
    val heights = listOf(
        0.72f, 0.88f, 0.79f, 0.94f, 0.68f, 0.84f, 0.98f, 0.76f,
        0.91f, 0.70f, 0.86f, 0.99f, 0.73f, 0.90f, 0.81f, 0.96f,
    )
    val sizes = listOf(17, 25, 20, 31, 22, 28, 18, 33, 23, 19, 29, 21, 34, 18, 27, 22)
    val rotations = listOf(-17f, 12f, -8f, 20f, -24f, 11f, -12f, 18f, -19f, 9f, -14f, 22f, -7f, 16f, -21f, 10f)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        xFractions.indices.forEach { index ->
            val rise by animateFloatAsState(
                targetValue = if (visible) 1f else 0f,
                animationSpec = tween(durationMillis = 1_080, delayMillis = index * 34),
                label = "favorite-heart-rise-$index",
            )
            val fadeIn = ((rise - 0.02f) / 0.20f).coerceIn(0f, 1f)
            val fadeOut = (1f - ((rise - 0.78f) / 0.22f).coerceIn(0f, 1f))
            val drift = sin(rise * PI * 2 + index) * 11f
            Text(
                text = "♥",
                color = Color(0xFFFF426E),
                fontSize = sizes[index].sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(
                        x = maxWidth * xFractions[index] + drift.dp,
                        y = -(maxHeight * heights[index] * rise),
                    )
                    .graphicsLayer {
                        alpha = (fadeIn * fadeOut).coerceIn(0f, 1f)
                        rotationZ = rotations[index] * rise
                        scaleX = 0.72f + rise * 0.52f
                        scaleY = 0.72f + rise * 0.52f
                    },
            )
        }
    }
}

@Composable
internal fun LiquidProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    indeterminate: Boolean = false,
) {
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
        modifier = modifier
            .fillMaxWidth()
            .height(9.dp)
            .clip(CircleShape),
    ) {
        drawRoundRect(
            color = Color.White.copy(alpha = 0.13f),
            cornerRadius = CornerRadius(size.height / 2f),
        )
        if (indeterminate) {
            val segmentWidth = size.width * 0.34f
            val travel = size.width + segmentWidth
            val segmentLeft = (travel * (phase / (PI * 2).toFloat()) - segmentWidth)
                .coerceIn(-segmentWidth, size.width)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFFF4E83), Color(0xFFFFA266)),
                    startX = segmentLeft,
                    endX = segmentLeft + segmentWidth,
                ),
                topLeft = androidx.compose.ui.geometry.Offset(segmentLeft, 0f),
                size = androidx.compose.ui.geometry.Size(segmentWidth, size.height),
                cornerRadius = CornerRadius(size.height / 2f),
            )
        } else {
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
}
