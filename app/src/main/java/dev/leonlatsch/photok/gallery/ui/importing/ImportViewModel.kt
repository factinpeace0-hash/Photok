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

package dev.leonlatsch.photok.gallery.ui.importing

import android.app.Activity
import android.app.Application
import android.net.Uri
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.gallery.albums.domain.AlbumRepository
import dev.leonlatsch.photok.gallery.albums.domain.model.SpecialAlbums
import dev.leonlatsch.photok.model.repositories.ImportSource
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import dev.leonlatsch.photok.review.InAppReview
import dev.leonlatsch.photok.review.ReviewTrigger
import dev.leonlatsch.photok.uicomponnets.base.processdialogs.BaseProcessViewModel
import dev.leonlatsch.photok.uicomponnets.base.processdialogs.ProcessState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import javax.inject.Inject

data class ImportProgressUiState(
    val currentUri: Uri? = null,
    val importedCount: Int = 0,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val failuresCount: Int = 0,
    val isRunning: Boolean = false,
    val isCompleted: Boolean = false,
    val isAborted: Boolean = false,
    val isMinimized: Boolean = false,
) {
    val progress: Float
        get() = if (totalCount == 0) 0f else (processedCount.toFloat() / totalCount).coerceIn(0f, 1f)
}

/**
 * View model to handle importing photos.
 *
 * @since 1.0.0
 * @author Leon Latsch
 */
@HiltViewModel
class ImportViewModel @Inject constructor(
    app: Application,
    private val photoRepository: PhotoRepository,
    private val albumRepository: AlbumRepository,
    private val inAppReview: InAppReview,
) : BaseProcessViewModel<Uri>(app) {

    private val mutableImportProgress = MutableStateFlow(ImportProgressUiState())
    val importProgress = mutableImportProgress.asStateFlow()

    var albumUUID: String? = null
    var importSource = ImportSource.InApp

    fun startImport(uris: List<Uri>, albumUUID: String? = null, importSource: ImportSource = ImportSource.InApp) {
        if (uris.isEmpty() || mutableImportProgress.value.isRunning) return

        this.albumUUID = albumUUID
        this.importSource = importSource
        pendingSourceDeletes.clear()
        sourceDeleteCompletion = null
        items = uris.reversed()
        current = 0
        elementsToProcess = items.size
        failuresOccurred = false
        processState = ProcessState.INITIALIZE
        mutableImportProgress.value = ImportProgressUiState(
            totalCount = uris.size,
            isRunning = true,
        )
        runProcessing()
    }

    fun minimizeProgress() {
        mutableImportProgress.update { it.copy(isMinimized = true) }
    }

    fun restoreProgress() {
        mutableImportProgress.update { it.copy(isMinimized = false) }
    }

    fun clearImportProgress() {
        if (!mutableImportProgress.value.isRunning) {
            mutableImportProgress.value = ImportProgressUiState()
        }
    }

    fun requestImportReview(activity: Activity) {
        if (!activity.isFinishing && !activity.isDestroyed) {
            inAppReview.requestInAppReview(activity, ReviewTrigger.Import)
        }
    }

    override suspend fun preProcess() {
        super.preProcess()
        mutableImportProgress.update { it.copy(isRunning = true) }
    }

    private val _reviewTrigger = Channel<Unit>(Channel.CONFLATED)
    val reviewTrigger = _reviewTrigger.receiveAsFlow()

    private val pendingSourceDeletes = LinkedHashSet<Uri>()
    private val _sourceDeleteRequests = Channel<List<Uri>>(Channel.UNLIMITED)
    val sourceDeleteRequests = _sourceDeleteRequests.receiveAsFlow()
    private var sourceDeleteCompletion: CompletableDeferred<Boolean>? = null

    fun completeSourceDelete(success: Boolean) {
        sourceDeleteCompletion?.complete(success)
    }

    override suspend fun processItem(item: Uri) {
        mutableImportProgress.update { it.copy(currentUri = item) }
        var imported = false
        var failed = false
        try {
            // Source metadata is optional. A provider that refuses folder metadata must
            // not prevent the actual media stream from being imported.
            val sourceAlbumName = runCatching {
                photoRepository.getImportSourceAlbumName(item)
                    ?.trim()
                    ?.takeIf(String::isNotBlank)
            }.onFailure { Timber.w(it, "Could not resolve source album for $item") }.getOrNull()

            val photoUUID = photoRepository.safeImportPhoto(
                sourceUri = item,
                importSource = importSource,
                onSourceDeleteScheduled = { sourceUri ->
                    pendingSourceDeletes += sourceUri
                },
            )
            if (photoUUID.isEmpty()) {
                failuresOccurred = true
                failed = true
                return
            }

            // The encrypted media and database row are committed at this point.
            // Album organization is best-effort and must not report import failure.
            imported = true
            runCatching {
                sourceAlbumName?.let { sourceName ->
                    val sourceAlbum = albumRepository.getOrCreateAlbumByName(sourceName)
                    albumRepository.linkAsSource(listOf(photoUUID), sourceAlbum.uuid)
                }

                albumUUID
                    ?.takeUnless { it == SpecialAlbums.FAVOURITES_UUID }
                    ?.let { albumRepository.link(listOf(photoUUID), it) }
            }.onFailure { Timber.e(it, "Media imported but album organization failed for $item") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failuresOccurred = true
            failed = true
            Timber.e(error, "Could not import media from $item")
        } finally {
            mutableImportProgress.update { progress ->
                progress.copy(
                    processedCount = (progress.processedCount + 1).coerceAtMost(progress.totalCount),
                    importedCount = (progress.importedCount + if (imported) 1 else 0).coerceAtMost(progress.totalCount),
                    failuresCount = (progress.failuresCount + if (failed) 1 else 0).coerceAtMost(progress.totalCount),
                )
            }
        }
    }

    override suspend fun postProcess() {
        // Wait for the platform delete request before closing the process dialog. The source
        // media is only queued after its encrypted vault copy and database row were committed.
        val sourceUris = pendingSourceDeletes.toList()
        if (sourceUris.isNotEmpty()) {
            val completion = CompletableDeferred<Boolean>()
            sourceDeleteCompletion = completion
            val queued = _sourceDeleteRequests.trySend(sourceUris.distinct())
            val deletionSucceeded = queued.isSuccess && completion.await()
            sourceDeleteCompletion = null
            if (!deletionSucceeded) {
                failuresOccurred = true
                Timber.w("Imported media remains in the original gallery because source deletion was not approved or failed.")
            }
            pendingSourceDeletes.clear()
        }

        super.postProcess()
        mutableImportProgress.update {
            it.copy(
                isRunning = false,
                isCompleted = processState == ProcessState.FINISHED,
                isAborted = processState == ProcessState.ABORTED,
            )
        }
        if (!failuresOccurred && photoRepository.countAll() >= REVIEW_PHOTO_THRESHOLD) {
            _reviewTrigger.trySend(Unit)
        }
    }

    companion object {
        private const val REVIEW_PHOTO_THRESHOLD = 100
    }
}