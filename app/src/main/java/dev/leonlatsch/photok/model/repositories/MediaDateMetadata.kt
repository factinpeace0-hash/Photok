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

import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import dev.leonlatsch.photok.model.database.entity.PhotoType
import timber.log.Timber
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Reads capture time without changing or buffering the media payload. The import pipeline
 * opens a separate stream afterwards and passes the untouched source bytes to vault encryption.
 */
internal fun ContentResolver.readOriginalMediaDate(uri: Uri, type: PhotoType): Long? {
    val embeddedDate = runCatching {
        if (type.isVideo) {
            readVideoCreationDate(uri)
        } else {
            openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                val date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                date?.let {
                    parseExifDate(
                        it,
                        exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
                            ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME),
                    )
                }
            }
        }
    }.onFailure { Timber.w(it, "Could not read embedded capture date for $uri") }.getOrNull()

    if (embeddedDate != null && embeddedDate > 0L) return embeddedDate

    // Some providers expose DATE_TAKEN even when the embedded metadata is absent.
    return runCatching {
        query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
            if (column >= 0 && cursor.moveToFirst()) cursor.getLong(column).takeIf { it > 0L } else null
        }
    }.onFailure { Timber.d(it, "Could not query provider capture date for $uri") }.getOrNull()
}

private fun ContentResolver.readVideoCreationDate(uri: Uri): Long? {
    val retriever = MediaMetadataRetriever()
    return try {
        openFileDescriptor(uri, "r")?.use { descriptor ->
            retriever.setDataSource(descriptor.fileDescriptor)
            parseVideoDate(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))
        }
    } finally {
        runCatching { retriever.release() }
    }
}

private fun parseVideoDate(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
}

private fun parseExifDate(value: String, offsetValue: String?): Long? {
    val localDateTime = runCatching {
        LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss"))
    }.getOrNull() ?: return null

    val offset = offsetValue?.takeIf(String::isNotBlank)?.let {
        runCatching { ZoneOffset.of(it) }.getOrNull()
    }
    return localDateTime.atZone(offset ?: ZoneId.systemDefault().rules.getOffset(localDateTime))
        .toInstant()
        .toEpochMilli()
}
