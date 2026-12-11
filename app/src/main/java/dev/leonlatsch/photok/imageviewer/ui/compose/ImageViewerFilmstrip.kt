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
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.imageviewer.ui.ImageViewerItem
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImagePainter
import dev.leonlatsch.photok.transcoding.compose.rememberEncryptedImageSizeResolver
import dev.leonlatsch.photok.ui.PhotokHaptic
import dev.leonlatsch.photok.ui.performPhotokHaptic
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.math.abs

private val FilmstripSlotWidth = 27.dp
private val FilmstripSelectedSlotWidth = 54.dp
private val FilmstripSlotHeight = 46.dp
private val FilmstripSelectedHeight = 38.dp
private val FilmstripRestingHeight = 31.dp
private val FilmstripSpacing = 0.dp
private val FilmstripNeighborOverlap = 1.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImageViewerFilmstrip(
    visible: Boolean,
    items: List<ImageViewerItem>,
    currentPageIndex: Int,
    onSelectPage: (Int) -> Unit,
    onScrubPage: suspend (Int) -> Unit,
    videoPosition: () -> Long,
    videoDuration: Long,
    modifier: Modifier = Modifier,
    onInteractionChange: (Boolean) -> Unit = {},
) {
    val filmstripState = rememberLazyListState()
    val isDragged by filmstripState.interactionSource.collectIsDraggedAsState()
    val hapticView = LocalView.current
    val latestInteractionCallback by rememberUpdatedState(onInteractionChange)
    val latestCurrentPageIndex by rememberUpdatedState(currentPageIndex)
    var isPagerSyncActive by remember { mutableStateOf(false) }
    var wasUserDragging by remember { mutableStateOf(false) }
    var scrollDirection by remember { mutableStateOf(1f) }

    // Only direct user drags may drive the pager. Programmatic centering after a tap,
    // pager updates, and layout corrections must never be interpreted as a new selection.
    LaunchedEffect(isDragged, visible, items.size) {
        if (!visible || items.isEmpty()) {
            wasUserDragging = false
            latestInteractionCallback(false)
            return@LaunchedEffect
        }

        if (isDragged) {
            wasUserDragging = true
            latestInteractionCallback(true)
            hapticView.performPhotokHaptic(PhotokHaptic.DRAG_START)
            var lastDispatchedIndex = latestCurrentPageIndex

            snapshotFlow { nearestCenteredItemIndex(filmstripState) }
                .filterNotNull()
                .distinctUntilChanged()
                .collectLatest { centeredIndex ->
                    if (centeredIndex != lastDispatchedIndex) {
                        scrollDirection = if (centeredIndex > lastDispatchedIndex) 1f else -1f
                        lastDispatchedIndex = centeredIndex
                        val effect = if (centeredIndex == 0 || centeredIndex == items.lastIndex) {
                            PhotokHaptic.EDGE_REACHED
                        } else {
                            PhotokHaptic.SEGMENT_TICK
                        }
                        hapticView.performPhotokHaptic(effect)
                        isPagerSyncActive = true
                        try {
                            // Animate the viewer to the same centered item while the user drags.
                            onScrubPage(centeredIndex)
                        } finally {
                            isPagerSyncActive = false
                        }
                    }
                }
        } else if (wasUserDragging) {
            // A fling may continue after DragInteraction.Stop. Wait for the actual snap
            // to finish, then reconcile once; do not feed our own centering animation back.
            snapshotFlow { filmstripState.isScrollInProgress }
                .first { scrolling -> !scrolling }

            val finalIndex = nearestCenteredItemIndex(filmstripState)
            if (finalIndex != null && finalIndex != latestCurrentPageIndex) {
                isPagerSyncActive = true
                try {
                    onScrubPage(finalIndex)
                } finally {
                    isPagerSyncActive = false
                }
            }
            wasUserDragging = false
            latestInteractionCallback(false)
        } else {
            latestInteractionCallback(false)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stripHeight = FilmstripSlotHeight
        val edgePadding = ((maxWidth - FilmstripSelectedSlotWidth) / 2).coerceAtLeast(0.dp)

        LaunchedEffect(currentPageIndex, filmstripState.isScrollInProgress, isPagerSyncActive, visible, items.size, maxWidth) {
            if (!visible || filmstripState.isScrollInProgress || isPagerSyncActive || currentPageIndex !in items.indices) {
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
            exit = fadeOut(animationSpec = tween(260)),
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
                    .height(stripHeight),
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.photo.uuid },
                    contentType = { _, _ -> "viewer_filmstrip_thumbnail" },
                ) { index, item ->
                    val photo = item.photo
                    val selected = index == currentPageIndex
                    // Keep the selection animation attached to the active item, but read
                    // its value in the draw phase so the organic contour does not recompose
                    // the encrypted thumbnail on every animation frame.
                    val selectionProgress = animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = spring(dampingRatio = 0.42f, stiffness = 620f),
                        label = "filmstrip-liquid-selection",
                    )
                    val slotWidthTarget = if (selected) FilmstripSelectedSlotWidth else FilmstripSlotWidth
                    // The image nearly fills the expanded slot. A quick, underdamped spring
                    // makes it stretch like a fluid lens as soon as it reaches the center.
                    val thumbnailWidthTarget = if (selected) 48.dp else 24.dp
                    val thumbnailHeightTarget = if (selected) FilmstripSelectedHeight else FilmstripRestingHeight
                    val sizeSpring = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.76f, stiffness = 560f)
                    val thumbnailWidthSpring = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.44f, stiffness = 1_050f)
                    val slotWidth by animateDpAsState(slotWidthTarget, sizeSpring, label = "filmstrip-slot-width")
                    val thumbnailWidth by animateDpAsState(thumbnailWidthTarget, thumbnailWidthSpring, label = "filmstrip-thumbnail-width")
                    val thumbnailHeight by animateDpAsState(thumbnailHeightTarget, sizeSpring, label = "filmstrip-thumbnail-height")
                    val neighborOffset = when (index) {
                        currentPageIndex - 1 -> -FilmstripNeighborOverlap
                        currentPageIndex + 1 -> FilmstripNeighborOverlap
                        else -> 0.dp
                    }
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
                            .height(stripHeight)
                            .offset(x = neighborOffset)
                            .zIndex(if (selected) 1f else 0f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(thumbnailWidth)
                                .height(thumbnailHeight)
                                .clip(RoundedCornerShape(7.dp))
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
                                            .height(13.dp),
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

                            if (selected || index == currentPageIndex - 1 || index == currentPageIndex + 1) {
                                LiquidDropSelectionBorder(
                                    progress = selectionProgress,
                                    isScrolling = filmstripState.isScrollInProgress,
                                    direction = scrollDirection,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun LiquidDropSelectionBorder(
    progress: androidx.compose.runtime.State<Float>,
    isScrolling: Boolean,
    direction: Float,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "filmstrip-liquid-drop")
    // A low-amplitude travelling wave keeps the drop alive at rest. During scroll, a
    // spring adds a directional tail and fuller side lobes, then elastically settles.
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900, easing = LinearEasing),
        ),
        label = "filmstrip-liquid-phase",
    )
    val motion = animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.46f, stiffness = 520f),
        label = "filmstrip-liquid-motion",
    )

    Box(
        modifier = modifier
            .padding(0.5.dp)
            .drawWithCache {
                val path = Path()
                val highlightBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.98f),
                        Color(0xFFBDEBFF).copy(alpha = 0.78f),
                        Color.White.copy(alpha = 0.92f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
                onDrawBehind {
                    val selectedProgress = progress.value.coerceIn(0f, 1f)
                    if (selectedProgress <= 0.001f) return@onDrawBehind

                    val phaseValue = phase.value
                    val motionValue = motion.value * selectedProgress
                    val inset = 0.9.dp.toPx()
                    val left = inset
                    val top = inset
                    val right = size.width - inset
                    val bottom = size.height - inset
                    val centerX = size.width / 2f
                    val centerY = size.height / 2f
                    val width = (right - left).coerceAtLeast(1f)
                    val height = (bottom - top).coerceAtLeast(1f)
                    val wave = kotlin.math.sin(phaseValue)
                    val sideBulge = (1.2.dp.toPx() + 3.8.dp.toPx() * motionValue) * selectedProgress
                    val verticalBulge = (0.5.dp.toPx() + 1.8.dp.toPx() * wave) * selectedProgress
                    val tail = direction * 5.5.dp.toPx() * motionValue
                    val radius = minOf(7.dp.toPx(), height * 0.27f)

                    path.reset()
                    // Organic closed contour: the leading side rounds out while the trailing
                    // side pulls into a soft tail. It remains bounded by the thumbnail surface.
                    path.moveTo(centerX, top - verticalBulge * 0.18f)
                    path.cubicTo(
                        centerX + width * 0.28f,
                        top - verticalBulge,
                        right + sideBulge,
                        top + height * 0.10f,
                        right,
                        centerY + tail * 0.18f,
                    )
                    path.cubicTo(
                        right + sideBulge * 0.42f,
                        bottom - height * 0.10f,
                        centerX + width * 0.28f,
                        bottom + verticalBulge * 0.42f,
                        centerX,
                        bottom + verticalBulge * 0.18f,
                    )
                    path.cubicTo(
                        centerX - width * 0.28f,
                        bottom + verticalBulge * 0.62f,
                        left - sideBulge * 0.48f,
                        bottom - height * 0.08f,
                        left,
                        centerY - tail * 0.18f,
                    )
                    path.cubicTo(
                        left - sideBulge,
                        top + height * 0.12f,
                        centerX - width * 0.28f,
                        top - verticalBulge * 0.72f,
                        centerX,
                        top - verticalBulge * 0.18f,
                    )
                    path.close()

                    drawPath(
                        path = path,
                        color = Color.White.copy(alpha = 0.18f * selectedProgress),
                        style = Stroke(width = 3.6.dp.toPx()),
                    )
                    drawPath(
                        path = path,
                        brush = highlightBrush,
                        alpha = selectedProgress,
                        style = Stroke(width = (1.35.dp.toPx() + motionValue * 0.35.dp.toPx())),
                    )

                    // A compact inner lens glow makes the contour read as a liquid drop,
                    // without painting over the thumbnail or adding another blur pass.
                    drawPath(
                        path = path,
                        color = Color.White.copy(alpha = 0.10f * selectedProgress),
                        style = Stroke(width = 0.65.dp.toPx()),
                    )
                }
            },
    )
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
