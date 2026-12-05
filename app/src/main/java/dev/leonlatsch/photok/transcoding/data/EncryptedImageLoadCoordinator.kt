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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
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
    val queued: Int,
)

/**
 * Coordinates encrypted image work across gallery, viewer, and background thumbnail generation.
 *
 * Requests are admitted in priority order. Low-priority prefetch is capped below the device's
 * total concurrency limit, keeping capacity available for foreground viewer/gallery requests.
 * Nested encrypted loads reuse their parent's permit because a thumbnail cache miss can trigger a
 * second encrypted request from inside the first fetch.
 */
@Singleton
class EncryptedImageLoadCoordinator @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val maxConcurrent = run {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (activityManager.isLowRamDevice || activityManager.memoryClass <= 192) 2 else 4
    }
    private val lowPriorityLimit = (maxConcurrent - 1).coerceAtLeast(1)
    private val queueMutex = Mutex()
    private val waiters = mutableListOf<Waiter>()
    private val sequence = AtomicLong(0)
    private var activeSlots = 0
    private var activeLowPriority = 0

    private val queued = AtomicInteger(0)
    private val active = AtomicInteger(0)
    private val peakActive = AtomicInteger(0)
    private val completed = AtomicLong(0)
    private val failed = AtomicLong(0)
    private val cancelled = AtomicLong(0)

    private class Waiter(
        val priority: EncryptedImageLoadPriority,
        val sequence: Long,
    ) {
        val signal = CompletableDeferred<Unit>()
        var granted = false
    }

    private class CoordinatorContext(
        val coordinator: EncryptedImageLoadCoordinator,
    ) : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<CoordinatorContext>
    }

    suspend fun <T> execute(
        priority: EncryptedImageLoadPriority = EncryptedImageLoadPriority.NORMAL,
        block: suspend () -> T,
    ): T {
        // A thumbnail cache miss can start a nested encrypted image request. It belongs to the
        // outer load and must not wait for a second slot while every slot is already occupied.
        if (kotlin.coroutines.coroutineContext[CoordinatorContext]?.coordinator === this) {
            return block()
        }

        val waiter = acquire(priority)
        try {
            return withContext(CoordinatorContext(this)) {
                executeBlock(block)
            }
        } finally {
            withContext(NonCancellable) { release(waiter) }
        }
    }

    private suspend fun acquire(priority: EncryptedImageLoadPriority): Waiter {
        val waiter = Waiter(priority, sequence.incrementAndGet())
        queueMutex.withLock {
            waiters += waiter
            queued.incrementAndGet()
            waiters.sortWith(
                compareBy<Waiter> { it.priority.ordinal }.thenBy { it.sequence },
            )
            drainQueueLocked()
        }

        try {
            waiter.signal.await()
            return waiter
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                queueMutex.withLock {
                    if (waiters.remove(waiter)) {
                        queued.decrementAndGet()
                    } else if (waiter.granted) {
                        waiter.granted = false
                        activeSlots--
                        if (priority == EncryptedImageLoadPriority.LOW) activeLowPriority--
                        drainQueueLocked()
                    }
                }
            }
            cancelled.incrementAndGet()
            throw error
        }
    }

    /** Must be called while [queueMutex] is held. */
    private fun drainQueueLocked() {
        while (activeSlots < maxConcurrent) {
            val nextIndex = waiters.indexOfFirst { waiter ->
                waiter.priority != EncryptedImageLoadPriority.LOW ||
                    activeLowPriority < lowPriorityLimit
            }
            if (nextIndex < 0) return

            val next = waiters.removeAt(nextIndex)
            queued.decrementAndGet()
            next.granted = true
            activeSlots++
            if (next.priority == EncryptedImageLoadPriority.LOW) activeLowPriority++
            next.signal.complete(Unit)
        }
    }

    private suspend fun release(waiter: Waiter) {
        queueMutex.withLock {
            if (!waiter.granted) return@withLock
            waiter.granted = false
            activeSlots--
            if (waiter.priority == EncryptedImageLoadPriority.LOW) activeLowPriority--
            drainQueueLocked()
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
        queued = queued.get(),
    )
}
