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

import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.view.HapticFeedbackConstants
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import io.github.itshedimisawi.vitro.glassEffectContainer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.Icons
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.components.AlbumPickerDialog
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiEvent
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerUiState
import dev.leonlatsch.photok.other.extensions.launchAndIgnoreTimer
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.settings.ui.compose.LocalConfig
import dev.leonlatsch.photok.ui.components.ConfirmationDialog
import dev.leonlatsch.photok.ui.components.RoundedDropdownMenu
import dev.leonlatsch.photok.ui.PhotokHaptic
import dev.leonlatsch.photok.ui.performPhotokHaptic
import androidx.compose.ui.platform.LocalView
import dev.leonlatsch.photok.ui.theme.Dimens
import dev.leonlatsch.photok.uicomponnets.Dialogs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImageViewerControls(
    showControls: Boolean,
    currentItem: ImageViewerItem?,
    items: List<ImageViewerItem>,
    currentPageIndex: Int,
    onSelectPage: (Int) -> Unit,
    uiState: ImageViewerUiState,
    handleUiEvent: (ImageViewerUiEvent) -> Unit,
    onBack: () -> Unit,
    onDelete: (ImageViewerItem) -> Unit = { item ->
        handleUiEvent(ImageViewerUiEvent.ConfirmDelete(item))
    },
    modifier: Modifier = Modifier,
    onScrubPage: suspend (Int) -> Unit = { index -> onSelectPage(index) },
    videoPosition: () -> Long = { 0L },
    videoDuration: Long = 0L,
    isVideoScrubberExpanded: Boolean = false,
    keepFilmstripVisible: Boolean = false,
    onFilmstripInteractionChange: (Boolean) -> Unit = {},
) {
    var exportDirectoryUri by remember { mutableStateOf<Uri?>(null) }
    val isPinned = currentItem?.photo?.uuid in uiState.pinnedPhotoIds
    val isViewerFavorite = currentItem?.photo?.uuid in uiState.favoritePhotoIds
    val activity = LocalActivity.current
    val isVideo = currentItem is ImageViewerItem.Video
    val configuration = LocalConfiguration.current

    val importedAt = currentItem?.photo?.importedAt
    val importedDate = remember(importedAt) {
        importedAt?.let {
            SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date(it))
        }.orEmpty()
    }
    val importedAtLabel = stringResource(R.string.view_photo_detail_import_at_label)
    val importedTime = remember(importedAt) {
        importedAt?.let {
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(it))
        }.orEmpty()
    }

    val pickExportTargetLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { exportTarget ->
            exportTarget ?: return@rememberLauncherForActivityResult
            exportDirectoryUri = exportTarget
            handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(ImageViewerUiState.Dialog.ConfirmExport))
        }

    val showFilmstrip by remember(configuration.orientation, showControls, keepFilmstripVisible, currentItem, items.size, isVideoScrubberExpanded) {
        derivedStateOf {
            (showControls || keepFilmstripVisible) &&
                !isVideoScrubberExpanded &&
                items.size > 1 &&
                !(currentItem is ImageViewerItem.Video && configuration.orientation == ORIENTATION_LANDSCAPE)
        }
    }

    val showButtons by remember(configuration.orientation, showControls, currentItem, isVideoScrubberExpanded) {
        derivedStateOf {
            when (currentItem) {
                is ImageViewerItem.Image -> showControls
                is ImageViewerItem.Video -> showControls && !isVideoScrubberExpanded && configuration.orientation != ORIENTATION_LANDSCAPE
                null -> showControls
            }
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (GLASS_ENABLED && !isVideo) Modifier.glassEffectContainer(spacing = 8.dp)
                    else Modifier
                ),
        ) {
            AnimatedVisibility(
                visible = showControls && !isVideoScrubberExpanded,
                // Visibility must not alter layout or scale: fade at the exact same position.
                enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(220)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 9.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ViewerGlassIconButton(
                            icon = R.drawable.ic_viewer_chevron_back,
                            contentDescription = stringResource(R.string.common_cancel),
                            onClick = onBack,
                            isVideo = isVideo,
                        )

                        ViewerControlSurface(isVideo = isVideo,
                            modifier = Modifier
                                .width(166.dp)
                                .height(48.dp),
                            shape = CircleShape,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 18.dp, vertical = 4.dp)
                                    .semantics {
                                        contentDescription = buildString {
                                            append(importedAtLabel)
                                            append(" ")
                                            append(importedDate)
                                            append(" ")
                                            append(importedTime)
                                        }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = importedDate,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = importedTime,
                                    fontSize = 10.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        Box {
                            ViewerGlassIconButton(
                                icon = R.drawable.ic_viewer_more_horiz,
                                contentDescription = stringResource(R.string.common_more),
                                onClick = {
                                    handleUiEvent(
                                        ImageViewerUiEvent.UpdateCurrentDialog(
                                            ImageViewerUiState.Dialog.MoreMenu,
                                        )
                                    )
                                },
                                isVideo = isVideo,
                            )
                            MoreMenu(
                                visible = uiState.inputs.currentDialog == ImageViewerUiState.Dialog.MoreMenu,
                                onDismissRequest = {
                                    handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(null))
                                },
                                currentItem = currentItem,
                                uiState = uiState,
                                handleUiEvent = handleUiEvent,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(1f)
                            .padding(start = 24.dp, end = 24.dp, top = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ViewerGlassTextPill(
                            text = currentItem?.photo?.size?.toViewerFileSize() ?: "0 B",
                            isVideo = isVideo,
                        )

                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ViewerControlSurface(isVideo = isVideo,
                                modifier = Modifier.height(28.dp),
                                shape = CircleShape,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ViewerCapsuleIconButton(
                                        icon = R.drawable.ic_viewer_star_outline,
                                        contentDescription = if (uiState.albumUuid != null) {
                                            stringResource(if (isPinned) R.string.menu_ms_unpin else R.string.menu_ms_pin)
                                        } else {
                                            stringResource(R.string.menu_ms_add_to_album)
                                        },
                                        onClick = {
                                            if (currentItem != null && uiState.albumUuid != null) {
                                                handleUiEvent(
                                                    ImageViewerUiEvent.SetPinned(
                                                        photoUuid = currentItem.photo.uuid,
                                                        pinned = !isPinned,
                                                    )
                                                )
                                            } else {
                                                handleUiEvent(
                                                    ImageViewerUiEvent.UpdateCurrentDialog(
                                                        ImageViewerUiState.Dialog.AlbumPicker
                                                    )
                                                )
                                            }
                                        },
                                        size = 34.dp,
                                        iconSize = 15.dp,
                                        isVideo = isVideo,
                                    )
                                    ViewerCapsuleIconButton(
                                        icon = R.drawable.ic_viewer_chevron_down,
                                        contentDescription = stringResource(R.string.common_more),
                                        onClick = {
                                            handleUiEvent(
                                                ImageViewerUiEvent.UpdateCurrentDialog(
                                                    ImageViewerUiState.Dialog.AlbumPicker
                                                )
                                            )
                                        },
                                        size = 30.dp,
                                        iconSize = 17.dp,
                                        isVideo = isVideo,
                                    )
                                }
                            }
                            ViewerControlSurface(isVideo = isVideo,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .height(28.dp),
                                shape = CircleShape,
                            ) {
                                ViewerCapsuleIconButton(
                                    icon = R.drawable.ic_info,
                                    contentDescription = stringResource(R.string.view_photo_detail_title),
                                    onClick = {
                                        handleUiEvent(
                                            ImageViewerUiEvent.UpdateCurrentDialog(
                                                ImageViewerUiState.Dialog.DetailsSheet
                                            )
                                        )
                                    },
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                    isVideo = isVideo,
                                )
                            }
                        }
                    }
                    if (currentItem is ImageViewerItem.Video) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            VideoTimePill(
                                position = videoPosition,
                                duration = videoDuration,
                                isExpanded = isVideoScrubberExpanded,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isVideo && isVideoScrubberExpanded,
                enter = fadeIn(animationSpec = tween(100)),
                exit = fadeOut(animationSpec = tween(120)),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 102.dp, end = 24.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    VideoTimePill(
                        position = videoPosition,
                        duration = videoDuration,
                        isExpanded = true,
                    )
                }
            }

            ImageViewerFilmstrip(
                visible = showFilmstrip,
                items = items,
                currentPageIndex = currentPageIndex,
                onSelectPage = onSelectPage,
                onScrubPage = onScrubPage,
                videoPosition = videoPosition,
                videoDuration = videoDuration,
                onInteractionChange = onFilmstripInteractionChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 76.dp),
            )

            AnimatedVisibility(
                visible = showButtons,
                enter = fadeIn(animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(260)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ViewerGlassIconButton(
                        icon = R.drawable.ic_viewer_share,
                        contentDescription = stringResource(R.string.common_export),
                        onClick = {
                            pickExportTargetLauncher.launchAndIgnoreTimer(
                                input = null,
                                activity = activity,
                            )
                        },
                        isVideo = isVideo,
                    )

                    ViewerControlSurface(isVideo = isVideo,
                        modifier = Modifier.height(48.dp),
                        shape = CircleShape,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            ViewerCapsuleVectorButton(
                                image = if (isViewerFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Favorite",
                                onClick = {
                                    currentItem?.photo?.uuid?.let { photoUuid ->
                                        handleUiEvent(
                                            ImageViewerUiEvent.SetFavorite(
                                                photoUuid = photoUuid,
                                                favorite = !isViewerFavorite,
                                            )
                                        )
                                    }
                                },
                                tint = if (isViewerFavorite) Color(0xFFFF6B83) else Color.White,
                            )
                            ViewerCapsuleIconButton(
                                icon = R.drawable.ic_info,
                                contentDescription = stringResource(R.string.view_photo_detail_title),
                                onClick = {
                                    handleUiEvent(
                                        ImageViewerUiEvent.UpdateCurrentDialog(
                                            ImageViewerUiState.Dialog.DetailsSheet
                                        )
                                    )
                                },
                            )
                            ViewerCapsuleIconButton(
                                icon = R.drawable.ic_viewer_sliders,
                                contentDescription = stringResource(R.string.common_more),
                                onClick = {
                                    handleUiEvent(
                                        ImageViewerUiEvent.UpdateCurrentDialog(
                                            ImageViewerUiState.Dialog.MoreMenu
                                        )
                                    )
                                },
                            )
                        }
                    }

                    ViewerGlassIconButton(
                        icon = R.drawable.ic_viewer_trash,
                        contentDescription = stringResource(R.string.common_delete),
                        onClick = {
                            handleUiEvent(
                                ImageViewerUiEvent.UpdateCurrentDialog(
                                    ImageViewerUiState.Dialog.ConfirmDelete
                                )
                            )
                        },
                        isVideo = isVideo,
                    )
                }
            }
        }

        ConfirmationDialog(
            show = uiState.inputs.currentDialog == ImageViewerUiState.Dialog.ConfirmExport,
            onDismissRequest = {
                handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(null))
            },
            text = stringResource(
                if (LocalConfig.current?.deleteExportedFiles == true) {
                    R.string.export_and_delete_are_you_sure_this
                } else {
                    R.string.export_are_you_sure_this
                },
            ),
            onConfirm = {
                if (currentItem != null) {
                    exportDirectoryUri?.let {
                        handleUiEvent(
                            ImageViewerUiEvent.ConfirmExport(
                                item = currentItem,
                                target = it,
                            )
                        )
                    }
                }
            },
        )

        ConfirmationDialog(
            show = uiState.inputs.currentDialog == ImageViewerUiState.Dialog.ConfirmDelete,
            onDismissRequest = {
                handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(null))
            },
            text = stringResource(R.string.delete_are_you_sure_this),
            onConfirm = {
                currentItem?.let(onDelete)
            },
            title = stringResource(R.string.common_delete),
            confirmLabel = stringResource(R.string.common_delete),
            dismissLabel = stringResource(R.string.common_cancel),
        )

        AlbumPickerDialog(
            visible = uiState.inputs.currentDialog == ImageViewerUiState.Dialog.AlbumPicker,
            selectedItemIds = if (currentItem == null) emptyList() else listOf(currentItem.photo.uuid),
            onDismissRequest = {
                handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(null))
            },
        )
    }
}

