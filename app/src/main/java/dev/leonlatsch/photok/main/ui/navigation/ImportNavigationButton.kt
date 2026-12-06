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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.ui.components.GLASS_ENABLED
import dev.leonlatsch.photok.ui.components.glassPopupBorder
import dev.leonlatsch.photok.ui.components.glassPopupContainerColor
import dev.leonlatsch.photok.ui.components.photokGlassMaterial
import io.github.itshedimisawi.vitro.GlassBackdrop
import io.github.itshedimisawi.vitro.glassEffect
import io.github.itshedimisawi.vitro.rememberGlassEffectState

@Composable
fun ImportNavigationButton(
    backdrop: GlassBackdrop?,
    isCompact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glassState = if (GLASS_ENABLED && backdrop != null) rememberGlassEffectState() else null
    val interactionSource = remember { MutableInteractionSource() }
    val navigationGlass = remember { photokGlassMaterial(interactive = true) }
    val surfaceModifier = if (GLASS_ENABLED && backdrop != null && glassState != null) {
        Modifier.glassEffect(
            backdrop = backdrop,
            glass = navigationGlass,
            shape = CircleShape,
            state = glassState,
            interactionSource = interactionSource,
        )
    } else {
        Modifier
            .shadow(12.dp, CircleShape, clip = false)
            .background(glassPopupContainerColor(), CircleShape)
    }

    Column(
        modifier = modifier.width(56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .then(surfaceModifier)
                .clip(CircleShape)
                .then(
                    if (GLASS_ENABLED && backdrop != null && glassState != null) Modifier
                    else Modifier.border(glassPopupBorder(), CircleShape)
                )
                .clickable(
                    role = Role.Button,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = "Import media",
                modifier = Modifier.size(25.dp),
                tint = glassState?.contentColor ?: MaterialTheme.colorScheme.onSurface,
            )
        }

    }
}
