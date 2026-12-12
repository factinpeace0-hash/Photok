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

package dev.leonlatsch.photok.gallery.albums.ui

import dev.leonlatsch.photok.gallery.albums.domain.DisplayMode
import dev.leonlatsch.photok.gallery.albums.domain.model.Album
import dev.leonlatsch.photok.gallery.albums.domain.model.SpecialAlbums
import dev.leonlatsch.photok.gallery.albums.toUi
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumsUiState
import javax.inject.Inject

class AlbumUiStateFactory @Inject constructor() {
    fun create(
        albums: List<Album>,
        showCreateDialog: Boolean,
        displayMode: DisplayMode,
        albumOrder: List<String> = emptyList(),
        otherAlbumIds: Set<String> = emptySet(),
    ): AlbumsUiState {
        if (albums.isEmpty()) {
            return AlbumsUiState.Empty(showCreateDialog)
        }

        val orderIndex = albumOrder
            .distinct()
            .withIndex()
            .associate { (index, uuid) -> uuid to index }

        val favourite = albums.filter { it.uuid == SpecialAlbums.FAVOURITES_UUID }
        val regular = albums
            .filterNot { it.uuid == SpecialAlbums.FAVOURITES_UUID }
            .sortedWith(
                compareBy<Album> { orderIndex[it.uuid] ?: Int.MAX_VALUE }
                    .thenByDescending { it.modifiedAt }
            )

        val others = regular.filter { it.uuid in otherAlbumIds }
        val visible = regular.filterNot { it.uuid in otherAlbumIds }
        val favouriteItems = favourite.map { it.toUi() }
        val visibleItems = visible.map { it.toUi() }
        val otherItems = others.map { it.toUi() }

        return AlbumsUiState.Content(
            featuredAlbums = (favouriteItems + visibleItems.take(5)),
            moreAlbums = visibleItems.drop(5),
            othersAlbums = otherItems,
            allRegularAlbums = regular.map { it.toUi() },
            othersPreviewCovers = otherItems.mapNotNull { it.albumCover }.take(4),
            showCreateDialog = showCreateDialog,
            displayMode = displayMode,
        )
    }
}
