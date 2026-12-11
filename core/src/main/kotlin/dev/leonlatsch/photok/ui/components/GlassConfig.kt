package dev.leonlatsch.photok.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.itshedimisawi.vitro.Glass

/** Central kill switch for all Vitro-backed glass rendering and backdrop capture. */
const val GLASS_ENABLED = true

/**
 * Shared optical profile for floating Photok controls.
 *
 * The curved bevel, refraction, dispersion and directional highlights are rendered by Vitro's
 * shader. Keep this profile consistent so nearby surfaces can be grouped into one glass pass.
 */
fun photokGlassMaterial(
    blurRadius: Dp = 3.dp,
    interactive: Boolean = false,
    tint: Color = Color.Unspecified,
): Glass = Glass.Regular.copy(
    blurRadius = blurRadius,
    refractionHeight = 15.dp,
    refractionAmount = 25.dp,
    dispersion = 0.032f,
    magnification = 1.018f,
    saturation = 1.16f,
    brightness = 0.30f,
    highlightIntensity = 1.08f,
    lightAngle = -45f,
    shadowRadius = 20.dp,
    shadowOffset = 6.dp,
    shadowOpacity = 0.22f,
    tint = tint,
    isInteractive = interactive,
)

/**
 * Popup glass is intentionally calmer than the navigation lens: deeper backdrop blur,
 * restrained refraction and almost no chromatic dispersion prevent bright edge streaks
 * while keeping the surface visibly liquid.
 */
fun photokPopupGlassMaterial(
    blurRadius: Dp = 14.dp,
    interactive: Boolean = true,
    tint: Color = Color.Unspecified,
): Glass = Glass.Regular.copy(
    blurRadius = blurRadius,
    refractionHeight = 10.dp,
    refractionAmount = 11.dp,
    dispersion = 0.004f,
    magnification = 1.008f,
    saturation = 1.10f,
    brightness = 0.22f,
    highlightIntensity = 0.94f,
    lightAngle = -45f,
    shadowRadius = 16.dp,
    shadowOffset = 4.dp,
    shadowOpacity = 0.18f,
    tint = tint,
    isInteractive = interactive,
)



/**
 * The deeper active navigation lens profile. Keep shared with the minimized import control so
 * both surfaces use the same optical response without changing the navigation glass tuning.
 */
fun photokNavigationIndicatorGlass(tint: Color): Glass = Glass.Regular.copy(
    blurRadius = 2.5.dp,
    refractionHeight = 23.dp,
    refractionAmount = 42.dp,
    dispersion = 0.047f,
    magnification = 1.025f,
    saturation = 1.32f,
    brightness = 0.22f,
    highlightIntensity = 1.28f,
    lightAngle = -45f,
    shadowRadius = 23.dp,
    shadowOffset = 7.dp,
    shadowOpacity = 0.25f,
    tint = tint.copy(alpha = 0.025f),
    isInteractive = true,
)
