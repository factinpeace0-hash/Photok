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
import dev.leonlatsch.photok.backup.domain.BackupStrategyImpl
import dev.leonlatsch.photok.model.repositories.PhotoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.Deflater
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds a normal Photok V6 archive in app-private persistent storage.
 *
 * Media payloads remain in the vault's existing encrypted format. The V6 manifest retains
 * photo metadata, album definitions and album-to-photo links. For selected backups only the
 * selected photo records and their album links are included.
 */
data class BackupSelectionSummary(
    val photos: List<dev.leonlatsch.photok.model.database.entity.Photo>,
    val totalBytes: Long,
    val photoCount: Int,
    val videoCount: Int,
)

@Singleton
class CloudBackupArchiveBuilder @Inject constructor(
    private val app: Application,
    private val photoRepository: PhotoRepository,
    private val backupStrategy: BackupStrategyImpl,
) {

    suspend fun inspect(selectedPhotoUuids: Set<String>? = null): BackupSelectionSummary =
        withContext(Dispatchers.IO) {
            val allPhotos = photoRepository.findAllPhotosByImportDateDesc()
            val selected = if (selectedPhotoUuids == null) {
                allPhotos
            } else {
                allPhotos.filter { it.uuid in selectedPhotoUuids }
            }
            require(selectedPhotoUuids == null || selected.size == selectedPhotoUuids.size) {
                "Some selected files are no longer available in Photok."
            }
            BackupSelectionSummary(
                photos = selected,
                totalBytes = selected.sumOf { it.size.coerceAtLeast(0L) },
                photoCount = selected.count { !it.type.isVideo },
                videoCount = selected.count { it.type.isVideo },
            )
        }

    suspend fun build(
        selectedPhotoUuids: Set<String>? = null,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        require(selectedPhotoUuids == null || selectedPhotoUuids.isNotEmpty()) {
            "Select at least one file to back up."
        }

        val allPhotos = photoRepository.findAllPhotosByImportDateDesc()
        val photos = if (selectedPhotoUuids == null) {
            allPhotos
        } else {
            allPhotos.filter { it.uuid in selectedPhotoUuids }
        }
        require(photos.isNotEmpty()) { "There are no files to back up." }
        require(selectedPhotoUuids == null || photos.size == selectedPhotoUuids.size) {
            "Some selected files are no longer available in Photok."
        }

        val directory = File(app.filesDir, BACKUP_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the temporary backup directory.")
        }
        val archive = File(directory, "photok_backup_${System.currentTimeMillis()}.zip")

        try {
            ZipOutputStream(archive.outputStream().buffered(128 * 1024)).use { zip ->
                // Vault files are already encrypted; recompressing them only wastes CPU.
                zip.setLevel(Deflater.NO_COMPRESSION)

                backupStrategy.createMetaFileInBackup(zip, selectedPhotoUuids)
                    .getOrElse { throw IOException("Could not write the backup manifest.", it) }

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
        }
    }

    companion object {
        private const val BACKUP_DIRECTORY = "drive-backups"
    }
}
