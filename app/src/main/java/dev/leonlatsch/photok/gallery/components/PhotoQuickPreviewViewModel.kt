/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package dev.leonlatsch.photok.gallery.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.gallery.albums.domain.AlbumRepository
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class QuickPreviewUnhideProgress(
    val photoUuid: String,
    val progress: Float = 0f,
    val completed: Boolean = false,
    val failed: Boolean = false,
)

@HiltViewModel
class PhotoQuickPreviewViewModel @Inject constructor(
    private val albumRepository: AlbumRepository,
    private val photoRepository: PhotoRepository,
) : ViewModel() {

    val favoritePhotoIds = albumRepository.observeFavoritePhotoUUIDs()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val mutableUnhideProgress = MutableStateFlow<QuickPreviewUnhideProgress?>(null)
    val unhideProgress = mutableUnhideProgress.asStateFlow()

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
}
