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

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.glassPopupBorder
import dev.leonlatsch.photok.ui.components.photokGlassMaterial
import dev.leonlatsch.photok.ui.components.photokNavigationIndicatorGlass
import dev.leonlatsch.photok.pro.intruderwarnings.rememberIntruderWarningCount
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
    val dragPosition = remember { mutableStateOf<Float?>(null) }
    val releaseVelocity = remember { mutableStateOf(0f) }
    val onTabClickedState = rememberUpdatedState(onTabClicked)
    val gestureScope = rememberCoroutineScope()
    val tabRowGraphicsLayer = rememberGraphicsLayer()
    val tabRowRefractionShader = remember {
        if (GLASS_ENABLED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(TAB_ROW_REFRACTION_SHADER)
        } else {
            null
        }
    }
    val tabRowRefractionEffect = remember(tabRowRefractionShader) {
        tabRowRefractionShader?.let { shader ->
            AndroidRenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
    }

    // The navigation shell stays dimensionally stable during a long press.
    // Only the active glass indicator receives the liquid expansion.
    val barHeight by animateDpAsState(
        targetValue = if (isCompact) 46.dp else 50.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 560f),
        label = "liquid-tab-bar-height",
    )
    val indicatorHeight = barHeight - 4.dp
    val glassState = if (GLASS_ENABLED) rememberGlassEffectState() else null
    val liquidGlassInteractionSource = remember { MutableInteractionSource() }
    val badgeCount = rememberIntruderWarningCount()

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            // Pointer gesture scopes are restricted suspend scopes, so release settling lives
            // here rather than calling Animatable.snapTo from inside awaitEachGesture.
            dragPosition.value?.let { releasedPosition ->
                indicatorPosition.snapTo(releasedPosition)
                dragPosition.value = null
            }
            val initialVelocity = releaseVelocity.value
            releaseVelocity.value = 0f
            indicatorPosition.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
                initialVelocity = initialVelocity,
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
                        val currentIndicatorPosition = dragPosition.value ?: indicatorPosition.value
                        val indicatorLeft = currentIndicatorPosition * tabWidthPx
                        val isPressingIndicator =
                            down.position.x >= indicatorLeft &&
                                down.position.x <= indicatorLeft + tabWidthPx

                        // Only the liquid indicator owns a long-press. A regular tap remains with
                        // the tab's clickable and doesn't start a drag.
                        if (!isPressingIndicator) return@awaitEachGesture
                        val glassPress = PressInteraction.Press(
                            Offset(
                                x = down.position.x - indicatorLeft,
                                y = down.position.y - indicatorTopPx,
                            ),
                        )
                        val velocityTracker = VelocityTracker().apply {
                            addPosition(down.uptimeMillis, down.position)
                        }
                        var startedDrag = false
                        var dragCompleted = false
                        var pressEmitted = false
                        var dragValue = currentIndicatorPosition
                        val holdPressJob = gestureScope.launch {
                            delay(180L)
                            if (!startedDrag) {
                                liquidGlassInteractionSource.emit(glassPress)
                                pressEmitted = true
                            }
                        }
                        try {
                            // Horizontal intent starts moving the lens immediately. A stationary
                            // hold still triggers the glass swell after the tuned press delay.
                            val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                                holdPressJob.cancel()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                isDragging = true
                                startedDrag = true
                                change.consume()
                                dragValue = (dragValue + overSlop / tabWidthPx)
                                    .coerceIn(0f, (MainTabs.size - 1).toFloat())
                                dragPosition.value = dragValue
                            }

                            if (dragStart != null) {
                                holdPressJob.cancel()
                                dragCompleted = drag(dragStart.id) { change ->
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val deltaX = change.positionChange().x
                                    change.consume()
                                    dragValue = (dragValue + deltaX / tabWidthPx)
                                        .coerceIn(0f, (MainTabs.size - 1).toFloat())
                                    dragPosition.value = dragValue
                                }
                                if (dragCompleted) {
                                    val targetIndex = dragValue.roundToInt()
                                        .coerceIn(0, MainTabs.lastIndex)
                                    onTabClickedState.value(MainTabs[targetIndex])
                                }
                            }
                        } finally {
                            holdPressJob.cancel()
                            // Preserve release position and pointer velocity for the spring.
                            dragPosition.value = if (startedDrag) dragValue else null
                            releaseVelocity.value = if (startedDrag && dragCompleted) {
                                (velocityTracker.calculateVelocity().x / tabWidthPx).coerceIn(-4f, 4f)
                            } else {
                                0f
                            }
                            if (pressEmitted) {
                                liquidGlassInteractionSource.tryEmit(PressInteraction.Release(glassPress))
                            }
                            isDragging = false
                        }
                    }
                },

        ) {
            // The base rail shares one optical profile with the other floating controls. The
            // selected lens has a deeper bevel and stronger rim, while Vitro owns touch pressure,
            // swell and velocity-driven stretch internally.
            val navigationGlass = remember { photokGlassMaterial() }
            val indicatorTint = MaterialTheme.colorScheme.primary
            val indicatorGlass = remember(indicatorTint) {
                photokNavigationIndicatorGlass(indicatorTint)
            }
            val iconSizePx = with(density) { 26.dp.toPx() }
            val labelBlockPx = with(density) { if (isCompact) 0.dp.toPx() else 3.dp.toPx() + 13.sp.toPx() }
            val iconTop = (barHeightPx - iconSizePx - labelBlockPx) / 2f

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
                        } else {
                            Modifier
                        },
                    ),
            )

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (tabWidthPx * (dragPosition.value ?: indicatorPosition.value)).roundToInt(),
                            y = 0,
                        )
                    }
                    .width(tabWidth)
                    .height(indicatorHeight)
                    .align(Alignment.CenterStart)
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
                    val scale = glassState?.scale
                    val averageScale = ((scale?.scaleX ?: 1f) + (scale?.scaleY ?: 1f)) / 2f
                    val stroke = 1f / averageScale.coerceAtLeast(1f)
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
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val shader = tabRowRefractionShader
                        val effect = tabRowRefractionEffect
                        if (!GLASS_ENABLED || backdrop == null || shader == null || effect == null) {
                            drawContent()
                        } else {
                            tabRowGraphicsLayer.renderEffect = null
                            tabRowGraphicsLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(tabRowGraphicsLayer)

                            val livePosition = dragPosition.value ?: indicatorPosition.value
                            val scale = glassState?.scale
                            val lensWidth = tabWidthPx * (scale?.scaleX ?: 1f)
                            val lensHeight = indicatorHeightPx * (scale?.scaleY ?: 1f)
                            val lensCenter = Offset(
                                x = tabWidthPx * (livePosition + 0.5f),
                                y = barHeightPx / 2f,
                            )
                            val lensLeft = lensCenter.x - lensWidth / 2f
                            val lensTop = lensCenter.y - lensHeight / 2f
                            val lensRight = lensCenter.x + lensWidth / 2f
                            val lensBottom = lensCenter.y + lensHeight / 2f
                            val lensRadius = minOf(
                                with(density) { 28.dp.toPx() },
                                lensHeight / 2f,
                            )

                            if (lensWidth > 0f && lensHeight > 0f) {
                                shader.setFloatUniform("size", size.width, size.height)
                                shader.setFloatUniform("lensCenter", lensCenter.x, lensCenter.y)
                                shader.setFloatUniform("lensHalfSize", lensWidth / 2f, lensHeight / 2f)
                                shader.setFloatUniform("lensRadius", lensRadius)
                                shader.setFloatUniform("edgeWidth", lensHeight * 0.30f)
                                shader.setFloatUniform("strength", lensHeight * 0.18f)
                                shader.setFloatUniform("magnification", 1.10f)

                                val corner = CornerRadius(lensRadius, lensRadius)
                                val lensPath = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            left = lensLeft,
                                            top = lensTop,
                                            right = lensRight,
                                            bottom = lensBottom,
                                            topLeftCornerRadius = corner,
                                            topRightCornerRadius = corner,
                                            bottomRightCornerRadius = corner,
                                            bottomLeftCornerRadius = corner,
                                        ),
                                    )
                                }

                                tabRowGraphicsLayer.renderEffect = effect
                                try {
                                    clipPath(lensPath) {
                                        drawLayer(tabRowGraphicsLayer)
                                    }
                                } finally {
                                    tabRowGraphicsLayer.renderEffect = null
                                }
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val distanceFromDrop = (selectedIndex - tab.ordinal)
                        .absoluteValue.toFloat().coerceIn(0f, 1f)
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
                    val liveIndicatorPosition = dragPosition.value ?: indicatorPosition.value
                    val indicatorScale = glassState?.scale
                    val dropWidth = tabWidthPx * (indicatorScale?.scaleX ?: 1f)
                    val dropHeight = indicatorHeightPx * (indicatorScale?.scaleY ?: 1f)
                    val dropCenterX = tabWidthPx * (liveIndicatorPosition + 0.5f)
                    val dropCenterY = barHeightPx / 2f
                    val dropLeft = dropCenterX - dropWidth / 2f
                    val dropRight = dropCenterX + dropWidth / 2f
                    val dropTop = dropCenterY - dropHeight / 2f
                    val dropBottom = dropCenterY + dropHeight / 2f
                    val overlapBounds = IndicatorBounds(
                        left = (maxOf(dropLeft, iconLeft) - iconLeft).coerceIn(0f, iconSizePx),
                        top = (maxOf(dropTop, iconTop) - iconTop).coerceIn(0f, iconSizePx),
                        right = (minOf(dropRight, iconLeft + iconSizePx) - iconLeft).coerceIn(0f, iconSizePx),
                        bottom = (minOf(dropBottom, iconTop + iconSizePx) - iconTop).coerceIn(0f, iconSizePx),
                        radius = with(density) { 1.dp.toPx() },
                    )
                    val overlapShape = remember(overlapBounds) {
                        IndicatorOverlapShape { overlapBounds }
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

private const val TAB_ROW_REFRACTION_SHADER = """
    uniform shader content;
    uniform float2 size;
    uniform float2 lensCenter;
    uniform float2 lensHalfSize;
    uniform float lensRadius;
    uniform float edgeWidth;
    uniform float strength;
    uniform float magnification;

    half4 main(float2 p) {
        float2 local = p - lensCenter;
        float2 q = abs(local) - lensHalfSize + lensRadius;
        float2 outside = max(q, float2(0.0, 0.0));
        float outsideLength = length(outside);
        float signedDistance = outsideLength + min(max(q.x, q.y), 0.0) - lensRadius;

        float2 normal;
        if (outsideLength > 0.001) {
            normal = sign(local) * outside / outsideLength;
        } else if (q.x > q.y) {
            normal = float2(sign(local.x), 0.0);
        } else {
            normal = float2(0.0, sign(local.y));
        }

        float d = clamp(-signedDistance / max(edgeWidth, 1.0), 0.0, 1.0);
        float edgePull = (1.0 - d) * (1.0 - d);
        float centerMagnification = mix(1.0, magnification, d);
        float2 magnifiedPosition = lensCenter + local / centerMagnification;
        float2 samplePosition = clamp(
            magnifiedPosition - normal * strength * edgePull,
            float2(0.0, 0.0),
            size
        );

        float2 dispersion = normal * (0.45 * edgePull);
        half4 redSample = content.eval(clamp(
            samplePosition + dispersion,
            float2(0.0, 0.0),
            size
        ));
        half4 greenSample = content.eval(samplePosition);
        half4 blueSample = content.eval(clamp(
            samplePosition - dispersion,
            float2(0.0, 0.0),
            size
        ));

        return half4(redSample.r, greenSample.g, blueSample.b, greenSample.a);
    }
"""

private data class IndicatorBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val radius: Float,
)

private class IndicatorOverlapShape(
    private val bounds: () -> IndicatorBounds,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val current = bounds()
        if (current.right <= current.left || current.bottom <= current.top ||
            current.right <= 0f || current.bottom <= 0f ||
            current.left >= size.width || current.top >= size.height
        ) {
            return Outline.Generic(Path())
        }
        val radius = current.radius.coerceAtMost(size.minDimension / 2f)
        val corner = CornerRadius(radius, radius)
        return Outline.Rounded(
            RoundRect(
                left = current.left,
                top = current.top,
                right = current.right,
                bottom = current.bottom,
                topLeftCornerRadius = corner,
                topRightCornerRadius = corner,
                bottomRightCornerRadius = corner,
                bottomLeftCornerRadius = corner,
            ),
        )
    }
}
