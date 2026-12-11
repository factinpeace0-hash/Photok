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

package dev.leonlatsch.photok.uicomponnets.base

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.content.res.Configuration
import android.os.Bundle
import kotlin.math.roundToInt
import android.view.View
import androidx.fragment.app.DialogFragment
import dev.leonlatsch.photok.R
import dev.leonlatsch.photok.uicomponnets.base.createGlassPopupBackground
import dev.leonlatsch.photok.uicomponnets.base.applyGlassPopupWindowBlur

/**
 * Base for all Dialog Fragments.
 * Sets drawables for rounded corners.
 *
 * @since 1.0.0
 * @author Leon Latsch
 */
abstract class BaseDialogFragment : DialogFragment() {

    override fun getTheme(): Int = R.style.MomentPopupDialogTheme

    protected open val nativeStyle: Boolean = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Use the translucent popup window background itself as the rounded native-blur
        // mask. Keep the content root transparent so the glass tint is not drawn twice.
        dialog?.window?.apply {
            if (nativeStyle) {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            } else {
                setBackgroundDrawable(requireContext().createGlassPopupBackground())
                applyGlassPopupWindowBlur(
                    blurRadiusPx = (32f * resources.displayMetrics.density).roundToInt(),
                    dimAmount = 0.24f,
                )
            }
        }
        view.background = if (nativeStyle) {
            val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            val density = resources.displayMetrics.density
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20f * density
                setColor(if (dark) android.graphics.Color.rgb(42, 45, 52) else android.graphics.Color.rgb(242, 243, 246))
                setStroke(
                    maxOf(1, density.roundToInt()),
                    if (dark) android.graphics.Color.argb(36, 255, 255, 255)
                    else android.graphics.Color.argb(30, 0, 0, 0),
                )
            }
        } else {
            ColorDrawable(Color.TRANSPARENT)
        }
    }

}