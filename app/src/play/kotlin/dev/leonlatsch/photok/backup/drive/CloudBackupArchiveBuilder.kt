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
import dev.leonlatsch.photok.backup.data.BackupMetaData
import dev.leonlatsch.photok.backup.domain.BackupStrategyImpl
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
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStreamWriter
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds a cloud-only V7 archive. The plaintext header contains only unlock parameters and
 * aggregate counts. The complete logical manifest is encrypted with the active vault key.
 * Regular local V6 backups are deliberately unchanged.
 */
@Singleton
class CloudBackupArchiveBuilder @Inject constructor(
    private val app: Application,
    private val photoRepository: PhotoRepository,
    private val dumpDatabaseUseCase: DumpDatabaseUseCase,
    private val gson: Gson,
    private val sessionRepository: SessionRepository,
    private val cryptoEngine: CryptoEngine,
    private val backupStrategy: BackupStrategyImpl,
) {


    /**
     * Stable, vault-keyed fingerprint of the selected logical backup and encrypted media.
     * It intentionally excludes the backup timestamp and ZIP/encryption randomness, allowing
     * Drive to skip an upload when the library has not changed since the last snapshot.
     */
    suspend fun contentFingerprint(selectedPhotoUuids: Set<String>? = null): String =
        withContext(Dispatchers.IO) {
            require(selectedPhotoUuids == null || selectedPhotoUuids.isNotEmpty()) {
                "Select at least one file to back up."
            }
            val allPhotos = photoRepository.findAllPhotosByImportDateDesc()
            val photos = if (selectedPhotoUuids == null) allPhotos
            else allPhotos.filter { it.uuid in selectedPhotoUuids }
            require(photos.isNotEmpty()) { "There are no files to back up." }
            require(selectedPhotoUuids == null || photos.size == selectedPhotoUuids.size) {
                "Some selected files are no longer available in Photok."
            }
            val session = sessionRepository.get()
                ?: throw IOException("Unlock Photok before creating a cloud backup.")
            val vaultSession = session as? VaultSession
                ?: throw IOException("The active vault session cannot fingerprint a cloud backup.")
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
            val fingerprintHeader = "Photok cloud snapshot fingerprint v1\u0000".toByteArray(Charsets.UTF_8)
            val mac = CloudBackupManifestIntegrity.create(vaultSession.vmk, fingerprintHeader)
            mac.update(gson.toJson(canonicalManifest).toByteArray(Charsets.UTF_8))

            photos.sortedBy { it.uuid }.forEach { photo ->
                val fileNames = listOf(photo.internalFileName, photo.internalVideoPreviewFileName)
                fileNames.forEach fileLoop@ { fileName ->
                    val file = app.getFileStreamPath(fileName)
                    if (!file.isFile) {
                        if (fileName == photo.internalFileName) {
                            throw IOException("A library file is missing: ${photo.fileName}")
                        }
                        return@fileLoop
                    }
                    mac.update(fileName.toByteArray(Charsets.UTF_8))
                    mac.update(byteArrayOf(0))
                    mac.update(java.nio.ByteBuffer.allocate(Long.SIZE_BYTES).putLong(file.length()).array())
                    file.inputStream().buffered(128 * 1024).use { input ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            mac.update(buffer, 0, count)
                        }
                    }
                }
            }
            mac.doFinal().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }

    suspend fun build(
        selectedPhotoUuids: Set<String>? = null,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        require(selectedPhotoUuids == null || selectedPhotoUuids.isNotEmpty()) {
            "Select at least one file to back up."
        }

        val allPhotos = photoRepository.findAllPhotosByImportDateDesc()
        val photos = if (selectedPhotoUuids == null) allPhotos
        else allPhotos.filter { it.uuid in selectedPhotoUuids }
        require(photos.isNotEmpty()) { "There are no files to back up." }
        require(selectedPhotoUuids == null || photos.size == selectedPhotoUuids.size) {
            "Some selected files are no longer available in Photok."
        }
        val missingPhoto = photos.firstOrNull { photo ->
            !app.getFileStreamPath(photo.internalFileName).isFile
        }
        require(missingPhoto == null) {
            "A selected library file is missing from local storage. Restore it before creating a cloud backup."
        }

        val session = sessionRepository.get()
            ?: throw IOException("Unlock Photok before creating a cloud backup.")
        val vaultSession = session as? VaultSession
            ?: throw IOException("The active vault session cannot encrypt a cloud backup.")
        val manifest = dumpDatabaseUseCase(
            BackupMetaData.CURRENT_BACKUP_VERSION,
            selectedPhotoUuids,
        ) as? BackupMetaData.V6 ?: throw IOException("Could not prepare the cloud backup manifest.")

        val directory = File(app.filesDir, BACKUP_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the temporary backup directory.")
        }
        val archive = File(directory, GoogleDriveResumableUploader.BACKUP_FILE_NAME)
        val encryptedManifest = File(directory, ENCRYPTED_MANIFEST_TEMP_FILE)
        encryptedManifest.delete()

        try {
            val encryptedOutput = cryptoEngine.createEncryptStream(
                encryptedManifest.outputStream().buffered(128 * 1024),
                vaultSession,
            ) ?: throw IOException("Could not initialize manifest encryption.")
            encryptedOutput.use { output ->
                val writer = OutputStreamWriter(output, Charsets.UTF_8)
                gson.toJson(manifest, writer)
                writer.flush()
            }
            if (!encryptedManifest.isFile || encryptedManifest.length() <= 0L) {
                throw IOException("The encrypted backup manifest is empty.")
            }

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
            )

            val headerBytes = gson.toJson(header).toByteArray(Charsets.UTF_8)
            val manifestMac = CloudBackupManifestIntegrity.create(vaultSession.vmk, headerBytes)

            ZipOutputStream(archive.outputStream().buffered(128 * 1024)).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION)
                zip.putNextEntry(ZipEntry(BackupMetaData.FILE_NAME))
                zip.write(headerBytes)
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(ReadCloudBackupManifestUseCase.MANIFEST_FILE_NAME))
                encryptedManifest.inputStream().buffered(128 * 1024).use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        manifestMac.update(buffer, 0, count)
                        zip.write(buffer, 0, count)
                    }
                }
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(ReadCloudBackupManifestUseCase.MANIFEST_MAC_FILE_NAME))
                zip.write(manifestMac.doFinal())
                zip.closeEntry()

                photos.forEachIndexed { index, photo ->
                    backupStrategy.writePhotoToBackup(photo, zip)
                        .getOrElse { throw IOException("Could not add ${photo.fileName} to the backup.", it) }
                    onProgress(index + 1, photos.size)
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
        }
    }

    companion object {
        private const val BACKUP_DIRECTORY = "drive-backups"
        private const val ENCRYPTED_MANIFEST_TEMP_FILE = "cloud-manifest-encrypted.tmp"
    }
}
