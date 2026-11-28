package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.ExecutionErrorModel

/** Builds records from [SyntheticShot]s and hand-made values for the profile tests. */
internal object RecordFixtures {
    val table: TableSpec = TableSpec.nineFootPool()

    /** A record of [shot] with the outcome given; the planned numbers are those of [profile] on the shot. */
    fun record(
        shot: SyntheticShot,
        made: Boolean?,
        id: String = "r",
        atMs: Long = 0L,
        tableId: String? = null,
        actualRest: Vec2? = null,
        plannedRest: Vec2? = null,
        layoutAfter: LayoutSnapshot? = null,
        profile: PlayerProfile = PlayerProfile(),
        plannedMake: Double? = null,
        plannedPosition: Double? = null,
    ): ShotAttemptRecord {
        val layout = shot.layout
        val aim = shot.geometricAim
        val make = plannedMake ?: ExecutionErrorModel.makeProbability(
            layout.table, shot.target, layout.cueBall()!!.radiusMeters, shot.pocket, aim,
            shot.speedMps, shot.tip, profile, layout.balls,
        )
        return ShotAttemptRecord(
            id = id,
            recordedAtEpochMs = atMs,
            tableProfileId = tableId,
            gameType = GameType.NINE_BALL,
            tableLengthMeters = layout.table.lengthMeters,
            tableWidthMeters = layout.table.widthMeters,
            pocketPreset = PocketPreset.TOURNAMENT,
            layoutBefore = LayoutSnapshot.from(layout),
            planned = PlannedShotSnapshot(
                targetBall = shot.target.number,
                pocketIndex = PocketId.entries.indexOf(shot.pocket.id),
                cueSpeedMps = shot.speedMps,
                tipSide = shot.tip.sideRatio,
                tipVertical = shot.tip.verticalRatio,
                cutAngleRad = aim.cutAngleRadians,
                cueToObjectMeters = aim.cueBallPos.distanceTo(aim.objectBallPos),
                objectToPocketMeters = aim.objectToPocketDistanceMeters,
                plannedMakeProbability = make,
                plannedPositionProbability = plannedPosition,
                plannedCueRest = plannedRest?.let { BallSpot(0, it.x, it.y) },
            ),
            outcome = ShotOutcome(
                made = made,
                missReason = null,
                actualCueRest = actualRest?.let { BallSpot(0, it.x, it.y) },
                layoutAfter = layoutAfter,
            ),
            source = UpdateSource.DRAG,
            aimErrorStdRadAtTime = profile.aimErrorStdRad,
            speedAccuracySlopeAtTime = profile.speedAccuracySlope,
        )
    }

    /** A bare record with the planned numbers given directly, for the classifier and statistics tests. */
    fun plainRecord(
        cutDeg: Double = 0.0,
        cueToObject: Double = 0.4,
        objectToPocket: Double = 0.4,
        speedMps: Double = PlayerProfile.speedForUnits(5.0),
        tipVertical: Double = 0.0,
        tipSide: Double = 0.0,
        pocketIndex: Int = 4,
        objectAt: Vec2 = Vec2(1.5, 0.6),
        made: Boolean? = true,
        plannedMake: Double = 0.5,
        id: String = "p",
        atMs: Long = 0L,
        tableId: String? = null,
        preset: PocketPreset = PocketPreset.TOURNAMENT,
    ): ShotAttemptRecord = ShotAttemptRecord(
        id = id,
        recordedAtEpochMs = atMs,
        tableProfileId = tableId,
        gameType = GameType.NINE_BALL,
        tableLengthMeters = 2.54,
        tableWidthMeters = 1.27,
        pocketPreset = preset,
        layoutBefore = LayoutSnapshot(listOf(BallSpot(0, 0.5, 0.6), BallSpot(1, objectAt.x, objectAt.y))),
        planned = PlannedShotSnapshot(
            targetBall = 1,
            pocketIndex = pocketIndex,
            cueSpeedMps = speedMps,
            tipSide = tipSide,
            tipVertical = tipVertical,
            cutAngleRad = cutDeg * kotlin.math.PI / 180.0,
            cueToObjectMeters = cueToObject,
            objectToPocketMeters = objectToPocket,
            plannedMakeProbability = plannedMake,
            plannedPositionProbability = null,
            plannedCueRest = null,
        ),
        outcome = ShotOutcome(made, null, null, null),
        source = UpdateSource.OUTCOME_ONLY,
        aimErrorStdRadAtTime = 0.0025,
        speedAccuracySlopeAtTime = 0.5,
    )

    fun layoutOf(vararg balls: Triple<Int, Double, Double>): TableLayout =
        LayoutSnapshot(balls.map { BallSpot(it.first, it.second, it.third) }).toLayout(table)
}
