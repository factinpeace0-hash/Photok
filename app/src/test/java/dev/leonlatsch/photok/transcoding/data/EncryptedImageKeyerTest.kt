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

package dev.leonlatsch.photok.transcoding.data

import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EncryptedImageKeyerTest {

    @Test
    fun `vault image cache key is stable for the same file and decode size`() {
        val image = EncryptedImageRequestData.VaultFile(
            internalFileName = "private-photo.enc",
            mimeType = "image/jpeg",
        )

        val first = encryptedImageMemoryCacheKey(image, widthPx = 1080, heightPx = 2400)
        val second = encryptedImageMemoryCacheKey(image, widthPx = 1080, heightPx = 2400)

        assertEquals(first, second)
        assertEquals(
            "vault#v1#private-photo.enc#image/jpeg#1080x2400",
            first,
        )
    }

    @Test
    fun `vault image cache key separates different decode sizes`() {
        val image = EncryptedImageRequestData.VaultFile(
            internalFileName = "private-photo.enc",
            mimeType = "image/jpeg",
        )

        val viewerKey = encryptedImageMemoryCacheKey(image, widthPx = 1080, heightPx = 2400)
        val thumbnailKey = encryptedImageMemoryCacheKey(image, widthPx = 360, heightPx = 800)

        assertNotEquals(viewerKey, thumbnailKey)
    }

    @Test
    fun `animated gif and webp playback bypasses the static bitmap cache`() {
        val gif = EncryptedImageRequestData.VaultFile(
            internalFileName = "motion.gif",
            mimeType = "image/gif",
            playAnimation = true,
        )
        val animatedWebp = EncryptedImageRequestData.VaultFile(
            internalFileName = "motion.webp",
            mimeType = "image/webp",
            playAnimation = true,
        )

        assertNull(encryptedImageMemoryCacheKey(gif, widthPx = 1080, heightPx = 2400))
        assertNull(encryptedImageMemoryCacheKey(animatedWebp, widthPx = 1080, heightPx = 2400))
    }
}
