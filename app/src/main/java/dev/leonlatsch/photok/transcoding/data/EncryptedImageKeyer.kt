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

import coil.key.Keyer
import coil.request.Options
import coil.size.pxOrElse
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import javax.inject.Inject

private const val ENCRYPTED_IMAGE_MEMORY_CACHE_VERSION = 1

class EncryptedImageKeyer @Inject constructor() : Keyer<EncryptedImageRequestData> {
    override fun key(data: EncryptedImageRequestData, options: Options): String? =
        encryptedImageMemoryCacheKey(
            data = data,
            widthPx = options.size.width.pxOrElse { -1 },
            heightPx = options.size.height.pxOrElse { -1 },
        )
}

/**
 * Stable identity for decoded vault images. Include the requested decode size so a small
 * gallery rendition can never be mistaken for the viewer rendition of the same encrypted file.
 * Animated formats keep their existing non-cached playback path.
 */
internal fun encryptedImageMemoryCacheKey(
    data: EncryptedImageRequestData,
    widthPx: Int,
    heightPx: Int,
): String? = when (data) {
    is EncryptedImageRequestData.VaultFile -> {
        val isAnimatedFormat = data.playAnimation &&
            (data.mimeType == "image/gif" || data.mimeType == "image/webp")
        if (isAnimatedFormat) {
            null
        } else {
            "vault#v$ENCRYPTED_IMAGE_MEMORY_CACHE_VERSION#${data.internalFileName}#${data.mimeType}#${widthPx}x$heightPx"
        }
    }
    is EncryptedImageRequestData.Thumbnail -> data.memoryCacheKey
}
