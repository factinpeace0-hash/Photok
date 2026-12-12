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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.gallery.albums.domain.DisplayMode
import dev.leonlatsch.photok.gallery.albums.ui.AlbumsUiEvent
import dev.leonlatsch.photok.gallery.components.AlbumsGrid
import dev.leonlatsch.photok.gallery.components.AlbumsList
import dev.leonlatsch.photok.gallery.components.MultiSelectionState

@Composable
fun AlbumsContent(
    content: AlbumsUiState.Content,
    handleUiEvent: (AlbumsUiEvent) -> Unit,
    multiSelectionState: MultiSelectionState? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    gridState: LazyGridState = rememberLazyGridState(),
    listState: LazyListState = rememberLazyListState(),
    animateInitialItems: Boolean = false,
    showingOthers: Boolean = false,
    onOpenOthers: () -> Unit = {},
) {
    val displayedAlbums = if (showingOthers) content.othersAlbums else content.featuredAlbums

    val onAlbumMove: (String, String) -> Unit = { sourceId, targetId ->
        val orderedIds = content.allRegularAlbums.map { it.id }.toMutableList()
        val sourceIndex = orderedIds.indexOf(sourceId)
        val targetIndex = orderedIds.indexOf(targetId)
        if (sourceIndex >= 0 && targetIndex >= 0 && sourceIndex != targetIndex) {
            val movedId = orderedIds.removeAt(sourceIndex)
            orderedIds.add(targetIndex, movedId)
            handleUiEvent(AlbumsUiEvent.ReorderAlbums(orderedIds))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (showingOthers && content.othersAlbums.isEmpty()) {
            Text(
                text = stringResource(R.string.gallery_albums_others_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            AlbumsGridOrList(
                albums = displayedAlbums,
                moreAlbums = if (showingOthers) emptyList() else content.moreAlbums,
                othersAlbums = content.othersAlbums,
                othersPreviewCovers = content.othersPreviewCovers,
                showOthersCollection = !showingOthers,
                onOpenOthers = onOpenOthers,
                onAlbumMove = onAlbumMove,
                onAlbumClicked = { handleUiEvent(AlbumsUiEvent.OpenAlbum(it)) },
                displayMode = content.displayMode,
                contentPadding = contentPadding,
                gridState = gridState,
                listState = listState,
                animateInitialItems = animateInitialItems,
                multiSelectionState = multiSelectionState,
            )
        }
    }
}

@Composable
fun AlbumsGridOrList(
    albums: List<AlbumItem>,
    onAlbumClicked: (String) -> Unit,
    displayMode: DisplayMode,
    contentPadding: PaddingValues = PaddingValues(),
    gridState: LazyGridState = rememberLazyGridState(),
    listState: LazyListState = rememberLazyListState(),
    animateInitialItems: Boolean = false,
    multiSelectionState: MultiSelectionState? = null,
    moreAlbums: List<AlbumItem> = emptyList(),
    othersAlbums: List<AlbumItem> = emptyList(),
    othersPreviewCovers: List<AlbumCover> = emptyList(),
    showOthersCollection: Boolean = true,
    onOpenOthers: () -> Unit = {},
    onAlbumMove: ((String, String) -> Unit)? = null,
) {
    Crossfade(displayMode) { mode ->
        when (mode) {
            DisplayMode.Grid -> {
                AlbumsGrid(
                    albums = albums,
                    moreAlbums = moreAlbums,
                    othersAlbums = othersAlbums,
                    othersPreviewCovers = othersPreviewCovers,
                    showOthersCollection = showOthersCollection,
                    onOpenOthers = onOpenOthers,
                    onAlbumMove = onAlbumMove,
                    onAlbumClicked = onAlbumClicked,
                    contentPadding = contentPadding,
                    gridState = gridState,
                    modifier = Modifier.fillMaxWidth(),
                    animateInitialItems = animateInitialItems,
                    multiSelectionState = multiSelectionState,
                )
            }

            DisplayMode.List -> {
                AlbumsList(
                    albums = albums,
                    moreAlbums = moreAlbums,
                    othersAlbums = othersAlbums,
                    othersPreviewCovers = othersPreviewCovers,
                    showOthersCollection = showOthersCollection,
                    onOpenOthers = onOpenOthers,
                    onAlbumMove = onAlbumMove,
                    onAlbumClicked = onAlbumClicked,
                    contentPadding = contentPadding,
                    listState = listState,
                    modifier = Modifier.fillMaxWidth(),
                    animateInitialItems = animateInitialItems,
                    multiSelectionState = multiSelectionState,
                )
            }
        }
    }
}
