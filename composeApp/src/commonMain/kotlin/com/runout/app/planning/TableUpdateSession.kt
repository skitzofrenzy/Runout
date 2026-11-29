package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotOutcome
import com.runout.engine.profile.UpdateSource
import com.runout.engine.profile.fromPlannedStep
import kotlin.math.abs
import kotlin.math.sqrt

/** How far the cue ball stopped from the plan's rest, and on which side of it, as [TableUpdateSession.cueRestComparison] reports. */
internal enum class CueRestSide {
    /** Within [TableUpdateSession.ON_PLAN_TOLERANCE_METERS] of the planned rest. */
    ON_PLAN,

    /** Further along the cue ball's path than planned. */
    PAST,

    /** Not as far along the cue ball's path as planned. */
    SHORT,

    /** Mostly to one side of the planned path. */
    SIDEWAYS,
}

/** The distance in metres between the planned and the actual rest of the cue ball, and [side] of the plan it is on. */
internal data class CueRestComparison(val distanceMeters: Double, val side: CueRestSide)

/**
 * What a finished update hands on: the [record] of the shot, the [layoutAfter] and [rulesAfter] that become the table
 * the plan continues from, and how the cue ball compares with the plan.
 */
internal data class TableUpdateResult(
    val record: ShotAttemptRecord,
    val layoutAfter: TableLayout,
    val rulesAfter: GameRulesState,
    val cueRestComparison: CueRestComparison?,
)

/**
 * The table while the player moves the balls to where they stopped after a planned shot. It is a value: every change
 * returns a new session, and nothing in it touches the table session, the rolling plan or the database until the caller
 * takes the [TableUpdateResult] of [finish]. Cancelling is dropping the session, so the table before the shot is left
 * exactly as it was.
 *
 * The working table [layout] starts as the plan's table after the shot ([start]):
 * - made: the table the plan leaves, as [com.runout.engine.planner.RollingRunoutPlanner.acceptAndAdvance] would
 *   (the target ball off the table, the cue ball at the planned rest);
 * - missed: the table before the shot, with the cue ball moved to the planned rest, so the target ball stays where it was.
 *
 * @property step The planned shot that was played.
 * @property layoutBefore The table the shot was planned on.
 * @property rulesBefore The rules at that table.
 * @property made Whether the player says the target ball dropped.
 * @property missReason Why it missed, when the player said; always `null` for a made shot.
 * @property layout The balls as the player has placed them so far, or as a photo of the table showed them.
 * @property source How the balls got where they are: [UpdateSource.DRAG] while the player moves them,
 *   [UpdateSource.PHOTO] once a photo of the table has been taken as the result.
 */
