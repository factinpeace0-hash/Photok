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

import android.app.Application
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EncryptedImageLoadCoordinatorTest {

    private val app: Application = RuntimeEnvironment.getApplication()

    @Test
    fun `concurrent encrypted requests stay within the device load limit`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val requestCount = coordinator.snapshot().maxConcurrent * 3

        (0 until requestCount).map {
            async {
                coordinator.execute {
                    delay(10)
                }
            }
        }.awaitAll()

        val metrics = coordinator.snapshot()
        assertEquals(requestCount.toLong(), metrics.completed)
        assertEquals(0, metrics.active)
        assertTrue(metrics.peakActive <= metrics.maxConcurrent)
    }

    @Test
    fun `low priority prefetch leaves a slot for foreground requests`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val requestCount = coordinator.snapshot().maxConcurrent * 3

        (0 until requestCount).map {
            async {
                coordinator.execute(EncryptedImageLoadPriority.LOW) {
                    delay(10)
                }
            }
        }.awaitAll()

        val metrics = coordinator.snapshot()
        assertTrue(metrics.peakActive <= (metrics.maxConcurrent - 1).coerceAtLeast(1))
    }

    @Test
    fun `foreground request can start while low priority prefetch is active`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val lowStarted = CompletableDeferred<Unit>()
        val releaseLow = CompletableDeferred<Unit>()

        val lowPriority = launch {
            coordinator.execute(EncryptedImageLoadPriority.LOW) {
                lowStarted.complete(Unit)
                releaseLow.await()
            }
        }
        lowStarted.await()

        val foreground = async {
            coordinator.execute(EncryptedImageLoadPriority.HIGH) { "foreground-loaded" }
        }

        assertEquals("foreground-loaded", withTimeout(1_000) { foreground.await() })
        releaseLow.complete(Unit)
        lowPriority.join()
    }

    @Test
    fun `queued encrypted requests run in priority order`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val initialCount = coordinator.snapshot().maxConcurrent
        val enteredInitialLoads = java.util.concurrent.atomic.AtomicInteger(0)
        val allInitialLoadsEntered = CompletableDeferred<Unit>()
        val releaseOneInitialLoad = CompletableDeferred<Unit>()
        val keepOtherInitialLoadsActive = CompletableDeferred<Unit>()

        val initialLoads = (0 until initialCount).map { index ->
            launch {
                coordinator.execute(EncryptedImageLoadPriority.NORMAL) {
                    if (enteredInitialLoads.incrementAndGet() == initialCount) {
                        allInitialLoadsEntered.complete(Unit)
                    }
                    if (index == 0) releaseOneInitialLoad.await()
                    else keepOtherInitialLoadsActive.await()
                }
            }
        }
        allInitialLoadsEntered.await()

        val order = mutableListOf<String>()
        val started = listOf("immediate", "high", "normal", "low")
            .associateWith { CompletableDeferred<Unit>() }
        val release = listOf("immediate", "high", "normal", "low")
            .associateWith { CompletableDeferred<Unit>() }
        val queuedRequests = listOf(
            "low" to EncryptedImageLoadPriority.LOW,
            "normal" to EncryptedImageLoadPriority.NORMAL,
            "high" to EncryptedImageLoadPriority.HIGH,
            "immediate" to EncryptedImageLoadPriority.IMMEDIATE,
        ).map { (name, priority) ->
            launch {
                coordinator.execute(priority) {
                    order += name
                    started.getValue(name).complete(Unit)
                    release.getValue(name).await()
                }
            }
        }

        withTimeout(1_000) {
            while (coordinator.snapshot().queued != 4) yield()
        }
        releaseOneInitialLoad.complete(Unit)
        started.getValue("immediate").await()
        assertEquals(listOf("immediate"), order)
        release.getValue("immediate").complete(Unit)

        started.getValue("high").await()
        assertEquals(listOf("immediate", "high"), order)
        release.getValue("high").complete(Unit)

        started.getValue("normal").await()
        assertEquals(listOf("immediate", "high", "normal"), order)
        release.getValue("normal").complete(Unit)

        started.getValue("low").await()
        assertEquals(listOf("immediate", "high", "normal", "low"), order)
        release.getValue("low").complete(Unit)

        queuedRequests.forEach { it.join() }
        keepOtherInitialLoadsActive.complete(Unit)
        initialLoads.forEach { it.join() }
    }

    @Test
    fun `cancelled queued requests are removed without leaking a slot`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val activeCount = coordinator.snapshot().maxConcurrent
        val entered = java.util.concurrent.atomic.AtomicInteger(0)
        val allActiveEntered = CompletableDeferred<Unit>()
        val releaseActive = CompletableDeferred<Unit>()

        val activeLoads = (0 until activeCount).map {
            launch {
                coordinator.execute(EncryptedImageLoadPriority.HIGH) {
                    if (entered.incrementAndGet() == activeCount) allActiveEntered.complete(Unit)
                    releaseActive.await()
                }
            }
        }
        allActiveEntered.await()

        val queued = launch {
            coordinator.execute(EncryptedImageLoadPriority.LOW) { }
        }
        withTimeout(1_000) {
            while (coordinator.snapshot().queued == 0) yield()
        }
        queued.cancelAndJoin()
        releaseActive.complete(Unit)
        activeLoads.forEach { it.join() }

        assertEquals(1L, coordinator.snapshot().cancelled)
        assertEquals(0, coordinator.snapshot().queued)
        coordinator.execute { }
        assertEquals(activeCount.toLong() + 1L, coordinator.snapshot().completed)
    }

    @Test
    fun `nested thumbnail loads do not deadlock concurrent cache misses`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val requestCount = coordinator.snapshot().maxConcurrent
        val enteredOuterLoads = java.util.concurrent.atomic.AtomicInteger(0)
        val allOuterLoadsEntered = CompletableDeferred<Unit>()

        val requests = (0 until requestCount).map {
            async {
                coordinator.execute {
                    if (enteredOuterLoads.incrementAndGet() == requestCount) {
                        allOuterLoadsEntered.complete(Unit)
                    }
                    allOuterLoadsEntered.await()
                    coordinator.execute { "thumbnail-ready" }
                }
            }
        }

        assertEquals(
            List(requestCount) { "thumbnail-ready" },
            withTimeout(1_000) { requests.awaitAll() },
        )
    }

    @Test
    fun `cancelled encrypted requests release their permit and are counted`() = runTest {
        val coordinator = EncryptedImageLoadCoordinator(app)
        val request = launch {
            coordinator.execute {
                kotlinx.coroutines.awaitCancellation()
            }
        }

        yield()
        request.cancelAndJoin()

        val metrics = coordinator.snapshot()
        assertEquals(1L, metrics.cancelled)
        assertEquals(0, metrics.active)

        coordinator.execute { }
        assertEquals(1L, coordinator.snapshot().completed)
    }
}
