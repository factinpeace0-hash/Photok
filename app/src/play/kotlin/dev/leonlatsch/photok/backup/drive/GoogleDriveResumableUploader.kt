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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Uploads an already-encrypted Photok archive to Drive using Google's resumable protocol.
 *
 * The session URI is returned to the caller so it can be persisted alongside the local
 * archive and reused after process death. Access tokens are deliberately never persisted here.
 */
@Singleton
class GoogleDriveResumableUploader @Inject constructor() {

    data class Session(
        val uri: String,
        val driveFileId: String?,
        val totalBytes: Long,
    )

    data class Result(
        val driveFileId: String,
        val uploadedBytes: Long,
        val totalBytes: Long,
        val md5Checksum: String?,
    )

    data class ExistingBackup(
        val driveFileId: String,
        val contentFingerprint: String?,
        val totalBytes: Long,
        val md5Checksum: String?,
    )

    sealed interface Status {
        data class Incomplete(val nextByte: Long) : Status
        data class Complete(val result: Result) : Status
    }

    suspend fun findExistingBackup(accessToken: String): ExistingBackup? =
        withContext(Dispatchers.IO) {
            val query = "name = '$BACKUP_FILE_NAME' and appProperties has { key = 'photokBackup' and value = 'true' } and trashed = false"
            val endpoint = "$DRIVE_FILES_URL?q=${URLEncoder.encode(query, "UTF-8")}" +
                "&spaces=drive&pageSize=1&orderBy=modifiedTime%20desc&fields=files(id,name,size,md5Checksum,appProperties)"
            val connection = URL(endpoint).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = CONNECT_TIMEOUT_MS
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                val code = connection.responseCode
                if (code !in 200..299) throw httpError(connection, code, "Could not find the existing Photok backup")
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val file = JSONObject(body).optJSONArray("files")?.optJSONObject(0) ?: return@withContext null
                val id = file.optString("id").takeIf { it.isNotBlank() && it != "null" }
                    ?: return@withContext null
                val properties = file.optJSONObject("appProperties")
                ExistingBackup(
                    driveFileId = id,
                    contentFingerprint = properties?.optString("contentFingerprint")
                        ?.takeIf { it.isNotBlank() && it != "null" },
                    totalBytes = file.optString("size").toLongOrNull() ?: 0L,
                    md5Checksum = file.optString("md5Checksum").takeIf { it.isNotBlank() && it != "null" },
                )
            } finally {
                connection.disconnect()
            }
        }

    suspend fun findExistingBackupFileId(accessToken: String): String? =
        findExistingBackup(accessToken)?.driveFileId

    /**
     * Downloads only the latest immutable snapshot. Used while preparing the next delta.
     * It deliberately does not expand the chain, so a small daily delta does not need to
     * download the entire historical media library before upload.
     */
    suspend fun downloadLatestBackupSnapshot(
        accessToken: String,
        destination: File,
    ): File = withContext(Dispatchers.IO) {
        val fileId = findExistingBackupFileId(accessToken)
            ?: throw IOException("No Photok cloud backup was found in this Google account.")
        downloadBackupFileById(accessToken, fileId, destination)
    }

    suspend fun downloadBackupSnapshot(
        accessToken: String,
        driveFileId: String,
        destination: File,
    ): File = downloadBackupFileById(accessToken, driveFileId, destination)

    /**
     * Downloads the latest snapshot and its immutable ancestors, then reconstructs a normal
     * V7 ZIP archive. Existing restore code therefore continues to consume a regular archive.
     */
    suspend fun downloadLatestBackup(
        accessToken: String,
        destination: File,
    ): File = withContext(Dispatchers.IO) {
        val latestId = findExistingBackupFileId(accessToken)
            ?: throw IOException("No Photok cloud backup was found in this Google account.")
        val parent = destination.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("Could not prepare temporary restore storage.")
        }
        if (destination.exists() && !destination.delete()) {
            throw IOException("Could not clear the previous temporary restore file.")
        }

        val chainFiles = mutableListOf<File>()
        val visited = mutableSetOf<String>()
        try {
            var nextId: String? = latestId
            repeat(MAX_BACKUP_CHAIN_DEPTH) { index ->
                val id = nextId ?: return@repeat
                if (!visited.add(id)) throw IOException("The cloud backup snapshot chain contains a cycle.")
                val chainFile = File(parent, destination.name + ".chain-" + index)
                chainFile.delete()
                downloadBackupFileById(accessToken, id, chainFile)
                chainFiles += chainFile
                nextId = readBaseBackupId(chainFile)
            }
            if (nextId != null) {
                throw IOException("The cloud backup history is too deep to restore safely.")
            }
            if (chainFiles.isEmpty()) throw IOException("The Google Drive backup chain is empty.")
            val chainBytes = chainFiles.fold(0L) { total, file ->
                Math.addExact(total, file.length())
            }
            val availableBytes = parent?.usableSpace ?: Long.MAX_VALUE
            if (availableBytes < Math.addExact(chainBytes, RESTORE_STORAGE_RESERVE_BYTES)) {
                throw IOException(
                    "There is not enough free storage to reconstruct this incremental backup. Free up space and try again.",
                )
            }
            mergeSnapshotChain(chainFiles, destination)
            destination
        } finally {
            chainFiles.forEach { it.delete() }
        }
    }

    private suspend fun downloadBackupFileById(
        accessToken: String,
        fileId: String,
        destination: File,
    ): File = withContext(Dispatchers.IO) {
        val metadataConnection = URL("$DRIVE_FILES_URL/$fileId?fields=id,name,size,md5Checksum,appProperties")
            .openConnection() as HttpURLConnection
        val metadata = try {
            metadataConnection.requestMethod = "GET"
            metadataConnection.connectTimeout = CONNECT_TIMEOUT_MS
            metadataConnection.readTimeout = CONNECT_TIMEOUT_MS
            metadataConnection.setRequestProperty("Authorization", "Bearer $accessToken")
            val code = metadataConnection.responseCode
            if (code !in 200..299) throw httpError(metadataConnection, code, "Could not inspect the Photok backup")
            JSONObject(metadataConnection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            metadataConnection.disconnect()
        }

        require(metadata.optString("name") == BACKUP_FILE_NAME) {
            "The selected Drive file is not a Photok backup."
        }
        require(metadata.optJSONObject("appProperties")?.optString("photokBackup") == "true") {
            "The selected Drive file is not marked as a Photok backup."
        }
        val expectedBytes = metadata.optString("size").toLongOrNull()
            ?: throw IOException("Google Drive did not provide the backup size.")
        require(expectedBytes > 0L) { "The Google Drive backup is empty." }
        val expectedMd5 = metadata.optString("md5Checksum").takeIf { it.isNotBlank() && it != "null" }
            ?: throw IOException("Google Drive did not provide a checksum for this backup.")

        val parent = destination.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("Could not prepare temporary restore storage.")
        }
        val partial = File(destination.parentFile, destination.name + ".download")
        partial.delete()
        val connection = URL("$DRIVE_FILES_URL/$fileId?alt=media").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = CONNECT_TIMEOUT_MS
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            val code = connection.responseCode
            if (code !in 200..299) throw httpError(connection, code, "Could not download the Photok backup")

            val digest = MessageDigest.getInstance("MD5")
            var downloaded = 0L
            connection.inputStream.use { input ->
                partial.outputStream().buffered(128 * 1024).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        downloaded += count
                        if (downloaded > expectedBytes) {
                            throw IOException("The downloaded backup is larger than Google Drive reported.")
                        }
                    }
                }
            }
            if (downloaded != expectedBytes) {
                throw IOException("The downloaded backup is incomplete. Try again on a stable connection.")
            }
            val actualMd5 = digest.digest().toHex()
            if (!actualMd5.equals(expectedMd5, ignoreCase = true)) {
                throw IOException("Google Drive backup checksum verification failed.")
            }
            if (destination.exists() && !destination.delete()) {
                throw IOException("Could not replace the previous temporary restore file.")
            }
            if (!partial.renameTo(destination)) {
                throw IOException("Could not finalize the downloaded backup.")
            }
            destination
        } catch (error: Exception) {
            partial.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun readBaseBackupId(archive: File): String? =
        ZipInputStream(archive.inputStream().buffered(64 * 1024)).use { zip ->
            require(zip.nextEntry?.name == "meta.json") {
                "A cloud backup snapshot has an invalid header."
            }
            val bytes = zip.readBounded(MAX_HEADER_BYTES)
            val header = JSONObject(String(bytes, Charsets.UTF_8))
            require(
                header.optInt("backupVersion") == CLOUD_BACKUP_VERSION &&
                    header.optInt("backupGeneration") in 0..MAX_BACKUP_GENERATION,
            ) {
                "The cloud backup snapshot header is not supported."
            }
            header.optString("baseBackupId")
                .takeIf { it.isNotBlank() && it != "null" }
                ?.also { id ->
                    require(id.matches(DRIVE_FILE_ID_PATTERN)) {
                        "The cloud backup contains an invalid ancestor reference."
                    }
                }
        }

    private fun mergeSnapshotChain(chainFiles: List<File>, destination: File) {
        val opened = chainFiles.map { ZipFile(it) }
        val metadataNames = listOf(
            "meta.json",
            "manifest.crypt",
            "manifest.mac",
            CloudBackupArchiveBuilder.MEDIA_INDEX_FILE_NAME,
            CloudBackupArchiveBuilder.MEDIA_INDEX_MAC_FILE_NAME,
        )
        val mediaEntries = linkedMapOf<String, Pair<ZipFile, ZipEntry>>()
        try {
            opened.forEach { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory || entry.name in metadataNames) continue
                    if (entry.name.contains('/') || entry.name.contains('\\') || entry.name == "." || entry.name == "..") {
                        throw IOException("The cloud backup contains an invalid media entry name.")
                    }
                    mediaEntries.putIfAbsent(entry.name, zip to entry)
                }
            }

            val merged = File(destination.parentFile, destination.name + ".merged")
            merged.delete()
            ZipOutputStream(merged.outputStream().buffered(128 * 1024)).use { output ->
                output.setLevel(Deflater.NO_COMPRESSION)
                val latest = opened.first()
                metadataNames.forEach { name ->
                    val entry = latest.getEntry(name) ?: return@forEach
                    output.putNextEntry(ZipEntry(name))
                    latest.getInputStream(entry).use { it.copyTo(output, 128 * 1024) }
                    output.closeEntry()
                }
                mediaEntries.forEach { (name, source) ->
                    output.putNextEntry(ZipEntry(name))
                    source.first.getInputStream(source.second).use { it.copyTo(output, 128 * 1024) }
                    output.closeEntry()
                }
            }
            if (destination.exists() && !destination.delete()) {
                merged.delete()
                throw IOException("Could not replace the downloaded cloud backup.")
            }
            if (!merged.renameTo(destination)) {
                merged.delete()
                throw IOException("Could not finalize the reconstructed cloud backup.")
            }
        } finally {
            opened.forEach { runCatching { it.close() } }
        }
    }

    private fun InputStream.readBounded(maxBytes: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            if (output.size() + count > maxBytes) throw IOException("Cloud backup header is too large.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it.toInt() and 0xff) }


    suspend fun createSession(
        archive: File,
        accessToken: String,
        existingDriveFileId: String? = null,
        contentFingerprint: String? = null,
    ): Session = withContext(Dispatchers.IO) {
        require(archive.isFile && archive.length() > 0L) { "Backup archive is missing or empty." }
        require(accessToken.isNotBlank()) { "Google authorization is required." }

        val endpoint = if (existingDriveFileId.isNullOrBlank()) {
            "$DRIVE_UPLOAD_URL?uploadType=resumable&fields=id,name,size,md5Checksum"
        } else {
            "$DRIVE_UPLOAD_URL/$existingDriveFileId?uploadType=resumable&fields=id,name,size,md5Checksum"
        }
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            if (!existingDriveFileId.isNullOrBlank()) {
                connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            }
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = CONNECT_TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("X-Upload-Content-Type", ARCHIVE_MIME_TYPE)
            connection.setRequestProperty("X-Upload-Content-Length", archive.length().toString())

            val metadata = JSONObject()
                .put("name", BACKUP_FILE_NAME)
                .put("mimeType", ARCHIVE_MIME_TYPE)
                .put(
                    "description",
                    "Encrypted Photok backup snapshot. Earlier snapshots may be required to restore unchanged media; keep them in Google Drive.",
                )
                .put(
                    "appProperties",
                    JSONObject()
                        .put("photokBackup", "true")
                        .apply {
                            contentFingerprint?.let { put("contentFingerprint", it) }
                        },
                )
            val metadataBytes = metadata.toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(metadataBytes.size)
            connection.outputStream.use { it.write(metadataBytes) }

            val code = connection.responseCode
            if (code !in 200..299) throw httpError(connection, code, "Could not start Drive upload")
            val sessionUri = connection.getHeaderField("Location")
                ?: throw IOException("Google Drive did not return a resumable upload session.")
            validateSessionUri(sessionUri)

            Session(
                uri = sessionUri,
                driveFileId = existingDriveFileId,
                totalBytes = archive.length(),
            )
        } finally {
            connection.disconnect()
        }
    }

    suspend fun queryStatus(
        session: Session,
        accessToken: String,
    ): Status = withContext(Dispatchers.IO) {
        validateSessionUri(session.uri)
        val connection = URL(session.uri).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = "PUT"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = CONNECT_TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            connection.setFixedLengthStreamingMode(0)
            connection.setRequestProperty("Content-Range", "bytes */${session.totalBytes}")

            val code = connection.responseCode
            when (code) {
                308 -> Status.Incomplete(nextByte(connection.getHeaderField("Range")))
                200, 201 -> Status.Complete(parseResult(connection, session))
                404, 410 -> throw UploadSessionExpiredException()
                else -> throw httpError(connection, code, "Could not recover Drive upload")
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun upload(
        archive: File,
        session: Session,
        accessToken: String,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result = withContext(Dispatchers.IO) {
        require(archive.isFile && archive.length() == session.totalBytes) {
            "The local backup archive changed after upload was prepared."
        }
        validateSessionUri(session.uri)

        val expectedMd5 = archive.inputStream().use { input ->
            val digest = MessageDigest.getInstance("MD5")
            val digestBuffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(digestBuffer)
                if (count < 0) break
                digest.update(digestBuffer, 0, count)
            }
            digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
        var offset = when (val status = queryStatus(session, accessToken)) {
            is Status.Incomplete -> status.nextByte
            is Status.Complete -> {
                verifyChecksum(expectedMd5, status.result)
                return@withContext status.result
            }
        }.coerceIn(0L, session.totalBytes)
        var stagnantResponses = 0

        onProgress(offset, session.totalBytes)

        RandomAccessFile(archive, "r").use { input ->
            val buffer = ByteArray(CHUNK_SIZE)
            while (offset < session.totalBytes) {
                input.seek(offset)
                val count = minOf(buffer.size.toLong(), session.totalBytes - offset).toInt()
                input.readFully(buffer, 0, count)

                val connection = URL(session.uri).openConnection() as HttpURLConnection
                val responseCode: Int
                try {
                    connection.instanceFollowRedirects = false
                    connection.requestMethod = "PUT"
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = CONNECT_TIMEOUT_MS
                    connection.doOutput = true
                    connection.setRequestProperty("Authorization", "Bearer $accessToken")
                    connection.setRequestProperty("Content-Type", ARCHIVE_MIME_TYPE)
                    connection.setFixedLengthStreamingMode(count)
                    connection.setRequestProperty(
                        "Content-Range",
                        "bytes $offset-${offset + count - 1}/${session.totalBytes}",
                    )
                    connection.outputStream.use { it.write(buffer, 0, count) }
                    responseCode = connection.responseCode

                    when (responseCode) {
                        200, 201 -> {
                            val result = parseResult(connection, session)
                            verifyChecksum(expectedMd5, result)
                            onProgress(session.totalBytes, session.totalBytes)
                            return@withContext result
                        }
                        308 -> {
                            val serverOffset = nextByte(connection.getHeaderField("Range"))
                            if (serverOffset < offset) {
                                throw IOException("Drive returned an upload offset older than the confirmed checkpoint.")
                            }
                            if (serverOffset == offset && serverOffset < session.totalBytes) {
                                stagnantResponses++
                                if (stagnantResponses > MAX_STAGNANT_CHUNKS) {
                                    throw IOException("Drive did not accept the next upload chunk.")
                                }
                            } else {
                                stagnantResponses = 0
                                offset = serverOffset.coerceAtMost(session.totalBytes)
                                onProgress(offset, session.totalBytes)
                            }
                        }
                        404, 410 -> throw UploadSessionExpiredException()
                        else -> throw httpError(connection, responseCode, "Drive chunk upload failed")
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }

        when (val status = queryStatus(session, accessToken)) {
            is Status.Complete -> status.result.also { verifyChecksum(expectedMd5, it) }
            is Status.Incomplete -> throw IOException("Drive has not confirmed the complete backup.")
        }
    }

    private fun verifyChecksum(expectedMd5: String, result: Result) {
        val remoteMd5 = result.md5Checksum
            ?: throw IOException("Google Drive completed the upload without providing a checksum.")
        if (!remoteMd5.equals(expectedMd5, ignoreCase = true)) {
            throw IOException("Google Drive checksum verification failed.")
        }
    }

    private fun parseResult(connection: HttpURLConnection, session: Session): Result {
        val body = runCatching {
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        }.getOrDefault("")
        val json = runCatching { JSONObject(body) }.getOrNull()
        val id = json?.optString("id")?.takeIf { it.isNotBlank() && it != "null" }
            ?: session.driveFileId
            ?: throw IOException("Drive completed the upload without returning a file ID.")
        val uploaded = json?.optString("size")?.toLongOrNull() ?: session.totalBytes
        if (uploaded != session.totalBytes) {
            throw IOException("Drive confirmed a backup size that does not match the local archive.")
        }
        return Result(
            driveFileId = id,
            uploadedBytes = uploaded,
            totalBytes = session.totalBytes,
            md5Checksum = json?.optString("md5Checksum")?.takeIf { it.isNotBlank() && it != "null" },
        )
    }

    private fun nextByte(range: String?): Long {
        if (range.isNullOrBlank()) return 0L
        val lastByte = range.substringAfterLast('-').toLongOrNull()
            ?: throw IOException("Google Drive returned an invalid upload range.")
        return lastByte + 1L
    }

    private fun validateSessionUri(uri: String) {
        val parsed = runCatching { URI(uri) }.getOrElse {
            throw IOException("Invalid Google Drive upload session.", it)
        }
        val host = parsed.host
        require(
            parsed.scheme.equals("https", ignoreCase = true) &&
                !host.isNullOrBlank() &&
                (host.equals("googleapis.com", ignoreCase = true) ||
                    host.endsWith(".googleapis.com", ignoreCase = true)) &&
                parsed.userInfo == null &&
                (parsed.port == -1 || parsed.port == HTTPS_PORT),
        ) {
            "Unexpected Google Drive upload session host."
        }
    }

    private fun httpError(
        connection: HttpURLConnection,
        code: Int,
        message: String,
    ): IOException {
        val details = runCatching {
            connection.errorStream?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        Timber.w("Drive API error $code: $details")
        return IOException("$message (HTTP $code).")
    }

    companion object {
        private const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        const val BACKUP_FILE_NAME = "photok_cloud_backup.zip"
        private const val ARCHIVE_MIME_TYPE = "application/zip"
        private const val CHUNK_SIZE = 8 * 1024 * 1024
        private const val MAX_STAGNANT_CHUNKS = 3
        private const val CONNECT_TIMEOUT_MS = 30_000
        private const val HTTPS_PORT = 443
        private const val MAX_BACKUP_CHAIN_DEPTH = 20
        private const val MAX_BACKUP_GENERATION = 19
        private const val CLOUD_BACKUP_VERSION = 7
        private const val MAX_HEADER_BYTES = 64 * 1024
        private const val RESTORE_STORAGE_RESERVE_BYTES = 16L * 1024L * 1024L
        private val DRIVE_FILE_ID_PATTERN = Regex("[A-Za-z0-9_-]{10,256}")
    }
}

class UploadSessionExpiredException : IOException("The Google Drive upload session expired.")
