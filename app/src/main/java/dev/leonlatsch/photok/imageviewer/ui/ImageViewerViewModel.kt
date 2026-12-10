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

package dev.leonlatsch.photok.imageviewer.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.gallery.albums.domain.AlbumRepository
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import dev.leonlatsch.photok.settings.data.Config
import dev.leonlatsch.photok.sort.domain.SortConfig
import dev.leonlatsch.photok.sort.domain.SortRepository
import dev.leonlatsch.photok.transcoding.data.AesCbcRandomAccessDataSource
import dev.leonlatsch.photok.uicomponnets.bindings.ObservableViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ImageViewerUiEvent {
    data class ConfirmDelete(val item: ImageViewerItem) : ImageViewerUiEvent
    data class ConfirmExport(
        val item: ImageViewerItem,
        val target: Uri,
    ) : ImageViewerUiEvent
    data class SetPinned(
        val photoUuid: String,
        val pinned: Boolean,
    ) : ImageViewerUiEvent
    data class SetFavorite(val photoUuid: String, val favorite: Boolean) : ImageViewerUiEvent
    data class UpdateLoopVideos(val newValue: Boolean) : ImageViewerUiEvent
    data class UpdateVideoPlaybackSpeed(val newValue: Float) : ImageViewerUiEvent
    data class UpdateShowControls(val newValue: Boolean) : ImageViewerUiEvent
    data object ToggleShowControls : ImageViewerUiEvent
    data object ToggleMuteVideoPlayer : ImageViewerUiEvent
    data class UpdateCurrentDialog(val newValue: ImageViewerUiState.Dialog?) : ImageViewerUiEvent
    data object ClearDeleteMessage : ImageViewerUiEvent
}

data class ImageViewerUiState(
    val items: List<ImageViewerItem> = emptyList(),
    val albumUuid: String? = null,
    val pinnedPhotoIds: Set<String> = emptySet(),
    val favoritePhotoIds: Set<String> = emptySet(),
    val loopVideos: Boolean = false,
    val muteVideoPlayer: Boolean = false,
    val videoPlaybackSpeed: Float = 1f,
    val inputs: Inputs = Inputs(),
    val deleteMessage: String? = null,
) {
    data class Inputs(
        val showControls: Boolean = true,
        val currentDialog: Dialog? = null,
    )

    enum class Dialog {
        ConfirmDelete,
        ConfirmExport,
        MoreMenu,
        AlbumPicker,
        DetailsSheet
    }
}

const val ALBUM_UUID = "albumUuid"

