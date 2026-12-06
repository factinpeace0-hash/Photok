/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package dev.leonlatsch.photok.gallery.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.app.Application
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.gallery.albums.domain.AlbumRepository
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.transcoding.data.AesCbcRandomAccessDataSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QuickPreviewUnhideProgress(
    val photoUuid: String,
    val progress: Float = 0f,
    val completed: Boolean = false,
    val failed: Boolean = false,
)

data class QuickPreviewDeleteProgress(
    val photoUuid: String,
    val deleting: Boolean = true,
    val completed: Boolean = false,
    val failed: Boolean = false,
)

@OptIn(UnstableApi::class)
@HiltViewModel
class PhotoQuickPreviewViewModel @Inject constructor(
    private val albumRepository: AlbumRepository,
    private val photoRepository: PhotoRepository,
    private val app: Application,
    private val sessionRepository: SessionRepository,
) : ViewModel() {

    private val mutableCurrentPhoto = MutableStateFlow<Photo?>(null)
    val currentPhoto = mutableCurrentPhoto.asStateFlow()
    private var requestedPhotoUuid: String? = null
    private var photoLoadJob: kotlinx.coroutines.Job? = null

    fun ensurePhotoAvailable(photoUuid: String) {
        if (mutableCurrentPhoto.value?.uuid == photoUuid || requestedPhotoUuid == photoUuid) return
        requestedPhotoUuid = photoUuid
        photoLoadJob?.cancel()
        mutableCurrentPhoto.value = null
        photoLoadJob = viewModelScope.launch {
            val loaded = runCatching { photoRepository.get(photoUuid) }.getOrNull()
            if (requestedPhotoUuid == photoUuid) {
                mutableCurrentPhoto.value = loaded
            }
        }
    }

    fun createMediaItem(photo: Photo): MediaItem {
        val uri = Uri.fromFile(app.getFileStreamPath(photo.internalFileName).canonicalFile)
        return MediaItem.Builder()
            .setMimeType(photo.type.mimeType)
            .setUri(uri)
            .build()
    }

    val mediaSourceFactory: MediaSource.Factory by lazy {
        val factory = DataSource.Factory {
            AesCbcRandomAccessDataSource(sessionRepository = sessionRepository)
        }
        ProgressiveMediaSource.Factory(factory)
    }

    val favoritePhotoIds = albumRepository.observeFavoritePhotoUUIDs()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val mutableUnhideProgress = MutableStateFlow<QuickPreviewUnhideProgress?>(null)
    val unhideProgress = mutableUnhideProgress.asStateFlow()

    private val mutableDeleteProgress = MutableStateFlow<QuickPreviewDeleteProgress?>(null)
    val deleteProgress = mutableDeleteProgress.asStateFlow()

    fun addToFavorites(photoUuid: String) {
        viewModelScope.launch {
            albumRepository.setFavorite(photoUuid, true)
        }
    }

    fun unhide(photo: Photo) {
        val current = mutableUnhideProgress.value
        if (current?.photoUuid == photo.uuid && !current.failed && !current.completed) return

        mutableUnhideProgress.value = QuickPreviewUnhideProgress(photo.uuid)
        viewModelScope.launch {
            val success = runCatching {
                photoRepository.unhidePhotoToGallery(photo) { progress ->
                    mutableUnhideProgress.value = QuickPreviewUnhideProgress(
                        photoUuid = photo.uuid,
                        progress = progress,
                    )
                }
            }.getOrDefault(false)

            mutableUnhideProgress.value = QuickPreviewUnhideProgress(
                photoUuid = photo.uuid,
                progress = if (success) 1f else mutableUnhideProgress.value?.progress ?: 0f,
                completed = success,
                failed = !success,
            )
        }
    }

    fun clearUnhideProgress(photoUuid: String) {
        if (mutableUnhideProgress.value?.photoUuid == photoUuid) {
            mutableUnhideProgress.value = null
        }
    }

    fun delete(photo: Photo) {
        val current = mutableDeleteProgress.value
        if (current?.photoUuid == photo.uuid && current.deleting) return

        mutableDeleteProgress.value = QuickPreviewDeleteProgress(photoUuid = photo.uuid)
        viewModelScope.launch {
            val success = try {
                photoRepository.safeDeletePhoto(photo)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Could not delete photo ${photo.uuid}")
                false
            }

            mutableDeleteProgress.value = QuickPreviewDeleteProgress(
                photoUuid = photo.uuid,
                deleting = false,
                completed = success,
                failed = !success,
            )
        }
    }

    fun clearDeleteProgress(photoUuid: String) {
        if (mutableDeleteProgress.value?.photoUuid == photoUuid) {
            mutableDeleteProgress.value = null
        }
    }
}
