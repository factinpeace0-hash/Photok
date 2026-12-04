/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0
 */

package dev.leonlatsch.photok.gallery.components

import androidx.compose.ui.geometry.Rect

/**
 * Keeps the tapped grid cell's window bounds for the viewer's close animation.
 * The value is process-local and is cleared when the matching viewer leaves.
 */
object PhotoViewerTransitionBounds {
    private var photoUuid: String? = null
    private var bounds: Rect? = null

    fun capture(uuid: String, sourceBounds: Rect) {
        photoUuid = uuid
        bounds = sourceBounds
    }

    fun get(uuid: String): Rect? = bounds.takeIf { photoUuid == uuid }

    fun clear(uuid: String) {
        if (photoUuid == uuid) {
            photoUuid = null
            bounds = null
        }
    }
}
