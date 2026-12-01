package com.runout.app.ui

import com.runout.engine.planner.AdvanceRefusal
import com.runout.engine.planner.AdvanceRefusalKind

/** The card title and body for an edited shot that does not play as set. */
internal data class NotPlayableAsSetWording(val title: String, val body: String)

/**
 * The words of the "This shot doesn't work as set" card for the [refusal] the planner gives the edited shot. An edit
 * that is a foul (the cue ball stops short, no ball reaches a cushion, the cue ball goes in) names the foul; a legal
 * miss says that it is legal; every other case (another pocket, an extra ball, a ball over the table's hard-shot
 * limit) keeps the general words. The refusal sentence under the step bar is worded by the planner from the same
 * kinds.
 */
internal fun notPlayableAsSetWording(refusal: AdvanceRefusal?): NotPlayableAsSetWording {
    val ball = refusal?.ballNumber?.let { "ball #$it" } ?: "the ball"
    return when (refusal?.kind) {
        AdvanceRefusalKind.CUE_BALL_STOPS_SHORT -> NotPlayableAsSetWording(
            title = "Foul as set: the cue ball stops short",
            body = "At this speed the cue ball stops before it reaches $ball, so your opponent would get ball in " +
                "hand. Try more speed, or tap Reset step to go back to the planned shot.",
        )
        AdvanceRefusalKind.MISS_NO_CUSHION -> NotPlayableAsSetWording(
            title = "Foul as set: no ball reaches a cushion",
            body = "After the cue ball hits $ball, nothing reaches a cushion, so your opponent would get ball in " +
                "hand. Try more speed, or tap Reset step to go back to the planned shot.",
        )
        AdvanceRefusalKind.SCRATCH -> NotPlayableAsSetWording(
            title = "Foul as set: the cue ball goes in",
            body = "The cue ball drops in a pocket on this shot, so your opponent would get ball in hand. Change " +
                "the spin or speed, or tap Reset step to go back to the planned shot.",
        )
        AdvanceRefusalKind.MISS_LEGAL -> NotPlayableAsSetWording(
            title = NOT_PLAYABLE_AS_SET_TITLE,
            body = "It misses $ball, but a ball reaches a cushion, so the miss is legal. Change the spin, speed or " +
                "pocket, or tap Reset step to go back to the planned shot.",
        )
        else -> NotPlayableAsSetWording(
            title = NOT_PLAYABLE_AS_SET_TITLE,
            body = "Change the spin, speed or pocket, or tap Reset step to go back to the planned shot.",
        )
    }
}

/** The general title of the card, for an edit that is not a foul of its own and not a legal miss. */
internal const val NOT_PLAYABLE_AS_SET_TITLE: String = "This shot doesn't work as set"
