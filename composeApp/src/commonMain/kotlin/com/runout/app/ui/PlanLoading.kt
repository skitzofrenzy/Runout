package com.runout.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameType
import com.runout.engine.planner.RollingPlanState

/**
 * What the planner is doing for the player, in the words of the loaders.
 *
 * @property phrase [LoadingPhrases.PLANNING] or [LoadingPhrases.REPLANNING].
 * @property keepsPlan The plan on screen is still the player's table: its figures are kept (dimmed) while the new plan is
 * worked out. When false (the table changed) the figures of the old plan are replaced by the loader.
 */
@Immutable
internal data class PlanWait(val phrase: String, val keepsPlan: Boolean) {
    companion object {
        /** The table changed and there is no plan for it yet. */
        val Planning = PlanWait(LoadingPhrases.PLANNING, keepsPlan = false)

        /** The plan on screen is being redone after an edit, a pocket change or a change of plan length. */
        val Replanning = PlanWait(LoadingPhrases.REPLANNING, keepsPlan = true)

        /** Next or Prev: the plan on screen stays until the next one lands. */
        val Stepping = PlanWait(LoadingPhrases.PLANNING, keepsPlan = true)

        /**
         * The wait of a plan session, or `null` when it is idle: [busy] is [com.runout.app.planning.RollingPlanSession.isBusy]
         * or a table with no plan yet; [planOnScreen] says whether there is a plan for this table to keep;
         * [stepping] that the work is a Next or Prev.
         */
        fun of(busy: Boolean, planOnScreen: Boolean, stepping: Boolean): PlanWait? = when {
            !busy -> null
            !planOnScreen -> Planning
            stepping -> Stepping
            else -> Replanning
        }
    }
}

/**
 * The planner's wait as every part of the plan screens shows it: one phrase, one delay, so the hint row, the shot card,
 * the step bar and the figures agree. [inline] drives the inline loaders and the dimming; [card] the loader in the shot
 * card, which only a wait that replaces the plan uses.
 */
@Immutable
internal class PlanLoading(
    val wait: PlanWait?,
    val inline: LoaderState,
    val card: LoaderState,
    private val lastPhrase: String,
) {
    /** The words to show: the wait's own, and while a card loader is still held after the plan landed, the last ones. */
    val phrase: String
        get() = wait?.phrase ?: lastPhrase

    /** The old figures stay on screen, dimmed, while the loader shows. */
    val dimsFigures: Boolean
        get() = wait?.keepsPlan == true && inline.showing

    companion object {
        val Idle = PlanLoading(wait = null, inline = LoaderState(), card = LoaderState(), lastPhrase = LoadingPhrases.PLANNING)
    }
}

private class PhraseMemory {
    var phrase: String = LoadingPhrases.PLANNING
}

/** Follows [wait] with the timing rules of the design guide; see [PlanLoading]. */
@Composable
internal fun rememberPlanLoading(wait: PlanWait?): PlanLoading {
    val memory = remember { PhraseMemory() }
    if (wait != null) memory.phrase = wait.phrase
    val inline = rememberLoaderState(waiting = wait != null)
    val card = rememberLoaderState(waiting = wait != null && !wait.keepsPlan)
    return PlanLoading(wait = wait, inline = inline, card = card, lastPhrase = memory.phrase)
}

/**
 * "6 of 9": the shots planned from the focus, and the balls still to play to finish the rack, for the Pro full-rack line.
 * `null` when the number of balls to play is not known for certain: an 8-ball table before a group is chosen.
 */
internal fun restOfRackCount(plan: RollingPlanState): String? {
    val layout = plan.focusLayout
    val rules = plan.focusRules
    val objectBalls = layout.objectBalls()
    val toPlay = when (rules.gameType) {
        GameType.NINE_BALL, GameType.TEN_BALL -> objectBalls.size
        GameType.EIGHT_BALL -> when (rules.eightBallGroup) {
            EightBallGroup.SOLIDS -> objectBalls.count { it.isSolid || it.isEightBall }
            EightBallGroup.STRIPES -> objectBalls.count { it.isStripe || it.isEightBall }
            EightBallGroup.EIGHT_BALL -> objectBalls.count { it.isEightBall }
            EightBallGroup.OPEN, EightBallGroup.UNSET -> return null
        }
    }
    val planned = plan.window?.steps?.size ?: return null
    return "${planned.coerceAtMost(toPlay)} of $toPlay"
}

/**
 * The line under the step strip while a full-rack plan is still being extended: the plan on screen is valid and grows,
 * so this is an inline loader that sits beside it. [count] ("6 of 9") is shown in Pro only.
 */
@Composable
internal fun PlanningRestOfRackLine(count: String?, modifier: Modifier = Modifier) {
    InlineLoader(
        waiting = true,
        phrase = LoadingPhrases.PLANNING_REST_OF_RACK,
        modifier = modifier,
        announceKey = REST_OF_RACK_ANNOUNCE_KEY,
        style = MaterialTheme.typography.bodySmall,
        count = count,
    )
}

private const val REST_OF_RACK_ANNOUNCE_KEY: String = "rest-of-rack"
