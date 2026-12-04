/*
 * Copyright 2020-2026 Leon Latsch
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.leonlatsch.photok.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

enum class PhotokHaptic {
    MENU_OPEN,
    DRAG_START,
    SEGMENT_TICK,
    EDGE_REACHED,
    CONFIRM,
    REJECT,
    TOGGLE_ON,
    TOGGLE_OFF,
}

/**
 * Requests semantic system haptics. The OS and device actuator choose the actual pulse.
 * No direct Vibrator calls are used, so user haptic settings remain respected.
 */
fun View.performPhotokHaptic(effect: PhotokHaptic) {
    val constant = when (effect) {
        PhotokHaptic.MENU_OPEN -> HapticFeedbackConstants.CONTEXT_CLICK
        PhotokHaptic.DRAG_START -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.DRAG_START
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        PhotokHaptic.SEGMENT_TICK -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        PhotokHaptic.EDGE_REACHED -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        PhotokHaptic.CONFIRM -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        PhotokHaptic.REJECT -> if (Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        PhotokHaptic.TOGGLE_ON -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.TOGGLE_ON
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        PhotokHaptic.TOGGLE_OFF -> if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
    }
    performHapticFeedback(constant)
}
