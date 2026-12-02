package com.runout.app.profile

import com.runout.engine.model.GameType
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.PlannedShotSnapshot
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotOutcome
import com.runout.engine.profile.UpdateSource

/** Made-up shot records for the tests of the player statistics: positions and numbers only. */
internal object SyntheticShotRecords {
    /**
     * A synthetic shot: the cue ball at the head end and the object ball a metre or so away, aimed at the foot-right
     * pocket, with a cut that depends on [index] so the shots fall into more than one group.
     */
    fun record(
        index: Int,
        made: Boolean?,
        tableId: String?,
        cutAngleRad: Double = if (index % 2 == 0) 0.05 else 0.9,
        plannedMakeProbability: Double = 0.8,
        missReason: MissReason? = if (made == false) MissReason.THIN else null,
    ): ShotAttemptRecord = ShotAttemptRecord(
        id = "shot-$index",
        recordedAtEpochMs = 1_000_000L + index,
        tableProfileId = tableId,
        gameType = GameType.NINE_BALL,
        tableLengthMeters = 2.54,
        tableWidthMeters = 1.27,
        pocketPreset = PocketPreset.TOURNAMENT,
        layoutBefore = LayoutSnapshot(
            listOf(BallSpot(0, 0.90, 0.50), BallSpot(1, 1.60, 0.80), BallSpot(9, 2.20, 0.40)),
        ),
        planned = PlannedShotSnapshot(
            targetBall = 1,
            pocketIndex = PocketId.entries.indexOf(PocketId.FOOT_RIGHT),
            cueSpeedMps = 1.6,
            tipSide = 0.0,
            tipVertical = 0.0,
            cutAngleRad = cutAngleRad,
            cueToObjectMeters = 0.76,
            objectToPocketMeters = 1.05,
            plannedMakeProbability = plannedMakeProbability,
            plannedPositionProbability = null,
            plannedCueRest = null,
        ),
        outcome = ShotOutcome(made = made, missReason = missReason, actualCueRest = null, layoutAfter = null),
        source = UpdateSource.OUTCOME_ONLY,
        aimErrorStdRadAtTime = 0.0025,
        speedAccuracySlopeAtTime = 0.5,
    )

    /** Thirty shots on two saved tables ("table-a", "table-b") and one that was never saved; every third one is missed. */
    fun thirty(): List<ShotAttemptRecord> = (0 until 30).map { i ->
        record(
            index = i,
            made = i % 3 != 0,
            tableId = when {
                i < 12 -> "table-a"
                i < 24 -> "table-b"
                else -> null
            },
        )
    }

    /** [count] shots that all missed a straight pot the planner rated at 90 %: a weak spot the advisor has a drill for. */
    fun missedStraightPots(count: Int): List<ShotAttemptRecord> = (0 until count).map {
        record(it, made = false, tableId = null, cutAngleRad = 0.0, plannedMakeProbability = 0.9)
    }
}
