package com.flutterblutter.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Color palette for the terminal-style log panel in [com.flutterblutter.ui.analysis.AnalysisScreen].
 *
 * Previously these were hard-coded Color literals scattered inside the screen. They now live
 * in one object so the terminal look is easy to tweak and stays consistent between the
 * severity tints, the message bodies and the panel background.
 *
 * Inspired by the Dracula theme the panel was already mimicking.
 */
object TerminalPalette {
    val background = Color(0xFF090D10)
    val header = Color(0xFF8BE9A8)   // header / green accents
    val dimText = Color(0xFF8B9AA7)  // muted meta text

    // Per-severity tints.
    val normalMessage = Color(0xFF8BE9A8)
    val normalLine = Color(0xFFC8D1D9)
    val warningMessage = Color(0xFFFFC56B)
    val warningLine = Color(0xFFFFC987)
    val errorMessage = Color(0xFFFF8A80)
    val errorLine = Color(0xFFFFAB91)

    // Network status badge.
    val networkOk = Color(0xFF156F3D)
    val networkDown = Color(0xFF9B2C2C)
}
