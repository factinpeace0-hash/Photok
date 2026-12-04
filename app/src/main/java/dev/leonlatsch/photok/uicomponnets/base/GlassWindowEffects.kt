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
    val radius = 28f * density
    val radii = if (topCornersOnly) {
        floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
    } else {
        FloatArray(8) { radius }
    }

    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(
            if (isDark) Color.argb(218, 29, 32, 38)
            else Color.argb(232, 246, 248, 252)
        )
        cornerRadii = radii
        setStroke(
            max(1, density.roundToInt()),
            if (isDark) Color.argb(82, 255, 255, 255)
            else Color.argb(125, 255, 255, 255)
        )
    }
}

internal fun Window.applyGlassBlurBehind(
    blurRadiusPx: Int,
    dimAmount: Float,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

    val attributes = attributes
    attributes.flags = attributes.flags or
        WindowManager.LayoutParams.FLAG_DIM_BEHIND or
        WindowManager.LayoutParams.FLAG_BLUR_BEHIND
    attributes.dimAmount = dimAmount.coerceIn(0f, 1f)
    attributes.setBlurBehindRadius(blurRadiusPx.coerceAtLeast(0))
    this.attributes = attributes
}
