package com.runout.app.ui

import androidx.compose.ui.Modifier

/**
 * Keeps the system's edge gestures (Android's Back swipe) from taking a drag that starts on this element.
 *
 * Android only lets an app claim a limited height of each screen edge, so apply it to short controls such as a slider
 * row, not to whole panels. It does nothing on platforms without such a gesture.
 */
expect fun Modifier.excludeFromSystemGestures(): Modifier