@Composable
private fun VideoTimePill(
    position: () -> Long,
    duration: Long,
    isExpanded: Boolean,
) {
    val currentPosition = position().coerceIn(0L, duration.coerceAtLeast(0L))
    val elapsedSecond = currentPosition / 1_000L
    val safeDuration = duration.coerceAtLeast(0L)
    var previousElapsedSecond by remember { mutableStateOf(elapsedSecond) }
    val isMovingForward = elapsedSecond >= previousElapsedSecond
    LaunchedEffect(elapsedSecond) {
        previousElapsedSecond = elapsedSecond
    }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(isExpanded) {
        if (isExpanded) {
            scale.animateTo(
                targetValue = 1.06f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
            while (true) {
                scale.animateTo(
                    targetValue = 1.045f,
                    animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                )
                scale.animateTo(
                    targetValue = 1.06f,
                    animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                )
            }
        } else {
            scale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            )
        }
    }

    ViewerControlSurface(
        isVideo = true,
        modifier = Modifier
            .height(26.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        shape = CircleShape,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val elapsedText = (elapsedSecond.coerceAtLeast(0L) * 1_000L).toVideoTime()
            Row(verticalAlignment = Alignment.CenterVertically) {
                elapsedText.forEachIndexed { index, digit ->
                    AnimatedContent(
                        targetState = digit,
                        transitionSpec = {
                            val movingForward = isMovingForward
                            val enterOffset: (Int) -> Int = { height -> if (movingForward) height else -height }
                            val exitOffset: (Int) -> Int = { height -> if (movingForward) -height else height }
                            (slideInVertically(
                                animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
                                initialOffsetY = enterOffset,
                            ) + fadeIn(animationSpec = tween(durationMillis = 170))) togetherWith
                                (slideOutVertically(
                                    animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
                                    targetOffsetY = exitOffset,
                                ) + fadeOut(animationSpec = tween(durationMillis = 170)))
                        },
                        label = "video-time-digit-$index",
                    ) { character ->
                        Text(
                            text = character.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = "/${safeDuration.toVideoTime()}",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ViewerControlSurface(
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    if (!isVideo) {
        GlassPopupSurface(
            modifier = modifier,
            shape = shape,
            interactionSource = interactionSource,
            preventParentGesturesOnDrag = true,
            content = content,
        )
    } else {
        val surfaceInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
        val isPressed by surfaceInteractionSource.collectIsPressedAsState()
        val pressScaleX by animateFloatAsState(
            targetValue = if (isPressed) 0.91f else 1f,
            animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
            label = "video-control-press-x",
        )
        val pressScaleY by animateFloatAsState(
            targetValue = if (isPressed) 1.055f else 1f,
            animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
            label = "video-control-press-y",
        )
        Box(
            modifier = modifier
                .graphicsLayer { scaleX = pressScaleX; scaleY = pressScaleY }
                .videoOpticalGlassSurface(shape = shape, elevation = 12.dp)
                .videoTouchSpotlight(shape = shape),
            content = content,
        )
    }
}

@Composable
private fun ViewerGlassIconButton(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVideo: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hapticView = LocalView.current
    ViewerControlSurface(isVideo = isVideo,
        modifier = modifier.size(46.dp),
        shape = CircleShape,
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        if (isVideo) {
                            hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        onClick()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun ViewerGlassTextPill(
    text: String,
    modifier: Modifier = Modifier,
    isVideo: Boolean = false,
) {
    ViewerControlSurface(isVideo = isVideo,
        modifier = modifier.height(24.dp),
        shape = CircleShape,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ViewerCapsuleIconButton(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    isVideo: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleX by animateFloatAsState(
        targetValue = if (isVideo && isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "viewer-capsule-press-x",
    )
    val pressScaleY by animateFloatAsState(
        targetValue = if (isVideo && isPressed) 1.055f else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 620f),
        label = "viewer-capsule-press-y",
    )
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = pressScaleX; scaleY = pressScaleY }
            .then(if (isVideo) Modifier.videoTouchSpotlight(CircleShape) else Modifier)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun ViewerCapsuleVectorButton(
    image: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = 44.dp,
    tint: Color = Color.White,
) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).clickable(
            role = Role.Button,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = image,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun Long.toViewerFileSize(): String {
    val bytes = coerceAtLeast(0L).toDouble()
    return when {
        bytes >= 1024.0 * 1024.0 -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024.0 -> String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0)
        else -> String.format(Locale.getDefault(), "%.0f B", bytes)
    }
}

internal val ViewerPlaybackSpeedOptions = listOf(
    1f,
    1.5f,
    2f,
    0.5f,
)

internal fun Float.toViewerPlaybackSpeedLabel(): String = when (this) {
    1f -> "1x"
    1.5f -> "1.5x"
    2f -> "2.0x"
    0.5f -> "0.5x"
    else -> "1x"
}

@Composable
private fun MoreMenu(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    currentItem: ImageViewerItem?,
    uiState: ImageViewerUiState,
    handleUiEvent: (ImageViewerUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hapticView = LocalView.current

    RoundedDropdownMenu(
        expanded = visible,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        val isAlbumScoped = uiState.albumUuid != null
        val isPinned = currentItem?.photo?.uuid in uiState.pinnedPhotoIds
        val pinSuccessMessage = stringResource(R.string.viewer_pin_confirmation)
        val unpinSuccessMessage = stringResource(R.string.viewer_unpin_confirmation)

        if (isAlbumScoped && currentItem != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(
                            if (isPinned) {
                                R.string.menu_ms_unpin
                            } else {
                                R.string.menu_ms_pin
                            }
                        ),
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(
                            if (isPinned) {
                                R.drawable.ic_pin_off
                            } else {
                                R.drawable.ic_pin
                            }
                        ),
                        contentDescription = null,
                    )
                },
                onClick = {
                    handleUiEvent(
                        ImageViewerUiEvent.SetPinned(
                            photoUuid = currentItem.photo.uuid,
                            pinned = !isPinned,
                        )
                    )
                    Dialogs.showShortToast(
                        context,
                        if (isPinned) unpinSuccessMessage else pinSuccessMessage
                    )

                    onDismissRequest()
                }
            )

            HorizontalDivider()
        }

        if (currentItem is ImageViewerItem.Video) {


            val loopingEnabledText = stringResource(R.string.view_photo_loop_video_enabled)
            val loopingDisabledText = stringResource(R.string.view_photo_loop_video_disabled)

            DropdownMenuItem(
                text = {
                    val text = remember(uiState.loopVideos) {
                        if (uiState.loopVideos) {
                            loopingEnabledText
                        } else {
                            loopingDisabledText
                        }
                    }

                    Text(
                        text = text,
                    )
                },
                leadingIcon = {
                    val icon = remember(uiState.loopVideos) {
                        if (uiState.loopVideos) {
                            R.drawable.media3_icon_repeat_all // Icon for all but we just do repeat one
                        } else {
                            R.drawable.ic_repeat_off
                        }
                    }

                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                    )
                },
                onClick = {
                    val newValue = !uiState.loopVideos
                    hapticView.performPhotokHaptic(
                        if (newValue) PhotokHaptic.TOGGLE_ON else PhotokHaptic.TOGGLE_OFF
                    )

                    val message = if (newValue) {
                        loopingEnabledText
                    } else {
                        loopingDisabledText
                    }

                    Dialogs.showShortToast(context, message)
                    handleUiEvent(ImageViewerUiEvent.UpdateLoopVideos(newValue))
                    onDismissRequest()
                }
            )

            var showPlaybackSpeed by remember { mutableStateOf(false) }

            val playbackSpeedText = stringResource(R.string.view_photo_video_playback_speed)

            DropdownMenuItem(
                text = {
                    Text(
                        text = playbackSpeedText,
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_slow_motion),
                        contentDescription = null,
                    )
                },
                onClick = { showPlaybackSpeed = true }
            )

            RoundedDropdownMenu(
                expanded = showPlaybackSpeed,
                onDismissRequest = { showPlaybackSpeed = false },
            ) {
                for (option in ViewerPlaybackSpeedOptions) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.toViewerPlaybackSpeedLabel(),
                            )
                        },
                        trailingIcon = {
                            AnimatedVisibility(
                                visible = option == uiState.videoPlaybackSpeed,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                Icon(
                                    modifier = Modifier.size(18.dp),
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                )
                            }
                        },
                        onClick = {
                            handleUiEvent(ImageViewerUiEvent.UpdateVideoPlaybackSpeed(option))
                            Dialogs.showShortToast(context, "$playbackSpeedText ${option.toViewerPlaybackSpeedLabel()}")
                            showPlaybackSpeed = false
                        }
                    )
                }
            }

            HorizontalDivider()

        }

        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.view_photo_detail_title),
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_info),
                    contentDescription = null,
                )
            },
            onClick = {
                handleUiEvent(ImageViewerUiEvent.UpdateCurrentDialog(ImageViewerUiState.Dialog.DetailsSheet))
            }
        )
    }

}

@Composable
fun BottomActionItem(
    text: String,
    icon: Int,
    action: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = action)
                .padding(Dimens.spacingSmall)
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
            )
            Text(
                text = text,
                maxLines = 1,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
