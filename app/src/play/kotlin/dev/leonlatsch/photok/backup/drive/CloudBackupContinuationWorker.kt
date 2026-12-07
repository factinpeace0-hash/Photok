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

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import android.os.Build
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Continues a previously-authorized Drive upload after the UI process is stopped.
 *
 * Only the archive and Google resumable-session metadata are persisted. A fresh OAuth
 * token is acquired for this run and is never placed in WorkManager input/output data.
 * If Google needs interactive consent, the worker leaves the checkpoint intact and stops;
 * the user can reopen Photok and resume through the normal authorization UI.
 */
class CloudBackupContinuationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo()

    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(
            applicationContext,
            Dependencies::class.java,
        )
        val pendingCheckpoint = dependencies.checkpointStore().read()
            ?: return Result.success()

        // The UI owns the first transfer attempt. If it is still active in this process,
        // leave the unique work queued for a later retry instead of racing its upload.
        if (dependencies.coordinator().progress.value.stage in setOf(
                CloudBackupProgress.Stage.Preparing,
                CloudBackupProgress.Stage.Uploading,
            )
        ) return Result.retry()

        setForeground(createForegroundInfo())
        return try {
            val token = dependencies.authorization().authorizeInBackground(applicationContext)
            val email = dependencies.authorization().getAccountEmail(token)
            if (!pendingCheckpoint.accountEmail.isNullOrBlank() &&
                !pendingCheckpoint.accountEmail.equals(email, ignoreCase = true)
            ) return Result.failure()
            if (dependencies.checkpointStore().read() == null) return Result.success()
            dependencies.coordinator().resume(token, email)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AuthorizationNeedsUserActionException) {
            Result.failure()
        } catch (_: IOException) {
            if (dependencies.checkpointStore().read() == null) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun createForegroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Cloud backup",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Photok cloud backup")
            .setContentText("Securely uploading your backup to Google Drive")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val NOTIFICATION_CHANNEL_ID = "photok_cloud_backup"
        const val NOTIFICATION_ID = 7314
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun coordinator(): CloudBackupCoordinator
        fun authorization(): GoogleDriveAuthorization
        fun checkpointStore(): DriveBackupCheckpointStore
    }
}
