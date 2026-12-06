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

package dev.leonlatsch.photok.main.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.glassPopupBorder
import dev.leonlatsch.photok.pro.intruderwarnings.rememberIntruderWarningCount
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.glassEffectContainer
import io.github.itshedimisawi.vitro.rememberGlassEffectState
import kotlin.math.roundToInt

private val MainTabs = MainTab.entries

val LocalMainMenuPadding = compositionLocalOf { PaddingValues() }

@Composable
fun MainMenu(
    selectedTab: MainTab,
    onTabClicked: (MainTab) -> Unit,
    backdrop: GlassBackdrop?,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = selectedTab.ordinal
    val indicatorPosition = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var isHeld by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val dragPositionState = rememberUpdatedState(dragPosition)
    val onTabClickedState = rememberUpdatedState(onTabClicked)

    // The navigation shell stays dimensionally stable during a long press.
    // Only the active glass indicator receives the liquid expansion.
    val barHeight by animateDpAsState(
        targetValue = if (isCompact) 46.dp else 50.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 560f),
        label = "liquid-tab-bar-height",
    )
    // The hold scale is the final visible scale. We compensate for Vitro's own pressure/stretch
    // scale below, so the combined material grows to exactly 1.35x rather than double-scaling.
    val heldDropScale by animateFloatAsState(
        targetValue = if (isHeld) 1.35f else 1f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 380f),
        label = "liquid-indicator-held-scale",
    )
    val indicatorHeight = barHeight - 4.dp
    val glassState = if (GLASS_ENABLED) rememberGlassEffectState() else null
    val liquidGlassInteractionSource = remember { MutableInteractionSource() }
    val badgeCount = rememberIntruderWarningCount()

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            // Pointer gesture scopes are restricted suspend scopes, so release settling lives
            // here rather than calling Animatable.snapTo from inside awaitEachGesture.
            dragPosition?.let { releasedPosition ->
                indicatorPosition.snapTo(releasedPosition)
                dragPosition = null
            }
            indicatorPosition.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.56f, stiffness = 360f),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth(0.65f)
            .height(barHeight)
            .then(
                if (GLASS_ENABLED) {
                    Modifier.glassEffectContainer(spacing = 2.dp)
                } else {
                    Modifier
                        .shadow(14.dp, CircleShape, clip = false)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            CircleShape,
                        )
                        .border(glassPopupBorder(), CircleShape)
                },
            ),
    ) {
        val tabWidth = maxWidth / MainTabs.size
        val density = LocalDensity.current
        val tabWidthPx = with(density) { tabWidth.toPx() }
        val barHeightPx = with(density) { barHeight.toPx() }
        val indicatorHeightPx = with(density) { indicatorHeight.toPx() }
        val indicatorTopPx = (barHeightPx - indicatorHeightPx) / 2f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(tabWidthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val currentIndicatorPosition =
                            dragPositionState.value ?: indicatorPosition.value
                        val indicatorLeft = currentIndicatorPosition * tabWidthPx
                        val isPressingIndicator =
                            down.position.x >= indicatorLeft &&
                                down.position.x <= indicatorLeft + tabWidthPx

                        // Only the liquid indicator owns a long-press. A regular tap, even with
                        // slight finger movement, remains with the tab's own clickable.
                        if (!isPressingIndicator) return@awaitEachGesture
                        val longPress = awaitLongPressOrCancellation(down.id)
                            ?: return@awaitEachGesture

                        val glassPress = PressInteraction.Press(
                            Offset(
                                x = down.position.x - indicatorLeft,
                                y = down.position.y - indicatorTopPx,
                            ),
                        )
                        liquidGlassInteractionSource.tryEmit(glassPress)
                        isHeld = true
                        var startedDrag = false
                        var dragValue = currentIndicatorPosition
                        try {
                            val dragStart = awaitHorizontalTouchSlopOrCancellation(longPress.id) { change, overSlop ->
                                isDragging = true
                                startedDrag = true
                                change.consume()
                                dragValue = (dragValue + overSlop / tabWidthPx)
                                    .coerceIn(0f, (MainTabs.size - 1).toFloat())
                                dragPosition = dragValue
                            }

                            if (dragStart != null) {
                                val completed = drag(dragStart.id) { change ->
                                    val deltaX = change.positionChange().x
                                    change.consume()
                                    dragValue = (dragValue + deltaX / tabWidthPx)
                                        .coerceIn(0f, (MainTabs.size - 1).toFloat())
                                    dragPosition = dragValue
                                }
                                if (completed) {
                                    val targetIndex = dragValue.roundToInt()
                                        .coerceIn(0, MainTabs.lastIndex)
                                    onTabClickedState.value(MainTabs[targetIndex])
                                }
                            }
                        } finally {
                            // Preserve the last pointer position until LaunchedEffect can seed
                            // the spring on its unrestricted coroutine scope.
                            dragPosition = if (startedDrag) dragValue else null
                            liquidGlassInteractionSource.tryEmit(PressInteraction.Release(glassPress))
                            isDragging = false
                            isHeld = false
                        }
                    }
                },

        ) {
            // Match the material used by the multi-selection count pill (GlassPopupSurface).
            // Keep the navigation rail's material quiet. The movable lens gets its own stronger
            // optical profile, with dispersion and edge light responding to touch pressure.
            val navigationGlass = Glass.Regular.copy(
                blurRadius = 3.dp,
                refractionHeight = 15.dp,
                refractionAmount = 25.dp,
                dispersion = 0.025f,
                magnification = 1.012f,
                saturation = 1.14f,
                brightness = 0.34f,
                highlightIntensity = 0.88f,
                lightAngle = -45f,
                shadowRadius = 20.dp,
                shadowOffset = 6.dp,
                shadowOpacity = 0.22f,
            )
            val pressure = glassState?.pressure?.coerceIn(0f, 1f) ?: 0f
            val currentIndicatorPosition =
                dragPosition ?: indicatorPosition.value
            // Move the reflected highlight around the lens as the bubble travels between tabs.
            // The touch glow remains anchored to the starting point, creating a slight liquid lag.
            val opticalTravel = (currentIndicatorPosition - selectedIndex) * tabWidthPx
            val lightAngle = -45f + (opticalTravel / tabWidthPx).coerceIn(-1f, 1f) * 13f
            val indicatorGlass = navigationGlass.copy(
                refractionHeight = 23.dp + 2.dp * pressure,
                refractionAmount = 42.dp + 5.dp * pressure,
                dispersion = 0.047f + 0.013f * pressure,
                magnification = 1.025f + 0.015f * pressure,
                saturation = 1.32f,
                highlightIntensity = 1.16f + 0.2f * pressure,
                lightAngle = lightAngle,
                shadowRadius = 23.dp + 2.dp * pressure,
                shadowOffset = 7.dp + 1.dp * pressure,
                shadowOpacity = 0.24f + 0.07f * pressure,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.035f),
                isInteractive = true,
            )
            val dropCenterX = tabWidthPx * (currentIndicatorPosition + 0.5f)
            val dropLeft = dropCenterX - tabWidthPx * heldDropScale / 2f
            val dropRight = dropCenterX + tabWidthPx * heldDropScale / 2f
            val dropCenterY = barHeightPx / 2f
            val dropTop = dropCenterY - indicatorHeightPx * heldDropScale / 2f
            val dropBottom = dropCenterY + indicatorHeightPx * heldDropScale / 2f
            val iconSizePx = with(density) { 26.dp.toPx() }
            val labelBlockPx = with(density) { if (isCompact) 0.dp.toPx() else 3.dp.toPx() + 13.sp.toPx() }
            val iconTop = (barHeightPx - iconSizePx - labelBlockPx) / 2f
            val cornerRadius = with(density) { 28.dp.toPx() } * heldDropScale

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (GLASS_ENABLED && backdrop != null) {
                            Modifier
                                .glassEffect(
                                    backdrop = backdrop,
                                    glass = navigationGlass,
                                    shape = CircleShape,
                                )
                                .clip(CircleShape)
                                .border(glassPopupBorder(), CircleShape)
                        } else {
                            Modifier
                        },
                    ),
            )

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (tabWidthPx * currentIndicatorPosition).roundToInt(),
                            y = 0,
                        )
                    }
                    .width(tabWidth)
                    .height(indicatorHeight)
                    .align(Alignment.CenterStart)
                    .graphicsLayer {
                        // Vitro already swells and stretches its glass under touch. Compensate for
                        // that internal transform so the final visible drop scale is exactly the
                        // explicit hold scale (1.35x), with no change to the navigation-bar bounds.
                        scaleX = heldDropScale / (glassState?.scale?.scaleX ?: 1f)
                        scaleY = heldDropScale / (glassState?.scale?.scaleY ?: 1f)
                    }
                    .then(
                        if (GLASS_ENABLED && backdrop != null && glassState != null) {
                            Modifier.glassEffect(
                                backdrop = backdrop,
                                glass = indicatorGlass,
                                shape = RoundedCornerShape(28.dp),
                                state = glassState,
                                interactionSource = liquidGlassInteractionSource,
                            )
                        } else {
                            Modifier
                                .shadow(10.dp, RoundedCornerShape(28.dp), clip = false)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    RoundedCornerShape(28.dp),
                                )
                        },
                    ),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Counter-scale the rim because the whole lens is transformed on hold.
                    // Its final visible thickness therefore stays exactly one physical pixel.
                    val stroke = 1f / heldDropScale.coerceAtLeast(1f)
                    val inset = stroke / 2f
                    val rim = listOf(
                        Color(0xFFFFA7B1).copy(alpha = 0.38f),
                        Color(0xFFFFDDA8).copy(alpha = 0.30f),
                        Color(0xFFC9F0D2).copy(alpha = 0.30f),
                        Color(0xFFA6E5FF).copy(alpha = 0.42f),
                        Color(0xFFC2B0FF).copy(alpha = 0.42f),
                        Color(0xFFFFB6E8).copy(alpha = 0.36f),
                        Color(0xFFFFA7B1).copy(alpha = 0.38f),
                    )
                    drawRoundRect(
                        brush = Brush.sweepGradient(rim, center = center),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(
                            with(density) { 28.dp.toPx() }.coerceAtMost(size.minDimension / 2f),
                        ),
                        style = Stroke(width = stroke),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val distanceFromDrop = (currentIndicatorPosition - tab.ordinal)
                        .absoluteValue.coerceIn(0f, 1f)
                    val iconAlpha = animateFloatAsState(
                        targetValue = if (distanceFromDrop < 0.5f) 1f else 0.72f,
                        animationSpec = tween(150),
                        label = "tab-icon-alpha-${tab.name}",
                    )
                    val iconScale = animateFloatAsState(
                        targetValue = 1f + (1f - distanceFromDrop) * 0.08f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 500f),
                        label = "tab-icon-scale-${tab.name}",
                    )
                    val iconColor = glassState?.contentColor ?: MaterialTheme.colorScheme.onSurface
                    val iconLeft = tab.ordinal * tabWidthPx + (tabWidthPx - iconSizePx) / 2f
                    val overlapShape = remember(
                        currentIndicatorPosition,
                        heldDropScale,
                        iconLeft,
                        iconTop,
                        tabWidthPx,
                        indicatorHeightPx,
                    ) {
                        val radius = minOf(
                            cornerRadius,
                            minOf(tabWidthPx * heldDropScale, indicatorHeightPx * heldDropScale) / 2f,
                        )
                        IndicatorOverlapShape(
                            left = dropLeft - iconLeft,
                            top = dropTop - iconTop,
                            right = dropRight - iconLeft,
                            bottom = dropBottom - iconTop,
                            radius = radius,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                role = Role.Tab,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                onTabClickedState.value(tab)
                            }
                            .semantics {
                                selected = isSelected
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val iconModifier = Modifier
                            .size(26.dp)
                            .graphicsLayer {
                                scaleX = iconScale.value
                                scaleY = iconScale.value
                                alpha = iconAlpha.value
                            }

                        when (tab) {
                            MainTab.Gallery -> LiquidHighlightedIcon(
                                painter = painterResource(R.drawable.ic_nav_photos),
                                baseTint = iconColor,
                                highlightTint = MaterialTheme.colorScheme.primary,
                                clipShape = overlapShape,
                                modifier = iconModifier,
                            )

                            MainTab.Albums -> LiquidHighlightedIcon(
                                painter = painterResource(R.drawable.ic_nav_albums),
                                baseTint = iconColor,
                                highlightTint = MaterialTheme.colorScheme.primary,
                                clipShape = overlapShape,
                                modifier = iconModifier,
                            )

                            MainTab.Settings -> BadgedBox(
                                badge = {
                                    if (badgeCount > 0) {
                                        Badge { Text(badgeCount.toString()) }
                                    }
                                },
                            ) {
                                LiquidHighlightedIcon(
                                    painter = painterResource(R.drawable.ic_nav_settings),
                                    baseTint = iconColor,
                                    highlightTint = MaterialTheme.colorScheme.primary,
                                    clipShape = overlapShape,
                                    modifier = iconModifier,
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = !isCompact,
                            enter = fadeIn(animationSpec = tween(150)) +
                                expandVertically(animationSpec = tween(180)),
                            exit = fadeOut(animationSpec = tween(100)) +
                                shrinkVertically(animationSpec = tween(130)),
                        ) {
                            Text(
                                text = when (tab) {
                                    MainTab.Gallery -> stringResource(R.string.gallery_all_photos_label)
                                    MainTab.Albums -> stringResource(R.string.gallery_albums_label)
                                    MainTab.Settings -> stringResource(R.string.menu_main_settings)
                                },
                                color = iconColor,
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (isSelected) {
                                    androidx.compose.ui.text.font.FontWeight.SemiBold
                                } else {
                                    androidx.compose.ui.text.font.FontWeight.Medium
                                },
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidHighlightedIcon(
    painter: androidx.compose.ui.graphics.painter.Painter,
    baseTint: Color,
    highlightTint: Color,
    clipShape: Shape,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            tint = baseTint,
        )
        Icon(
            painter = painter,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .clip(clipShape),
            tint = highlightTint,
        )
    }
}

private class IndicatorOverlapShape(
    private val left: Float,
    private val top: Float,
    private val right: Float,
    private val bottom: Float,
    private val radius: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (right <= left || bottom <= top ||
            right <= 0f || bottom <= 0f ||
            left >= size.width || top >= size.height
        ) {
            return Outline.Generic(Path())
        }
        val corner = CornerRadius(radius, radius)
        val path = Path().apply {
            addRoundRect(
                RoundRect(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    topLeftCornerRadius = corner,
                    topRightCornerRadius = corner,
                    bottomRightCornerRadius = corner,
                    bottomLeftCornerRadius = corner,
                ),
            )
        }
        return Outline.Generic(path)
    }
}
