package com.flutterblutter.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Indication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * A press-to-shrink feedback for tappable cards/rows. Wraps the element in a
 * [MutableInteractionSource] driven scale animation so the UI gives a clear
 * "pressed" affordance without changing the click logic of the caller.
 *
 * Pass the same [interactionSource] you feed to the clickable/Card to keep
 * the pressed state in sync.
 */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pressScale",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Convenience to obtain a remembered interaction source + the local indication,
 * handy for clickable surfaces that want both the ripple and the press-scale.
 */
@Composable
fun rememberPressIndication(): Pair<MutableInteractionSource, Indication> {
    val source = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    return source to indication
}
