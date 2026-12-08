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

package dev.leonlatsch.photok.backup.drive

import android.app.Application
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.leonlatsch.photok.backup.data.BackupMetaData
import dev.leonlatsch.photok.backup.domain.CloudBackupManifestIntegrity
import dev.leonlatsch.photok.backup.domain.DumpDatabaseUseCase
import dev.leonlatsch.photok.backup.domain.ReadCloudBackupManifestUseCase
import dev.leonlatsch.photok.encryption.domain.SessionRepository
import dev.leonlatsch.photok.encryption.domain.crypto.CryptoEngine
import dev.leonlatsch.photok.encryption.domain.models.VaultSession
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import dev.leonlatsch.photok.model.database.entity.internalFileName
import dev.leonlatsch.photok.model.database.entity.internalVideoPreviewFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds encrypted cloud snapshots. After the first full snapshot, unchanged encrypted media
 * entries are omitted and inherited from the previous immutable Drive snapshot during restore.
 * The complete media fingerprint index is encrypted and authenticated with the vault key.
 */
@Singleton
class CloudBackupArchiveBuilder @Inject constructor(
    private val app: Application,
    private val photoRepository: PhotoRepository,
    private val dumpDatabaseUseCase: DumpDatabaseUseCase,
    private val gson: Gson,
    private val sessionRepository: SessionRepository,
    private val cryptoEngine: CryptoEngine,
) {
    private val buildMutex = Mutex()

    suspend fun contentFingerprint(selectedPhotoUuids: Set<String>? = null): String =
        withContext(Dispatchers.IO) {
            val photos = selectedPhotos(selectedPhotoUuids)
            val vaultSession = activeVaultSession()
            val manifest = dumpDatabaseUseCase(
                BackupMetaData.CURRENT_BACKUP_VERSION,
                selectedPhotoUuids,
            ) as? BackupMetaData.V6
                ?: throw IOException("Could not prepare the cloud backup manifest.")

            val canonicalManifest = manifest.copy(
                photos = manifest.photos.sortedBy { it.uuid },
                albums = manifest.albums.sortedBy { it.uuid },
                albumPhotoRefs = manifest.albumPhotoRefs.sortedWith(
                    compareBy({ it.albumUUID }, { it.photoUUID }, { it.linkedAt }),
                ),
                createdAt = 0L,
            )
            val mac = CloudBackupManifestIntegrity.create(
                vaultSession.vmk,
                FINGERPRINT_DOMAIN,
            )
            mac.update(gson.toJson(canonicalManifest).toByteArray(StandardCharsets.UTF_8))
            photos.sortedBy { it.uuid }.forEach { photo ->
                mediaFiles(photo).forEach { (name, file) ->
                    updateMacWithFile(mac, name, file)
                }
            }
            mac.doFinal().toHex()
        }

    suspend fun readSnapshotHeader(archive: File): BackupMetaData.V7 =
        withContext(Dispatchers.IO) {
            ZipInputStream(archive.inputStream().buffered(64 * 1024)).use { zip ->
                require(zip.nextEntry?.name == BackupMetaData.FILE_NAME) {
                    "The previous cloud backup has an invalid header."
                }
                val bytes = zip.readBounded(MAX_HEADER_BYTES)
                val header = gson.fromJson(
                    String(bytes, StandardCharsets.UTF_8),
                    BackupMetaData.V7::class.java,
                ) ?: throw IOException("The previous cloud backup header is empty.")
                require(
                    header.backupVersion == BackupMetaData.CLOUD_BACKUP_VERSION &&
                        header.backupGeneration in 0..MAX_DELTA_GENERATION &&
                        (header.baseBackupId == null || header.baseBackupId.matches(DRIVE_FILE_ID_PATTERN)),
                ) {
                    "The previous cloud backup snapshot metadata is invalid."
                }
                header
            }
        }

    /**
     * Reads the encrypted per-entry index from the most recent cloud snapshot.
     * Older V7 snapshots have no index and are treated as a full-backup baseline.
     */
    suspend fun readMediaIndex(archive: File): Map<String, String> = withContext(Dispatchers.IO) {
        if (!archive.isFile) return@withContext emptyMap()
        val vaultSession = activeVaultSession()
        ZipInputStream(archive.inputStream().buffered(128 * 1024)).use { zip ->
            require(zip.nextEntry?.name == BackupMetaData.FILE_NAME) {
                "The previous cloud backup has an invalid header."
            }
            val headerBytes = zip.readBounded(MAX_HEADER_BYTES)
            val header = gson.fromJson(
                String(headerBytes, StandardCharsets.UTF_8),
                BackupMetaData.V7::class.java,
            ) ?: throw IOException("The previous cloud backup header is empty.")
            require(header.backupVersion == BackupMetaData.CLOUD_BACKUP_VERSION &&
                header.backupGeneration in 0..MAX_DELTA_GENERATION
            ) {
                "The previous cloud backup snapshot metadata is not supported."
            }

            require(zip.nextEntry?.name == ReadCloudBackupManifestUseCase.MANIFEST_FILE_NAME) {
                "The previous cloud backup manifest is missing."
            }
            zip.skipCurrentEntry()
            require(zip.nextEntry?.name == ReadCloudBackupManifestUseCase.MANIFEST_MAC_FILE_NAME) {
                "The previous cloud backup manifest authentication data is missing."
            }
            zip.skipCurrentEntry()

            if (zip.nextEntry?.name != MEDIA_INDEX_FILE_NAME) return@withContext emptyMap()
            val encryptedIndex = zip.readBounded(MAX_ENCRYPTED_INDEX_BYTES)
            require(zip.nextEntry?.name == MEDIA_INDEX_MAC_FILE_NAME) {
                "The previous cloud backup media index authentication data is missing."
            }
            val suppliedMac = zip.readBounded(CloudBackupManifestIntegrity.MAC_SIZE_BYTES)
            require(suppliedMac.size == CloudBackupManifestIntegrity.MAC_SIZE_BYTES) {
                "The previous cloud backup media index authentication data is invalid."
            }
            val expectedMac = CloudBackupManifestIntegrity.create(
                vaultSession.vmk,
                indexMacHeader(headerBytes),
            ).apply { update(encryptedIndex) }.doFinal()
            require(MessageDigest.isEqual(suppliedMac, expectedMac)) {
                "The previous cloud backup media index failed its integrity check."
            }

            val decrypted = requireNotNull(
                cryptoEngine.createDecryptStream(ByteArrayInputStream(encryptedIndex), vaultSession),
            ) { "Could not decrypt the previous cloud backup media index." }
            val index = InputStreamReader(decrypted, StandardCharsets.UTF_8).use { reader ->
                gson.fromJson<Map<String, String>>(
                    reader,
                    object : TypeToken<Map<String, String>>() {}.type,
                ) ?: emptyMap()
            }
            require(index.size <= MAX_MEDIA_INDEX_ENTRIES) {
                "The previous cloud backup media index contains too many entries."
            }
            require(index.all { (name, fingerprint) ->
                name.matches(MEDIA_ENTRY_NAME_PATTERN) &&
                    !name.contains("..") &&
                    fingerprint.matches(FINGERPRINT_PATTERN)
            }) {
                "The previous cloud backup media index contains invalid entries."
            }
            index
        }
    }

    suspend fun build(
        selectedPhotoUuids: Set<String>? = null,
        previousMediaFingerprints: Map<String, String> = emptyMap(),
        baseBackupId: String? = null,
        backupGeneration: Int = 0,
        destinationFile: File? = null,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): File = buildMutex.withLock { withContext(Dispatchers.IO) {
        val photos = selectedPhotos(selectedPhotoUuids)
        val vaultSession = activeVaultSession()
        val manifest = dumpDatabaseUseCase(
            BackupMetaData.CURRENT_BACKUP_VERSION,
            selectedPhotoUuids,
        ) as? BackupMetaData.V6 ?: throw IOException("Could not prepare the cloud backup manifest.")

        val directory = File(app.filesDir, BACKUP_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the temporary backup directory.")
        }
        val archive = destinationFile ?: File(directory, GoogleDriveResumableUploader.BACKUP_FILE_NAME)
        archive.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                throw IOException("Could not prepare the backup destination.")
            }
        }
        val encryptedManifest = File(directory, ENCRYPTED_MANIFEST_TEMP_FILE)
        val encryptedIndex = File(directory, ENCRYPTED_INDEX_TEMP_FILE)
        archive.delete()
        encryptedManifest.delete()
        encryptedIndex.delete()

        try {
            encryptJsonFile(manifest, encryptedManifest, vaultSession)
            if (!encryptedManifest.isFile || encryptedManifest.length() <= 0L) {
                throw IOException("The encrypted backup manifest is empty.")
            }

            val currentMediaFingerprints = linkedMapOf<String, String>()
            photos.forEach { photo ->
                mediaFiles(photo).forEach { (name, file) ->
                    currentMediaFingerprints[name] = fingerprintFile(file, vaultSession)
                }
            }
            val effectiveBaseId = baseBackupId?.takeIf {
                previousMediaFingerprints.isNotEmpty() && backupGeneration in 1..MAX_DELTA_GENERATION
            }
            // Carry the complete ancestor index forward, including media from older selective
            // snapshots. This lets a later "all files" backup reuse media already in the chain.
            val mediaFingerprints = (if (effectiveBaseId != null) previousMediaFingerprints else emptyMap())
                .toMutableMap()
                .apply { putAll(currentMediaFingerprints) }
            encryptJsonFile(mediaFingerprints, encryptedIndex, vaultSession)

            val requiredBytes = manifest.photos.fold(0L) { total, photo ->
                require(photo.size >= 0L) { "The backup contains a file with an invalid size." }
                Math.addExact(total, photo.size)
            }
            val header = BackupMetaData.V7(
                createdAt = manifest.createdAt,
                backupVersion = BackupMetaData.CLOUD_BACKUP_VERSION,
                wrappedVMK = manifest.wrappedVMK,
                params = manifest.params,
                photoCount = manifest.photos.count { !it.type.isVideo },
                videoCount = manifest.photos.count { it.type.isVideo },
                albumCount = manifest.albums.size,
                requiredBytes = requiredBytes,
                baseBackupId = effectiveBaseId,
                backupGeneration = if (effectiveBaseId == null) 0 else backupGeneration,
            )
            val headerBytes = gson.toJson(header).toByteArray(StandardCharsets.UTF_8)
            val manifestMac = CloudBackupManifestIntegrity.create(vaultSession.vmk, headerBytes)
            val indexMac = CloudBackupManifestIntegrity.create(
                vaultSession.vmk,
                indexMacHeader(headerBytes),
            )

            ZipOutputStream(archive.outputStream().buffered(128 * 1024)).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION)
                zip.putNextEntry(ZipEntry(BackupMetaData.FILE_NAME))
                zip.write(headerBytes)
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(ReadCloudBackupManifestUseCase.MANIFEST_FILE_NAME))
                encryptedManifest.inputStream().buffered(128 * 1024).use { input ->
                    input.copyTo(zip, 128 * 1024, manifestMac)
                }
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(ReadCloudBackupManifestUseCase.MANIFEST_MAC_FILE_NAME))
                zip.write(manifestMac.doFinal())
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(MEDIA_INDEX_FILE_NAME))
                encryptedIndex.inputStream().buffered(128 * 1024).use { input ->
                    input.copyTo(zip, 128 * 1024, indexMac)
                }
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(MEDIA_INDEX_MAC_FILE_NAME))
                zip.write(indexMac.doFinal())
                zip.closeEntry()

                var completed = 0
                photos.forEach { photo ->
                    mediaFiles(photo).forEach { (name, file) ->
                        val unchanged = effectiveBaseId != null &&
                            previousMediaFingerprints[name] == currentMediaFingerprints[name]
                        if (!unchanged) {
                            zip.putNextEntry(ZipEntry(name))
                            file.inputStream().buffered(128 * 1024).use { it.copyTo(zip, 128 * 1024) }
                            zip.closeEntry()
                        }
                    }
                    completed++
                    onProgress(completed, photos.size)
                }
            }

            if (!archive.isFile || archive.length() <= 0L) {
                throw IOException("The backup archive is empty.")
            }
            archive
        } catch (error: Exception) {
            archive.delete()
            throw error
        } finally {
            encryptedManifest.delete()
            encryptedIndex.delete()
        }
        }
    }

    private suspend fun selectedPhotos(selectedPhotoUuids: Set<String>?): List<dev.leonlatsch.photok.model.database.entity.Photo> {
        require(selectedPhotoUuids == null || selectedPhotoUuids.isNotEmpty()) {
            "Select at least one file to back up."
        }
        val all = photoRepository.findAllPhotosByImportDateDesc()
        val photos = if (selectedPhotoUuids == null) all else all.filter { it.uuid in selectedPhotoUuids }
        require(photos.isNotEmpty()) { "There are no files to back up." }
        require(selectedPhotoUuids == null || photos.size == selectedPhotoUuids.size) {
            "Some selected files are no longer available in Photok."
        }
        val missing = photos.firstOrNull { !app.getFileStreamPath(it.internalFileName).isFile }
        require(missing == null) {
            "A selected library file is missing from local storage. Restore it before creating a cloud backup."
        }
        return photos
    }

    private suspend fun activeVaultSession(): VaultSession =
        (sessionRepository.get() as? VaultSession)
            ?: throw IOException("Unlock Photok before creating a cloud backup.")

    private fun mediaFiles(
        photo: dev.leonlatsch.photok.model.database.entity.Photo,
    ): List<Pair<String, File>> {
        return listOf(photo.internalFileName, photo.internalVideoPreviewFileName)
            .map { name -> name to app.getFileStreamPath(name) }
            .filter { (_, file) -> file.isFile }
            .also { files ->
                if (files.none { it.first == photo.internalFileName }) {
                    throw IOException("A library file is missing: ${photo.fileName}")
                }
            }
    }

    private suspend fun fingerprintFile(file: File, session: VaultSession): String =
        withContext(Dispatchers.IO) {
            val mac = CloudBackupManifestIntegrity.create(session.vmk, MEDIA_FINGERPRINT_DOMAIN)
            updateMacWithFile(mac, file.name, file)
            mac.doFinal().toHex()
        }

    private fun updateMacWithFile(mac: javax.crypto.Mac, name: String, file: File) {
        mac.update(name.toByteArray(StandardCharsets.UTF_8))
        mac.update(byteArrayOf(0))
        mac.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(file.length()).array())
        file.inputStream().buffered(128 * 1024).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                mac.update(buffer, 0, count)
            }
        }
    }

    private fun encryptJsonFile(value: Any, destination: File, session: VaultSession) {
        val encrypted = requireNotNull(
            cryptoEngine.createEncryptStream(destination.outputStream().buffered(128 * 1024), session),
        ) { "Could not initialize cloud backup encryption." }
        encrypted.use { output ->
            val writer = OutputStreamWriter(output, StandardCharsets.UTF_8)
            gson.toJson(value, writer)
            writer.flush()
        }
    }

    private fun indexMacHeader(headerBytes: ByteArray): ByteArray =
        INDEX_MAC_DOMAIN + headerBytes

    private fun InputStream.copyTo(
        output: ZipOutputStream,
        bufferSize: Int,
        mac: javax.crypto.Mac,
    ) {
        val buffer = ByteArray(bufferSize)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            mac.update(buffer, 0, count)
            output.write(buffer, 0, count)
        }
    }

    private fun InputStream.readBounded(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            if (output.size() + count > maxBytes) throw IOException("Cloud backup metadata entry is too large.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun ZipInputStream.skipCurrentEntry() {
        val buffer = ByteArray(8 * 1024)
        while (read(buffer) != -1) Unit
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        const val MEDIA_INDEX_FILE_NAME = "media-index.crypt"
        const val MEDIA_INDEX_MAC_FILE_NAME = "media-index.mac"
        private const val BACKUP_DIRECTORY = "drive-backups"
        private const val ENCRYPTED_MANIFEST_TEMP_FILE = "cloud-manifest-encrypted.tmp"
        private const val ENCRYPTED_INDEX_TEMP_FILE = "cloud-media-index-encrypted.tmp"
        private const val MAX_HEADER_BYTES = 64 * 1024
        private const val MAX_ENCRYPTED_INDEX_BYTES = 64 * 1024 * 1024
        private const val MAX_MEDIA_INDEX_ENTRIES = 500_000
        private val MEDIA_ENTRY_NAME_PATTERN = Regex("[A-Za-z0-9._-]{1,256}")
        private val FINGERPRINT_PATTERN = Regex("[0-9a-f]{64}")
        private val DRIVE_FILE_ID_PATTERN = Regex("[A-Za-z0-9_-]{10,256}")
        private const val MAX_DELTA_GENERATION = 19
        private val FINGERPRINT_DOMAIN =
            "Photok cloud snapshot fingerprint v1\u0000".toByteArray(StandardCharsets.UTF_8)
        private val MEDIA_FINGERPRINT_DOMAIN =
            "Photok cloud media fingerprint v1\u0000".toByteArray(StandardCharsets.UTF_8)
        private val INDEX_MAC_DOMAIN =
            "Photok cloud media index MAC v1\u0000".toByteArray(StandardCharsets.UTF_8)
    }
}
