package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.PlannedShotStep

/**
 * One ball on the table at a moment of a record: its number (`0` is the cue ball), its centre in metres, in the table
 * coordinate convention, and its [Ball.id] ([id] equals [number] unless a number is on the table twice). No image or
 * free text is kept: a record holds positions and numbers only.
 */
data class BallSpot(val number: Int, val x: Double, val y: Double, val id: Int = number) {
    val position: Vec2 get() = Vec2(x, y)
}

/** The balls on the table at one moment, as plain numbers. */
data class LayoutSnapshot(val balls: List<BallSpot>) {
    /**
     * The layout on [table]: every ball at its spot, with the radius of [table]'s balls and the standard ball mass.
     */
    fun toLayout(table: TableSpec): TableLayout = TableLayout(
        table = table,
        balls = balls.map {
            Ball(number = it.number, position = it.position, radiusMeters = table.ballRadiusMeters, id = it.id)
        },
    )

    /** The spot of the first ball numbered [number], or `null` when it is not in the snapshot. */
    fun spotOf(number: Int): BallSpot? = balls.firstOrNull { it.number == number }

    /** The spot of the ball whose id is [id], or `null` when it is not in the snapshot. */
    fun spotById(id: Int): BallSpot? = balls.firstOrNull { it.id == id }

    /**
     * This snapshot with no two balls sharing an id: a ball whose id is already taken gets the next free id from
     * [Ball.FIRST_DUPLICATE_ID]. Records written before ids existed hold ids equal to numbers, so one with a repeated
     * number reads with the first ball of that number keeping it.
     */
    fun withDistinctIds(): LayoutSnapshot {
        if (balls.map { it.id }.toSet().size == balls.size) return this
        val used = HashSet<Int>()
        var next = Ball.FIRST_DUPLICATE_ID
        return LayoutSnapshot(
            balls.map { spot ->
                if (used.add(spot.id)) {
                    spot
                } else {
                    while (next in used || balls.any { it.id == next }) next++
                    used += next
                    spot.copy(id = next)
                }
            },
        )
    }

    companion object {
        /** The snapshot of [layout]: ball numbers and centres only. */
        fun from(layout: TableLayout): LayoutSnapshot =
            LayoutSnapshot(layout.balls.map { BallSpot(it.number, it.position.x, it.position.y, it.id) })
    }
}

/**
 * What the planner expected of a shot when it was played: the target and pocket, the stroke, and the geometry and
 * probabilities the planner computed for it.
 *
 * - [pocketIndex] is the position of the pocket in [PocketId] order (head left, head right, side left, side right, foot
 *   left, foot right), which is also the order of [TableSpec.defaultPockets].
 * - [tipSide] and [tipVertical] are the tip's offset from the ball's centre as a fraction of the ball radius
 *   ([com.runout.engine.physics.TipOffset.sideRatio] and `verticalRatio`).
 * - [cutAngleRad] is the signed cut angle of the planned pot line at contact, [cueToObjectMeters] the distance from the
 *   cue ball to the object ball and [objectToPocketMeters] from the object ball to the pocket's aim point.
 * - [plannedMakeProbability] is the make probability the planner gave the stroke; [plannedPositionProbability] the chance
 *   that the cue ball does not scratch and the next shot is made, `null` when there is no next shot.
 * - [plannedCueRest] is where the plan left the cue ball (number `0`), `null` when the plan has no cue ball.
 * - [targetBall] is the target's printed number and [targetBallId] its [Ball.id] in [ShotAttemptRecord.layoutBefore]
 *   (equal unless the number is on the table twice); readers find the target by id.
 */
data class PlannedShotSnapshot(
    val targetBall: Int,
    val pocketIndex: Int,
    val cueSpeedMps: Double,
    val tipSide: Double,
    val tipVertical: Double,
    val cutAngleRad: Double,
    val cueToObjectMeters: Double,
    val objectToPocketMeters: Double,
    val plannedMakeProbability: Double,
    val plannedPositionProbability: Double?,
    val plannedCueRest: BallSpot?,
    val targetBallId: Int = targetBall,
)

/** Why the player says a shot missed. */
enum class MissReason { THIN, THICK, TOO_SOFT, TOO_HARD, RATTLED, NOT_SURE }

/** How the table after the shot was entered. */
enum class UpdateSource { DRAG, PHOTO, OUTCOME_ONLY }

/**
 * The foul the player says a shot was. A shot has at most one: under the WPA rules only the most serious foul of a shot
 * counts, and every foul gives the opponent the same ball in hand.
 */
enum class FoulKind {
    /** The cue ball was pocketed. */
    SCRATCH,

    /** After the cue ball's first contact no ball reached a cushion (a missed shot only: a potted ball meets the rule). */
    NO_CUSHION,

    /** The cue ball touched a ball other than the lowest one first. */
    WRONG_BALL_FIRST,

    /** A ball left the table, the cue ball included. */
    BALL_OFF_TABLE,

    /** Any other foul, such as a touched ball or a double hit. */
    OTHER,
}

/**
 * What happened: [made] is `null` when the player skipped the question (such a record counts for nothing),
 * [actualCueRest] where the cue ball stopped (`null` when not updated), [layoutAfter] the balls after the shot and [foul]
 * the foul the player recorded, `null` for a legal shot (and for every record written before fouls were recorded).
 */
data class ShotOutcome(
    val made: Boolean?,
    val missReason: MissReason?,
    val actualCueRest: BallSpot?,
    val layoutAfter: LayoutSnapshot?,
    val foul: FoulKind? = null,
)

