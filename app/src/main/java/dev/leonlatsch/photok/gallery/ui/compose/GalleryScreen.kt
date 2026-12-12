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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.components.AlbumPickerDialog
import dev.leonlatsch.photok.gallery.components.MultiSelectionBackHandler
import dev.leonlatsch.photok.gallery.components.rememberMultiSelectionState
import dev.leonlatsch.photok.gallery.ui.GalleryUiEvent
import dev.leonlatsch.photok.gallery.ui.GalleryUiState
import dev.leonlatsch.photok.gallery.ui.GalleryViewModel
import dev.leonlatsch.photok.gallery.ui.navigation.GalleryNavigator
import dev.leonlatsch.photok.gallery.ui.navigation.PhotoActionsNavigator
import dev.leonlatsch.photok.main.ui.StartupSheets
import dev.leonlatsch.photok.main.ui.navigation.LocalMainMenuPadding
import dev.leonlatsch.photok.main.ui.navigation.LocalImageViewerOverlayVisible
import dev.leonlatsch.photok.main.ui.navigation.LocalSelectionModeChanged
import dev.leonlatsch.photok.main.ui.navigation.ScrollToTopEffect
import dev.leonlatsch.photok.main.ui.navigation.FirstLaunchStaggeredItem
import dev.leonlatsch.photok.main.ui.navigation.photokTopBarGlass
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.sort.domain.SortConfig
import dev.leonlatsch.photok.sort.ui.SortingMenu
import dev.leonlatsch.photok.ui.ObserveAsEvents
import dev.leonlatsch.photok.ui.components.GlassCircleButton
import dev.leonlatsch.photok.ui.components.SelectionModePill
import dev.leonlatsch.photok.ui.components.RoundedDropdownMenu
import dev.leonlatsch.photok.ui.uicomponents.AppName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val navigator = LocalNavigator.current
    val fragmentActivity = LocalActivity.current as? FragmentActivity
    ObserveAsEvents(viewModel.eventsFlow) { event ->
        fragmentActivity ?: return@ObserveAsEvents
        GalleryNavigator.navigate(event, fragmentActivity, navigator)
    }

    ObserveAsEvents(viewModel.photoActions) { action ->
        fragmentActivity ?: return@ObserveAsEvents
        PhotoActionsNavigator.navigate(action, fragmentActivity, navigator)
    }

    val contentUiState = uiState as? GalleryUiState.Content
    var mediaFilter by remember { mutableStateOf(GalleryMediaFilter.ALL) }
    val photoIds = remember(contentUiState?.photos) {
        contentUiState?.photos?.map { it.uuid } ?: emptyList()
    }
    val multiSelectionState = rememberMultiSelectionState(items = photoIds)
    val onSelectionModeChanged = LocalSelectionModeChanged.current
    val isImageViewerOverlayVisible = LocalImageViewerOverlayVisible.current

    LaunchedEffect(multiSelectionState.isActive.value) {
        onSelectionModeChanged(multiSelectionState.isActive.value)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val gridState = rememberLazyGridState()

    ScrollToTopEffect(scrollBehavior.state) {
        gridState.animateScrollToItem(0)
    }

    Scaffold(
        topBar = {
            // The gallery remains live underneath the viewer overlay for drag-to-dismiss.
            // Remove its app bar from composition instead of drawing a transparent glass layer.
            if (!isImageViewerOverlayVisible) {
                FirstLaunchStaggeredItem(index = 0, enabled = true) {
                    LargeTopAppBar(
                        title = {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                AppName()
                                val totalFiles = (uiState as? GalleryUiState.Content)?.photos?.size
                                if (totalFiles != null) {
                                    Text(
                                        text = "(All files: $totalFiles)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                        },
                        modifier = Modifier.photokTopBarGlass(),
                        colors = TopAppBarDefaults.largeTopAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                        ),
                        windowInsets = WindowInsets.statusBars,
                        scrollBehavior = scrollBehavior,
                        actions = {
                            if (uiState is GalleryUiState.Content) {
                                val sort = (uiState as GalleryUiState.Content).sort

                                var showSortMenu by remember { mutableStateOf(false) }

                                val photos = (uiState as GalleryUiState.Content).photos
                                val imageCount = photos.count { it.type.mimeType.startsWith("image/") }
                                val videoCount = photos.count { it.type.isVideo }
                                var showMediaFilterMenu by remember { mutableStateOf(false) }

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box {
                                        GlassCircleButton(onClick = { showMediaFilterMenu = true }, highlighted = mediaFilter != GalleryMediaFilter.ALL) {
                                            Icon(painter = painterResource(when (mediaFilter) {
                                                GalleryMediaFilter.ALL -> R.drawable.ic_gallery_filter_flower
                                                GalleryMediaFilter.IMAGES -> R.drawable.ic_image
                                                GalleryMediaFilter.VIDEOS -> R.drawable.ic_videocam_filled
                                            }), contentDescription = "Filter media")
                                        }
                                        RoundedDropdownMenu(
                                            expanded = showMediaFilterMenu,
                                            onDismissRequest = { showMediaFilterMenu = false },
                                            modifier = Modifier.animateContentSize(animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)),
                                        ) {
                                            AnimatedVisibility(
                                                visible = showMediaFilterMenu,
                                                enter = fadeIn(tween(110)) + scaleIn(
                                                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
                                                    initialScale = 0.82f,
                                                ),
                                                exit = fadeOut(tween(90)) + scaleOut(
                                                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                                                    targetScale = 0.94f,
                                                ),
                                            ) {
                                                Column {
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(painterResource(R.drawable.ic_gallery_filter_flower), null) },
                                                        text = { Text("All files (" + photos.size + ")", fontWeight = if (mediaFilter == GalleryMediaFilter.ALL) FontWeight.SemiBold else FontWeight.Normal) },
                                                        trailingIcon = { if (mediaFilter == GalleryMediaFilter.ALL) Icon(painterResource(R.drawable.ic_check), null) },
                                                        onClick = { mediaFilter = GalleryMediaFilter.ALL; showMediaFilterMenu = false },
                                                    )
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(painterResource(R.drawable.ic_image), null) },
                                                        text = { Text("Images (" + imageCount + ")", fontWeight = if (mediaFilter == GalleryMediaFilter.IMAGES) FontWeight.SemiBold else FontWeight.Normal) },
                                                        trailingIcon = { if (mediaFilter == GalleryMediaFilter.IMAGES) Icon(painterResource(R.drawable.ic_check), null) },
                                                        onClick = { mediaFilter = GalleryMediaFilter.IMAGES; showMediaFilterMenu = false },
                                                    )
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(painterResource(R.drawable.ic_videocam_filled), null) },
                                                        text = { Text("Videos (" + videoCount + ")", fontWeight = if (mediaFilter == GalleryMediaFilter.VIDEOS) FontWeight.SemiBold else FontWeight.Normal) },
                                                        trailingIcon = { if (mediaFilter == GalleryMediaFilter.VIDEOS) Icon(painterResource(R.drawable.ic_check), null) },
                                                        onClick = { mediaFilter = GalleryMediaFilter.VIDEOS; showMediaFilterMenu = false },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    GlassCircleButton(onClick = { showSortMenu = true }, highlighted = sort != SortConfig.Gallery.default) {
                                        Icon(painter = painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.sorting_sort))
                                    }
                                    SelectionModePill(multiSelectionState)
                                }

                                SortingMenu(
                                    config = SortConfig.Gallery,
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    sort = sort,
                                    onSortChanged = { sort ->
                                        viewModel.handleUiEvent(GalleryUiEvent.SortChanged(sort))
                                    }
                                )
                            }
                        }
                    )
                }
            }
        },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { contentPadding ->
        val modifier = Modifier.padding(top = contentPadding.calculateTopPadding())
        val mainMenuPadding = LocalMainMenuPadding.current

        when (uiState) {
            is GalleryUiState.Empty -> FirstLaunchStaggeredItem(
                index = 1,
                enabled = true,
                modifier = modifier.padding(mainMenuPadding),
            ) {
                GalleryPlaceholder(
                    handleUiEvent = { viewModel.handleUiEvent(it) },
                    modifier = Modifier,
                )
            }

            is GalleryUiState.Content -> {
                val contentUiState = uiState as GalleryUiState.Content

                MultiSelectionBackHandler(multiSelectionState)

                GalleryContent(
                    uiState = contentUiState,
                    handleUiEvent = { viewModel.handleUiEvent(it) },
                    multiSelectionState = multiSelectionState,
                    modifier = modifier,
                    contentPadding = mainMenuPadding,
                    gridState = gridState,
                    animateInitialItems = true,
                    mediaFilter = mediaFilter,
                )

                AlbumPickerDialog(
                    visible = contentUiState.showAlbumSelectionDialog,
                    selectedItemIds = multiSelectionState.selectedItems.toList(),
                    onAlbumSelected = { multiSelectionState.cancelSelection() },
                    onDismissRequest = { viewModel.handleUiEvent(GalleryUiEvent.CancelAlbumSelection) }
                )
            }
        }

    }

    StartupSheets()
}
