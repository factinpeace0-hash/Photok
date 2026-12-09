/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.leonlatsch.photok.imageviewer.ui.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoDoubleTapSeekPositionTest {

    @Test
    fun `right side double tap advances ten seconds`() {
        assertEquals(
            25_000L,
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 15_000L,
                durationMs = 60_000L,
                direction = VideoSeekDirection.Forward,
            ),
        )
    }

    @Test
    fun `left side double tap rewinds five seconds`() {
        assertEquals(
            10_000L,
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 15_000L,
                durationMs = 60_000L,
                direction = VideoSeekDirection.Backward,
            ),
        )
    }

    @Test
    fun `seek clamps to the start and end of the video`() {
        assertEquals(
            0L,
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 2_000L,
                durationMs = 60_000L,
                direction = VideoSeekDirection.Backward,
            ),
        )
        assertEquals(
            60_000L,
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 55_000L,
                durationMs = 60_000L,
                direction = VideoSeekDirection.Forward,
            ),
        )
    }

    @Test
    fun `seek ignores unknown duration and already reached boundary`() {
        assertNull(
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 0L,
                durationMs = 0L,
                direction = VideoSeekDirection.Forward,
            ),
        )
        assertNull(
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 0L,
                durationMs = 60_000L,
                direction = VideoSeekDirection.Backward,
            ),
        )
        assertNull(
            calculateVideoDoubleTapSeekPosition(
                currentPositionMs = 60_000L,
                durationMs = 60_000L,
                direction = VideoSeekDirection.Forward,
            ),
        )
    }
}
