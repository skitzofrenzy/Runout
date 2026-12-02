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
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotOutcome
import com.runout.engine.profile.UpdateSource
import com.runout.engine.profile.fromPlannedStep
import com.runout.engine.rules.FoulAftermath
import com.runout.engine.rules.FoulRules
import com.runout.engine.rules.MissKind
import com.runout.engine.rules.RuleSet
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

/** How sure the update is about the foul it points to. */
internal enum class FoulMark {
    /** The table shows it: the cue ball was potted, or a ball went off the table. */
    FROM_TABLE,

    /** The table only suggests it: nothing seems to have reached a cushion. */
    SUGGESTED,
}

/**
 * The foul an update points to ([kind]) and why ([mark]). [ballNumber] is the ball that went off the table for
 * [FoulKind.BALL_OFF_TABLE] (`0` is the cue ball), `null` for the other kinds.
 */
internal data class FoulEvidence(val kind: FoulKind, val mark: FoulMark, val ballNumber: Int? = null)

/**
 * What a finished update hands on: the [record] of the shot, the [layoutAfter] and [rulesAfter] that become the table
 * the plan continues from, and how the cue ball compares with the plan. When the shot was a foul, [aftermath] says what
 * the foul does to the table (the game ball put back, the rack lost) and [layoutAfter] is the table before that.
 */
