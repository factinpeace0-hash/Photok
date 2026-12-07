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

package dev.leonlatsch.photok.backup.domain

import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Adds encrypt-then-MAC integrity to the cloud-only manifest, whose legacy file
 * encryption engine uses AES-CBC without an authentication tag.
 */
object CloudBackupManifestIntegrity {
    const val MAC_SIZE_BYTES = 32
    private const val MAC_ALGORITHM = "HmacSHA256"
    private val DOMAIN = "Photok cloud backup manifest integrity v1\u0000"
        .toByteArray(StandardCharsets.UTF_8)

    fun create(vmk: SecretKey, plaintextHeader: ByteArray): Mac {
        val keyBytes = requireNotNull(vmk.encoded) {
            "The vault key cannot be used to authenticate the cloud backup manifest."
        }
        return try {
            Mac.getInstance(MAC_ALGORITHM).apply {
                init(SecretKeySpec(keyBytes, MAC_ALGORITHM))
                update(DOMAIN)
                update(plaintextHeader)
            }
        } finally {
            keyBytes.fill(0)
        }
    }
}
