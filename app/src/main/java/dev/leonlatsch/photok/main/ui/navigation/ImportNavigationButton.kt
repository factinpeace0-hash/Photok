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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import io.github.itshedimisawi.vitro.Glass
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
    val surfaceModifier = if (GLASS_ENABLED && backdrop != null && glassState != null) {
        Modifier.glassEffect(
            backdrop = backdrop,
            glass = navigationGlass,
            shape = CircleShape,
            state = glassState,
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
                .border(glassPopupBorder(), CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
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