internal data class TableUpdateResult(
    val record: ShotAttemptRecord,
    val layoutAfter: TableLayout,
    val rulesAfter: GameRulesState,
    val cueRestComparison: CueRestComparison?,
    val aftermath: FoulAftermath? = null,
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
 * @property foul The foul the player says the shot was, `null` for a legal shot.
 * @property offTableBalls The balls a photo update was told left the table (`0` is the cue ball); empty after dragging.
 * @property cueBallStart Where the update started the cue ball, which is what a later move is measured against; `null`
 * reads as the plan's rest ([plannedCueRest]).
 */
internal data class TableUpdateSession(
    val step: PlannedShotStep,
    val layoutBefore: TableLayout,
    val rulesBefore: GameRulesState,
    val made: Boolean,
    val missReason: MissReason?,
    val layout: TableLayout,
    val source: UpdateSource = UpdateSource.DRAG,
    val foul: FoulKind? = null,
    val offTableBalls: Set<Int> = emptySet(),
    val cueBallStart: Vec2? = null,
) {
    /** Where the plan leaves the cue ball: the marker the table draws as a faint ring. */
    val plannedCueRest: Vec2
        get() = plannedCueRestOf(step)

    /** The rules once this shot is recorded: those after potting the target when made, unchanged when missed. */
    val rulesAfter: GameRulesState
        get() = if (made) MultiShotPlanner.rulesAfterPotting(rulesBefore, step.targetBall) else rulesBefore

    /**
     * [layout] with the ball whose id is [ballId] moved to [position], kept on the table's playing surface (a pocket's
     * mouth and shelf included, not past its fall edge) and clear of the other balls: see [SampleLayouts.moveBallSafely].
     */
    fun moveBall(ballId: Int, position: Vec2): TableUpdateSession =
        copy(layout = SampleLayouts.moveBallSafely(layout, ballId, position))

    /** [layout] changed by [edit] (a ball added or taken off through the Edit Balls tray); the table is kept as it is. */
    fun editBalls(edit: (TableLayout) -> TableLayout): TableUpdateSession =
        copy(layout = edit(layout).copy(table = layoutBefore.table))

    /**
     * The table as a photo showed it ([photoLayout], with every ball keeping the number it was given there) in place of the
     * working table; the table itself stays the one the shot was planned on. The record of this update says it came from a
     * photo.
     */
    fun withPhotoLayout(photoLayout: TableLayout, offTableBalls: Set<Int> = emptySet()): TableUpdateSession =
        copy(
            layout = photoLayout.copy(table = layoutBefore.table),
            source = UpdateSource.PHOTO,
            offTableBalls = offTableBalls,
        )

    /**
     * The update with [foul] as the player's answer. A foul that cannot follow the shot is dropped: after Made the cue
     * ball cannot have failed to reach a cushion, because a potted ball meets the rule.
     */
    fun withFoul(foul: FoulKind?): TableUpdateSession = copy(foul = foulFor(made, foul))

    /**
     * The foul the table points to, or `null` when it shows none. What it can know:
     * - the cue ball is not on the table (answered potted, or taken off while moving the balls): a scratch;
     * - a ball answered as off the table: a ball off the table, the lowest object ball named first, else the cue ball.
     *   A scratch takes priority over it;
     * - for a miss, a suggestion that no ball reached a cushion, when the plan's nominal miss (the planned stroke's own
     *   miss, or the simulated miss closest to it: [com.runout.engine.planner.ShotUncertaintyResult.nominalMissKind])
     *   is one in which no ball reaches a cushion, and no ball on the table moved as far as the cushion it started
     *   nearest to ([ballsStayedAwayFromCushions]). Nothing else is guessed.
     */
    fun foulEvidence(): FoulEvidence? {
        val cueOffTable = CUE_BALL_NUMBER in offTableBalls
        if (layout.cueBall() == null && !cueOffTable) return FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE)
        if (offTableBalls.isNotEmpty()) {
            val ball = offTableBalls.filter { it != CUE_BALL_NUMBER }.minOrNull() ?: CUE_BALL_NUMBER
            return FoulEvidence(FoulKind.BALL_OFF_TABLE, FoulMark.FROM_TABLE, ball)
        }
        if (!made && step.uncertainty.nominalMissKind == MissKind.NO_CUSHION && ballsStayedAwayFromCushions()) {
            return FoulEvidence(FoulKind.NO_CUSHION, FoulMark.SUGGESTED)
        }
        return null
    }

    /**
     * True when every ball that is on the table after the update moved less than the distance between its edge and the
     * cushion it started nearest to, so none of them can have reached a cushion. A ball that did not move at all
     * (within [UNMOVED_METERS]) counts as not having reached one even when it started against a cushion.
     */
    private fun ballsStayedAwayFromCushions(): Boolean {
        val table = layoutBefore.table
        return layout.balls.all { after ->
            val before = layoutBefore.ballById(after.id) ?: return@all true
            val moved = before.position.distanceTo(after.position)
            val p = before.position
            val gap = minOf(p.x, table.lengthMeters - p.x, p.y, table.widthMeters - p.y) - before.radiusMeters
            moved < UNMOVED_METERS || moved < gap
        }
    }

    /**
     * What the recorded foul does to the table, or `null` for a legal shot: the game ball put back in 9-ball and 10-ball,
     * the rack lost with the 8-ball, and where the next player may place the cue ball. [ruleSet] is the rule set the
     * foul is read under.
     */
    fun foulAftermath(ruleSet: RuleSet = RuleSet.WPA): FoulAftermath? =
        foul?.let { FoulRules.aftermath(rulesBefore.gameType, it, layoutBefore, layout, ruleSet) }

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
     * Whether the player placed the cue ball: `true` when the table after the shot came from a photo, or the cue ball
     * stands more than [ShotAttemptRecord.CUE_BALL_PLACED_MIN_METERS] from where the update started it. Pressing Done with
     * the cue ball where the plan left it is `false`, and so is a table with no cue ball (nothing was placed).
     */
    fun cueBallPlaced(): Boolean {
        if (source == UpdateSource.PHOTO) return true
        val cue = layout.cueBall() ?: return false
        val start = cueBallStart ?: plannedCueRest
        return cue.position.distanceTo(start) > ShotAttemptRecord.CUE_BALL_PLACED_MIN_METERS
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
     * @param ruleSet The rule set a foul's aftermath is read under.
     * @param rackId The rack the shot belongs to, `null` when the caller keeps none.
     */
    fun finish(
        profile: PlayerProfile,
        tableProfileId: String?,
        id: String,
        nowEpochMs: Long,
        ruleSet: RuleSet = RuleSet.WPA,
        rackId: String? = null,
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
                foul = foulFor(made, foul),
            ),
            source = source,
            cueBallPlaced = cueBallPlaced(),
            rackId = rackId,
        )
        return TableUpdateResult(
            record = record,
            layoutAfter = layout,
            rulesAfter = rulesAfter,
            cueRestComparison = cueRestComparison(),
            aftermath = foulAftermath(ruleSet),
        )
    }

    companion object {
        /** Closer than this (2 cm) to the planned rest counts as on the plan. */
        const val ON_PLAN_TOLERANCE_METERS: Double = 0.02

        /** A ball that ended within this distance (5 mm) of where it started did not move. */
        const val UNMOVED_METERS: Double = 0.005

        private const val CUE_BALL_NUMBER: Int = 0

        /** [foul] as it can be recorded after a shot that [made] or missed: `No cushion` cannot follow a made shot. */
        private fun foulFor(made: Boolean, foul: FoulKind?): FoulKind? =
            foul?.takeUnless { made && it == FoulKind.NO_CUSHION }

        /** Where the plan leaves the cue ball after [step]: the resulting table's cue ball, else the nominal landing. */
        fun plannedCueRestOf(step: PlannedShotStep): Vec2 =
            step.resultingLayout?.cueBall()?.position ?: step.uncertainty.nominalLandingPosition

        /**
         * The update that starts after [step] was played from [layoutBefore] under [rulesBefore]; [made] says whether the
         * target ball dropped, and [missReason] why not (ignored when made). [foul] is the foul the player already chose
         * on the Played sheet.
         */
        fun start(
            step: PlannedShotStep,
            layoutBefore: TableLayout,
            rulesBefore: GameRulesState,
            made: Boolean,
            missReason: MissReason? = null,
            foul: FoulKind? = null,
        ): TableUpdateSession {
            val rest = plannedCueRestOf(step)
            val table = layoutBefore.table
            val predicted = if (made) {
                step.resultingLayout
                    ?: TableLayout(table, layoutBefore.balls.filter { it.id != step.targetBall.id })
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
                foul = foulFor(made, foul),
                cueBallStart = working.cueBall()?.position,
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
