package com.runout.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.runout.engine.model.PocketId

/**
 * The one-line "hold for details" texts of the app, in one place so the wording stays short and the same everywhere.
 * `docs/design_guide.md` (section 8, Hold for Details) lists the same lines; a test keeps the two together.
 *
 * Every line says what the control does (or, for a switch, what it shows now) and none is longer than [MAX_LENGTH]
 * characters.
 */
internal object HoldHints {
    /** The longest a line may be: a tooltip is read at a glance, not studied. */
    const val MAX_LENGTH: Int = 56

    // The top bar and the Simple | Pro switch.
    const val OPEN_MENU: String = "Open the side menu"
    const val GO_BACK: String = "Go back to the previous screen"
    const val FULLSCREEN_TABLE: String = "Show the table full screen"
    const val EXIT_FULLSCREEN: String = "Leave full screen"
    const val SCAN_PHOTO: String = "Scan or import a photo of your table"
    const val MORE_OPTIONS: String = "More table options: setup, profiles, reset"
    const val SIMPLE_MODE: String = "Plain words and fewer numbers"
    const val PRO_MODE: String = "Every number and option"
    const val MODE_SWITCH: String = "Switch between Simple and Pro"

    // The chips above the table, which the fullscreen table's side rail repeats as buttons.
    const val GAME_AND_TABLE: String = "Change the game and the table"
    const val EDIT_BALLS: String = "Add or remove balls on the table"
    const val SHOT_OPTIONS: String = "Set how far to plan, speed and overlays"
    const val RESET_DEFAULTS: String = "Put spin and speed back to the plan's choice"
    const val SPIN_AND_SPEED: String = "Set the cue ball's spin and speed"

    // The step bar and the pocket chips.
    const val PREVIOUS_SHOT: String = "Go back to the previous shot"
    const val NEXT_SHOT: String = "Accept this shot and move on to the next"
    const val STEP_MODE: String = "Showing one shot's path. Tap to show all"
    const val ALL_MODE: String = "Showing all shots' paths. Tap to show one"
    const val AUTO_POCKET: String = "Let the planner choose the pocket"

    // The table's own controls.
    const val ZOOM_OUT: String = "Zoom the table out"
    const val ZOOM_RESET: String = "Zoom back to fit the whole table"
    const val ZOOM_IN: String = "Zoom the table in"
    const val PATH_CHIP: String = "Explain the path point by point. Drag to move"
    const val CLOSE_PATH_INSPECTOR: String = "Close the path details"

    // The speed stepper.
    const val STEPPER_SOFTER: String = "Lower the speed by one step"
    const val STEPPER_HARDER: String = "Raise the speed by one step"

    /** The line of the chip for one pocket. */
    fun pocket(id: PocketId): String = "Aim at the ${id.displayName} pocket"

    /** The line of the zoom pill's full screen button. */
    fun fullscreenToggle(isFullscreen: Boolean): String = if (isFullscreen) EXIT_FULLSCREEN else FULLSCREEN_TABLE

    /** The line of the Step / All chip for the mode it shows now. */
    fun stepOrAll(showingAll: Boolean): String = if (showingAll) ALL_MODE else STEP_MODE

    /** Every fixed line, for the guide and the tests. */
    val fixed: List<String> = listOf(
        OPEN_MENU, GO_BACK, FULLSCREEN_TABLE, EXIT_FULLSCREEN, SCAN_PHOTO, MORE_OPTIONS, SIMPLE_MODE, PRO_MODE, MODE_SWITCH,
        GAME_AND_TABLE, EDIT_BALLS, SHOT_OPTIONS, RESET_DEFAULTS, SPIN_AND_SPEED,
        PREVIOUS_SHOT, NEXT_SHOT, STEP_MODE, ALL_MODE, AUTO_POCKET,
        ZOOM_OUT, ZOOM_RESET, ZOOM_IN, PATH_CHIP, CLOSE_PATH_INSPECTOR,
        STEPPER_SOFTER, STEPPER_HARDER,
    )

    /** The lines that are built from a value: one per pocket. */
    val perPocket: List<String> = PocketId.entries.map(::pocket)
}

/**
 * Whether the tooltip of one [HoldHint] is showing, for a caller that reads the press itself (see `userInput` there).
 * It wraps Material's tooltip state so the experimental type stays inside this file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
internal class HoldHintState(internal val tooltip: TooltipState) {
    /** Shows the hint now; it goes by itself after a moment. */
    suspend fun show() = tooltip.show()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHoldHintState(): HoldHintState {
    val tooltip = rememberTooltipState()
    return remember(tooltip) { HoldHintState(tooltip) }
}

/**
 * Shows [hint] in a Material 3 plain tooltip when [content] is held (long-pressed), and leaves a tap alone.
 *
 * The tooltip never replaces the control's accessible name. With [describe] set the same line is also the control's state
 * description, so a screen reader reads it after the name; leave it off for a control that already says what it does in
 * its content description, or that is selected or not (a chip), where a state description would hide that state.
 *
 * Wrap a single control: the tooltip's anchor merges what is inside it into one accessibility node. Do not wrap the table
 * itself or a ball; a long press there is a table gesture.
 *
 * @param state Supply one to start the tooltip from the caller's own gesture; see [userInput].
 * @param userInput Whether a long press on [content] shows the tooltip. Off when the caller reads the press itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HoldHint(
    hint: String,
    modifier: Modifier = Modifier,
    describe: Boolean = true,
    state: HoldHintState = rememberHoldHintState(),
    userInput: Boolean = true,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(hint) } },
        state = state.tooltip,
        modifier = if (describe) modifier.semantics { stateDescription = hint } else modifier,
        enableUserInput = userInput,
        content = content,
    )
}
