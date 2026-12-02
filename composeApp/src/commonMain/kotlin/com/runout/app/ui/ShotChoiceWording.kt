package com.runout.app.ui

import com.runout.app.planning.ChoiceFigures
import com.runout.app.planning.ShotChoice
import com.runout.engine.model.PocketId
import com.runout.engine.planner.RunoutEstimate

/**
 * The words of choosing another shot: the pocket chooser's title, a row's lines and how a screen reader reads them, the
 * announcement after a choice and the hint line under the table. Pure, so every word can be checked without a screen.
 */
internal object ShotChoiceWording {
    const val PLAN_CHOICE: String = "Plan's choice"
    const val OTHER_SHOTS: String = "Other shots"
    const val NO_OTHER_SHOTS: String = "No other shot to choose from here."

    /** What stands for a figure that is still being worked out. */
    const val PENDING: String = "…"

    /** The chooser's title: "Into Foot Right". */
    fun chooserTitle(pocket: PocketId): String = "Into ${pocket.displayName}"

    /** A row's first line: "#3", or "#5 → Side Left" where the list spans pockets. */
    fun shotLabel(choice: ShotChoice, showPocket: Boolean): String =
        if (showPocket) "#${choice.ballNumber} → ${choice.pocketId.displayName}" else "#${choice.ballNumber}"

    /** "Make 82 % Easy". */
    fun makeText(choice: ShotChoice): String = PlanBreakdownWording.makeText(choice.make)

    /** "Position 70 % Easy", "Position …" while it is worked out, "Last ball" on the last ball of the rack. */
    fun positionText(choice: ShotChoice): String = when {
        choice.figures == ChoiceFigures.PENDING -> "Position $PENDING"
        else -> PlanBreakdownWording.positionText(choice.position)
    }

    /** Pro's run-out chance of the plan pinned to the shot: "Run-out 48 %", or "Next 5 shots 48 %" for a short window. */
    fun runoutText(estimate: RunoutEstimate): String {
        val percent = PlanGlanceWording.percent(estimate.positionAware)
        return if (estimate.coversWholeRack) "Run-out $percent" else "Next ${estimate.shotsCovered} shots $percent"
    }

    /**
     * What a screen reader says for a row: "Ball 3, make 82 percent, easy, position 70 percent, easy, plan's choice,
     * selected". [showPocket] adds the pocket after the ball; Pro adds the run-out chance.
     */
    fun reading(choice: ShotChoice, selected: Boolean, showPocket: Boolean, pro: Boolean): String = buildString {
        append("Ball ${choice.ballNumber}")
        if (showPocket) append(" into ${choice.pocketId.displayName}")
        append(", make ${wholePercent(choice.make)} percent, ${PlanGlanceWording.tier(choice.make).label.lowercase()}")
        when {
            choice.figures == ChoiceFigures.PENDING -> append(", position being worked out")
            choice.position == null -> append(", last ball")
            else -> {
                val position = choice.position ?: 0.0
                append(", position ${wholePercent(position)} percent, ${PlanGlanceWording.tier(position).label.lowercase()}")
            }
        }
        val runout = choice.runout
        if (pro && runout != null) {
            append(
                if (runout.coversWholeRack) {
                    ", run-out ${wholePercent(runout.positionAware)} percent"
                } else {
                    ", next ${runout.shotsCovered} shots ${wholePercent(runout.positionAware)} percent"
                },
            )
        }
        if (choice.isPlanChoice) append(", plan's choice")
        if (selected) append(", selected")
    }

    /** Said once, politely, after a choice: "Playing ball 5 into Side Left. Edited." */
    fun announcement(choice: ShotChoice): String =
        "Playing ball ${choice.ballNumber} into ${choice.pocketId.displayName}. " +
            if (choice.isPlanChoice) "Back to the plan's choice." else "Edited."

    /** What the table's hint line says about pockets: 8-ball offers a choice of ball, 9-ball and 10-ball only of pocket. */
    fun pocketHint(choosesBall: Boolean): String =
        if (choosesBall) "Tap a pocket to choose the shot" else "Tap pocket to switch"
}