@OptIn(UnstableApi::class)
@HiltViewModel(assistedFactory = ImageViewerViewModel.Factory::class)
class ImageViewerViewModel @AssistedInject constructor(
    @Assisted(ALBUM_UUID) private val albumUuid: String?,
    private val app: Application,
    private val photoRepository: PhotoRepository,
    private val albumRepository: AlbumRepository,
    private val sortRepository: SortRepository,
    private val config: Config,
    private val sessionRepository: SessionRepository,
) : ObservableViewModel(app) {

    private val inputs = MutableStateFlow(ImageViewerUiState.Inputs())
    private val deleteMessage = MutableStateFlow<String?>(null)
    private val selectedPhotoFallback = MutableStateFlow<Photo?>(null)

    private val itemsFlow: Flow<List<ImageViewerItem>> = createPhotosFlow()
        // Emit immediately so the selected-photo fallback can render before Room finishes
        // enumerating the entire gallery. The full list arrives in the background for paging.
        .onStart { emit(emptyList()) }
        .combine(selectedPhotoFallback) { photos, fallback ->
            val availablePhotos = if (fallback != null && photos.none { it.uuid == fallback.uuid }) {
                photos + fallback
            } else {
                photos
            }
            availablePhotos.map { photo ->
                if (photo.type.isVideo) {
                    ImageViewerItem.Video(
                        photo = photo,
                        mediaItem = createMediaItem(photo)
                    )
                } else {
                    ImageViewerItem.Image(photo)
                }
            }
        }

    val uiState = combine(
        itemsFlow,
        createPinnedPhotoIdsFlow().onStart { emit(emptySet()) },
        albumRepository.observeFavoritePhotoUUIDs().onStart { emit(emptySet()) },
        config.valuesFlow.onStart { emit(emptyMap<String, Any>()) },
        inputs.combine(deleteMessage) { currentInputs, message -> currentInputs to message },
    ) { items, pinnedPhotoIds, favoritePhotoIds, configValues, inputsAndMessage ->
        ImageViewerUiState(
            items = items,
            albumUuid = albumUuid,
            pinnedPhotoIds = pinnedPhotoIds,
            favoritePhotoIds = favoritePhotoIds,
            loopVideos = configValues.getOrDefault(Config.IMAGE_VIEWER_LOOP_VIDEO, false) as Boolean,
            muteVideoPlayer = configValues.getOrDefault(Config.IMAGE_VIEWER_MUTE_VIDEO_PLAYER, false) as Boolean,
            videoPlaybackSpeed = configValues.getOrDefault(Config.IMAGE_VIEWER_PLAYBACK_SPEED, 1f) as Float,
            inputs = inputsAndMessage.first,
            deleteMessage = inputsAndMessage.second,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImageViewerUiState())

    fun handleUiEvent(event: ImageViewerUiEvent) {
        when (event) {
            is ImageViewerUiEvent.ConfirmDelete -> viewModelScope.launch {
                deleteMessage.value = null
                val deleted = runCatching {
                    photoRepository.safeDeletePhoto(event.item.photo)
                }.getOrElse { error ->
                    timber.log.Timber.e(error, "Failed to delete media")
                    false
                }
                deleteMessage.value = if (deleted) "deleted" else "failed to delete"
            }

            is ImageViewerUiEvent.ConfirmExport -> viewModelScope.launch {
                photoRepository.exportPhoto(event.item.photo, event.target)
            }

            is ImageViewerUiEvent.SetPinned -> viewModelScope.launch {
                albumUuid ?: return@launch
                albumRepository.setPinned(
                    photoUUIDs = listOf(event.photoUuid),
                    albumUUID = albumUuid,
                    pinned = event.pinned,
                )
            }

            is ImageViewerUiEvent.SetFavorite -> viewModelScope.launch {
                albumRepository.setFavorite(event.photoUuid, event.favorite)
            }

            is ImageViewerUiEvent.UpdateLoopVideos -> viewModelScope.launch {
                config.imageViewerLoopVideos = event.newValue
            }

            is ImageViewerUiEvent.UpdateShowControls -> inputs.update {
                it.copy(showControls = event.newValue)
            }

            is ImageViewerUiEvent.ToggleShowControls -> inputs.update { old ->
                old.copy(showControls = !old.showControls)
            }

            is ImageViewerUiEvent.ToggleMuteVideoPlayer -> viewModelScope.launch {
                config.imageViewerMuteVideoPlayer = !uiState.value.muteVideoPlayer
            }

            is ImageViewerUiEvent.UpdateCurrentDialog -> inputs.update {
                it.copy(currentDialog = event.newValue)
            }

            ImageViewerUiEvent.ClearDeleteMessage -> deleteMessage.value = null

            is ImageViewerUiEvent.UpdateVideoPlaybackSpeed -> viewModelScope.launch {
                config.imageViewerPlaybackSpeed = event.newValue
            }
        }
    }

    fun ensurePhotoAvailable(photoUuid: String) {
        if (uiState.value.items.any { it.photo.uuid == photoUuid }) return

        viewModelScope.launch {
            if (uiState.value.items.any { it.photo.uuid == photoUuid }) return@launch
            val photo = runCatching { photoRepository.get(photoUuid) }.getOrNull() ?: return@launch
            if (uiState.value.items.none { it.photo.uuid == photoUuid }) {
                selectedPhotoFallback.value = photo
            }
        }
    }

    private fun createMediaItem(photo: Photo): MediaItem {
        val uri = Uri.fromFile(app.getFileStreamPath(photo.internalFileName).canonicalFile)

        return MediaItem.Builder()
            .setMimeType(photo.type.mimeType)
            .setUri(uri)
            .build()
    }

    val mediaSourceFactory: MediaSource.Factory by lazy {
        val factory = DataSource.Factory {
            AesCbcRandomAccessDataSource(
                sessionRepository = sessionRepository,
            )
        }

        ProgressiveMediaSource.Factory(factory)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun createPhotosFlow(): Flow<List<Photo>> =
        sortRepository.observeSortFor(
            albumUuid = albumUuid,
            default = SortConfig.defaultFor(albumUuid),
        ).flatMapLatest { sort ->
            if (albumUuid == null) {
                photoRepository.observeAll(sort)
            } else {
                albumRepository.observeAlbumWithPhotos(
                    uuid = albumUuid,
                    sort = sort,
                ).map { it.files }
            }
        }

    private fun createPinnedPhotoIdsFlow(): Flow<Set<String>> =
        albumUuid?.let(albumRepository::observePinnedPhotoUUIDs) ?: flowOf(emptySet())

    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted(ALBUM_UUID) albumUuid: String?
        ): ImageViewerViewModel
    }
}