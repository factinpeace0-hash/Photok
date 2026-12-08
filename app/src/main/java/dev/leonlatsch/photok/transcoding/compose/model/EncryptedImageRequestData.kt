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

package dev.leonlatsch.photok.transcoding.compose.model

import dev.leonlatsch.photok.model.database.entity.PhotoType

const val ENCRYPTED_THUMBNAIL_CACHE_VERSION = 2

enum class EncryptedImageLoadPriority {
    IMMEDIATE,
    HIGH,
    NORMAL,
    LOW,
}

sealed interface EncryptedImageRequestData {
    val priority: EncryptedImageLoadPriority

    data class VaultFile(
        val internalFileName: String,
        val mimeType: String,
        val playAnimation: Boolean = false,
        override val priority: EncryptedImageLoadPriority = EncryptedImageLoadPriority.NORMAL,
    ) : EncryptedImageRequestData

    data class Thumbnail(
        val uuid: String,
        val type: PhotoType,
        override val priority: EncryptedImageLoadPriority = EncryptedImageLoadPriority.NORMAL,
    ) : EncryptedImageRequestData {
        val memoryCacheKey: String
            get() = "thumbnail#v$ENCRYPTED_THUMBNAIL_CACHE_VERSION#$uuid"
    }
}

fun EncryptedImageRequestData.withPriority(priority: EncryptedImageLoadPriority): EncryptedImageRequestData =
    when (this) {
        is EncryptedImageRequestData.VaultFile -> copy(priority = priority)
        is EncryptedImageRequestData.Thumbnail -> copy(priority = priority)
    }
