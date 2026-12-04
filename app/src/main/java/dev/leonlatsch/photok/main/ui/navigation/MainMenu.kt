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
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val MainTabs = MainTab.entries

val LocalMainMenuPadding = compositionLocalOf { PaddingValues() }

@Composable
fun MainMenu(
    selectedTab: MainTab,
    onTabClicked: (MainTab) -> Unit,
    backdrop: GlassBackdrop,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = selectedTab.ordinal
    val indicatorPosition = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var isHeld by remember { mutableStateOf(false) }
    var wasHeldDuringGesture by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableStateOf<Float?>(null) }
    val onTabClickedState = rememberUpdatedState(onTabClicked)
    val selectedTabState = rememberUpdatedState(selectedTab)
    val dragAnimationScope = rememberCoroutineScope()

    val barHeight by animateDpAsState(
        targetValue = if (isCompact) 42.dp else 46.dp,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 560f),
        label = "liquid-tab-bar-height",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (isHeld) 1.11f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "liquid-indicator-held-scale",
    )
    val indicatorHeight = barHeight - 2.dp
    val glassState = rememberGlassEffectState()
    val badgeCount = rememberIntruderWarningCount()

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
            .fillMaxWidth()
            .height(barHeight)
            .glassEffectContainer(spacing = 2.dp),
    ) {
        val tabWidth = maxWidth / MainTabs.size
        val density = LocalDensity.current
        val tabWidthPx = with(density) { tabWidth.toPx() }
        val indicatorWidth = tabWidth * 0.86f
        val indicatorWidthPx = with(density) { indicatorWidth.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    Modifier.pointerInput(tabWidthPx, selectedTab) {
                        awaitEachGesture {
                            wasHeldDuringGesture = false
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val currentIndicatorPosition = dragPosition ?: indicatorPosition.value
                            val indicatorLeft = currentIndicatorPosition * tabWidthPx
                            val isPressingIndicator =
                                down.position.x >= indicatorLeft &&
                                    down.position.x <= indicatorLeft + tabWidthPx

                            if (isPressingIndicator) {
                                var dragValue = currentIndicatorPosition
                                val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                                    isDragging = true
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

                                    isDragging = false
                                    if (completed) {
                                        val targetIndex = dragValue.roundToInt()
                                            .coerceIn(0, MainTabs.lastIndex)
                                        dragAnimationScope.launch {
                                            indicatorPosition.snapTo(dragValue)
                                            dragPosition = null
                                            indicatorPosition.animateTo(
                                                targetValue = targetIndex.toFloat(),
                                                animationSpec = spring(
                                                    dampingRatio = 0.78f,
                                                    stiffness = 500f,
                                                ),
                                            )
                                            onTabClickedState.value(MainTabs[targetIndex])
                                        }
                                    } else {
                                        dragAnimationScope.launch {
                                            indicatorPosition.snapTo(dragValue)
                                            dragPosition = null
                                            indicatorPosition.animateTo(
                                                targetValue = selectedTabState.value.ordinal.toFloat(),
                                                animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f),
                                            )
                                        }
                                    }
                                } else {
                                    isDragging = false
                                    if (!wasHeldDuringGesture) {
                                        onTabClickedState.value(selectedTabState.value)
                                    }
                                }
                            } else {
                                val tappedIndex = (down.position.x / tabWidthPx)
                                    .toInt()
                                    .coerceIn(0, MainTabs.lastIndex)
                                val up = waitForUpOrCancellation()
                                if (up != null && !wasHeldDuringGesture) {
                                    onTabClickedState.value(MainTabs[tappedIndex])
                                }
                            }
                        }
                    },
                ),
        ) {
            val primaryGlass = Glass.Regular.copy(
                blurRadius = 4.dp,
                refractionHeight = 2.dp,
                refractionAmount = 3.dp,
                dispersion = 0.002f,
                saturation = 1.06f,
                brightness = 0.025f,
                highlightIntensity = 0.48f,
                shadowRadius = 8.dp,
                shadowOffset = 2.dp,
                shadowOpacity = 0.12f,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassEffect(
                        backdrop = backdrop,
                        glass = primaryGlass,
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
                        scaleX = indicatorScale
                        scaleY = indicatorScale
                    }
                    .glassEffect(
                        backdrop = backdrop,
                        glass = Glass.Regular.copy(
                            blurRadius = 2.dp,
                            refractionHeight = 3.dp,
                            refractionAmount = 5.dp,
                            dispersion = 0.0035f,
                            saturation = 1.08f,
                            brightness = 0.035f,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                            highlightIntensity = 0.78f,
                            shadowRadius = 9.dp,
                            shadowOffset = 2.dp,
                            shadowOpacity = 0.15f,
                            isInteractive = true,
                        ),
                        shape = RoundedCornerShape(28.dp),
                        state = glassState,
                    ),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val isIndicatorTarget = tab.ordinal == (dragPosition?.roundToInt() ?: selectedIndex)
                    val iconAlpha = animateFloatAsState(
                        targetValue = if (isIndicatorTarget) 1f else 0.72f,
                        animationSpec = tween(180),
                        label = "tab-icon-alpha-${tab.name}",
                    )
                    val iconScale = animateFloatAsState(
                        targetValue = when {
                            isHeld && isIndicatorTarget -> 1.12f
                            isIndicatorTarget -> 1.06f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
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
                            .pointerInput(tab) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    if (awaitLongPressOrCancellation(down.id) != null) {
                                        wasHeldDuringGesture = true
                                        isHeld = true
                                        try {
                                            waitForUpOrCancellation()
                                        } finally {
                                            isHeld = false
                                        }
                                    }
                                }
                            }
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                onClick(label = when (tab) {
                                    MainTab.Gallery -> "All files"
                                    MainTab.Albums -> "Albums"
                                    MainTab.Settings -> "Settings"
                                }) {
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
                            visible = !isCompact || isHeld,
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
