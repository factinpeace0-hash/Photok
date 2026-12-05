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

package dev.leonlatsch.photok.transcoding.data

import android.app.ActivityManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class EncryptedImageLoadMetrics(
    val active: Int,
    val maxConcurrent: Int,
    val peakActive: Int,
    val completed: Long,
    val failed: Long,
    val cancelled: Long,
)

/**
 * Bounds simultaneous encrypted image fetch/decode work according to the device memory class.
 *
 * Coil still owns request scheduling and request priority. This coordinator is the final resource
 * guard around vault-backed fetches, preventing a burst of gallery/viewer requests from creating
 * an unbounded number of concurrent decrypt/decode operations.
 */
@Singleton
class EncryptedImageLoadCoordinator @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val maxConcurrent = run {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (activityManager.isLowRamDevice || activityManager.memoryClass <= 192) 2 else 4
    }
    private val permits = Semaphore(maxConcurrent)
    // Keep one global slot available for foreground work when low-priority prefetch is busy.
    private val lowPriorityPermits = Semaphore((maxConcurrent - 1).coerceAtLeast(1))
    private val active = AtomicInteger(0)
    private val peakActive = AtomicInteger(0)
    private val completed = AtomicLong(0)
    private val failed = AtomicLong(0)
    private val cancelled = AtomicLong(0)

    private class CoordinatorContext(
        val coordinator: EncryptedImageLoadCoordinator,
    ) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<CoordinatorContext>
    }

    suspend fun <T> execute(
        priority: EncryptedImageLoadPriority = EncryptedImageLoadPriority.NORMAL,
        block: suspend () -> T,
    ): T {
        // ThumbnailFetcher can synchronously trigger a nested encrypted load when its cache entry
        // is missing. That nested request is part of the outer load and must not acquire a second
        // permit, otherwise concurrent cache misses can occupy every permit and deadlock.
        if (coroutineContext[CoordinatorContext]?.coordinator === this) return block()

        suspend fun executeWithContext(): T = withContext(CoordinatorContext(this)) {
            executeBlock(block)
        }

        return if (priority == EncryptedImageLoadPriority.LOW) {
            lowPriorityPermits.withPermit {
                permits.withPermit { executeWithContext() }
            }
        } else {
            permits.withPermit { executeWithContext() }
        }
    }

    private suspend fun <T> executeBlock(block: suspend () -> T): T {
        val currentActive = active.incrementAndGet()
        peakActive.updateAndGet { previous -> maxOf(previous, currentActive) }

        try {
            return block().also { completed.incrementAndGet() }
        } catch (error: CancellationException) {
            cancelled.incrementAndGet()
            throw error
        } catch (error: Throwable) {
            failed.incrementAndGet()
            throw error
        } finally {
            active.decrementAndGet()
        }
    }

    fun snapshot(): EncryptedImageLoadMetrics = EncryptedImageLoadMetrics(
        active = active.get(),
        maxConcurrent = maxConcurrent,
        peakActive = peakActive.get(),
        completed = completed.get(),
        failed = failed.get(),
        cancelled = cancelled.get(),
    )
}
