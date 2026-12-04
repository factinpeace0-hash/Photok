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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.pro.intruderwarnings.rememberIntruderWarningCount
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.glassEffectContainer
import io.github.itshedimisawi.vitro.rememberGlassEffectState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val MainTabs = MainTab.entries

val LocalMainMenuPadding = compositionLocalOf { PaddingValues() }

@Composable
fun MainMenu(
    selectedTab: MainTab,
    onTabClicked: (MainTab) -> Unit,
    onTabScrubbed: (MainTab) -> Unit = onTabClicked,
    backdrop: GlassBackdrop,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = selectedTab.ordinal
    val indicatorPosition = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var isHeld by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    var dragStretch by remember { mutableStateOf(1f) }
    val onTabClickedState = rememberUpdatedState(onTabClicked)
    val onTabScrubbedState = rememberUpdatedState(onTabScrubbed)
    val selectedTabState = rememberUpdatedState(selectedTab)
    val dragAnimationScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current

    val barWidth by animateDpAsState(
        targetValue = if (isCompact) 188.dp else 236.dp,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 520f),
        label = "floating-tab-bar-width",
    )
    val barHeight by animateDpAsState(
        targetValue = if (isCompact) 48.dp else 64.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 560f),
        label = "floating-tab-bar-height",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (isHeld) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 560f),
        label = "liquid-indicator-held-scale",
    )
    val indicatorStretch by animateFloatAsState(
        targetValue = dragStretch,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 680f),
        label = "liquid-indicator-velocity-stretch",
    )
    val indicatorHeight = barHeight - 6.dp
    val glassState = rememberGlassEffectState()
    val badgeCount = rememberIntruderWarningCount()
    val highlightedIndex by remember {
        derivedStateOf {
            ((dragPosition ?: indicatorPosition.value).roundToInt())
                .coerceIn(0, MainTabs.lastIndex)
        }
    }

    LaunchedEffect(selectedIndex) {
        if (!isDragging) {
            indicatorPosition.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 430f),
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .width(barWidth)
            .height(barHeight)
            .glassEffectContainer(spacing = 2.dp),
    ) {
        val tabWidth = maxWidth / MainTabs.size
        val density = LocalDensity.current
        val tabWidthPx = with(density) { tabWidth.toPx() }
        val indicatorWidth = tabWidth * 0.82f
        val indicatorWidthPx = with(density) { indicatorWidth.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val gestureTabWidth = size.width.toFloat() / MainTabs.size
                        val activePosition = dragPosition ?: indicatorPosition.value
                        val activeCenter = activePosition * gestureTabWidth + gestureTabWidth / 2f
                        val pressedActiveIndicator =
                            abs(down.position.x - activeCenter) <= gestureTabWidth * 0.41f

                        if (pressedActiveIndicator) {
                            val longPress = awaitLongPressOrCancellation(down.id)
                            if (longPress == null) {
                                onTabClickedState.value(selectedTabState.value)
                            } else {
                                isHeld = true
                                isDragging = true
                                val gestureTabWidth = size.width.toFloat() / MainTabs.size
                                var dragValue = selectedTabState.value.ordinal.toFloat()
                                var lastTargetIndex = selectedTabState.value.ordinal
                                var lastEventX = longPress.position.x
                                var lastEventTime = longPress.uptimeMillis

                                try {
                                    drag(longPress.id) { change ->
                                        val deltaX = change.positionChange().x
                                        val elapsed = (change.uptimeMillis - lastEventTime)
                                            .coerceAtLeast(1L)
                                        dragValue = (dragValue + deltaX / gestureTabWidth)
                                            .coerceIn(0f, MainTabs.lastIndex.toFloat())
                                        dragPosition = dragValue

                                        val velocityStretch =
                                            (abs(change.position.x - lastEventX) / gestureTabWidth * 0.42f +
                                                (abs(deltaX) / elapsed.toFloat() / 5f))
                                                .coerceIn(0f, 0.18f)
                                        dragStretch = 1f + velocityStretch

                                        val targetIndex = (dragValue + 0.5f)
                                            .toInt()
                                            .coerceIn(0, MainTabs.lastIndex)
                                        if (targetIndex != lastTargetIndex) {
                                            lastTargetIndex = targetIndex
                                            onTabScrubbedState.value(MainTabs[targetIndex])
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.TextHandleMove,
                                            )
                                        }

                                        lastEventX = change.position.x
                                        lastEventTime = change.uptimeMillis
                                        change.consume()
                                    }
                                } finally {
                                    isHeld = false
                                    isDragging = false
                                    dragStretch = 1f
                                }

                                val targetIndex = lastTargetIndex
                                dragAnimationScope.launch {
                                    indicatorPosition.snapTo(dragValue)
                                    dragPosition = null
                                    indicatorPosition.animateTo(
                                        targetValue = targetIndex.toFloat(),
                                        animationSpec = spring(
                                            dampingRatio = 0.72f,
                                            stiffness = 520f,
                                        ),
                                    )
                                }
                            }
                        } else {
                            val tappedIndex = (down.position.x / gestureTabWidth)
                                .toInt()
                                .coerceIn(0, MainTabs.lastIndex)
                            if (waitForUpOrCancellation() != null) {
                                onTabClickedState.value(MainTabs[tappedIndex])
                            }
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassEffect(
                        backdrop = backdrop,
                        glass = Glass.Regular.copy(
                            blurRadius = 16.dp,
                            refractionHeight = 3.dp,
                            refractionAmount = 5.dp,
                            dispersion = 0.004f,
                            saturation = 1.48f,
                            brightness = 0.055f,
                            highlightIntensity = 0.92f,
                            shadowRadius = 16.dp,
                            shadowOffset = 4.dp,
                            shadowOpacity = 0.18f,
                        ),
                        shape = CircleShape,
                    ),
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
                    .height(1.dp)
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.04f),
                                Color.White.copy(alpha = 0.46f),
                                Color.White.copy(alpha = 0.10f),
                            ),
                        ),
                        shape = CircleShape,
                    ),
            )

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (tabWidthPx * (dragPosition ?: indicatorPosition.value) +
                                (tabWidthPx - indicatorWidthPx) / 2f).roundToInt(),
                            y = 0,
                        )
                    }
                    .width(indicatorWidth)
                    .height(indicatorHeight)
                    .align(Alignment.CenterStart)
                    .graphicsLayer {
                        scaleX = indicatorScale * indicatorStretch
                        scaleY = indicatorScale * (2f - indicatorStretch).coerceIn(0.92f, 1f)
                    }
                    .glassEffect(
                        backdrop = backdrop,
                        glass = Glass.Regular.copy(
                            blurRadius = 6.dp,
                            refractionHeight = 4.dp,
                            refractionAmount = 6.dp,
                            dispersion = 0.0045f,
                            saturation = 1.62f,
                            brightness = 0.075f,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.045f),
                            highlightIntensity = 0.96f,
                            shadowRadius = 10.dp,
                            shadowOffset = 2.dp,
                            shadowOpacity = 0.20f,
                            isInteractive = true,
                        ),
                        shape = RoundedCornerShape(24.dp),
                        state = glassState,
                    ),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val isIndicatorTarget = tab.ordinal == highlightedIndex
                    val iconAlpha = animateFloatAsState(
                        targetValue = if (isIndicatorTarget) 1f else 0.68f,
                        animationSpec = tween(160),
                        label = "tab-icon-alpha-${tab.name}",
                    )
                    val iconScale = animateFloatAsState(
                        targetValue = when {
                            isHeld && isIndicatorTarget -> 1.10f
                            isIndicatorTarget -> 1.045f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                        label = "tab-icon-scale-${tab.name}",
                    )
                    val iconColor = if (isIndicatorTarget) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        glassState.contentColor
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                onClick(
                                    label = when (tab) {
                                        MainTab.Gallery -> "All files"
                                        MainTab.Albums -> "Albums"
                                        MainTab.Settings -> "Settings"
                                    },
                                ) {
                                    onTabClickedState.value(tab)
                                    true
                                }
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
                            MainTab.Gallery -> Icon(
                                painter = painterResource(R.drawable.ic_nav_photos),
                                contentDescription = null,
                                modifier = iconModifier,
                                tint = iconColor,
                            )

                            MainTab.Albums -> Icon(
                                painter = painterResource(R.drawable.ic_nav_albums),
                                contentDescription = null,
                                modifier = iconModifier,
                                tint = iconColor,
                            )

                            MainTab.Settings -> BadgedBox(
                                badge = {
                                    if (badgeCount > 0) {
                                        Badge { Text(badgeCount.toString()) }
                                    }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_nav_settings),
                                    contentDescription = null,
                                    modifier = iconModifier,
                                    tint = iconColor,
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
