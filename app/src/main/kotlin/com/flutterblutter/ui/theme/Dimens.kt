package com.flutterblutter.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Centralized spacing tokens. Replaces the hard-coded `16.dp` / `20.dp` / `12.dp`
 * values scattered across screens, so the whole app breathes consistently and
 * spacing can be tuned in one place.
 */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
}

/**
 * Centralized sizing tokens for icons, avatars and minimum touch targets
 * (Material accessibility recommends >= 48dp for actionable elements).
 */
object Sizing {
    val iconXs = 20.dp
    val iconSm = 28.dp
    val iconMd = 36.dp
    val iconLg = 48.dp
    val iconHero = 64.dp
    val touchTarget = 48.dp
    val cardCorner = 16.dp
    val chipCorner = 8.dp
}