internal data class TableUpdateSession(
    val step: PlannedShotStep,
    val layoutBefore: TableLayout,
    val rulesBefore: GameRulesState,
    val made: Boolean,
    val missReason: MissReason?,
    val layout: TableLayout,
    val source: UpdateSource = UpdateSource.DRAG,
) {
    /** Where the plan leaves the cue ball: the marker the table draws as a faint ring. */
    val plannedCueRest: Vec2
        get() = plannedCueRestOf(step)

    /** The rules once this shot is recorded: those after potting the target when made, unchanged when missed. */
    val rulesAfter: GameRulesState
        get() = if (made) MultiShotPlanner.rulesAfterPotting(rulesBefore, step.targetBall) else rulesBefore

    /** [layout] with ball [ballNumber] moved to [position], kept on the cloth and clear of the other balls. */
    fun moveBall(ballNumber: Int, position: Vec2): TableUpdateSession =
        copy(layout = SampleLayouts.moveBallSafely(layout, ballNumber, position))

    /** [layout] changed by [edit] (a ball added or taken off through the Edit Balls tray); the table is kept as it is. */
    fun editBalls(edit: (TableLayout) -> TableLayout): TableUpdateSession =
        copy(layout = edit(layout).copy(table = layoutBefore.table))

    /**
     * The table as a photo showed it ([photoLayout], with every ball keeping the number it was given there) in place of the
     * working table; the table itself stays the one the shot was planned on. The record of this update says it came from a
     * photo.
     */
    fun withPhotoLayout(photoLayout: TableLayout): TableUpdateSession =
        copy(layout = photoLayout.copy(table = layoutBefore.table), source = UpdateSource.PHOTO)

    /**
     * How far the cue ball is from the planned rest, `null` when the table has no cue ball. The side is read along the
     * cue ball's planned path, from where it started to where the plan leaves it.
     */
    fun cueRestComparison(): CueRestComparison? {
        val actual = layout.cueBall()?.position ?: return null
        val planned = plannedCueRest
        val dx = actual.x - planned.x
        val dy = actual.y - planned.y
        val distance = sqrt(dx * dx + dy * dy)
        if (distance < ON_PLAN_TOLERANCE_METERS) return CueRestComparison(distance, CueRestSide.ON_PLAN)
        val start = step.compensatedAim.geometricAim.cueBallPos
        val px = planned.x - start.x
        val py = planned.y - start.y
        val pathLength = sqrt(px * px + py * py)
        if (pathLength < 1e-9) return CueRestComparison(distance, CueRestSide.SIDEWAYS)
        val along = (dx * px + dy * py) / pathLength
        val across = (dx * py - dy * px) / pathLength
        val side = when {
            abs(across) > abs(along) -> CueRestSide.SIDEWAYS
            along > 0.0 -> CueRestSide.PAST
            else -> CueRestSide.SHORT
        }
        return CueRestComparison(distance, side)
    }

    /**
     * The player is done: the record of the shot (the planned shot, what happened, the balls before and after, entered by
     * dragging or taken from a photo, as [source] says) and the table and rules the plan continues from. Done means "this
     * is the table now", so the cue ball's final position is recorded whether or not it was moved from the planned rest.
     *
     * @param profile The player's profile at the time; its aim error and speed-accuracy slope are kept in the record.
     * @param tableProfileId The saved table the shot was played on, `null` for a table that was never saved.
     * @param id A new identifier for the record.
     * @param nowEpochMs The time of the record.
     */
    fun finish(
        profile: PlayerProfile,
        tableProfileId: String?,
        id: String,
        nowEpochMs: Long,
    ): TableUpdateResult {
        val cue = layout.cueBall()
        val record = ShotAttemptRecord.fromPlannedStep(
            step = step,
            layoutBefore = layoutBefore,
            rules = rulesBefore,
            profile = profile,
            tableProfileId = tableProfileId,
            id = id,
            nowEpochMs = nowEpochMs,
            outcome = ShotOutcome(
                made = made,
                missReason = if (made) null else missReason,
                actualCueRest = cue?.let { BallSpot(0, it.position.x, it.position.y) },
                layoutAfter = LayoutSnapshot.from(layout),
            ),
            source = source,
        )
        return TableUpdateResult(
            record = record,
            layoutAfter = layout,
            rulesAfter = rulesAfter,
            cueRestComparison = cueRestComparison(),
        )
    }

    companion object {
        /** Closer than this (2 cm) to the planned rest counts as on the plan. */
        const val ON_PLAN_TOLERANCE_METERS: Double = 0.02

        /** Where the plan leaves the cue ball after [step]: the resulting table's cue ball, else the nominal landing. */
        fun plannedCueRestOf(step: PlannedShotStep): Vec2 =
            step.resultingLayout?.cueBall()?.position ?: step.uncertainty.nominalLandingPosition

        /**
         * The update that starts after [step] was played from [layoutBefore] under [rulesBefore]; [made] says whether the
         * target ball dropped, and [missReason] why not (ignored when made).
         */
        fun start(
            step: PlannedShotStep,
            layoutBefore: TableLayout,
            rulesBefore: GameRulesState,
            made: Boolean,
            missReason: MissReason? = null,
        ): TableUpdateSession {
            val rest = plannedCueRestOf(step)
            val table = layoutBefore.table
            val predicted = if (made) {
                step.resultingLayout
                    ?: TableLayout(table, layoutBefore.balls.filter { it.number != step.targetBall.number })
            } else {
                layoutBefore
            }
            val working = withCueAt(predicted.copy(table = table), rest, table.ballRadiusMeters)
            return TableUpdateSession(
                step = step,
                layoutBefore = layoutBefore,
                rulesBefore = rulesBefore,
                made = made,
                missReason = if (made) null else missReason,
                layout = working,
            )
        }

        /**
         * [layout] with the cue ball at [rest] (added when the table has none). A rest that overlaps another ball, as
         * happens when the plan leaves the cue ball where an object ball still sits, is pushed just clear of it.
         */
        private fun withCueAt(layout: TableLayout, rest: Vec2, defaultRadius: Double): TableLayout {
            val cue = layout.cueBall()
            val radius = cue?.radiusMeters ?: defaultRadius
            val placed = clearOfOtherBalls(layout, rest, radius)
            return if (cue != null) {
                layout.withBallPosition(0, placed)
            } else {
                layout.copy(balls = layout.balls + Ball(number = 0, position = placed, radiusMeters = radius))
            }
        }

        private fun clearOfOtherBalls(layout: TableLayout, at: Vec2, radius: Double): Vec2 {
            val blocker = layout.balls
                .filter { !it.isCueBall }
                .firstOrNull { it.position.distanceTo(at) < radius + it.radiusMeters }
                ?: return at
            val away = Vec2(at.x - blocker.position.x, at.y - blocker.position.y)
            val length = sqrt(away.x * away.x + away.y * away.y)
            val unit = if (length < 1e-9) Vec2(1.0, 0.0) else Vec2(away.x / length, away.y / length)
            val gap = radius + blocker.radiusMeters + CLEARANCE_METERS
            return Vec2(blocker.position.x + unit.x * gap, blocker.position.y + unit.y * gap)
        }

        private const val CLEARANCE_METERS = 1e-3
    }
}
