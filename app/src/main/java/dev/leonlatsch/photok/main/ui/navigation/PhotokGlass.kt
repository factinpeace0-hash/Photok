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

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.itshedimisawi.vitro.Glass
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassEffect

/**
 * The shared backdrop for navigation-layer glass. It is populated by MainTabsScreen so
 * top-level bars and the floating tab bar sample the same live app content.
 */
val LocalPhotokGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/**
 * Gives top app bars a restrained, transparent glass material while keeping page content solid.
 * The bottom corners are rounded to create a soft transition into the scrolling content.
 */
@Composable
fun Modifier.photokTopBarGlass(): Modifier {
    val backdrop = LocalPhotokGlassBackdrop.current ?: return this
    return then(
        Modifier.glassEffect(
            backdrop = backdrop,
            glass = Glass.Regular.copy(
                blurRadius = 13.dp,
                refractionHeight = 8.dp,
                refractionAmount = 11.dp,
                saturation = 1.12f,
                brightness = 0.08f,
                highlightIntensity = 0.62f,
                shadowRadius = 14.dp,
                shadowOffset = 3.dp,
                shadowOpacity = 0.10f,
            ),
            shape = RoundedCornerShape(
                topStart = 0.dp,
                topEnd = 0.dp,
                bottomEnd = 20.dp,
                bottomStart = 20.dp,
            ),
        )
    )
}
