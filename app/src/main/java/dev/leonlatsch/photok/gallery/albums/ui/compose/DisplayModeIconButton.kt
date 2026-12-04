/*
 *   Copyright 2020–2026 Leon Latsch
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

package dev.leonlatsch.photok.gallery.albums.ui.compose

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.dp
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.albums.domain.DisplayMode
import dev.leonlatsch.photok.ui.components.GlassCircleButton
import dev.leonlatsch.photok.ui.theme.AppTheme

@Composable
fun DisplayModeIconButton(
    displayMode: DisplayMode,
    onDisplayModeSelected: (DisplayMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCircleButton(
        onClick = {
            onDisplayModeSelected(
                if (displayMode == DisplayMode.Grid) DisplayMode.List else DisplayMode.Grid
            )
        },
        modifier = modifier,
    ) {
        Crossfade(displayMode) { mode ->
            when (mode) {
                DisplayMode.Grid -> Icon(
                    painter = painterResource(R.drawable.ic_list_view),
                    contentDescription = stringResource(R.string.gallery_albums_show_as_list),
                    modifier = Modifier.size(20.dp),
                )

                DisplayMode.List -> Icon(
                    painter = painterResource(R.drawable.ic_grid_view),
                    contentDescription = stringResource(R.string.gallery_albums_show_as_grid),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Preview
@Composable
private fun DisplayModeIconButtonGridPreview() {
    AppTheme {
        DisplayModeIconButton(
            displayMode = DisplayMode.Grid,
            onDisplayModeSelected = {},
        )
    }
}

@Preview
@Composable
private fun DisplayModeIconButtonListPreview() {
    AppTheme {
        DisplayModeIconButton(
            displayMode = DisplayMode.List,
            onDisplayModeSelected = {},
        )
    }
}
