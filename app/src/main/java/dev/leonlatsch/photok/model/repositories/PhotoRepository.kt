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

package dev.leonlatsch.photok.model.repositories

import android.app.Application
import android.content.ContentValues
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import coil.memory.MemoryCache
import dev.leonlatsch.photok.io.IO
import dev.leonlatsch.photok.io.VaultCacheStorage
import dev.leonlatsch.photok.io.VaultFileStorage
import dev.leonlatsch.photok.model.database.dao.AlbumDao
import dev.leonlatsch.photok.model.database.dao.PhotoDao
import dev.leonlatsch.photok.model.database.entity.Photo
import dev.leonlatsch.photok.model.database.entity.PhotoType
import dev.leonlatsch.photok.model.io.CreateThumbnailsUseCase
import dev.leonlatsch.photok.model.io.ThumbnailFiles
import dev.leonlatsch.photok.other.extensions.empty
import dev.leonlatsch.photok.other.extensions.lazyClose
import dev.leonlatsch.photok.other.getMetadataFor
import dev.leonlatsch.photok.other.getSourceAlbumName
import dev.leonlatsch.photok.settings.data.Config
import dev.leonlatsch.photok.sort.domain.Sort
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.di.EncryptedImageMemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject


enum class SourceDeletionOutcome {
    DELETED,
    WAITING_FOR_SYSTEM_CONFIRMATION,
    SKIPPED,
    FAILED,
}

data class SourceDeletionDiagnostic(
    val sourceUri: Uri,
    val outcome: SourceDeletionOutcome,
    val reason: String? = null,
    val resolvedPath: String? = null,
    val mediaStoreUri: Uri? = null,
    val allFilesAccess: Boolean? = null,
    val manageMedia: Boolean? = null,
)

/**
 * Repository for [Photo].
 * Uses [PhotoDao] and accesses the filesystem to read and write encrypted photos.
 *
 * @since 1.0.0
 * @author Leon Latsch
 */
