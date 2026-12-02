package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Records of a table that holds two balls of one number (a spare from another set): the player-model readers find the
 * ball the player shot at by its id, so they read the same shot they would read with the twin taken off the table, and not
 * the other ball that carries the number.
 */
class TwinRecordReadersTest {
    private val table = RecordFixtures.table
    private val r = table.ballRadiusMeters
    private val twinId = Ball.FIRST_DUPLICATE_ID + 1

    /** The shortest distance from [p] to the segment [a]..[b]. */
    private fun distanceToSegment(p: Vec2, a: Vec2, b: Vec2): Double {
        val ab = b - a
        val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / (ab.x * ab.x + ab.y * ab.y)).coerceIn(0.0, 1.0)
        return p.distanceTo(a + ab * t)
    }

    /**
     * A spot for a second ball of the target's number: on the table, clear of every ball and of both paths of [shot] (cue
     * ball to target, target to pocket), so that it is no obstacle and the shot is the same with or without it.
     */
    private fun decoySpot(shot: SyntheticShot): Vec2? {
        val cue = shot.layout.cueBall()!!.position
        val target = shot.target.position
        val mouth = shot.pocket.mouthCenter
        var x = 0.25
        while (x < table.lengthMeters - 0.2) {
            var y = 0.2
            while (y < table.widthMeters - 0.15) {
                val p = Vec2(x, y)
                val clear = shot.layout.balls.all { it.position.distanceTo(p) > 0.35 } &&
                    distanceToSegment(p, cue, target) > 0.3 &&
                    distanceToSegment(p, target, mouth) > 0.3
                if (clear) return p
                y += 0.17
            }
            x += 0.17
        }
        return null
    }

    /**
     * [record] on a table that also holds a decoy ball of the target's number, listed first with the number as its id,
     * while the ball that was shot at becomes the twin with a duplicate id. A reader that looked the target up by number
     * would find the decoy.
     */
    private fun withDecoyListedFirst(record: ShotAttemptRecord, decoy: Vec2): ShotAttemptRecord {
        val number = record.planned.targetBall
        val balls = record.layoutBefore.balls
        val shotAt = balls.first { it.number == number }
        val twin = shotAt.copy(id = twinId)
        return record.copy(
            layoutBefore = LayoutSnapshot(
                listOf(BallSpot(number, decoy.x, decoy.y)) + balls.map { if (it === shotAt) twin else it },
            ),
            planned = record.planned.copy(targetBallId = twinId),
        )
    }

    private class TwinPair(val control: ShotAttemptRecord, val twins: ShotAttemptRecord, val decoy: Vec2)

    /** For each of [shots] that has room for a decoy: its record with and without the twin. */
    private fun pairs(shots: List<SyntheticShot>, made: (Int) -> Boolean, actualRest: (SyntheticShot) -> Vec2? = { null }): List<TwinPair> =
        shots.withIndex().mapNotNull { (i, shot) ->
            val decoy = decoySpot(shot) ?: return@mapNotNull null
            val control = RecordFixtures.record(shot, made = made(i), id = "c$i", actualRest = actualRest(shot))
            TwinPair(control, withDecoyListedFirst(control, decoy), decoy)
        }

    // ---- AimErrorEstimator --------------------------------------------------------------------------------------------

    @Test
    fun theAimFitReadsTheShotAtTheTwinWithTheTwinsGeometry() {
        val pairs = pairs(SyntheticShots.random(12, seed = 41, allowObstacles = false), made = { it % 2 == 0 })
        assertTrue(pairs.size >= 8, "the fixture needs a handful of shots")
        val shaft = ShaftType.STANDARD
        val profile = PlayerProfile(aimErrorStdRad = AimErrorEstimator.sigmaAt(10), speedAccuracySlope = 0.5)
        var otherBallShots = 0
        for ((index, pair) in pairs.withIndex()) {
            assertEquals(twinId, pair.twins.planned.targetBallId)
            assertEquals(2, pair.twins.layoutBefore.balls.count { it.number == pair.twins.planned.targetBall })
            val control = assertNotNull(AimErrorEstimator.prepare(pair.control, table, shaft), "shot $index")
            val twin = assertNotNull(AimErrorEstimator.prepare(pair.twins, table, shaft), "the twin shot $index is rebuilt")
            for (j in listOf(0, 10, 25)) {
                assertEquals(control.probability(j, profile), twin.probability(j, profile), 1e-12, "shot $index at $j")
            }
            // Aimed at the decoy instead (the first ball with the number), it is another shot.
            val decoyShot = pair.twins.copy(planned = pair.twins.planned.copy(targetBallId = pair.twins.planned.targetBall))
            val other = AimErrorEstimator.prepare(decoyShot, table, shaft)
            if (other == null || abs(other.probability(10, profile) - control.probability(10, profile)) > 1e-9) otherBallShots++
        }
        assertTrue(
            otherBallShots >= pairs.size / 2,
            "the other ball of that number is mostly another shot ($otherBallShots of ${pairs.size}), not the ball shot at",
        )
    }

    @Test
    fun theUsableRecordsAndTheFitCountTwinRecordsAndFitThemLikeTheSameShotsWithoutTheTwin() {
        val pairs = pairs(SyntheticShots.random(60, seed = 42, allowObstacles = false), made = { it % 3 != 0 })
        val usable = pairs.filter { AimErrorEstimator.prepare(it.control, table, ShaftType.STANDARD) != null }
        assertTrue(usable.size >= AimErrorEstimator.MIN_RECORDS, "${usable.size} usable shots")
        val control = usable.map { it.control }
        val twins = usable.map { it.twins }

        assertEquals(twins, AimErrorEstimator.usableRecords(twins))
        val controlFit = assertNotNull(AimErrorEstimator.fit(control, 0.0025))
        val twinFit = assertNotNull(AimErrorEstimator.fit(twins, 0.0025))
        assertEquals(controlFit.recordCount, twinFit.recordCount)
        assertEquals(controlFit.madeCount, twinFit.madeCount)
        assertEquals(controlFit.aimErrorStdRad, twinFit.aimErrorStdRad)
        assertEquals(controlFit.speedAccuracySlope, twinFit.speedAccuracySlope)
        assertEquals(controlFit.aimErrorLowRad, twinFit.aimErrorLowRad, 1e-9)
        assertEquals(controlFit.aimErrorHighRad, twinFit.aimErrorHighRad, 1e-9)
    }

    @Test
    fun aRecordWhoseTwinIsNoLongerInItsLayoutIsLeftOutOfTheFit() {
        val pair = pairs(SyntheticShots.random(6, seed = 43, allowObstacles = false), made = { true }).first()
        val withoutTheTwin = pair.twins.copy(
            layoutBefore = LayoutSnapshot(pair.twins.layoutBefore.balls.filter { it.id != twinId }),
        )
        assertEquals(listOf(pair.twins), AimErrorEstimator.usableRecords(listOf(pair.twins)))
        // The number is still on the table (the decoy), but the ball that was shot at is not: nothing to rebuild.
        assertTrue(AimErrorEstimator.usableRecords(listOf(withoutTheTwin)).isEmpty())
    }

    // ---- the other readers of a shot record -----------------------------------------------------------------------------

    private fun restAt(shot: SyntheticShot, ratio: Double): Vec2? {
        val simulation = TableCollisionSimulator.simulatePostImpact(
            shot.layout, shot.target, shot.geometricAim, ratio * shot.speedMps, shot.tip,
        )
        if (!ExecutionErrorModel.pottedAsIntended(simulation, shot.pocket)) return null
        if (simulation.cueBallTrajectory.hitsScratchPocket != null) return null
        return simulation.resultingLayout.cueBall()?.position
    }

    @Test
    fun theSpeedEstimateReadsTheShotAtTheTwin() {
        val truth = 1.2
        val shots = SyntheticShots.random(120, seed = 7, allowObstacles = false)
            .filter { restAt(it, 1.0) != null && restAt(it, truth) != null }
        val pairs = pairs(shots, made = { true }, actualRest = { restAt(it, truth) })
        var compared = 0
        for (pair in pairs) {
            val control = EffectiveSpeedRatioEstimator.estimate(pair.control, table) ?: continue
            val twin = assertNotNull(EffectiveSpeedRatioEstimator.estimate(pair.twins, table), "the twin shot is read too")
            assertEquals(control.ratio, twin.ratio, 1e-9)
            assertEquals(truth, twin.ratio, 0.02)
            if (++compared == 4) break
        }
        assertTrue(compared >= 3, "the fixture needs a few shots that tell the speed: $compared")
    }

    @Test
    fun theShotTypeSaysAlongTheRailOfTheBallThatWasShotAt() {
        val base = RecordFixtures.plainRecord(made = true)
        val midTable = BallSpot(1, 1.5, 0.6)
        val onTheRail = BallSpot(1, 1.5, 0.04, id = twinId)
        val layout = LayoutSnapshot(listOf(BallSpot(0, 0.5, 0.6), midTable, onTheRail))

        val shotAtTheRailBall = base.copy(layoutBefore = layout, planned = base.planned.copy(targetBallId = twinId))
        val shotAtTheOther = base.copy(layoutBefore = layout, planned = base.planned.copy(targetBallId = 1))

        assertTrue(ShotClassifier.classify(shotAtTheRailBall).alongRail, "the twin lies on the rail")
        assertTrue(!ShotClassifier.classify(shotAtTheOther).alongRail, "the first ball with that number does not")
    }

    @Test
    fun thePositionStatsPlayOnWithTheOtherTwinStillOnTheTable() {
        val base = RecordFixtures.plainRecord(made = true).let {
            it.copy(
                gameType = GameType.EIGHT_BALL,
                layoutBefore = LayoutSnapshot(
                    listOf(BallSpot(0, 0.5, 0.6), BallSpot(3, 1.0, 0.3), BallSpot(3, 1.5, 0.6, id = twinId), BallSpot(8, 2.0, 0.9)),
                ),
                planned = it.planned.copy(targetBall = 3, targetBallId = twinId, plannedCueRest = BallSpot(0, 1.4, 0.55)),
                outcome = it.outcome.copy(actualCueRest = BallSpot(0, 1.45, 0.6)),
            )
        }
        // The twin dropped: the other 3 and the 8 are what is left.
        val twinPotted = base.copy(
            outcome = base.outcome.copy(
                layoutAfter = LayoutSnapshot(listOf(BallSpot(0, 1.45, 0.6), BallSpot(3, 1.0, 0.3), BallSpot(8, 2.0, 0.9))),
            ),
        )
        // The first 3 dropped: the twin and the 8 are left.
        val firstPotted = base.copy(
            planned = base.planned.copy(targetBallId = 3),
            outcome = base.outcome.copy(
                layoutAfter = LayoutSnapshot(listOf(BallSpot(0, 1.45, 0.6), BallSpot(3, 1.5, 0.6, id = twinId), BallSpot(8, 2.0, 0.9))),
            ),
        )

        for ((record, leftId) in listOf(twinPotted to 3, firstPotted to twinId)) {
            val seen = ArrayList<Pair<TableLayout, GameRulesState>>()
            val stats = PlayerStatsAggregator.aggregate(
                listOf(record),
                nextShotValue = { layout, rules, _ -> seen += layout to rules; 0.5 },
            )

            assertEquals(1, stats.position.evaluated, "the shot is scored for position")
            assertEquals(2, seen.size, "the next shot is valued from the actual and the planned rest")
            for ((layout, rules) in seen) {
                assertEquals(setOf(0, leftId, 8), layout.balls.map { it.id }.toSet(), "the ball not shot at stays")
                assertEquals(EightBallGroup.SOLIDS, rules.eightBallGroup, "potting a 3 gives the solids")
            }
        }
    }
}