/**
 * One shot the player played from a plan: the table, the balls before it, what was planned, what happened and the
 * player's error parameters at the time. The layout is kept so the inferences in this package can be run again when the
 * physics or the player model improves.
 *
 * Only positions and numbers are stored. [tableProfileId] is the id of the saved table the shot was played on, `null` for
 * a table that was never saved.
 *
 * - [cueBallPlaced] says whether the player placed the cue ball: `true` when the table after the shot came from a photo or
 *   the cue ball was moved more than [CUE_BALL_PLACED_MIN_METERS] from where the update started it, `false` when the update
 *   was finished with the cue ball where the plan left it, and `null` for a record written before this was stored. A
 *   shot that is `null` is never counted as placed.
 * - [rackId] names the rack the shot belongs to: every shot played from one start on a table shares it. It is a random
 *   identifier with no meaning of its own, `null` for a record written before racks were stored.
 */
data class ShotAttemptRecord(
    val id: String,
    val recordedAtEpochMs: Long,
    val tableProfileId: String?,
    val gameType: GameType,
    val tableLengthMeters: Double,
    val tableWidthMeters: Double,
    val pocketPreset: PocketPreset,
    val layoutBefore: LayoutSnapshot,
    val planned: PlannedShotSnapshot,
    val outcome: ShotOutcome,
    val source: UpdateSource,
    val aimErrorStdRadAtTime: Double,
    val speedAccuracySlopeAtTime: Double,
    val cueBallPlaced: Boolean? = null,
    val rackId: String? = null,
) {
    /** `true` when made, `false` when missed, `null` when not recorded. */
    val made: Boolean? get() = outcome.made

    companion object {
        /**
         * A cue ball moved further than this (5 mm) from where the update started it counts as placed by the player; a
         * smaller move is a nudge of the finger, not a placement.
         */
        const val CUE_BALL_PLACED_MIN_METERS: Double = 0.005
    }
}

/**
 * The record of a planned shot that has been played: [step] is the planner's step, [layoutBefore] the layout it was
 * planned on, [rules] the game, [profile] the player's profile at the time (its aim error and speed-accuracy slope are
 * kept), [tableProfileId] the saved table (or `null`), [id] and [nowEpochMs] the record's identity and time, [outcome]
 * what happened and [source] how it was entered. [cueBallPlaced] and [rackId] are stored as given (see
 * [ShotAttemptRecord]).
 *
 * The planned snapshot takes the cut and the two distances from the step's geometric aim, the make probability from the
 * step's uncertainty result, the position probability from the step, and the planned cue rest from the layout the plan
 * leaves after the step (the nominal landing when the step carries no layout). A table whose pockets are not one of the
 * [PocketPreset]s is recorded with its kind's default preset.
 */
fun ShotAttemptRecord.Companion.fromPlannedStep(
    step: PlannedShotStep,
    layoutBefore: TableLayout,
    rules: GameRulesState,
    profile: PlayerProfile,
    tableProfileId: String?,
    id: String,
    nowEpochMs: Long,
    outcome: ShotOutcome,
    source: UpdateSource,
    cueBallPlaced: Boolean? = null,
    rackId: String? = null,
): ShotAttemptRecord {
    val table = layoutBefore.table
    val aim = step.compensatedAim.geometricAim
    val rest = step.resultingLayout?.cueBall()?.position ?: step.uncertainty.nominalLandingPosition
    return ShotAttemptRecord(
        id = id,
        recordedAtEpochMs = nowEpochMs,
        tableProfileId = tableProfileId,
        gameType = rules.gameType,
        tableLengthMeters = table.lengthMeters,
        tableWidthMeters = table.widthMeters,
        pocketPreset = table.pocketPreset ?: table.kind.defaultPocketPreset,
        layoutBefore = LayoutSnapshot.from(layoutBefore),
        planned = PlannedShotSnapshot(
            targetBall = step.targetBall.number,
            pocketIndex = PocketId.entries.indexOf(step.pocketId),
            cueSpeedMps = step.cueSpeedMps,
            tipSide = step.recommendedTip.sideRatio,
            tipVertical = step.recommendedTip.verticalRatio,
            cutAngleRad = aim.cutAngleRadians,
            cueToObjectMeters = aim.cueBallPos.distanceTo(aim.objectBallPos),
            objectToPocketMeters = aim.objectToPocketDistanceMeters,
            plannedMakeProbability = step.uncertainty.makeProbability,
            plannedPositionProbability = step.positionSuccessProbability,
            plannedCueRest = BallSpot(0, rest.x, rest.y),
            targetBallId = step.targetBall.id,
        ),
        outcome = outcome,
        source = source,
        aimErrorStdRadAtTime = profile.aimErrorStdRad,
        speedAccuracySlopeAtTime = profile.speedAccuracySlope,
        cueBallPlaced = cueBallPlaced,
        rackId = rackId,
    )
}

/**
 * The table of this record as it can be rebuilt from the record alone: its length and width, the ball size of its
 * [PocketPreset] and the pockets cut as that preset, with the default cloth. Callers that know the table's cloth pass their
 * own table to the inferences instead.
 */
fun ShotAttemptRecord.nominalTable(): TableSpec {
    val radius = if (pocketPreset == PocketPreset.SNOOKER) {
        TableSpec.SNOOKER_BALL_RADIUS_METERS
    } else {
        TableSpec.POOL_BALL_RADIUS_METERS
    }
    return TableSpec(lengthMeters = tableLengthMeters, widthMeters = tableWidthMeters, ballRadiusMeters = radius)
        .withPocketPreset(pocketPreset)
}

/** The pocket of this record's planned shot on [table], or `null` when its index is out of range. */
internal fun ShotAttemptRecord.plannedPocket(table: TableSpec): PocketSpec? {
    val id = PocketId.entries.getOrNull(planned.pocketIndex) ?: return null
    return table.pockets.firstOrNull { it.id == id }
}