class PhotoRepository @Inject constructor(
    private val photoDao: PhotoDao,
    private val albumDao: AlbumDao,
    private val vaultFileStorage: VaultFileStorage,
    private val vaultCacheStorage: VaultCacheStorage,
    private val createThumbnail: CreateThumbnailsUseCase,
    private val app: Application,
    private val config: Config,
    private val io: IO,
    @EncryptedImageMemoryCache private val encryptedImageMemoryCache: MemoryCache,
) {

    // region DATABASE

    /**
     * @see PhotoDao.insert
     */
    suspend fun insert(photo: Photo) = photoDao.insert(photo.withCappedFileName())

    suspend fun insertAll(photos: List<Photo>) = photoDao.insertAll(
        photos.map { it.withCappedFileName() }
    )

    /**
     * @see PhotoDao.delete
     */
    private suspend fun delete(photo: Photo) = photoDao.delete(photo)

    /**
     * @see PhotoDao.deleteAll
     */
    suspend fun deleteAll() = photoDao.deleteAll()

    suspend fun get(uuid: String) = photoDao.get(uuid)

    suspend fun get(uuids: List<String>): List<Photo> {
        val photos = mutableListOf<Photo>()

        uuids.chunked(900).forEach {
            photos.addAll(photoDao.get(it))
        }

        return photos
    }

    /**
     * @see PhotoDao.findAllPhotosByImportDateDesc
     */
    suspend fun findAllPhotosByImportDateDesc() = photoDao.findAllPhotosByImportDateDesc()

    fun observeAll(sort: Sort) = photoDao.observeAllSorted(sort)

    /**
     * @see PhotoDao.countAll
     */
    suspend fun countAll() = photoDao.countAll()

    fun observeCount() = photoDao.observeCount()

    suspend fun getAllUuids() = photoDao.getAllUuids()

    // endregion

    // region IO

    // region WRITE

    /**
     * Import a photo from a url.
     *
     * Collects meta data and calls [safeCreatePhoto].
     * Returns re created uuid
     */
    fun getImportSourceAlbumName(sourceUri: Uri): String? =
        app.contentResolver.getSourceAlbumName(app, sourceUri)

    suspend fun safeImportPhoto(
        sourceUri: Uri,
        importSource: ImportSource,
        onSourceDeleteScheduled: ((Uri) -> Unit)? = null,
        onSourceDeleteDiagnostic: ((SourceDeletionDiagnostic) -> Unit)? = null,
    ): String {
        val metaData = app.contentResolver.getMetadataFor(sourceUri)

        val type = PhotoType.fromMimeType(metaData.mimeType)
        if (type == PhotoType.UNDEFINED) return String.empty


        // Read capture metadata from a separate source stream. This never rewrites or
        // buffers the media payload; the original bytes still flow directly into vault encryption.
        val originalDate = runCatching {
            app.contentResolver.readOriginalMediaDate(sourceUri, type)
        }.onFailure { Timber.w(it, "Could not read original media date for $sourceUri") }.getOrNull()

        val durationMs = if (type.isVideo) app.contentResolver.readVideoDurationMs(sourceUri) ?: 0L else 0L

        val inputStream = io.openFileInput(sourceUri)
        val photo = Photo(
            fileName = metaData.fileName ?: UUID.randomUUID().toString(),
            importedAt = System.currentTimeMillis(),
            lastModified = metaData.lastModified,
            type = type,
            size = metaData.size ?: 0,
            dateTaken = originalDate
                ?: metaData.lastModified?.takeIf { it > 0L }?.let { modified ->
                    // Metadata providers commonly expose DATE_MODIFIED in seconds.
                    if (modified < 10_000_000_000L) modified * 1000L else modified
                },
            durationMs = durationMs,
        )

        val created = safeCreatePhoto(photo, inputStream, sourceUri)
        inputStream?.lazyClose()

        if (!created) {
            return String.empty
        }

        // The encrypted vault file and its Room row are committed before source deletion is
        // considered. Keep the existing safety preference: never silently change a user's
        // explicit choice to retain originals.
        val deleteImportedFilesEnabled = config.deleteImportedFiles
        Timber.i(
            "MOMENT_IMPORT_DELETE_POLICY sourceUri=$sourceUri importSource=$importSource " +
                "deleteImportedFiles=$deleteImportedFilesEnabled",
        )

        if (importSource == ImportSource.Share) {
            onSourceDeleteDiagnostic?.invoke(
                SourceDeletionDiagnostic(
                    sourceUri = sourceUri,
                    outcome = SourceDeletionOutcome.SKIPPED,
                    reason = "Share imports keep the original shared file.",
                ),
            )
            return photo.uuid
        }

        if (!deleteImportedFilesEnabled) {
            onSourceDeleteDiagnostic?.invoke(
                SourceDeletionDiagnostic(
                    sourceUri = sourceUri,
                    outcome = SourceDeletionOutcome.SKIPPED,
                    reason = "Settings > Advanced > Delete imported files is OFF (preference key: advanced^deleteImportedFiles; default: false).",
                ),
            )
            return photo.uuid
        }

        // safeCreatePhoto has committed the AES-encrypted vault file and its database row.
        // Only now attempt to remove the original shared-storage item.
        val deletion = io.deleteFileWithResult(sourceUri)
        if (deletion.deleted) {
            onSourceDeleteDiagnostic?.invoke(
                SourceDeletionDiagnostic(
                    sourceUri = sourceUri,
                    outcome = SourceDeletionOutcome.DELETED,
                    resolvedPath = deletion.resolvedPath,
                    mediaStoreUri = deletion.mediaStoreUri,
                    allFilesAccess = deletion.allFilesAccess,
                    manageMedia = deletion.manageMedia,
                ),
            )
        } else if (onSourceDeleteScheduled != null) {
            onSourceDeleteDiagnostic?.invoke(
                SourceDeletionDiagnostic(
                    sourceUri = sourceUri,
                    outcome = SourceDeletionOutcome.WAITING_FOR_SYSTEM_CONFIRMATION,
                    reason = deletion.reason,
                    resolvedPath = deletion.resolvedPath,
                    mediaStoreUri = deletion.mediaStoreUri,
                    allFilesAccess = deletion.allFilesAccess,
                    manageMedia = deletion.manageMedia,
                ),
            )
            onSourceDeleteScheduled(sourceUri)
        } else {
            onSourceDeleteDiagnostic?.invoke(
                SourceDeletionDiagnostic(
                    sourceUri = sourceUri,
                    outcome = SourceDeletionOutcome.FAILED,
                    reason = deletion.reason ?: "No platform deletion handler is available.",
                    resolvedPath = deletion.resolvedPath,
                    mediaStoreUri = deletion.mediaStoreUri,
                    allFilesAccess = deletion.allFilesAccess,
                    manageMedia = deletion.manageMedia,
                ),
            )
            Timber.w(
                "Imported ${photo.fileName}, but source deletion could not be scheduled: " +
                    "${deletion.reason ?: "no deletion handler"}",
            )
        }
        return photo.uuid
    }

    /**
     * Import a photo from a [file] in app internal storage.
     *
     * Encrypts the file into the vault and creates thumbnails.
     * Does not modify or delete [file].
     *
     * @return the created uuid, or [String.empty] on failure
     */
    suspend fun safeImportPhotoFile(file: File, fileName: String, type: PhotoType): String {
        val photo = Photo(
            fileName = fileName,
            importedAt = System.currentTimeMillis(),
            lastModified = file.lastModified(),
            type = type,
            size = file.length(),
            dateTaken = file.lastModified().takeIf { it > 0L },
            durationMs = if (type.isVideo) readVideoDurationMs(file) ?: 0L else 0L,
        )

        val inputStream = try {
            file.inputStream()
        } catch (e: IOException) {
            Timber.e("Error opening file for import: $e")
            return String.empty
        }

        val created = safeCreatePhoto(photo, inputStream, file)
        inputStream.lazyClose()

        return if (created) photo.uuid else String.empty
    }

    /**
     * Writes and encrypts the [source] into internal storage.
     * Saves the [photo] afterwords.
     * It is up to the caller to close the [source].
     * Does create a thumbnail, IF [thumbnailSource] is specified.
     * [thumbnailSource] may be anything coil can load, e.g. a system [Uri] or a [File].
     *
     * @return true, if everything worked
     */
    private suspend fun safeCreatePhoto(
        photo: Photo,
        source: InputStream?,
        thumbnailSource: Any? = null
    ): Boolean {
        val fileLen = createPhotoFile(photo, source)
        var success = fileLen != -1L

        if (success) {
            photo.size = fileLen

            if (thumbnailSource != null) {
                createThumbnail(photo, thumbnailSource)
            }

            val photoId = insert(photo)
            success = photoId != -1L
        }

        if (!success) {
            deleteInternalPhotoData(photo)
        }

        return success
    }

    /**
     * Create the internal file for a photo.
     */
    fun createPhotoFile(photo: Photo, source: InputStream?): Long {
        try {
            val encryptedDestination = vaultFileStorage.openEncryptedOutput(photo.internalFileName)

            source ?: return -1L
            encryptedDestination ?: return -1L

            val fileLen = source.copyTo(encryptedDestination)
            encryptedDestination.lazyClose()

            return fileLen
        } catch (e: IOException) {
            Timber.e("Error while writing file: $e")
            return -1L
        }
    }

    // endregion

    // region DELETE

    /**
     * Delete a photo from the filesystem. On success, delete it in the database.
     *
     * @return true, if the photo was successfully deleted on disk and in db.
     */
    suspend fun safeDeletePhoto(photo: Photo): Boolean {
        val deletedElements = delete(photo)
        val success = deletedElements != -1

        if (success) {
            deleteInternalPhotoData(photo)
            albumDao.unlink(photo.uuid)
        }

        return success
    }

    /**
     * Delete a photos bytes, video preview and thumbnail on the filesystem.
     *
     * @param photo the photo to delete
     *
     * @return true, if photo and video preview could be deleted
     */
    fun deleteInternalPhotoData(photo: Photo): Boolean {
        vaultCacheStorage.deleteEncryptedFile(ThumbnailFiles.path(photo.uuid))
        removeThumbnailFromMemoryCache(photo)

        return vaultFileStorage.deleteEncryptedFile(photo.internalFileName)
                && (!photo.type.isVideo || vaultFileStorage.deleteEncryptedFile(photo.internalVideoPreviewFileName))
    }


    private fun removeThumbnailFromMemoryCache(photo: Photo) {
        val key = EncryptedImageRequestData.Thumbnail(photo.uuid, photo.type).memoryCacheKey
        encryptedImageMemoryCache.keys
            .filter { it.key == key }
            .forEach { encryptedImageMemoryCache.remove(it) }
    }

    // endregion

    // region EXPORT

    /**
     * Export a photo to a specific directory.
     *
     * @param photo The Photo to be saved
     */
    suspend fun exportPhoto(photo: Photo, target: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val inputStream =
                vaultFileStorage.openEncryptedInput(photo.internalFileName)
            inputStream ?: return@withContext false

            val sourceAlbumName = albumDao.getSourceAlbumNameForPhoto(photo.uuid)
            val destination = createExternalOutputStream(photo, target, sourceAlbumName)
                ?: return@withContext false
            val (destinationUri, outputStream) = destination

            // SAF providers may not finish persisting bytes until close() returns. Close both
            // streams synchronously before asking MediaStore to scan or update the destination.
            val wrote = inputStream.use { source ->
                outputStream.use { destinationStream ->
                    source.copyTo(destinationStream)
                }
            }

            val captureTimestamp = photo.dateTaken?.takeIf { it > 0L }
                ?: photo.lastModified?.takeIf { it > 0L }
                ?: photo.importedAt.takeIf { it > 0L }
            if (captureTimestamp != null &&
                !io.setExportedMediaDate(destinationUri, captureTimestamp, photo.type.mimeType)
            ) {
                Timber.w(
                    "Exported ${photo.fileName}, but could not restore its indexed capture date: $destinationUri",
                )
            }

            var deleted = true
            if (config.deleteExportedFiles) {
                deleted = safeDeletePhoto(photo)
            }

            wrote != -1L && deleted
        } catch (e: IOException) {
            Timber.d("Error exporting file: ${photo.fileName} $e")
            false
        }
    }

    /**
     * Copies a decrypted vault item into the public media gallery and removes the vault copy
     * only after the destination has been published successfully.
     */
    suspend fun unhidePhotoToGallery(
        photo: Photo,
        onProgress: (Float) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val resolver = app.contentResolver
        var outputUri: Uri? = null
        var legacyFile: File? = null

        try {
            val input = vaultFileStorage.openEncryptedInput(photo.internalFileName)
                ?: throw IOException("Could not read the encrypted vault file.")

            input.use { source ->
                val destination = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = if (photo.type.isVideo) {
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    }
                    val relativeDirectory = if (photo.type.isVideo) {
                        Environment.DIRECTORY_MOVIES
                    } else {
                        Environment.DIRECTORY_PICTURES
                    }
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, photo.fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, photo.type.mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "$relativeDirectory/Photok")
                        val captureTime = (
                            photo.dateTaken ?: photo.lastModified?.let { modified ->
                                if (modified < 10_000_000_000L) modified * 1000L else modified
                            } ?: photo.importedAt
                        ).takeIf { it > 0L }
                        captureTime?.let { timestamp ->
                            put(MediaStore.MediaColumns.DATE_TAKEN, timestamp)
                            put(MediaStore.MediaColumns.DATE_MODIFIED, timestamp / 1000L)
                        }
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val inserted = resolver.insert(collection, values)
                        ?: throw IOException("Could not create a media gallery entry.")
                    outputUri = inserted
                    resolver.openOutputStream(inserted, "w")
                        ?: throw IOException("Could not open the destination file.")
                } else {
                    @Suppress("DEPRECATION")
                    val publicDirectory = Environment.getExternalStoragePublicDirectory(
                        if (photo.type.isVideo) Environment.DIRECTORY_MOVIES
                        else Environment.DIRECTORY_PICTURES,
                    )
                    val directory = File(publicDirectory, "Photok")
                    if (!directory.exists() && !directory.mkdirs()) {
                        throw IOException("Could not create the Photok gallery folder.")
                    }
                    val requestedFile = File(directory, photo.fileName)
                    val destinationFile = if (requestedFile.exists()) {
                        File(directory, "${System.currentTimeMillis()}_${photo.fileName}")
                    } else {
                        requestedFile
                    }
                    legacyFile = destinationFile
                    destinationFile.outputStream()
                }

                destination.use { target ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    val total = photo.size.coerceAtLeast(1L)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        target.write(buffer, 0, count)
                        copied += count
                        onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 0.98f))
                    }
                    target.flush()
                }
            }

            val captureTimestamp = (
                photo.dateTaken ?: photo.lastModified?.let { modified ->
                    if (modified < 10_000_000_000L) modified * 1000L else modified
                } ?: photo.importedAt
            ).takeIf { it > 0L }
            if (captureTimestamp != null) {
                if (!io.setExportedMediaDate(outputUri ?: Uri.fromFile(legacyFile), captureTimestamp, photo.type.mimeType)) {
                    Timber.w("Unhidden undefined, but filesystem/MediaStore date restoration was not confirmed")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishedValues = ContentValues().apply {
                    captureTimestamp?.let { timestamp ->
                        put(MediaStore.MediaColumns.DATE_TAKEN, timestamp)
                        put(MediaStore.MediaColumns.DATE_MODIFIED, timestamp / 1000L)
                    }
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                val updated = outputUri?.let { resolver.update(it, publishedValues, null, null) } ?: 0
                if (updated <= 0) throw IOException("Could not publish the media gallery entry.")
            } else {
                legacyFile?.let { file ->
                    MediaScannerConnection.scanFile(
                        app,
                        arrayOf(file.absolutePath),
                        arrayOf(photo.type.mimeType),
                        null,
                    )
                }
            }

            if (!safeDeletePhoto(photo)) {
                throw IOException("The media was copied, but its vault entry could not be removed.")
            }
            onProgress(1f)
            true
        } catch (error: Exception) {
            outputUri?.let { resolver.delete(it, null, null) }
            legacyFile?.delete()
            Timber.e(error, "Could not unhide vault item ${photo.uuid}")
            false
        }
    }

    private fun createExternalOutputStream(
        photo: Photo,
        uri: Uri,
        sourceAlbumName: String?,
    ): Pair<Uri, OutputStream>? {
        return io.openFileOutputWithUri(
            app.contentResolver,
            photo.fileName,
            photo.type.mimeType,
            uri,
            sourceAlbumName,
        )
    }

    // endregion
    // endregion
}

private fun Photo.withCappedFileName() = copy(fileName = fileName.take(Photo.MAX_FILENAME_LENGTH))