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

package dev.leonlatsch.photok.transcoding.data

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.os.Build
import android.os.Build.VERSION_CODES
import coil.decode.DataSource
import coil.decode.DecodeUtils
import coil.decode.ImageSource
import coil.drawable.MovieDrawable
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import coil.size.pxOrElse
import dev.leonlatsch.photok.io.VaultFileStorage
import dev.leonlatsch.photok.model.database.entity.PhotoType
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Coil image fetcher decrypting the image on the fly while rendering.
 *
 * Static images are exposed as a stream to Coil instead of being copied into a second full-file
 * ByteArray. Animated formats retain their platform decoder path.
 */
class EncryptedImageFetcher(
    private val vaultFileStorage: VaultFileStorage,
    private val requestData: EncryptedImageRequestData.VaultFile,
    private val options: Options,
    private val context: Context,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        val inputStream = vaultFileStorage.openEncryptedInput(requestData.internalFileName)
            ?: return@withContext null

        val mayBeAnimatedImage = requestData.mimeType == PhotoType.GIF.mimeType ||
            requestData.mimeType == PhotoType.WEBP.mimeType

        if (mayBeAnimatedImage && requestData.playAnimation) {
            val drawable = decodeAnimatedImage(inputStream)
            DrawableResult(
                drawable = drawable,
                isSampled = true,
                dataSource = DataSource.MEMORY,
            )
        } else {
            SourceResult(
                source = ImageSource(
                    source = inputStream.source().buffer(),
                    context = context,
                ),
                mimeType = requestData.mimeType,
                dataSource = DataSource.MEMORY,
            )
        }
    }

    private suspend fun decodeAnimatedImage(inputStream: InputStream) =
        if (Build.VERSION.SDK_INT >= VERSION_CODES.S) {
            val bytes = inputStream.use { it.readBytesSuspending() }
            val source = ImageDecoder.createSource(bytes)
            ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                decoder.setTargetSampleSize(sampleSizeFor(info.size))
            }
        } else {
            @Suppress("DEPRECATION")
            MovieDrawable(inputStream.use { Movie.decodeStream(it) })
        }

    private fun sampleSizeFor(sourceSize: android.util.Size): Int =
        DecodeUtils.calculateInSampleSize(
            srcWidth = sourceSize.width,
            srcHeight = sourceSize.height,
            dstWidth = options.size.width.pxOrElse { sourceSize.width },
            dstHeight = options.size.height.pxOrElse { sourceSize.height },
            scale = options.scale,
        )
}

/** Cancellable chunked read for animated decoders that require a byte-backed source. */
suspend fun InputStream.readBytesSuspending(): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(32 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = read(buffer)
        if (count < 0) break
        if (count > 0) output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
