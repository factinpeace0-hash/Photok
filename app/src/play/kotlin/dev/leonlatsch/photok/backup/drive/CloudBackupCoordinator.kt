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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import java.util.concurrent.TimeUnit
import java.io.IOException
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class CloudBackupProgress(
    val stage: Stage = Stage.Idle,
    val completedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val completedItems: Int = 0,
    val totalItems: Int = 0,
    val driveFileId: String? = null,
    val message: String? = null,
) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f
        else (completedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

    enum class Stage {
        Idle,
        Preparing,
        Uploading,
        Paused,
        Complete,
    }
}

/**
 * Coordinates archive creation, resumable Drive transfer and process-death recovery.
 *
 * The caller supplies a fresh short-lived OAuth access token for each start/resume action.
 * Only the upload session and archive location are persisted.
 */
@Singleton
class CloudBackupCoordinator @Inject constructor(
    private val archiveBuilder: CloudBackupArchiveBuilder,
    private val uploader: GoogleDriveResumableUploader,
    private val checkpointStore: DriveBackupCheckpointStore,
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private val mutableProgress = MutableStateFlow(CloudBackupProgress())
    val progress: StateFlow<CloudBackupProgress> = mutableProgress.asStateFlow()

    suspend fun start(
        accessToken: String,
        selectedPhotoUuids: Set<String>? = null,
        accountEmail: String? = null,
        existingDriveFileId: String? = null,
    ): GoogleDriveResumableUploader.Result {
        mutex.lock()
        try {
            require(checkpointStore.read() == null) {
                "Resume the unfinished backup before starting another one."
            }
            mutableProgress.value = CloudBackupProgress(stage = CloudBackupProgress.Stage.Preparing)

            var uncheckpointedArchive: java.io.File? = null
            try {
                val contentFingerprint = archiveBuilder.contentFingerprint(selectedPhotoUuids)
                val existingBackup = uploader.findExistingBackup(accessToken)
                if (existingBackup?.contentFingerprint == contentFingerprint &&
                    existingBackup.totalBytes > 0L &&
                    !existingBackup.md5Checksum.isNullOrBlank()
                ) {
                    val unchanged = GoogleDriveResumableUploader.Result(
                        driveFileId = existingBackup.driveFileId,
                        uploadedBytes = 0L,
                        totalBytes = existingBackup.totalBytes,
                        md5Checksum = existingBackup.md5Checksum,
                    )
                    mutableProgress.value = CloudBackupProgress(
                        stage = CloudBackupProgress.Stage.Complete,
                        completedBytes = existingBackup.totalBytes,
                        totalBytes = existingBackup.totalBytes,
                        driveFileId = existingBackup.driveFileId,
                        message = "No changes since your last backup. Google Drive is already up to date.",
                    )
                    return unchanged
                }

                var previousMediaFingerprints: Map<String, String> = emptyMap()
                var baseBackupId: String? = null
                var backupGeneration = 0
                val previousSnapshot = existingBackup?.let {
                    File(context.filesDir, "drive-backups/previous-snapshot.zip")
                }
                if (previousSnapshot != null) {
                    try {
                        uploader.downloadBackupSnapshot(accessToken, existingBackup.driveFileId, previousSnapshot)
                        val previousHeader = archiveBuilder.readSnapshotHeader(previousSnapshot)
                        val previousIndex = archiveBuilder.readMediaIndex(previousSnapshot)
                        if (previousIndex.isNotEmpty() && previousHeader.backupGeneration < MAX_DELTA_GENERATION) {
                            previousMediaFingerprints = previousIndex
                            baseBackupId = existingBackup.driveFileId
                            backupGeneration = previousHeader.backupGeneration + 1
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // A missing/legacy/unreadable baseline is safe to replace with a new full snapshot.
                        previousMediaFingerprints = emptyMap()
                        baseBackupId = null
                        backupGeneration = 0
                    } finally {
                        previousSnapshot.delete()
                    }
                }

                val archive = archiveBuilder.build(
                    selectedPhotoUuids = selectedPhotoUuids,
                    previousMediaFingerprints = previousMediaFingerprints,
                    baseBackupId = baseBackupId,
                    backupGeneration = backupGeneration,
                ) { completed, total ->
                    mutableProgress.value = mutableProgress.value.copy(
                        stage = CloudBackupProgress.Stage.Preparing,
                        completedItems = completed,
                        totalItems = total,
                    )
                }
                uncheckpointedArchive = archive
                // Every delta is an immutable Drive file. Updating the previous file would
                // destroy the ancestor needed to reconstruct unchanged media during restore.
                val session = uploader.createSession(
                    archive = archive,
                    accessToken = accessToken,
                    existingDriveFileId = null,
                    contentFingerprint = contentFingerprint,
                )
                checkpointStore.save(
                    DriveBackupCheckpointStore.Checkpoint(
                        archivePath = archive.absolutePath,
                        sessionUri = session.uri,
                        totalBytes = session.totalBytes,
                        driveFileId = session.driveFileId,
                        accountEmail = accountEmail,
                        contentFingerprint = contentFingerprint,
                    ),
                )
                scheduleBackgroundContinuation()
                return transfer(session, archive, accessToken)
            } catch (cancelled: CancellationException) {
                if (checkpointStore.read() == null) uncheckpointedArchive?.delete()
                mutableProgress.value = mutableProgress.value.copy(
                    stage = CloudBackupProgress.Stage.Paused,
                    message = "Backup paused. You can resume it later.",
                )
                throw cancelled
            } catch (error: Exception) {
                if (checkpointStore.read() == null) uncheckpointedArchive?.delete()
                mutableProgress.value = mutableProgress.value.copy(
                    stage = CloudBackupProgress.Stage.Paused,
                    message = error.message ?: "Backup paused. Your progress is saved.",
                )
                throw error
            }
        } finally {
            mutex.unlock()
        }
    }

    suspend fun resume(
        accessToken: String,
        accountEmail: String? = null,
    ): GoogleDriveResumableUploader.Result {
        mutex.lock()
        try {
            val checkpoint = checkpointStore.read()
                ?: throw IOException("There is no recoverable backup on this device.")
            if (!checkpoint.accountEmail.isNullOrBlank() &&
                !checkpoint.accountEmail.equals(accountEmail, ignoreCase = true)
            ) {
                throw IOException("Select the same Google account used to start this backup.")
            }
            mutableProgress.value = CloudBackupProgress(
                stage = CloudBackupProgress.Stage.Uploading,
                totalBytes = checkpoint.totalBytes,
                driveFileId = checkpoint.driveFileId,
            )

            try {
                var session = GoogleDriveResumableUploader.Session(
                    uri = checkpoint.sessionUri,
                    driveFileId = checkpoint.driveFileId,
                    totalBytes = checkpoint.totalBytes,
                )
                try {
                    uploader.queryStatus(session, accessToken)
                } catch (_: UploadSessionExpiredException) {
                    // A newly-created resumable snapshot has no Drive file ID until
                    // completion. Never guess the latest file here: it is the immutable
                    // ancestor of this delta and must not be overwritten.
                    session = uploader.createSession(
                        checkpoint.archive,
                        accessToken,
                        checkpoint.driveFileId,
                        checkpoint.contentFingerprint,
                    )
                    checkpointStore.save(
                        checkpoint.copy(
                            sessionUri = session.uri,
                            driveFileId = session.driveFileId,
                        ),
                    )
                }
                scheduleBackgroundContinuation()
                return transfer(session, checkpoint.archive, accessToken)
            } catch (cancelled: CancellationException) {
                mutableProgress.value = mutableProgress.value.copy(
                    stage = CloudBackupProgress.Stage.Paused,
                    message = "Backup paused. You can resume it later.",
                )
                throw cancelled
            } catch (error: Exception) {
                mutableProgress.value = mutableProgress.value.copy(
                    stage = CloudBackupProgress.Stage.Paused,
                    message = error.message ?: "Backup paused. Your progress is saved.",
                )
                throw error
            }
        } finally {
            mutex.unlock()
        }
    }

    fun clearCompletedState() {
        if (mutableProgress.value.stage == CloudBackupProgress.Stage.Complete) {
            mutableProgress.value = CloudBackupProgress()
        }
    }


    private fun scheduleBackgroundContinuation() {
        val request = OneTimeWorkRequestBuilder<CloudBackupContinuationWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInitialDelay(BACKGROUND_CONTINUATION_DELAY_SECONDS, TimeUnit.SECONDS)
            .setBackoffCriteria(
                BackoffPolicy.LINEAR,
                BACKGROUND_RETRY_DELAY_SECONDS,
                TimeUnit.SECONDS,
            )
            .addTag(BACKGROUND_CONTINUATION_TAG)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            BACKGROUND_CONTINUATION_WORK,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        private const val BACKGROUND_CONTINUATION_WORK = "photok-drive-backup-continuation"
        private const val BACKGROUND_CONTINUATION_TAG = "photok-drive-backup"
        private const val BACKGROUND_CONTINUATION_DELAY_SECONDS = 20L
        private const val MAX_DELTA_GENERATION = 19
        private const val BACKGROUND_RETRY_DELAY_SECONDS = 30L
    }

    private suspend fun transfer(
        session: GoogleDriveResumableUploader.Session,
        archive: java.io.File,
        accessToken: String,
    ): GoogleDriveResumableUploader.Result {
        mutableProgress.value = mutableProgress.value.copy(
            stage = CloudBackupProgress.Stage.Uploading,
            totalBytes = session.totalBytes,
            driveFileId = session.driveFileId,
            message = null,
        )
        val result = uploader.upload(archive, session, accessToken) { completed, total ->
            mutableProgress.value = mutableProgress.value.copy(
                stage = CloudBackupProgress.Stage.Uploading,
                completedBytes = completed,
                totalBytes = total,
            )
        }
        checkpointStore.clear(deleteArchive = true)
        mutableProgress.value = CloudBackupProgress(
            stage = CloudBackupProgress.Stage.Complete,
            completedBytes = result.totalBytes,
            totalBytes = result.totalBytes,
            driveFileId = result.driveFileId,
            message = "Backup complete. Google Drive confirmed the uploaded file.",
        )
        return result
    }
}
