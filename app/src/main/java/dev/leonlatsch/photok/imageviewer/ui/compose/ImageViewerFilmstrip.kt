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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.ui.PhotokHaptic
import dev.leonlatsch.photok.ui.performPhotokHaptic
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private val FilmstripSlotWidth = 30.dp
private val FilmstripSelectedSlotWidth = 38.dp
private val FilmstripSlotHeight = 40.dp
private val FilmstripExpandedSlotHeight = 46.dp
private val FilmstripSelectedHeight = 34.dp
private val FilmstripRestingHeight = 28.dp
private val FilmstripSpacing = 2.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImageViewerFilmstrip(
    visible: Boolean,
    items: List<ImageViewerItem>,
    currentPageIndex: Int,
    onSelectPage: (Int) -> Unit,
    onScrubPage: (Int) -> Unit,
    videoPosition: () -> Long,
    videoDuration: Long,
    onSeekVideo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onInteractionChange: (Boolean) -> Unit = {},
) {
    val filmstripState = rememberLazyListState()
    val isDragged by filmstripState.interactionSource.collectIsDraggedAsState()
    val hapticView = LocalView.current
    var isUserScrubbing by remember { mutableStateOf(false) }
    var isExpanded by remember { mutableStateOf(false) }
    val latestSeekVideo by rememberUpdatedState(onSeekVideo)
    val latestInteractionCallback by rememberUpdatedState(onInteractionChange)

    LaunchedEffect(isDragged) {
        if (isDragged) {
            isUserScrubbing = true
            hapticView.performPhotokHaptic(PhotokHaptic.DRAG_START)
            var interactionWasAnnounced = false
            val interactionAnnouncer = launch {
                delay(135L)
                isExpanded = true
                interactionWasAnnounced = true
                latestInteractionCallback(true)
            }
            var lastScrubbedIndex = currentPageIndex

            try {
                snapshotFlow { nearestCenteredItemIndex(filmstripState) }
                    .filterNotNull()
                    .distinctUntilChanged()
                    .collect { index ->
                        if (index != lastScrubbedIndex) {
                            lastScrubbedIndex = index
                            onScrubPage(index)
                            val effect = if (index == 0 || index == items.lastIndex) {
                                PhotokHaptic.EDGE_REACHED
                            } else {
                                PhotokHaptic.SEGMENT_TICK
                            }
                            hapticView.performPhotokHaptic(effect)
                        }
                    }
            } finally {
                interactionAnnouncer.cancel()
                if (interactionWasAnnounced) {
                    isExpanded = false
                    latestInteractionCallback(false)
                }
            }
        } else if (isUserScrubbing) {
            snapshotFlow { filmstripState.isScrollInProgress }
                .first { scrolling -> !scrolling }

            nearestCenteredItemIndex(filmstripState)?.let(onScrubPage)
            isUserScrubbing = false
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val expandedSlotWidth = if (isExpanded) 42.dp else FilmstripSelectedSlotWidth
        val stripHeight by animateDpAsState(
            targetValue = if (isExpanded) FilmstripExpandedSlotHeight else FilmstripSlotHeight,
            animationSpec = tween(durationMillis = 180),
            label = "filmstrip-expanded-height",
        )
        val edgePadding = ((maxWidth - expandedSlotWidth) / 2).coerceAtLeast(0.dp)

        LaunchedEffect(currentPageIndex, isUserScrubbing, visible, items.size, maxWidth) {
            if (!visible || isUserScrubbing || currentPageIndex !in items.indices) {
                return@LaunchedEffect
            }

            // If the target is not currently composed, bring it into the viewport first.
            if (filmstripState.layoutInfo.visibleItemsInfo.none { it.index == currentPageIndex }) {
                filmstripState.animateScrollToItem(currentPageIndex)
            }

            val layoutInfo = filmstripState.layoutInfo
            val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentPageIndex }
                ?: return@LaunchedEffect
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val itemCenter = itemInfo.offset + itemInfo.size / 2
            val correction = itemCenter - viewportCenter

            if (abs(correction) > 1) {
                filmstripState.animateScrollBy(correction.toFloat())
            }
        }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(140)),
            exit = fadeOut(animationSpec = tween(120)),
        ) {
            LazyRow(
                state = filmstripState,
                contentPadding = PaddingValues(horizontal = edgePadding),
                horizontalArrangement = Arrangement.spacedBy(FilmstripSpacing),
                verticalAlignment = Alignment.CenterVertically,
                flingBehavior = rememberSnapFlingBehavior(
                    lazyListState = filmstripState,
                    snapPosition = SnapPosition.Center,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(stripHeight)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0f to Color.Transparent,
                                    0.16f to Color.Black,
                                    0.84f to Color.Black,
                                    1f to Color.Transparent,
                                ),
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.photo.uuid },
                    contentType = { _, _ -> "viewer_filmstrip_thumbnail" },
                ) { index, item ->
                    val photo = item.photo
                    val selected = index == currentPageIndex
                    val slotWidth by animateDpAsState(
                        targetValue = when {
                            selected && !filmstripState.isScrollInProgress -> expandedSlotWidth
                            isExpanded -> 32.dp
                            else -> FilmstripSlotWidth
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "filmstrip-selected-slot",
                    )
                    val thumbnailWidth by animateDpAsState(
                        targetValue = when {
                            selected && isExpanded -> 32.dp
                            selected -> 30.dp
                            isExpanded -> 25.dp
                            else -> 23.dp
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "filmstrip-thumbnail-width",
                    )
                    val thumbnailHeight by animateDpAsState(
                        targetValue = when {
                            selected && isExpanded -> 38.dp
                            selected -> FilmstripSelectedHeight
                            isExpanded -> 31.dp
                            else -> FilmstripRestingHeight
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "filmstrip-thumbnail-height",
                    )
                    val thumbnailRequest = remember(photo.uuid, photo.type) {
                        EncryptedImageRequestData.Thumbnail(
                            uuid = photo.uuid,
                            type = photo.type,
                        )
                    }
                    val sizeResolver = rememberEncryptedImageSizeResolver()

                    Box(
                        modifier = Modifier
                            .width(slotWidth)
                            .height(stripHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(thumbnailWidth)
                                .height(thumbnailHeight)
                                .clip(RoundedCornerShape(5.dp))
                                .clickable(role = Role.Button) { onSelectPage(index) },
                        ) {
                            Image(
                                painter = rememberEncryptedImagePainter(
                                    data = thumbnailRequest,
                                    placeholder = android.R.color.black,
                                    placeholderMemoryCacheKey = thumbnailRequest.memoryCacheKey,
                                    sizeResolver = sizeResolver,
                                ),
                                contentDescription = photo.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(sizeResolver),
                            )

                            if (item is ImageViewerItem.Video) {
                                if (selected) {
                                    Canvas(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(13.dp)
                                            .pointerInput(videoDuration) {
                                                var lastDispatchedPosition = Long.MIN_VALUE
                                                var latestPosition = 0L

                                                fun seekAt(x: Float) {
                                                    val width = size.width.toFloat()
                                                    if (videoDuration <= 0L || width <= 0f) return
                                                    val fraction = (x / width).coerceIn(0f, 1f)
                                                    latestPosition = (videoDuration * fraction).toLong()
                                                    if (
                                                        lastDispatchedPosition == Long.MIN_VALUE ||
                                                        abs(latestPosition - lastDispatchedPosition) >= 80L
                                                    ) {
                                                        latestSeekVideo(latestPosition)
                                                        lastDispatchedPosition = latestPosition
                                                    }
                                                }

                                                detectDragGestures(
                                                    onDragStart = { offset -> seekAt(offset.x) },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        seekAt(change.position.x)
                                                    },
                                                    onDragEnd = {
                                                        if (videoDuration > 0L && lastDispatchedPosition != latestPosition) {
                                                            latestSeekVideo(latestPosition)
                                                        }
                                                    },
                                                )
                                            },
                                    ) {
                                        val progress = if (videoDuration > 0L) {
                                            (videoPosition().toFloat() / videoDuration.toFloat()).coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                        val inset = 3.dp.toPx()
                                        val trackWidth = (size.width - inset * 2f).coerceAtLeast(0f)
                                        val trackHeight = 2.dp.toPx()
                                        val top = size.height - trackHeight
                                        drawRoundRect(
                                            color = Color.White.copy(alpha = 0.38f),
                                            topLeft = Offset(inset, top),
                                            size = Size(trackWidth, trackHeight),
                                            cornerRadius = CornerRadius(trackHeight / 2f),
                                        )
                                        val fillWidth = trackWidth * progress
                                        if (fillWidth > 0f) {
                                            drawRoundRect(
                                                color = Color.White,
                                                topLeft = Offset(inset, top),
                                                size = Size(fillWidth, trackHeight),
                                                cornerRadius = CornerRadius(trackHeight / 2f),
                                            )
                                        }
                                    }
                                } else {
                                    androidx.compose.material3.Icon(
                                        painter = painterResource(R.drawable.ic_videocam_filled),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(2.dp)
                                            .size(11.dp)
                                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                                            .padding(1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun nearestCenteredItemIndex(state: LazyListState): Int? {
    val layoutInfo = state.layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return null

    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    return visibleItems.minByOrNull { item ->
        abs(item.offset + item.size / 2 - viewportCenter)
    }?.index
}
