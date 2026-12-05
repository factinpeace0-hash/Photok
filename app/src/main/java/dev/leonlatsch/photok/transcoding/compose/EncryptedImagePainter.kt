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

package dev.leonlatsch.photok.transcoding.compose

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import coil.size.SizeResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageRequestData
import dev.leonlatsch.photok.transcoding.compose.model.EncryptedImageLoadPriority
import dev.leonlatsch.photok.transcoding.compose.model.withPriority

/**
 * Coil 2-compatible layout-backed resolver. Requests wait for measured constraints and decode
 * at the rendered size. If the parent is unconstrained, ORIGINAL is returned rather than waiting
 * forever for constraints that may never arrive.
 */
@Stable
class EncryptedImageSizeResolver : SizeResolver, LayoutModifier {
    private val currentConstraints = MutableStateFlow<Constraints?>(null)

    override suspend fun size(): Size {
        val constraints = currentConstraints.first { it != null }
            ?: return Size(Dimension.Undefined, Dimension.Undefined)

        val width = if (constraints.hasBoundedWidth && constraints.maxWidth > 0) {
            Dimension(constraints.maxWidth)
        } else {
            Dimension.Undefined
        }
        val height = if (constraints.hasBoundedHeight && constraints.maxHeight > 0) {
            Dimension(constraints.maxHeight)
        } else {
            Dimension.Undefined
        }
        return Size(width, height)
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        currentConstraints.value = constraints
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.place(0, 0)
        }
    }
}

@Composable
fun rememberEncryptedImageSizeResolver(): EncryptedImageSizeResolver =
    remember { EncryptedImageSizeResolver() }

/** Painter for encrypted images, using the encrypted loader when one is provided. */
@Composable
fun rememberEncryptedImagePainter(
    data: EncryptedImageRequestData,
    @DrawableRes placeholder: Int = R.color.lightGray,
    placeholderMemoryCacheKey: String? = null,
    sizeResolver: SizeResolver? = null,
    priority: EncryptedImageLoadPriority = EncryptedImageLoadPriority.NORMAL,
): AsyncImagePainter {
    val context = LocalContext.current

    return rememberAsyncImagePainter(
        model = ImageRequest.Builder(context)
            .data(data.withPriority(priority))
            .placeholder(placeholder)
            .placeholderMemoryCacheKey(placeholderMemoryCacheKey)
            .apply {
                if (sizeResolver != null) size(sizeResolver)
            }
            .fallback(R.color.design_default_color_error)
            .error(R.color.design_default_color_error)
            .build(),
        imageLoader = LocalEncryptedImageLoader.current ?: LocalContext.current.imageLoader
    )
}
