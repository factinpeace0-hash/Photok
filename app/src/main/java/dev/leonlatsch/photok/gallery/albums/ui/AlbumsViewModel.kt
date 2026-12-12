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

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.gallery.albums.domain.AlbumRepository
import dev.leonlatsch.photok.gallery.albums.domain.DisplayMode
import dev.leonlatsch.photok.gallery.albums.domain.model.SpecialAlbums
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumsUiState
import dev.leonlatsch.photok.gallery.albums.ui.navigation.AlbumsNavigationEvent
import dev.leonlatsch.photok.settings.data.Config
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import dev.leonlatsch.photok.gallery.albums.data.EmptyAlbumCleanupWorker

@HiltViewModel
class AlbumsViewModel @Inject constructor(
    app: Application,
    private val albumsRepositoryImpl: AlbumRepository,
    private val albumUiStateFactory: AlbumUiStateFactory,
    private val config: Config,
) : ViewModel() {

    private val showCreateDialog = MutableStateFlow(false)

    private companion object {
        const val EMPTY_ALBUM_RETENTION_MILLIS = 180L * 60L * 1000L
    }

    init {
        EmptyAlbumCleanupWorker.schedule(app)
        viewModelScope.launch {
            albumsRepositoryImpl.ensureFavoritesAlbum()
            albumsRepositoryImpl.deleteExpiredEmptyAlbums(
                System.currentTimeMillis() - EMPTY_ALBUM_RETENTION_MILLIS,
            )
        }
    }


    private val contentStateFlow = combine(
        albumsRepositoryImpl.observeAllAlbumsWithPhotos(),
        config.valuesFlow,
    ) { albums, configValues ->
        Triple(
            albums,
            DisplayMode.fromConfigValue(
                configValues[Config.GALLERY_ALBUMS_DISPLAY_MODE] as? String
            ),
            configValues,
        )
    }.map { (albums, displayMode, configValues) ->
        val albumOrder = (configValues[Config.GALLERY_ALBUM_ORDER] as? String)
            .orEmpty()
            .split('|')
            .filter(String::isNotBlank)
        val otherAlbumIds = (configValues[Config.GALLERY_OTHER_ALBUM_IDS] as? String)
            .orEmpty()
            .split('|')
            .filter(String::isNotBlank)
            .toSet()

        withContext(Dispatchers.Default) {
            albumUiStateFactory.create(
                albums = albums,
                showCreateDialog = false,
                displayMode = displayMode,
                albumOrder = albumOrder,
                otherAlbumIds = otherAlbumIds,
            )
        }
    }

    val uiState: StateFlow<AlbumsUiState> = combine(
        contentStateFlow,
        showCreateDialog,
    ) { contentState, showDialog ->
        when (contentState) {
            is AlbumsUiState.Empty -> contentState.copy(showCreateDialog = showDialog)
            is AlbumsUiState.Content -> contentState.copy(showCreateDialog = showDialog)
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, AlbumsUiState.Empty())

    private val navEventChannel = Channel<AlbumsNavigationEvent>(Channel.UNLIMITED)
    val navEvent = navEventChannel.receiveAsFlow()

    fun handleUiEvent(event: AlbumsUiEvent) {
        when (event) {
            AlbumsUiEvent.ShowCreateDialog -> showCreateDialog.value = true
            AlbumsUiEvent.HideCreateDialog -> showCreateDialog.value = false
            is AlbumsUiEvent.SetDisplayMode -> {
                config.galleryAlbumsDisplayMode = event.displayMode.configValue
            }
            is AlbumsUiEvent.OpenAlbum -> navEventChannel.trySend(
                AlbumsNavigationEvent.OpenAlbumDetail(event.uuid)
            )
            is AlbumsUiEvent.MoveAlbumsToOthers -> {
                val movableIds = event.albumIds
                    .filterNot { it == SpecialAlbums.FAVOURITES_UUID }
                val ids = config.galleryOtherAlbumIds
                    .split('|')
                    .filter(String::isNotBlank)
                    .toMutableSet()
                ids.addAll(movableIds)
                config.galleryOtherAlbumIds = ids.joinToString("|")
            }
            is AlbumsUiEvent.MoveAlbumsToMain -> {
                val selected = event.albumIds.toSet()
                config.galleryOtherAlbumIds = config.galleryOtherAlbumIds
                    .split('|')
                    .filter { it.isNotBlank() && it !in selected }
                    .distinct()
                    .joinToString("|")
            }
            is AlbumsUiEvent.ReorderAlbums -> {
                config.galleryAlbumOrder = event.albumIds.distinct().joinToString("|")
            }
        }
    }
}

