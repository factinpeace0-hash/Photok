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
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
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

    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(
            applicationContext,
            Dependencies::class.java,
        )
        if (dependencies.checkpointStore().read() == null) return Result.success()

        return try {
            val token = dependencies.authorization().authorizeInBackground(applicationContext)
            val email = dependencies.authorization().getAccountEmail(token)
            dependencies.coordinator().resume(token, email)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AuthorizationNeedsUserActionException) {
            Result.failure()
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun coordinator(): CloudBackupCoordinator
        fun authorization(): GoogleDriveAuthorization
        fun checkpointStore(): DriveBackupCheckpointStore
    }
}
