package com.runout.app.ui

import androidx.compose.runtime.Composable

/**
 * True when the system asks apps not to animate: Android's animator duration scale set to 0, iOS Reduce Motion. The
 * loaders then draw a static ring instead of a rotating spinner and swap content without fading.
 */
@Composable
internal expect fun systemReducedMotion(): Boolean
