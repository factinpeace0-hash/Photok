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

import android.net.Uri
import com.google.gson.Gson
import dev.leonlatsch.photok.backup.data.BackupMetaData
import dev.leonlatsch.photok.encryption.domain.crypto.CryptoEngine
import dev.leonlatsch.photok.encryption.domain.models.Session
import dev.leonlatsch.photok.io.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import javax.inject.Inject

/**
 * Reads the private manifest used by cloud-only V7 archives.
 *
 * The public ZIP header contains only unlock parameters and aggregate counts. Names, UUIDs,
 * album definitions and timestamps are recovered only after the vault key has been unlocked.
 */
class ReadCloudBackupManifestUseCase @Inject constructor(
    private val io: IO,
    private val cryptoEngine: CryptoEngine,
    private val gson: Gson,
) {
    suspend operator fun invoke(
        uri: Uri,
        header: BackupMetaData.V7,
        session: Session,
    ): Result<BackupMetaData.V6> =
        withContext(Dispatchers.IO) {
            runCatching {
                val zip = requireNotNull(io.zip.openZipInput(uri)) {
                    "Could not open the cloud backup archive."
                }

                zip.use { stream ->
                    var entry = stream.nextEntry
                    while (entry != null) {
                        if (entry.name == MANIFEST_FILE_NAME) {
                            val decrypted = requireNotNull(
                                cryptoEngine.createDecryptStream(stream, session)
                            ) {
                                "Could not decrypt the cloud backup manifest."
                            }

                            return@use decrypted.use { input ->
                                val metadata = gson.fromJson(
                                    InputStreamReader(input, StandardCharsets.UTF_8),
                                    BackupMetaData.V6::class.java,
                                ) ?: error("The encrypted cloud backup manifest is empty.")

                                require(metadata.backupVersion == BackupMetaData.CURRENT_BACKUP_VERSION) {
                                    "The cloud backup manifest version is not supported."
                                }
                                require(
                                    metadata.wrappedVMK == header.wrappedVMK &&
                                        metadata.params == header.params
                                ) {
                                    "The cloud backup unlock header does not match its encrypted manifest."
                                }
                                require(metadata.photos.isNotEmpty()) {
                                    "The cloud backup manifest contains no library files."
                                }
                                require(metadata.photos.count { !it.type.isVideo } == header.photoCount) {
                                    "The cloud backup photo count does not match its encrypted manifest."
                                }
                                require(metadata.photos.count { it.type.isVideo } == header.videoCount) {
                                    "The cloud backup video count does not match its encrypted manifest."
                                }
                                require(metadata.albums.size == header.albumCount) {
                                    "The cloud backup album count does not match its encrypted manifest."
                                }
                                require(metadata.photos.sumOf { it.size.coerceAtLeast(0L) } == header.requiredBytes) {
                                    "The cloud backup size does not match its encrypted manifest."
                                }
                                metadata
                            }
                        }
                        entry = stream.nextEntry
                    }

                    error("The encrypted cloud backup manifest is missing.")
                }
            }
        }

    companion object {
        const val MANIFEST_FILE_NAME = "manifest.crypt"
    }
}
