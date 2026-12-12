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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.albums.domain.DisplayMode
import dev.leonlatsch.photok.gallery.albums.ui.AlbumsUiEvent
import dev.leonlatsch.photok.gallery.albums.ui.AlbumsViewModel
import dev.leonlatsch.photok.gallery.albums.ui.navigation.AlbumsNavigator
import dev.leonlatsch.photok.main.ui.StartupSheets
import dev.leonlatsch.photok.main.ui.navigation.LocalMainMenuPadding
import dev.leonlatsch.photok.main.ui.navigation.LocalSelectionModeChanged
import dev.leonlatsch.photok.main.ui.navigation.FirstLaunchStaggeredItem
import dev.leonlatsch.photok.main.ui.navigation.ScrollToTopEffect
import dev.leonlatsch.photok.main.ui.navigation.photokTopBarGlass
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.ui.ObserveAsEvents
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.components.SelectionModePill
import dev.leonlatsch.photok.gallery.components.MultiSelectionBackHandler
import dev.leonlatsch.photok.gallery.components.rememberMultiSelectionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(viewModel: AlbumsViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val contentUiState = uiState as? AlbumsUiState.Content
    val albumIds = remember(contentUiState?.albums) {
        contentUiState?.albums?.map { it.id } ?: emptyList()
    }
    val multiSelectionState = rememberMultiSelectionState(items = albumIds)
    val onSelectionModeChanged = LocalSelectionModeChanged.current

    LaunchedEffect(multiSelectionState.isActive.value) {
        onSelectionModeChanged(multiSelectionState.isActive.value)
    }

    ObserveAsEvents(viewModel.navEvent) { event ->
        AlbumsNavigator.navigate(event, navigator)
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    ScrollToTopEffect(scrollBehavior.state) {
        when ((uiState as? AlbumsUiState.Content)?.displayMode) {
            DisplayMode.Grid -> gridState.animateScrollToItem(0)
            DisplayMode.List -> listState.animateScrollToItem(0)
            null -> Unit
        }
    }

    Scaffold(
        topBar = {
            FirstLaunchStaggeredItem(index = 0, enabled = true) {
                LargeTopAppBar(
                    title = { Text(stringResource(R.string.gallery_albums_label)) },
                    modifier = Modifier.photokTopBarGlass(),
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    windowInsets = WindowInsets.statusBars,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        val content = uiState as? AlbumsUiState.Content

                        if (content?.albums?.isNotEmpty() == true) {
                            SelectionModePill(multiSelectionState)
                        }
                        CreateAlbumPill(
                            onClick = { viewModel.handleUiEvent(AlbumsUiEvent.ShowCreateDialog) },
                        )
                        if (content != null) {
                            DisplayModeIconButton(
                                displayMode = content.displayMode,
                                onDisplayModeSelected = { displayMode ->
                                    viewModel.handleUiEvent(AlbumsUiEvent.SetDisplayMode(displayMode))
                                },
                            )
                        }
                    },
                )
            }
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    ) { contentPadding ->
        val modifier = Modifier.padding(top = contentPadding.calculateTopPadding())
        val mainMenuPadding = LocalMainMenuPadding.current

        when (uiState) {
            is AlbumsUiState.Empty -> FirstLaunchStaggeredItem(
                index = 1,
                enabled = true,
                modifier = modifier.padding(mainMenuPadding),
            ) {
                AlbumsPlaceholder(
                    handleUiEvent = { viewModel.handleUiEvent(it) },
                    modifier = Modifier,
                )
            }

            is AlbumsUiState.Content -> {
                MultiSelectionBackHandler(multiSelectionState)
                AlbumsContent(
                content = uiState as AlbumsUiState.Content,
                multiSelectionState = multiSelectionState,
                handleUiEvent = { viewModel.handleUiEvent(it) },
                modifier = modifier,
                contentPadding = mainMenuPadding,
                gridState = gridState,
                listState = listState,
                animateInitialItems = true,
                )
            }
        }

        CreateAlbumDialog(
            show = uiState.showCreateDialog,
            onDismissRequest = {
                viewModel.handleUiEvent(AlbumsUiEvent.HideCreateDialog)
            },
        )

    }

    StartupSheets()
}


@Composable
private fun CreateAlbumPill(
    onClick: () -> Unit,
) {
    GlassPopupSurface(
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = CircleShape,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = "Album",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}
