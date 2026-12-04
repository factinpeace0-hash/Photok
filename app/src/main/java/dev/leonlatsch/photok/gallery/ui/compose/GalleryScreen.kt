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

package dev.leonlatsch.photok.gallery.ui.compose

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.components.AlbumPickerDialog
import dev.leonlatsch.photok.gallery.components.GlassActionPill
import dev.leonlatsch.photok.gallery.components.ImportMenuBottomSheet
import dev.leonlatsch.photok.gallery.components.ImportSharedDialog
import dev.leonlatsch.photok.gallery.components.MultiSelectionBackHandler
import dev.leonlatsch.photok.gallery.components.rememberMultiSelectionState
import dev.leonlatsch.photok.gallery.ui.GalleryUiEvent
import dev.leonlatsch.photok.gallery.ui.GalleryUiState
import dev.leonlatsch.photok.gallery.ui.GalleryViewModel
import dev.leonlatsch.photok.gallery.ui.navigation.GalleryNavigator
import dev.leonlatsch.photok.gallery.ui.navigation.PhotoActionsNavigator
import dev.leonlatsch.photok.main.ui.StartupSheets
import dev.leonlatsch.photok.main.ui.navigation.LocalMainMenuPadding
import dev.leonlatsch.photok.main.ui.navigation.ScrollToTopEffect
import dev.leonlatsch.photok.main.ui.navigation.photokTopBarGlass
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.sort.domain.SortConfig
import dev.leonlatsch.photok.sort.ui.SortingMenu
import dev.leonlatsch.photok.sort.ui.SortingMenuIconButton
import dev.leonlatsch.photok.ui.ObserveAsEvents
import dev.leonlatsch.photok.ui.components.GlassPopupSurface
import dev.leonlatsch.photok.ui.uicomponents.AppName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val fragmentActivity = LocalActivity.current as? FragmentActivity
    var importMenuBottomSheetVisible by remember { mutableStateOf(false) }

    ObserveAsEvents(viewModel.eventsFlow) { event ->
        fragmentActivity ?: return@ObserveAsEvents
        GalleryNavigator.navigate(event, fragmentActivity, navigator)
    }

    ObserveAsEvents(viewModel.photoActions) { action ->
        fragmentActivity ?: return@ObserveAsEvents
        PhotoActionsNavigator.navigate(action, fragmentActivity, navigator)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val gridState = rememberLazyGridState()

    ScrollToTopEffect(scrollBehavior.state) {
        gridState.animateScrollToItem(0)
    }

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { AppName() },
                modifier = Modifier.photokTopBarGlass(),
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
                windowInsets = WindowInsets.statusBars,
                scrollBehavior = scrollBehavior,
                actions = {
                    var showSortMenu by remember { mutableStateOf(false) }
                    val sort = (uiState as? GalleryUiState.Content)?.sort

                    if (sort != null) {
                        GlassPopupSurface(
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                        ) {
                            SortingMenuIconButton(
                                config = SortConfig.Gallery,
                                sort = sort,
                                onClick = { showSortMenu = true },
                                modifier = Modifier.size(46.dp),
                            )
                        }

                        SortingMenu(
                            config = SortConfig.Gallery,
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            sort = sort,
                            onSortChanged = { viewModel.handleUiEvent(GalleryUiEvent.SortChanged(it)) },
                        )
                    }

                    GlassActionPill(
                        text = stringResource(R.string.import_menu_fab_label),
                        icon = R.drawable.ic_add,
                        onClick = { importMenuBottomSheetVisible = true },
                        modifier = Modifier.padding(start = 6.dp, end = 8.dp),
                    )
                }
            )
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { contentPadding ->
        val modifier = Modifier.padding(top = contentPadding.calculateTopPadding())
        val mainMenuPadding = LocalMainMenuPadding.current

        when (uiState) {
            is GalleryUiState.Empty -> GalleryPlaceholder(
                handleUiEvent = { viewModel.handleUiEvent(it) },
                modifier = modifier.padding(mainMenuPadding),
            )

            is GalleryUiState.Content -> {
                val contentUiState = uiState as GalleryUiState.Content
                val photoIds = remember(contentUiState.photos) {
                    contentUiState.photos.map { it.uuid }
                }
                val multiSelectionState = rememberMultiSelectionState(items = photoIds)

                MultiSelectionBackHandler(multiSelectionState)

                GalleryContent(
                    uiState = contentUiState,
                    handleUiEvent = { viewModel.handleUiEvent(it) },
                    multiSelectionState = multiSelectionState,
                    modifier = modifier,
                    contentPadding = mainMenuPadding,
                    gridState = gridState,
                )

                AlbumPickerDialog(
                    visible = contentUiState.showAlbumSelectionDialog,
                    selectedItemIds = multiSelectionState.selectedItems.toList(),
                    onAlbumSelected = { multiSelectionState.cancelSelection() },
                    onDismissRequest = { viewModel.handleUiEvent(GalleryUiEvent.CancelAlbumSelection) }
                )
            }
        }

        ImportMenuBottomSheet(
            open = importMenuBottomSheetVisible,
            onDismissRequest = { importMenuBottomSheetVisible = false },
            albumName = null,
            onImportChoice = { viewModel.handleUiEvent(GalleryUiEvent.OnImportChoice(it)) },
        )

        ImportSharedDialog()
    }

    StartupSheets()
}
