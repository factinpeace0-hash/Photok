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
import dev.leonlatsch.photok.encryption.domain.models.VaultSession
import dev.leonlatsch.photok.encryption.domain.crypto.CryptoEngine
import dev.leonlatsch.photok.encryption.domain.models.Session
import dev.leonlatsch.photok.io.IO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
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
    ): Result<BackupMetaData.V6> = withContext(Dispatchers.IO) {
        try {
            val zip = requireNotNull(io.zip.openZipInput(uri)) {
                "Could not open the cloud backup archive."
            }

            val metadata = zip.use { stream ->
                require(stream.nextEntry?.name == BackupMetaData.FILE_NAME) {
                    "The cloud backup header must be the first archive entry."
                }
                val headerBytes = stream.readBounded(MAX_HEADER_BYTES)
                val archiveHeader = gson.fromJson(
                    String(headerBytes, StandardCharsets.UTF_8),
                    BackupMetaData.V7::class.java,
                ) ?: error("The cloud backup header is empty.")
                require(archiveHeader == header) {
                    "The cloud backup header changed while it was being read."
                }

                require(stream.nextEntry?.name == MANIFEST_FILE_NAME) {
                    "The encrypted cloud backup manifest must be the second archive entry."
                }
                val vaultSession = session as? VaultSession
                    ?: error("The unlocked vault session cannot authenticate this cloud backup.")
                val manifestMac = CloudBackupManifestIntegrity.create(vaultSession.vmk, headerBytes)
                val boundedManifest = MacUpdatingInputStream(
                    stream,
                    manifestMac,
                    MAX_ENCRYPTED_MANIFEST_BYTES,
                )
                val decrypted = requireNotNull(
                    cryptoEngine.createDecryptStream(boundedManifest, session)
                ) {
                    "Could not decrypt the cloud backup manifest."
                }

                val value = gson.fromJson(
                    InputStreamReader(decrypted, StandardCharsets.UTF_8),
                    BackupMetaData.V6::class.java,
                ) ?: error("The encrypted cloud backup manifest is empty.")
                // Consume the entire cipher stream before reading the following ZIP entry.
                val drainBuffer = ByteArray(16 * 1024)
                while (decrypted.read(drainBuffer) != -1) Unit

                require(stream.nextEntry?.name == MANIFEST_MAC_FILE_NAME) {
                    "The cloud backup manifest authentication data is missing."
                }
                val suppliedMac = stream.readBounded(CloudBackupManifestIntegrity.MAC_SIZE_BYTES)
                require(suppliedMac.size == CloudBackupManifestIntegrity.MAC_SIZE_BYTES && stream.read() == -1) {
                    "The cloud backup manifest authentication data is invalid."
                }
                require(MessageDigest.isEqual(suppliedMac, manifestMac.doFinal())) {
                    "The cloud backup manifest failed its integrity check."
                }

                require(value.backupVersion == BackupMetaData.CURRENT_BACKUP_VERSION) {
                    "The cloud backup manifest version is not supported."
                }
                require(value.wrappedVMK == header.wrappedVMK && value.params == header.params) {
                    "The cloud backup unlock header does not match its encrypted manifest."
                }
                validateManifest(value, header)
                value
            }
            Result.success(metadata)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private fun validateManifest(value: BackupMetaData.V6, header: BackupMetaData.V7) {
        require(value.photos.isNotEmpty()) {
            "The cloud backup manifest contains no library files."
        }
        require(value.photos.all { it.uuid.isNotBlank() && it.fileName.isNotBlank() && it.size >= 0L }) {
            "The cloud backup manifest contains invalid media metadata."
        }
        require(value.photos.map { it.uuid }.distinct().size == value.photos.size) {
            "The cloud backup manifest contains duplicate media identifiers."
        }
        require(value.albums.all { it.uuid.isNotBlank() }) {
            "The cloud backup manifest contains an invalid album identifier."
        }
        require(value.albums.map { it.uuid }.distinct().size == value.albums.size) {
            "The cloud backup manifest contains duplicate album identifiers."
        }

        val photoIds = value.photos.mapTo(mutableSetOf()) { it.uuid }
        val albumIds = value.albums.mapTo(mutableSetOf()) { it.uuid }
        val linkedPairs = value.albumPhotoRefs.map { it.albumUUID to it.photoUUID }
        require(linkedPairs.distinct().size == linkedPairs.size &&
            linkedPairs.all { (albumId, photoId) -> albumId in albumIds && photoId in photoIds }
        ) {
            "The cloud backup manifest contains invalid album links."
        }

        val totalBytes = value.photos.fold(0L) { total, photo ->
            Math.addExact(total, photo.size)
        }
        require(value.photos.count { !it.type.isVideo } == header.photoCount) {
            "The cloud backup photo count does not match its encrypted manifest."
        }
        require(value.photos.count { it.type.isVideo } == header.videoCount) {
            "The cloud backup video count does not match its encrypted manifest."
        }
        require(value.albums.size == header.albumCount) {
            "The cloud backup album count does not match its encrypted manifest."
        }
        require(totalBytes == header.requiredBytes) {
            "The cloud backup size does not match its encrypted manifest."
        }
    }

    private fun InputStream.readBounded(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            if (output.size() + count > maxBytes) {
                throw IOException("The cloud backup metadata entry is too large.")
            }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private class MacUpdatingInputStream(
        input: InputStream,
        private val mac: javax.crypto.Mac,
        private var remaining: Long,
    ) : FilterInputStream(input) {
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            if (remaining == 0L) {
                if (super.read() != -1) throw IOException("The encrypted cloud backup manifest is too large.")
                return -1
            }
            val value = super.read()
            if (value >= 0) {
                singleByte[0] = value.toByte()
                mac.update(singleByte)
                remaining--
            }
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (remaining == 0L) {
                if (super.read() != -1) throw IOException("The encrypted cloud backup manifest is too large.")
                return -1
            }
            val count = super.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
            if (count > 0) {
                mac.update(buffer, offset, count)
                remaining -= count
            }
            return count
        }
    }

    private class LimitedInputStream(
        input: InputStream,
        private var remaining: Long,
    ) : FilterInputStream(input) {
        override fun read(): Int {
            if (remaining == 0L) {
                if (super.read() != -1) throw IOException("The encrypted cloud backup manifest is too large.")
                return -1
            }
            val value = super.read()
            if (value >= 0) remaining--
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (remaining == 0L) {
                if (super.read() != -1) throw IOException("The encrypted cloud backup manifest is too large.")
                return -1
            }
            val count = super.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
            if (count > 0) remaining -= count
            return count
        }
    }

    companion object {
        const val MANIFEST_FILE_NAME = "manifest.crypt"
        const val MANIFEST_MAC_FILE_NAME = "manifest.mac"
        private const val MAX_HEADER_BYTES = 64 * 1024
        private const val MAX_ENCRYPTED_MANIFEST_BYTES = 64L * 1024L * 1024L
    }
}
