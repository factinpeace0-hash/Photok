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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

@Composable
fun FirstLaunchStaggeredItem(
    index: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var hasStartedEntrance by rememberSaveable(index) { mutableStateOf(!enabled) }
    var visible by rememberSaveable(index) { mutableStateOf(!enabled) }

    LaunchedEffect(index, enabled) {
        if (enabled && !hasStartedEntrance) {
            hasStartedEntrance = true
            delay(index.coerceIn(0, 32) * 12L)
        }
        // A tab may be left while its stagger is still pending. Complete the remaining
        // items on return rather than replaying the first-launch entrance a second time.
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(190)) +
            slideInVertically(
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 520f),
            ) { fullHeight -> fullHeight / 10 },
    ) {
        content()
    }
}
