/*
 * Copyright 2020–2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package dev.leonlatsch.photok.gallery.albums.data

import android.content.Context
import androidx.work.CoroutineWorker
import dagger.hilt.android.EntryPointAccessors
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ListenableWorker.Result
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.leonlatsch.photok.gallery.albums.domain.AlbumRepository
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EmptyAlbumCleanupDependencies {
    fun albumRepository(): AlbumRepository
}

class EmptyAlbumCleanupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val dependencies = EntryPointAccessors.fromApplication(
                applicationContext,
                EmptyAlbumCleanupDependencies::class.java,
            )
            val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
            dependencies.albumRepository().deleteExpiredEmptyAlbums(cutoff)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "Empty-album cleanup failed; WorkManager will retry")
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "moment_empty_album_cleanup"
        private const val RETENTION_MILLIS = 180L * 60L * 1000L

        fun schedule(context: Context) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            val oneTimeRequest = OneTimeWorkRequestBuilder<EmptyAlbumCleanupWorker>().build()
            workManager.enqueueUniqueWork(
                "${UNIQUE_WORK_NAME}_startup",
                ExistingWorkPolicy.KEEP,
                oneTimeRequest,
            )

            val request = PeriodicWorkRequestBuilder<EmptyAlbumCleanupWorker>(
                15,
                TimeUnit.MINUTES,
            )
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()

            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
