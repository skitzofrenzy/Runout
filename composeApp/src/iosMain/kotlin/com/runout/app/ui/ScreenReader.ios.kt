package com.runout.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIAccessibilityIsVoiceOverRunning

@Composable
internal actual fun systemScreenReaderOn(): Boolean = remember { UIAccessibilityIsVoiceOverRunning() }
