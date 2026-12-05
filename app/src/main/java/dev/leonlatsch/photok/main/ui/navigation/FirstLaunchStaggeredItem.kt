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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val MAX_FIRST_LAUNCH_ANIMATED_ITEMS = 8
private const val STAGGER_DELAY_MS = 10L
private const val ITEM_ENTER_DURATION_MS = 150

@Composable
fun FirstLaunchStaggeredItem(
    index: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Only the first few on-screen elements animate. Animating every photo/album row creates
    // dozens of concurrent transitions while encrypted thumbnails and glass effects are drawing.
    val shouldAnimate = enabled && index in 0 until MAX_FIRST_LAUNCH_ANIMATED_ITEMS
    if (!shouldAnimate) {
        // Avoid saveable-state, animation-node, and graphics-layer overhead for the thousands
        // of gallery tiles that are intentionally not part of the entrance sequence.
        content()
        return
    }

    var hasStartedEntrance by rememberSaveable { mutableStateOf(false) }
    var visible by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(index, shouldAnimate) {
        if (shouldAnimate && !hasStartedEntrance) {
            hasStartedEntrance = true
            delay(index.coerceIn(0, MAX_FIRST_LAUNCH_ANIMATED_ITEMS - 1) * STAGGER_DELAY_MS)
        }
        // Keep the item's measured size stable while its drawing layer animates. If a tab is
        // left during the short stagger, show the pending item immediately when it returns.
        visible = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(ITEM_ENTER_DURATION_MS),
        label = "first-launch-item-alpha",
    )
    val enterOffsetPx = with(LocalDensity.current) { 6.dp.toPx() }
    val translationY by animateFloatAsState(
        targetValue = if (visible) 0f else enterOffsetPx,
        animationSpec = tween(ITEM_ENTER_DURATION_MS),
        label = "first-launch-item-offset",
    )

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            this.translationY = translationY
        },
    ) {
        content()
    }
}
