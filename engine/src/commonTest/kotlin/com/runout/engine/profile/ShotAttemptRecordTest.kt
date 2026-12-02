package com.runout.engine.profile

import com.runout.engine.PlannerScenarios
import com.runout.engine.math.Vec2
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.MultiShotPlanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ShotAttemptRecordTest {
    private val outcome = ShotOutcome(made = true, missReason = null, actualCueRest = BallSpot(0, 1.0, 0.5), layoutAfter = null)

    @Test
    fun aLayoutSnapshotRoundTripsThroughATable() {
        val layout = PlannerScenarios.naturalAngle
        val snapshot = LayoutSnapshot.from(layout)
        assertEquals(layout.balls.map { it.number }, snapshot.balls.map { it.number })
        val back = snapshot.toLayout(layout.table)
        assertEquals(layout.balls.map { it.position }, back.balls.map { it.position })
        assertEquals(layout.table.ballRadiusMeters, back.balls.first().radiusMeters)
        assertEquals(BallSpot(0, layout.cueBall()!!.position.x, layout.cueBall()!!.position.y), snapshot.spotOf(0))
    }

    @Test
    fun aPlannedStepFillsThePlannedSnapshot() {
        val layout = PlannerScenarios.naturalAngle
        val profile = PlayerProfile(aimErrorStdRad = 0.0031, speedAccuracySlope = 0.4)
        val rules = PlannerScenarios.nineBall
        val step = MultiShotPlanner.planRunout(layout, rules, profile, horizonShots = 2).first().steps.first()

        val record = ShotAttemptRecord.fromPlannedStep(
            step = step, layoutBefore = layout, rules = rules, profile = profile, tableProfileId = "club",
            id = "r1", nowEpochMs = 1234L, outcome = outcome, source = UpdateSource.DRAG,
        )
        val aim = step.compensatedAim.geometricAim
        assertEquals("r1", record.id)
        assertEquals(1234L, record.recordedAtEpochMs)
        assertEquals("club", record.tableProfileId)
        assertEquals(GameType.NINE_BALL, record.gameType)
        assertEquals(layout.table.lengthMeters, record.tableLengthMeters)
        assertEquals(layout.table.widthMeters, record.tableWidthMeters)
        assertEquals(PocketPreset.TOURNAMENT, record.pocketPreset)
        assertEquals(0.0031, record.aimErrorStdRadAtTime)
        assertEquals(0.4, record.speedAccuracySlopeAtTime)
        assertEquals(UpdateSource.DRAG, record.source)
        assertEquals(outcome, record.outcome)
        assertEquals(LayoutSnapshot.from(layout), record.layoutBefore)

        val planned = record.planned
        assertEquals(step.targetBall.number, planned.targetBall)
        assertEquals(PocketId.entries.indexOf(step.pocketId), planned.pocketIndex)
        assertEquals(step.cueSpeedMps, planned.cueSpeedMps)
        assertEquals(step.recommendedTip.sideRatio, planned.tipSide)
        assertEquals(step.recommendedTip.verticalRatio, planned.tipVertical)
        assertEquals(aim.cutAngleRadians, planned.cutAngleRad)
        assertEquals(aim.cueBallPos.distanceTo(aim.objectBallPos), planned.cueToObjectMeters, 1e-12)
        assertEquals(aim.objectToPocketDistanceMeters, planned.objectToPocketMeters)
        assertEquals(step.uncertainty.makeProbability, planned.plannedMakeProbability)
        assertEquals(step.positionSuccessProbability, planned.plannedPositionProbability)
        val rest = assertNotNull(planned.plannedCueRest)
        val planRest = assertNotNull(step.resultingLayout?.cueBall()?.position)
        assertEquals(0, rest.number)
        assertEquals(planRest, Vec2(rest.x, rest.y))
        assertNotNull(record.made)
        assertTrue(ShotClassifier.classify(record).cut.ordinal >= 0)
    }

    @Test
    fun aRecordWithoutASavedTableOrAPlanLayoutStillBuilds() {
        val layout = PlannerScenarios.naturalAngle
        val step = MultiShotPlanner.planRunout(layout, PlannerScenarios.nineBall, horizonShots = 1).first().steps.first()
        val bare = step.copy(resultingLayout = null)
        val record = ShotAttemptRecord.fromPlannedStep(
            bare, layout, PlannerScenarios.nineBall, PlayerProfile(), null, "r2", 0L,
            ShotOutcome(null, null, null, null), UpdateSource.OUTCOME_ONLY,
        )
        assertEquals(null, record.tableProfileId)
        val rest = assertNotNull(record.planned.plannedCueRest)
        assertEquals(step.uncertainty.nominalLandingPosition, Vec2(rest.x, rest.y))
    }

    @Test
    fun theNominalTableRebuildsFromTheRecord() {
        val record = RecordFixtures.plainRecord()
        val table = record.nominalTable()
        assertEquals(2.54, table.lengthMeters)
        assertEquals(1.27, table.widthMeters)
        assertEquals(TableSpec.POOL_BALL_RADIUS_METERS, table.ballRadiusMeters)
        assertEquals(PocketPreset.TOURNAMENT, table.pocketPreset)
        val snooker = RecordFixtures.plainRecord(preset = PocketPreset.SNOOKER).nominalTable()
        assertEquals(TableSpec.SNOOKER_BALL_RADIUS_METERS, snooker.ballRadiusMeters)
        assertEquals(PocketPreset.SNOOKER, snooker.pocketPreset)
    }
}
