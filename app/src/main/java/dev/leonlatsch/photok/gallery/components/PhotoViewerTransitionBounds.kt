/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0
 */

package dev.leonlatsch.photok.gallery.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Keeps the tapped grid cell's window bounds for the viewer's close animation.
 * The value is process-local and is cleared when the matching viewer leaves.
 */
object PhotoViewerTransitionBounds {
    private var photoUuid: String? = null
    private var bounds: Rect? = null
    private var thumbnail: ImageBitmap? = null

    /** Retain the exact already-decoded grid bitmap for the complete shared transition. */
    fun capture(uuid: String, sourceBounds: Rect, thumbnailBitmap: ImageBitmap? = null) {
        val retainedThumbnail = thumbnail.takeIf { photoUuid == uuid }
        photoUuid = uuid
        bounds = sourceBounds
        thumbnail = thumbnailBitmap ?: retainedThumbnail
    }

    fun get(uuid: String): Rect? = bounds.takeIf { photoUuid == uuid }

    fun getThumbnail(uuid: String): ImageBitmap? = thumbnail.takeIf { photoUuid == uuid }

    fun clear(uuid: String) {
        if (photoUuid == uuid) {
            photoUuid = null
            bounds = null
            thumbnail = null
        }
    }
}
