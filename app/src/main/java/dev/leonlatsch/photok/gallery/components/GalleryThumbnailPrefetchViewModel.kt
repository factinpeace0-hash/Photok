/*
 *   Copyright 2020-2026 Leon Latsch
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

package dev.leonlatsch.photok.gallery.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.model.io.CreatedThumbnail
import dev.leonlatsch.photok.model.io.ThumbnailGenerator
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Performs a small, cancellable look-ahead for encrypted gallery thumbnails.
 *
 * Visible items are still loaded by Coil at HIGH priority. This view model only warms the
 * persistent encrypted thumbnail cache for the next few items at LOW priority.
 */
@HiltViewModel
class GalleryThumbnailPrefetchViewModel @Inject constructor(
    private val thumbnailGenerator: ThumbnailGenerator,
) : ViewModel() {

    private var prefetchJob: Job? = null

    fun prefetch(photos: List<PhotoTile>) {
        prefetchJob?.cancel()
        if (photos.isEmpty()) return

        prefetchJob = viewModelScope.launch {
            for (photo in photos) {
                if (!isActive) break
                val result = thumbnailGenerator.createFromVault(photo.uuid, photo.type, lowPriority = true)
                // Prefetch only warms the encrypted thumbnail cache; unlike Coil's fetch path,
                // it has no drawable consumer to own a newly generated bitmap.
                (result.getOrNull() as? CreatedThumbnail.New)?.bitmap?.let { bitmap ->
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
        }
    }

    fun cancelPrefetch() {
        prefetchJob?.cancel()
        prefetchJob = null
    }

    override fun onCleared() {
        cancelPrefetch()
        super.onCleared()
    }
}
