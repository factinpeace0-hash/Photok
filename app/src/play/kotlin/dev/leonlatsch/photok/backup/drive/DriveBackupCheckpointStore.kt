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

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.io.File
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists only resumable-transfer metadata. OAuth access tokens are never written to disk.
 *
 * The archive must live in app-private files storage (not cache) until the transfer completes.
 * The resumable URL is later used with a fresh OAuth token, so it must remain on Google's
 * HTTPS upload hosts before that token is attached to a request.
 */
@Singleton
class DriveBackupCheckpointStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val archiveDirectory = File(context.filesDir, BACKUP_DIRECTORY).canonicalFile

    data class Checkpoint(
        val archivePath: String,
        val sessionUri: String,
        val totalBytes: Long,
        val driveFileId: String?,
        val accountEmail: String?,
        val contentFingerprint: String? = null,
    ) {
        val archive: File
            get() = File(archivePath)
    }

    fun save(checkpoint: Checkpoint) {
        require(isManagedArchive(checkpoint.archive)) {
            "The backup archive must be stored in Photok's private backup directory."
        }
        require(isTrustedUploadSessionUri(checkpoint.sessionUri)) {
            "The Google Drive upload session URL is invalid."
        }
        require(checkpoint.totalBytes > 0L)
        require(checkpoint.archive.isFile && checkpoint.archive.length() == checkpoint.totalBytes) {
            "The backup archive is missing or changed before its resume checkpoint was saved."
        }
        check(
            preferences.edit().putString(
                KEY_CHECKPOINT,
                JSONObject()
                    .put("archivePath", checkpoint.archive.canonicalPath)
                    .put("sessionUri", checkpoint.sessionUri)
                    .put("totalBytes", checkpoint.totalBytes)
                    .put("driveFileId", checkpoint.driveFileId)
                    .put("accountEmail", checkpoint.accountEmail)
                    .put("contentFingerprint", checkpoint.contentFingerprint)
                    .toString(),
            ).commit(),
        ) {
            "Could not save the backup resume checkpoint."
        }
    }

    fun read(): Checkpoint? {
        val raw = preferences.getString(KEY_CHECKPOINT, null) ?: return null
        val checkpoint = runCatching {
            val json = JSONObject(raw)
            Checkpoint(
                archivePath = json.getString("archivePath"),
                sessionUri = json.getString("sessionUri"),
                totalBytes = json.getLong("totalBytes"),
                driveFileId = json.optString("driveFileId").takeIf { it.isNotBlank() && it != "null" },
                accountEmail = json.optString("accountEmail").takeIf { it.isNotBlank() && it != "null" },
                contentFingerprint = json.optString("contentFingerprint").takeIf { it.isNotBlank() && it != "null" },
            )
        }.getOrNull()
        val isValid = checkpoint?.let {
            isTrustedUploadSessionUri(it.sessionUri) &&
                isManagedArchive(it.archive) &&
                it.totalBytes > 0L &&
                it.archive.isFile &&
                it.archive.length() == it.totalBytes
        } == true
        if (!isValid) {
            clear(deleteArchive = true)
            return null
        }
        return checkpoint
    }

    fun clear(deleteArchive: Boolean = true) {
        // Read the stored path independently of read(): an expired or size-mismatched
        // checkpoint is not resumable, but its private archive still needs cleanup.
        val archiveToDelete = if (deleteArchive) {
            preferences.getString(KEY_CHECKPOINT, null)
                ?.let { raw -> runCatching { File(JSONObject(raw).getString("archivePath")) }.getOrNull() }
                ?.takeIf(::isManagedArchive)
        } else {
            null
        }

        val cleared = preferences.edit().remove(KEY_CHECKPOINT).commit()
        if (cleared) archiveToDelete?.delete()
    }

    private fun isManagedArchive(file: File): Boolean = runCatching {
        file.canonicalFile.parentFile == archiveDirectory
    }.getOrDefault(false)

    private fun isTrustedUploadSessionUri(value: String): Boolean = runCatching {
        val uri = URI(value)
        val host = uri.host ?: return@runCatching false
        uri.scheme.equals("https", ignoreCase = true) &&
            (host.equals(GOOGLE_APIS_HOST, ignoreCase = true) ||
                host.endsWith(".$GOOGLE_APIS_HOST", ignoreCase = true)) &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port == HTTPS_PORT)
    }.getOrDefault(false)

    companion object {
        private const val PREFERENCES_NAME = "drive_backup_checkpoint"
        private const val KEY_CHECKPOINT = "checkpoint"
        private const val BACKUP_DIRECTORY = "drive-backups"
        private const val GOOGLE_APIS_HOST = "googleapis.com"
        private const val HTTPS_PORT = 443
    }
}
