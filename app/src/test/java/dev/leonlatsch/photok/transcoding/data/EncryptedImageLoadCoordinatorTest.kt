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
                coordinator.execute(EncryptedImageLoadEncryptedImageLoadPriority.LOW) {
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
            coordinator.execute(EncryptedImageLoadEncryptedImageLoadPriority.HIGH) { "foreground-loaded" }
        }

        assertEquals("foreground-loaded", withTimeout(1_000) { foreground.await() })
        releaseLow.complete(Unit)
        lowPriority.join()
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
