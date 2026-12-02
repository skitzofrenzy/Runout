package com.runout.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True while a screen reader is running: TalkBack with touch exploration on Android, VoiceOver on iOS. The table gives a tap
 * on a ball a longer window for the drag that follows, because a screen reader's drag takes longer to start.
 */
@Composable
internal expect fun systemScreenReaderOn(): Boolean

/** Overrides the system's screen reader state (tests, previews); `null` follows the system. */
internal val LocalScreenReaderOn = staticCompositionLocalOf<Boolean?> { null }

/** Whether a screen reader is running, unless [LocalScreenReaderOn] says otherwise. */
@Composable
internal fun rememberScreenReaderOn(): Boolean = LocalScreenReaderOn.current ?: systemScreenReaderOn()
