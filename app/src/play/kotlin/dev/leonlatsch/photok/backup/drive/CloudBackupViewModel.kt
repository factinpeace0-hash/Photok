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

package dev.leonlatsch.photok.backup.drive

import android.app.Application
import java.io.File
import java.io.IOException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class CloudBackupViewModel @Inject constructor(
    private val app: Application,
    private val photoRepository: PhotoRepository,
    private val archiveBuilder: CloudBackupArchiveBuilder,
    private val coordinator: CloudBackupCoordinator,
    private val uploader: GoogleDriveResumableUploader,
    private val checkpointStore: DriveBackupCheckpointStore,
    private val authorization: GoogleDriveAuthorization,
) : ViewModel() {
    private val mutablePhotos = MutableStateFlow<List<Photo>>(emptyList())
    val photos: StateFlow<List<Photo>> = mutablePhotos.asStateFlow()

    private val mutableHasRecoverableBackup = MutableStateFlow(checkpointStore.read() != null)
    val hasRecoverableBackup: StateFlow<Boolean> = mutableHasRecoverableBackup.asStateFlow()
    private val mutableAccountEmail = MutableStateFlow(checkpointStore.read()?.accountEmail)
    val accountEmail: StateFlow<String?> = mutableAccountEmail.asStateFlow()
    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()
    private val mutableDownloadedBackup = MutableStateFlow<File?>(null)
    val downloadedBackup: StateFlow<File?> = mutableDownloadedBackup.asStateFlow()
    private val mutableIsDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = mutableIsDownloading.asStateFlow()
    val progress: StateFlow<CloudBackupProgress> = coordinator.progress

    init {
        viewModelScope.launch {
            mutablePhotos.value = photoRepository.findAllPhotosByImportDateDesc()
        }
        viewModelScope.launch {
            coordinator.progress.collect { current ->
                if (current.stage == CloudBackupProgress.Stage.Complete) {
                    mutableHasRecoverableBackup.value = checkpointStore.read() != null
                }
            }
        }
    }

    fun start(accessToken: String, selectedPhotoUuids: Set<String>?) {
        viewModelScope.launch {
            mutableError.value = null
            try {
                val accountEmail = authorization.getAccountEmail(accessToken)
                mutableAccountEmail.value = accountEmail
                coordinator.start(accessToken, selectedPhotoUuids, accountEmail)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableError.value = error.localizedMessage ?: "Cloud backup could not start."
                Timber.w(error, "Cloud backup paused")
            } finally {
                mutableHasRecoverableBackup.value = checkpointStore.read() != null
            }
        }
    }

    fun resume(accessToken: String) {
        viewModelScope.launch {
            mutableError.value = null
            try {
                val accountEmail = authorization.getAccountEmail(accessToken)
                mutableAccountEmail.value = accountEmail
                coordinator.resume(accessToken, accountEmail)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableError.value = error.localizedMessage ?: "Cloud backup could not resume."
                Timber.w(error, "Cloud backup could not resume")
            } finally {
                mutableHasRecoverableBackup.value = checkpointStore.read() != null
            }
        }
    }

    suspend fun createLocalBackup(): File {
        val directory = File(app.cacheDir, "local-backups")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not prepare encrypted backup storage.")
        }
        val destination = File(
            directory,
            "Moment_Encrypted_Backup_${System.currentTimeMillis()}.zip",
        )
        return archiveBuilder.build(destinationFile = destination)
    }

    fun downloadLatestBackup(accessToken: String) {
        if (mutableIsDownloading.value) return
        viewModelScope.launch {
            mutableError.value = null
            mutableIsDownloading.value = true
            mutableDownloadedBackup.value = null
            try {
                val destination = File(app.cacheDir, "recovery/photok_cloud_restore.zip")
                mutableDownloadedBackup.value = uploader.downloadLatestBackup(accessToken, destination)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableError.value = error.localizedMessage ?: "Google Drive backup could not be downloaded."
                Timber.w(error, "Cloud backup download failed")
            } finally {
                mutableIsDownloading.value = false
            }
        }
    }

    fun clearDownloadedBackup() {
        mutableDownloadedBackup.value = null
    }

    fun clearError() {
        mutableError.value = null
    }

    fun setConnectedAccountEmail(email: String) {
        mutableAccountEmail.value = email
    }

    fun clearCompletedState() {
        coordinator.clearCompletedState()
        mutableHasRecoverableBackup.value = checkpointStore.read() != null
    }
}
