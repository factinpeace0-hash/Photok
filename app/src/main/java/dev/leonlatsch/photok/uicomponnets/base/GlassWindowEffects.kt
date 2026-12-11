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

package dev.leonlatsch.photok.uicomponnets.base

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Window
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.roundToInt

internal fun Context.createGlassPopupBackground(
    topCornersOnly: Boolean = false,
): GradientDrawable {
    val density = resources.displayMetrics.density
    val isDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    val radius = 36f * density
    val radii = if (topCornersOnly) {
        floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
    } else {
        FloatArray(8) { radius }
    }



    return GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (isDark) {
            intArrayOf(
                Color.argb(112, 255, 255, 255),
                Color.argb(78, 255, 255, 255),
                Color.argb(92, 22, 27, 36),
            )
        } else {
            intArrayOf(
                Color.argb(118, 255, 255, 255),
                Color.argb(82, 255, 255, 255),
                Color.argb(92, 220, 228, 240),
            )
        }
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = radii
        setStroke(
            max(1, density.roundToInt()),
            if (isDark) Color.argb(112, 255, 255, 255)
            else Color.argb(150, 255, 255, 255)
        )
    }
}

/**
 * Apply glass blur to a floating popup's own window background, never to the display behind
 * it. Android clips this blur to the window background drawable, including its rounded corners.
 *
 * Cross-window blur is optional: the platform can disable it for thermal/battery reasons or on
 * unsupported devices. In that case keep the translucent glass drawable and a readable dim.
 */
internal fun Window.applyGlassPopupWindowBlur(
    blurRadiusPx: Int,
    dimAmount: Float,
) {
    val blurEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?.isCrossWindowBlurEnabled == true
        }.getOrDefault(false)
    } else {
        false
    }

    val attributes = attributes
    attributes.flags =
        (attributes.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND) and
            WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
    attributes.dimAmount = if (blurEnabled) {
        dimAmount.coerceIn(0f, 1f)
    } else {
        max(dimAmount, 0.38f).coerceIn(0f, 1f)
    }
    this.attributes = attributes

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            setBackgroundBlurRadius(if (blurEnabled) blurRadiusPx.coerceAtLeast(0) else 0)
        }
    }
}
