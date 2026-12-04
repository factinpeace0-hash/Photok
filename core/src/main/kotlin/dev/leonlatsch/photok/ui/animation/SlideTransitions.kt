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

package dev.leonlatsch.photok.ui.animation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith

/** Matches the duration of the fragment navigation slide animations in `res/anim`. */
const val SlideTransitionDuration = 180

/**
 * Navigating forward: the new content slides in from the right, the old one leaves to the left.
 *
 * Meant for the `transitionSpec` of an `AnimatedContent`, like `res/anim/slide_in_from_right` and
 * `res/anim/slide_out_to_left` are for fragment navigation.
 */
fun slideForward(): ContentTransform =
    (fadeIn(tween(150)) + slideInHorizontally(tween(SlideTransitionDuration)) { width -> width / 12 })
        .togetherWith(
            fadeOut(tween(130)) + slideOutHorizontally(tween(SlideTransitionDuration)) { width -> -width / 16 }
        )

/**
 * Navigating backward: the new content slides in from the left, the old one leaves to the right.
 *
 * Meant for the `transitionSpec` of an `AnimatedContent`, like `res/anim/slide_in_from_left` and
 * `res/anim/slide_out_to_right` are for fragment navigation.
 */
fun slideBackward(): ContentTransform =
    (fadeIn(tween(150)) + slideInHorizontally(tween(SlideTransitionDuration)) { width -> -width / 12 })
        .togetherWith(
            fadeOut(tween(130)) + slideOutHorizontally(tween(SlideTransitionDuration)) { width -> width / 16 }
        )

/** Opening a modal screen: the new content slides up from the bottom over the old one. */
fun slideUp(): ContentTransform =
    (fadeIn(tween(150)) + slideInVertically(tween(SlideTransitionDuration)) { height -> height / 12 })
        .togetherWith(fadeOut(tween(130)))

/** Closing a modal screen: the old content slides down and reveals the new one underneath. */
fun slideDown(): ContentTransform =
    EnterTransition.None
        .togetherWith(
            fadeOut(tween(130)) + slideOutVertically(tween(SlideTransitionDuration)) { height -> height / 12 }
        )
