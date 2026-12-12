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

package dev.leonlatsch.photok.io

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.BaseColumns
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

private const val COPY_BUFFER_SIZE = 8192

data class ExternalFileDeleteResult(
    val deleted: Boolean,
    val mediaStoreUri: Uri?,
    val resolvedPath: String?,
    val reason: String?,
    val allFilesAccess: Boolean = false,
    val manageMedia: Boolean = false,
)

/** `PK\x05\x06`, the marker that opens a zip's end of central directory record. */
private val END_OF_CENTRAL_DIRECTORY_SIGNATURE = byteArrayOf(0x50, 0x4B, 0x05, 0x06)

/** The record is 22 bytes and may be followed by a comment of up to 65535 bytes. */
private const val END_OF_CENTRAL_DIRECTORY_MAX_OFFSET = 22 + 65535

@Singleton
class IO @Inject constructor(
    @ApplicationContext val context: Context,
) {
    val zip = Zip(context)

    class Zip(private val context: Context) {
        /** Returns `null` when the zip can not be opened. */
        fun openZipInput(uri: Uri): ZipInputStream? {
            val inputStream = try {
                context.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                Timber.e(e, "Error opening zip at: $uri")
                null
            }

            if (inputStream == null) {
                Timber.e("Could not open zip file at $uri")
                return null
            }

            return ZipInputStream(BufferedInputStream(inputStream))
        }

        /** Returns `null` when the zip can not be opened. */
        fun openZipOutput(uri: Uri): ZipOutputStream? {
            val out = try {
                context.contentResolver.openOutputStream(uri)
            } catch (e: Exception) {
                Timber.e(e, "Error opening zip output at: $uri")
                null
            }

            if (out == null) {
                Timber.e("Could not open zip output at $uri")
                return null
            }

            return ZipOutputStream(BufferedOutputStream(out))
        }

        /**
         * Whether the file ends in a zip end of central directory record.
         *
         * A zip writes its directory last, so a file that is missing it was cut short — an
         * interrupted download or copy. Reading the entries can not tell that apart from a
         * genuinely short archive, this can, and it only costs a seek to the end.
         *
         * Returns `true` when the file can not be inspected, so an unreadable size never blocks
         * a restore on its own.
         */
        fun hasEndOfCentralDirectory(uri: Uri): Boolean = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                val size = descriptor.statSize

                if (size <= 0) {
                    true
                } else {
                    val tailSize = minOf(size, END_OF_CENTRAL_DIRECTORY_MAX_OFFSET.toLong()).toInt()
                    val tail = ByteBuffer.allocate(tailSize)

                    FileInputStream(descriptor.fileDescriptor).use { input ->
                        val channel = input.channel
                        channel.position(size - tailSize)
                        while (tail.hasRemaining() && channel.read(tail) >= 0) Unit
                    }

                    tail.array().containsSignature(END_OF_CENTRAL_DIRECTORY_SIGNATURE)
                }
            } ?: true
        } catch (e: Exception) {
            Timber.e(e, "Could not check the zip directory of $uri")
            true
        }

        /**
         * Writes [input] as one entry. Cancelable between chunks, so aborting a backup stops
         * inside a large video instead of at the next photo. [input] is closed either way.
         */
        suspend fun writeZipEntry(
            filename: String,
            input: InputStream,
            zipOutputStream: ZipOutputStream,
            onBytesCopied: (Long) -> Unit = {},
        ): Result<Unit> = withContext(Dispatchers.IO) {
            try {
                zipOutputStream.putNextEntry(ZipEntry(filename))

                input.use { input ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    var read = input.read(buffer)

                    while (read >= 0) {
                        ensureActive()

                        zipOutputStream.write(buffer, 0, read)
                        onBytesCopied(read.toLong())

                        read = input.read(buffer)
                    }
                }

                zipOutputStream.closeEntry()

                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Error writing zip entry for $filename")
                Result.failure(e)
            }
        }
    }

    fun getFileName(uri: Uri): String? = try {
        val projection = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
        context.contentResolver.query(uri, projection, null, null, null)?.use {
            if (it.moveToFirst()) {
                return it.getString(0)

            }
        }
        null
    } catch (e: SecurityException) {
        null
    }

    fun getFileSize(uri: Uri): Long {
        context.contentResolver.openFileDescriptor(uri, "r")?.use {
            return it.statSize
        }

        return -1L
    }

    /** Free space left in the internal files directory, where the vault lives. */
    fun usableInternalBytes(): Long = try {
        context.filesDir.usableSpace
    } catch (e: Exception) {
        Timber.e(e, "Could not read the usable space of the files dir")
        Long.MAX_VALUE
    }

    /**
     * Copy [input] to [output], reporting every copied chunk to [onBytesCopied].
     *
     * Cancelable between chunks, so canceling the caller stops the copy instead of running it to
     * the end. [output] is closed either way, [input] is left open because it can be a stream the
     * caller keeps reading from, like a single entry of a [ZipInputStream].
     */
    suspend fun copy(
        input: InputStream,
        output: OutputStream,
        onBytesCopied: (Long) -> Unit = {},
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            var bytesWritten = 0L
            val buffer = ByteArray(COPY_BUFFER_SIZE)

            output.use { output ->
                var read = input.read(buffer)
                while (read >= 0) {
                    ensureActive()

                    output.write(buffer, 0, read)
                    bytesWritten += read
                    onBytesCopied(read.toLong())

                    read = input.read(buffer)
                }

                output.flush()
            }

            Result.success(bytesWritten)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openFileInput(fileUri: Uri): InputStream? =
        try {
            context.contentResolver.openInputStream(fileUri)
        } catch (e: Exception) {
            Timber.e("Error opening external file at $fileUri: $e")
            null
        }

    fun openFileOutput(fileUri: Uri): OutputStream? =
        try {
            context.contentResolver.openOutputStream(fileUri)
        } catch (e: Exception) {
            Timber.e("Error opening external file at $fileUri: $e")
            null
        }

    fun openFileOutputWithUri(
        contentResolver: ContentResolver,
        filename: String,
        mimeType: String,
        destinationUri: Uri,
        subdirectoryName: String? = null,
    ): Pair<Uri, OutputStream>? {
        return try {
            DocumentFile.fromTreeUri(context, destinationUri)?.let { root ->
                val safeSubdirectory = subdirectoryName
                    ?.trim()
                    ?.replace('/', '_')
                    ?.replace('\\', '_')
                    ?.filterNot(Char::isISOControl)
                    ?.take(120)
                    ?.takeIf(String::isNotBlank)
                    ?.takeIf { it != "." && it != ".." }

                val destinationDirectory = if (safeSubdirectory == null) {
                    root
                } else {
                    val existingDirectory = root.findFile(safeSubdirectory)
                        ?.takeIf(DocumentFile::isDirectory)
                    existingDirectory ?: root.createDirectory(safeSubdirectory)
                } ?: return@let null

                val createdFile = destinationDirectory.createFile(mimeType, filename)
                    ?: return@let null
                val output = contentResolver.openOutputStream(createdFile.uri)
                    ?: return@let null
                createdFile.uri to output
            }
        } catch (e: Exception) {
            Timber.e(e, "Error opening external file at $destinationUri")
            null
        }
    }

    /**
     * Restores the capture timestamp after the SAF output stream has been fully closed.
     *
     * SAF providers do not expose a generic "set last modified" operation. For local shared
     * storage, resolve the document to its real path, set the filesystem timestamp, then wait
     * for MediaStore to scan the completed file before updating DATE_TAKEN on the indexed row.
     */
    suspend fun setExportedMediaDate(uri: Uri, timestamp: Long, mimeType: String): Boolean {
        if (timestamp <= 0L) return false

        val mediaStoreUri = resolveMediaStoreUri(uri)
        val path = resolveRealPath(uri, mediaStoreUri)
        if (path == null) {
            Timber.w(
                "MOMENT_EXPORT_DATE_UNRESOLVED uri=$uri authority=${uri.authority}; " +
                    "destination provider does not expose a local shared-storage path",
            )
        }

        val pathUpdated = path?.let { resolvedPath ->
            runCatching {
                File(resolvedPath).setLastModified(timestamp)
            }.onFailure { error ->
                Timber.w(error, "Could not set exported file modification date for $resolvedPath")
            }.getOrDefault(false)
        } ?: false

        val scannedUri = path?.let { resolvedPath ->
            withTimeoutOrNull(15_000L) {
                suspendCancellableCoroutine<Uri?> { continuation ->
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(resolvedPath),
                        arrayOf(mimeType),
                    ) { _, scanned ->
                        if (continuation.isActive) continuation.resume(scanned)
                    }
                }
            }
        }

        val indexedUri = scannedUri ?: mediaStoreUri
        val rowUpdated = indexedUri?.let { itemUri ->
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DATE_TAKEN, timestamp)
                    put(MediaStore.MediaColumns.DATE_MODIFIED, timestamp / 1000L)
                }
                context.contentResolver.update(itemUri, values, null, null) > 0
            }.onFailure { error ->
                Timber.w(error, "Could not update MediaStore capture date for $itemUri")
            }.getOrDefault(false)
        } ?: false

        Timber.i(
            "MOMENT_EXPORT_DATE_RESULT uri=$uri path=$path pathUpdated=$pathUpdated " +
                "scannedUri=${scannedUri ?: "<null>"} rowUpdated=$rowUpdated timestamp=$timestamp",
        )
        return pathUpdated || rowUpdated
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    fun saveImageToPictures(
        fileName: String,
        mimeType: String,
        subDir: String,
        write: (OutputStream) -> Unit,
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$subDir")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        var uri: Uri? = null
        return try {
            uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("MediaStore insert returned null")

            resolver.openOutputStream(uri)?.use(write)
                ?: throw IOException("Could not open output stream for $uri")

            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            Timber.e(e, "Error saving image to pictures")
            uri?.let {
                try {
                    resolver.delete(it, null, null)
                } catch (deleteError: Exception) {
                    Timber.e(deleteError, "Error deleting pending image $it")
                }
            }
            null
        }
    }

    /**
     * Deletes an imported item from shared storage after its encrypted vault copy is committed.
     *
     * The result intentionally exposes the resolved URI/path and failure reason so the import
     * flow can report whether deletion was skipped, performed, or handed to Android for consent.
     */
    fun deleteFile(fileUri: Uri): Boolean = deleteFileWithResult(fileUri).deleted

    fun deleteFileWithResult(fileUri: Uri): ExternalFileDeleteResult {
        var mediaStoreUri: Uri? = null
        var realPath: String? = null
        var allFilesAccess = false
        var manageMedia = false
        return try {
            val resolver = context.contentResolver
            mediaStoreUri = resolveMediaStoreUri(fileUri)
            val resolvedPath = resolveRealPath(fileUri, mediaStoreUri)
            realPath = resolvedPath

            allFilesAccess = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                Environment.isExternalStorageManager()
            manageMedia = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                MediaStore.canManageMedia(context)
            Timber.i(
                "MOMENT_IMPORT_DELETE_TRACE sourceUri=$fileUri authority=${fileUri.authority} " +
                    "mediaStoreUri=$mediaStoreUri resolvedPath=${realPath ?: "<null>"} " +
                    "allFilesAccess=$allFilesAccess manageMedia=$manageMedia",
            )

            var directDeleteFailure: String? = null
            if (resolvedPath != null) {
                val directDelete = runCatching { File(resolvedPath).delete() }
                if (directDelete.getOrDefault(false)) {
                    val selection = "${MediaStore.MediaColumns.DATA}=?"
                    var mediaStoreCleanupFailed = false
                    var mediaStoreRowsRemoved = 0
                    val mimeType = runCatching {
                        resolver.getType(fileUri) ?: mediaStoreUri?.let(resolver::getType)
                    }.getOrNull()
                    val collections = when {
                        mimeType?.startsWith("image/") == true ->
                            listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
                        mimeType?.startsWith("video/") == true ->
                            listOf(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                        else -> listOf(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        )
                    }
                    collections.forEach { collection ->
                        runCatching {
                            mediaStoreRowsRemoved += resolver.delete(
                                collection,
                                selection,
                                arrayOf(resolvedPath),
                            )
                        }.onFailure { error ->
                            mediaStoreCleanupFailed = true
                            Timber.w(error, "Could not immediately remove the MediaStore row for $realPath")
                        }
                    }

                    val cleanupMediaStoreUri = mediaStoreUri
                    if (mediaStoreRowsRemoved > 0) {
                        mediaStoreCleanupFailed = false
                    } else if (cleanupMediaStoreUri != null) {
                        val rowStillExists = runCatching {
                            resolver.query(
                                cleanupMediaStoreUri,
                                arrayOf(BaseColumns._ID),
                                null,
                                null,
                                null,
                            )?.use { cursor -> cursor.moveToFirst() } ?: true
                        }.getOrDefault(true)
                        mediaStoreCleanupFailed = rowStillExists
                        if (rowStillExists) {
                            Timber.w(
                                "Physical source file was removed but the MediaStore row still exists: $mediaStoreUri",
                            )
                        }
                    }

                    MediaScannerConnection.scanFile(context, arrayOf(resolvedPath), null, null)
                    if (!mediaStoreCleanupFailed) {
                        return ExternalFileDeleteResult(
                            deleted = true,
                            mediaStoreUri = mediaStoreUri,
                            resolvedPath = resolvedPath,
                            reason = null,
                            allFilesAccess = allFilesAccess,
                            manageMedia = manageMedia,
                        ).also { result ->
                            Timber.i(
                                "MOMENT_IMPORT_DELETE_RESULT sourceUri=$fileUri mediaStoreUri=${result.mediaStoreUri} " +
                                    "resolvedPath=${result.resolvedPath ?: "<null>"} deleted=true reason=<none>",
                            )
                        }
                    }
                    directDeleteFailure = "File was removed, but MediaStore index cleanup failed."
                } else {
                    val error = directDelete.exceptionOrNull()
                    directDeleteFailure = error?.let {
                        "File.delete() threw ${it.javaClass.simpleName}: ${it.message ?: "no detail"}"
                    } ?: "File.delete() returned false for the resolved shared-storage path: $resolvedPath"
                }
            } else {
                directDeleteFailure = "No safe shared-storage path was resolved from MediaStore DATA or the document ID."
            }

            // MediaStore remains the authoritative fallback. On Android 11+, the caller can
            // submit this canonical item URI through createDeleteRequest when direct deletion
            // is restricted by scoped storage.
            val canonicalMediaStoreUri = mediaStoreUri
            if (canonicalMediaStoreUri != null) {
                val directMediaStoreDelete = runCatching {
                    resolver.delete(canonicalMediaStoreUri, null, null) > 0
                }
                if (directMediaStoreDelete.getOrDefault(false)) {
                    if (resolvedPath != null) {
                        MediaScannerConnection.scanFile(context, arrayOf(resolvedPath), null, null)
                    }
                    return ExternalFileDeleteResult(
                        deleted = true,
                        mediaStoreUri = canonicalMediaStoreUri,
                        resolvedPath = resolvedPath,
                        reason = null,
                        allFilesAccess = allFilesAccess,
                        manageMedia = manageMedia,
                    ).also { result ->
                        Timber.i(
                            "MOMENT_IMPORT_DELETE_RESULT sourceUri=$fileUri mediaStoreUri=${result.mediaStoreUri} " +
                                "resolvedPath=${result.resolvedPath ?: "<null>"} deleted=true reason=<none>",
                        )
                    }
                }
                val error = directMediaStoreDelete.exceptionOrNull()
                val reason = buildString {
                    append(directDeleteFailure.orEmpty())
                    append(" MediaStore ContentResolver.delete did not delete the item")
                    if (error != null) {
                        append(" (${error.javaClass.simpleName}: ${error.message ?: "no detail"})")
                    } else {
                        append(" (returned 0; Android system delete consent may be required)")
                    }
                }
                return ExternalFileDeleteResult(
                    deleted = false,
                    mediaStoreUri = canonicalMediaStoreUri,
                    resolvedPath = resolvedPath,
                    reason = reason,
                    allFilesAccess = allFilesAccess,
                    manageMedia = manageMedia,
                ).also { result ->
                    Timber.w(
                        "MOMENT_IMPORT_DELETE_RESULT sourceUri=$fileUri mediaStoreUri=${result.mediaStoreUri} " +
                            "resolvedPath=${result.resolvedPath ?: "<null>"} deleted=false reason=${result.reason}",
                    )
                }
            }

            val documentDeleted = runCatching {
                DocumentFile.fromSingleUri(context, fileUri)?.delete() == true
            }
            if (documentDeleted.getOrDefault(false)) {
                ExternalFileDeleteResult(
                    deleted = true,
                    mediaStoreUri = null,
                    resolvedPath = realPath,
                    reason = null,
                    allFilesAccess = allFilesAccess,
                    manageMedia = manageMedia,
                )
            } else {
                val error = documentDeleted.exceptionOrNull()
                ExternalFileDeleteResult(
                    deleted = false,
                    mediaStoreUri = null,
                    resolvedPath = realPath,
                    reason = buildString {
                        append(directDeleteFailure.orEmpty())
                        append(" DocumentFile.delete() did not remove the source")
                        if (error != null) append(" (${error.javaClass.simpleName}: ${error.message ?: "no detail"})")
                    },
                    allFilesAccess = allFilesAccess,
                    manageMedia = manageMedia,
                )
            }
        } catch (e: SecurityException) {
            val reason = "SecurityException: ${e.message ?: "permission denied"}"
            Timber.w(e, "Permission denied while deleting imported source: $fileUri")
            ExternalFileDeleteResult(
                deleted = false,
                mediaStoreUri = mediaStoreUri,
                resolvedPath = realPath,
                reason = reason,
                allFilesAccess = allFilesAccess,
                manageMedia = manageMedia,
            )
        } catch (e: Exception) {
            val reason = "${e.javaClass.simpleName}: ${e.message ?: "unexpected deletion error"}"
            Timber.e(e, "Error deleting external file at $fileUri")
            ExternalFileDeleteResult(
                deleted = false,
                mediaStoreUri = mediaStoreUri,
                resolvedPath = realPath,
                reason = reason,
                allFilesAccess = allFilesAccess,
                manageMedia = manageMedia,
            )
        }.also { result ->
            Timber.i(
                "MOMENT_IMPORT_DELETE_RESULT sourceUri=$fileUri mediaStoreUri=${result.mediaStoreUri} " +
                    "resolvedPath=${result.resolvedPath ?: "<null>"} deleted=${result.deleted} " +
                    "allFilesAccess=${result.allFilesAccess} manageMedia=${result.manageMedia} " +
                    "reason=${result.reason ?: "<none>"}",
            )
        }
    }

    private fun resolveMediaStoreUri(sourceUri: Uri): Uri? {
        if (sourceUri.scheme != "content") return null
        val resolver = context.contentResolver

        if (sourceUri.authority == MediaStore.AUTHORITY) {
            val segments = sourceUri.pathSegments
            val filesIndex = segments.indexOf("file")
            val fileId = segments.getOrNull(filesIndex + 1)?.toLongOrNull()
            if (filesIndex >= 0 && fileId != null) {
                val queriedMimeType = runCatching {
                    resolver.query(
                        sourceUri,
                        arrayOf(MediaStore.MediaColumns.MIME_TYPE),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        val mimeColumn = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                        if (mimeColumn >= 0 && cursor.moveToFirst()) cursor.getString(mimeColumn) else null
                    }
                }.onFailure { error ->
                    Timber.w(error, "Could not query MIME type for MediaStore Files item $sourceUri")
                }.getOrNull()
                val mimeType = runCatching { resolver.getType(sourceUri) }.getOrNull() ?: queriedMimeType
                val typedCollection = when {
                    mimeType?.startsWith("image/") == true -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    mimeType?.startsWith("video/") == true -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else -> null
                }
                if (typedCollection != null) {
                    return ContentUris.withAppendedId(typedCollection, fileId)
                }

                // Some OEM Files providers omit MIME_TYPE on /file/<id> even though the typed
                // image/video view exposes the underlying media row. Probe both typed views and
                // accept only the one that returns an image/* or video/* MIME type.
                val typedCandidates = listOf(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                )
                typedCandidates.forEach { collection ->
                    val candidate = ContentUris.withAppendedId(collection, fileId)
                    val candidateMime = runCatching {
                        resolver.getType(candidate) ?: resolver.query(
                            candidate,
                            arrayOf(MediaStore.MediaColumns.MIME_TYPE),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            val mimeColumn = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                            if (mimeColumn >= 0 && cursor.moveToFirst()) cursor.getString(mimeColumn) else null
                        }
                    }.getOrNull()
                    val matchesCollection = when (collection) {
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI -> candidateMime?.startsWith("image/") == true
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI -> candidateMime?.startsWith("video/") == true
                        else -> false
                    }
                    Timber.i(
                        "MOMENT_IMPORT_DELETE_TYPED_URI_PROBE sourceUri=$sourceUri " +
                            "candidate=$candidate mimeType=${candidateMime ?: "<null>"} matched=$matchesCollection",
                    )
                    if (matchesCollection) return candidate
                }

                // Preserve the valid Files URI as a last-resort deletion candidate; if Android
                // rejects it, MainTabsScreen will report that the typed URI could not be resolved.
                return sourceUri
            }

            // Typed image/video item URIs are already canonical. A /picker/ URI is not: let
            // MediaStore translate it to the backing item URI rather than passing it unchanged.
            if ("images" in segments || "video" in segments) return sourceUri
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            MediaStore.getMediaUri(context, sourceUri)
        }.onFailure { error ->
            Timber.d(error, "No equivalent MediaStore URI for source $sourceUri")
        }.getOrNull()
    }

    private fun resolveRealPath(sourceUri: Uri, mediaStoreUri: Uri?): String? {
        val resolver = context.contentResolver
        val documentId = if (DocumentsContract.isDocumentUri(context, sourceUri)) {
            runCatching { DocumentsContract.getDocumentId(sourceUri) }.getOrNull()
        } else {
            null
        }

        // Some custom pickers return MediaStore.Files item URIs (/external/file/<id>).
        // Query the corresponding image/video item URIs too, because OEM providers can expose
        // DATA on the typed collection even when the Files collection omits it.
        val candidates = LinkedHashSet<Uri>().apply {
            mediaStoreUri?.let(::add)
            add(sourceUri)

            if (sourceUri.authority == MediaStore.AUTHORITY) {
                sourceUri.lastPathSegment?.toLongOrNull()?.let { mediaId ->
                    add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId))
                    add(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId))
                }
            }

            val documentParts = documentId?.split(':', limit = 2)
            val documentMediaId = documentParts?.getOrNull(1)?.toLongOrNull()
            when (documentParts?.firstOrNull()) {
                "image" -> documentMediaId?.let {
                    add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it))
                }
                "video" -> documentMediaId?.let {
                    add(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it))
                }
            }
        }

        candidates.forEach { candidate ->
            val path = runCatching {
                resolver.query(
                    candidate,
                    arrayOf(MediaStore.MediaColumns.DATA),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    val dataColumn = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (dataColumn >= 0 && cursor.moveToFirst()) cursor.getString(dataColumn) else null
                }
            }.onFailure { error ->
                Timber.d(error, "Could not query the physical path for $candidate")
            }.getOrNull()

            val acceptedPath = path?.takeIf(::isSharedMediaPath)
            Timber.i(
                "MOMENT_IMPORT_DELETE_PATH_CANDIDATE uri=$candidate dataPath=${path ?: "<null>"} " +
                    "accepted=${acceptedPath != null}",
            )
            acceptedPath?.let { return it }
        }

        val documentPath = when {
            documentId?.startsWith("raw:") == true ->
                documentId.removePrefix("raw:")
            documentId?.contains(':') == true -> {
                val volumeName = documentId.substringBefore(':')
                val relativePath = documentId.substringAfter(':')
                val storageRoot = if (volumeName.equals("primary", ignoreCase = true)) {
                    Environment.getExternalStorageDirectory()
                } else {
                    // SAF document IDs use the removable volume UUID (for example, XXXX-XXXX).
                    // Resolve it from the app's public external-files mount without assuming
                    // that every export destination lives on primary/emulated storage.
                    context.getExternalFilesDirs(null)
                        .filterNotNull()
                        .firstNotNullOfOrNull { appExternalDirectory ->
                            val appPath = appExternalDirectory.absolutePath
                            val marker = "${File.separator}Android${File.separator}data"
                            val markerIndex = appPath.indexOf(marker)
                            if (markerIndex <= 0) {
                                null
                            } else {
                                File(appPath.substring(0, markerIndex))
                                    .takeIf { it.name.equals(volumeName, ignoreCase = true) }
                            }
                        }
                }
                storageRoot?.let { File(it, relativePath).path }
            }
            else -> null
        }
        documentPath?.takeIf(::isSharedMediaPath)?.let { return it }

        return sourceUri.path?.takeIf {
            sourceUri.scheme == "file" && isSharedMediaPath(it)
        }
    }

    /**
     * Restrict path deletion to public external-storage volumes. In particular, never treat a
     * provider's cache/private path as an original gallery file.
     */
    private fun isSharedMediaPath(path: String): Boolean {
        if (!File(path).isAbsolute) return false

        return runCatching {
            val canonicalPath = File(path).canonicalPath
            val restrictedSegments = listOf(
                "${File.separator}Android${File.separator}data${File.separator}",
                "${File.separator}Android${File.separator}obb${File.separator}",
            )
            if (restrictedSegments.any(canonicalPath::contains)) {
                return@runCatching false
            }

            val externalRoots = mutableListOf(
                Environment.getExternalStorageDirectory().canonicalFile,
            )
            context.getExternalFilesDirs(null).filterNotNull().forEach { appExternalDirectory ->
                val appPath = appExternalDirectory.canonicalPath
                val appDataMarker = "${File.separator}Android${File.separator}data"
                val markerIndex = appPath.indexOf(appDataMarker)
                if (markerIndex > 0) {
                    externalRoots += File(appPath.substring(0, markerIndex)).canonicalFile
                }
            }

            externalRoots.any { root ->
                canonicalPath == root.path ||
                    canonicalPath.startsWith(root.path + File.separator)
            }
        }.getOrDefault(false)
    }
}

private fun ByteArray.containsSignature(signature: ByteArray): Boolean {
    outer@ for (start in 0..size - signature.size) {
        for (offset in signature.indices) {
            if (this[start + offset] != signature[offset]) continue@outer
        }
        return true
    }

    return false
}
