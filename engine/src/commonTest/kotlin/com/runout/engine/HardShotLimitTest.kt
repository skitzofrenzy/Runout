package com.runout.engine

import com.runout.engine.PlannerScenarios.assertPlanInvariants
import com.runout.engine.PlannerScenarios.layout
import com.runout.engine.PlannerScenarios.nineBall
import com.runout.engine.PlannerScenarios.randomLayout
import com.runout.engine.calibration.CalibratedTableParams
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.calibration.TableSlopeMap
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallContactParams
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.BallState
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.FallbackKind
import com.runout.engine.planner.FallbackShotAdvisor
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutPlan
import com.runout.engine.planner.ShotRecommendation
import com.runout.engine.planner.StepOverride
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The per-table hard-shot limit: the simulation reports the fastest cushion contact, the planners drop strokes above the
 * limit, an edit above it is refused, and a table with no limit plans exactly as before.
 */
class HardShotLimitTest {
    private val profile = PlayerProfile()
    private val nine = TableSpec.nineFootPool()
    private val r = nine.ballRadiusMeters

    /** The fastest any ball met a cushion in the nominal simulation of [step]. */
    private fun cushionSpeed(step: PlannedShotStep): Double =
        assertNotNull(step.uncertainty.postShotSimulation, "Step ${step.stepNumber} carries its simulation").maxCushionImpactSpeedMps

    private fun strokeOf(plan: RunoutPlan): List<List<Any>> =
        plan.steps.map { listOf(it.targetBall.number, it.pocketId, it.recommendedSpeedUnits, it.recommendedTip) }

    private fun withLimit(layout: TableLayout, limit: Double?): TableLayout = layout.copy(table = layout.table.withHardShotLimit(limit))

    // ---------------------------------------------------------------------------------------------
    // The table
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aTableHasNoLimitUnlessOneIsSet() {
        assertNull(nine.hardShotLimitMps)
        assertNull(TableSpec.fullSizeSnooker().hardShotLimitMps)
        assertEquals(2.5, nine.withHardShotLimit(2.5).hardShotLimitMps)
        assertNull(nine.withHardShotLimit(2.5).withHardShotLimit(null).hardShotLimitMps)
    }

    @Test
    fun aLimitMustBeAboveTheLowestAllowedSpeed() {
        assertEquals(0.3, TableSpec.MIN_HARD_SHOT_LIMIT_MPS)
        assertFailsWith<IllegalArgumentException> { nine.withHardShotLimit(0.3) }
        assertFailsWith<IllegalArgumentException> { nine.withHardShotLimit(0.0) }
        assertFailsWith<IllegalArgumentException> { nine.withHardShotLimit(-2.0) }
        assertFailsWith<IllegalArgumentException> { TableSpec(2.54, 1.27, hardShotLimitMps = 0.1) }
        assertEquals(0.31, nine.withHardShotLimit(0.31).hardShotLimitMps)
    }

    @Test
    fun theLimitSurvivesEveryCopyOfThePhysicalTable() {
        val limited = nine.withHardShotLimit(2.2)
        assertEquals(2.2, limited.withSize(2.24, 1.12).hardShotLimitMps)
        assertEquals(2.2, limited.withPocketPreset(PocketPreset.PRO_CUT).hardShotLimitMps)
        assertEquals(2.2, limited.withClothParams(ClothParams(rollingResistanceMuR = 0.015)).hardShotLimitMps)
        assertEquals(2.2, limited.withBallContact(BallContactParams(frictionMu = 0.06)).hardShotLimitMps)
        assertEquals(2.2, limited.copy(name = "Pub table").hardShotLimitMps)
    }

    private fun profileOn(base: TableSpec) = SavedTableProfile(
        id = "p",
        profileName = "Club table",
        baseTableSpec = base,
        calibratedParams = CalibratedTableParams(ClothParams(rollingResistanceMuR = 0.012), ballBallFrictionMuB = 0.07),
        slopeMap = TableSlopeMap(cells = emptyList()),
        calibratedDateIso = "2026-11-24",
    )

    @Test
    fun aCalibrationProfileKeepsTheLimitOfTheTableInUseUnlessItHasOneOfItsOwn() {
        val plain = profileOn(nine)
        assertNull(plain.toEffectiveTableSpec().hardShotLimitMps)
        assertEquals(2.2, plain.toEffectiveTableSpec(nine.withHardShotLimit(2.2)).hardShotLimitMps)
        assertNull(plain.toEffectiveTableSpec(nine).hardShotLimitMps)
        // The same holds whichever branch of the pocket handling applies.
        val customPockets = nine.copy(pocketPreset = null).withHardShotLimit(2.2)
        assertEquals(2.2, plain.toEffectiveTableSpec(customPockets).hardShotLimitMps)
        assertEquals(2.2, profileOn(nine.withSize(2.24, 1.12)).toEffectiveTableSpec(nine.withHardShotLimit(2.2)).hardShotLimitMps)

        val own = profileOn(nine.withHardShotLimit(1.8))
        assertEquals(1.8, own.toEffectiveTableSpec().hardShotLimitMps)
        assertEquals(1.8, own.toEffectiveTableSpec(nine.withHardShotLimit(2.2)).hardShotLimitMps)
        assertEquals(1.8, own.toEffectiveTableSpec(nine).hardShotLimitMps)
        // The calibrated cloth still replaces the cloth.
        assertEquals(0.012, own.toEffectiveTableSpec(nine).cloth.rollingResistanceMuR)
    }

    // ---------------------------------------------------------------------------------------------
    // The measurement
    // ---------------------------------------------------------------------------------------------

    /** A straight shot of the cue ball into the object ball, which then runs the length of the table into the foot cushion. */
    private fun straightShot(cueSpeedMps: Double, table: TableSpec = nine) = run {
        val cue = Ball(number = 0, position = Vec2(0.60, 0.635), radiusMeters = r)
        val ball = Ball(number = 1, position = Vec2(1.20, 0.635), radiusMeters = r)
        val shotLayout = TableLayout(table, listOf(cue, ball))
        val aim = GhostBallAiming.computeAimGeometryToPoint(cue, ball, Vec2(table.lengthMeters, 0.635), table = table)
        val simulation = TableCollisionSimulator.simulatePostImpact(shotLayout, ball, aim, cueSpeedMps, TipOffset())
        Triple(simulation, SpinPhysics.computePostImpactCueState(aim, cueSpeedMps, TipOffset(), table), ball)
    }

    @Test
    fun anObjectBallDrivenStraightIntoACushionArrivesAtTheSlideThenRollSpeed() {
        for (cueSpeed in listOf(1.5, 3.0, 4.5)) {
            val (simulation, post, ball) = straightShot(cueSpeed)
            val launch = post.objectBall.velocity.length()
            // The ball leaves the contact with the spin the cue ball's roll gave it (about the cross-table axis).
            val spinFactor = post.objectBall.spinVelocity.dot(post.objectBall.velocity.normalized()) / launch
            val distance = (nine.lengthMeters - r) - ball.position.x
            val expected = MotionPhysics.slideThenRollSpeedAfterDistanceMps(
                launch, distance, nine.cloth.slidingFrictionMuS, nine.cloth.rollingResistanceMuR, spinFactor,
            )
            assertTrue(expected > 0.3, "The ball reaches the cushion: $expected m/s")
            assertEquals(expected, simulation.maxCushionImpactSpeedMps, expected * 0.01, "cue speed $cueSpeed, launch $launch")
        }
    }

    @Test
    fun aBallStruckAtThreeMetresPerSecondMeetsTheCushionAtTheAnalyticSpeed() {
        val start = Vec2(0.60, 0.635)
        val distance = (nine.lengthMeters - r) - start.x
        val traced = TableCollisionSimulator.traceCueBallMeasured(
            table = nine,
            cueState = BallState(start, Vec2(3.0, 0.0)),
            cueRadius = r,
            spin = CueBallSpinPreset.STUN,
            initialDeflectionAngleRad = 0.0,
            rollingDeflectionAngleRad = 0.0,
        )
        val expected = MotionPhysics.slideThenRollSpeedAfterDistanceMps(
            3.0, distance, nine.cloth.slidingFrictionMuS, nine.cloth.rollingResistanceMuR,
        )
        assertEquals(expected, traced.maxCushionImpactSpeedMps, expected * 0.01)
        // The first contact is the fastest one: the ball rebounds slower and every later contact is slower still.
        val onceOnly = TableCollisionSimulator.traceCueBallMeasured(
            table = nine,
            cueState = BallState(start, Vec2(3.0, 0.0)),
            cueRadius = r,
            spin = CueBallSpinPreset.STUN,
            initialDeflectionAngleRad = 0.0,
            rollingDeflectionAngleRad = 0.0,
            maxCushions = 1,
        )
        assertEquals(traced.maxCushionImpactSpeedMps, onceOnly.maxCushionImpactSpeedMps, 1e-9)
    }

    @Test
    fun aShotWhoseBallsNeverReachACushionReportsNoCushionSpeed() {
        // A short, soft pot into the corner: the cue ball stops near where it hit, the object ball drops.
        val cue = Ball(number = 0, position = Vec2(2.15, 0.30), radiusMeters = r)
        val ball = Ball(number = 1, position = Vec2(2.30, 0.20), radiusMeters = r)
        val shotLayout = TableLayout(nine, listOf(cue, ball))
        val pocket = nine.pockets.first { it.id == PocketId.FOOT_LEFT }
        val aim = GhostBallAiming.computeAimGeometry(cue, ball, pocket, shotLayout.balls, table = nine)
        val simulation = TableCollisionSimulator.simulatePostImpact(shotLayout, ball, aim, 1.0, TipOffset())
        assertTrue(simulation.targetBallPotted, "Precondition: the object ball drops")
        assertEquals(0, simulation.cueBallTrajectory.cushionContacts, "Precondition: the cue ball meets no cushion")
        assertEquals(0.0, simulation.maxCushionImpactSpeedMps)
    }

    @Test
    fun aFasterStrokeMeetsTheCushionFaster() {
        val speeds = listOf(1.5, 2.5, 3.5, 4.5).map { straightShot(it).first.maxCushionImpactSpeedMps }
        assertTrue(speeds.zipWithNext().all { (a, b) -> b > a }, "Cushion speeds rise with stroke speed: $speeds")
    }

    @Test
    fun ballLeavesTableComparesTheFastestCushionContactWithTheLimit() {
        val simulation = straightShot(3.0).first
        val speed = simulation.maxCushionImpactSpeedMps
        assertTrue(speed > 1.0)
        assertFalse(nine.ballLeavesTable(simulation), "a table with no limit never loses a ball")
        assertFalse(nine.withHardShotLimit(speed + 0.01).ballLeavesTable(simulation))
        assertFalse(nine.withHardShotLimit(speed).ballLeavesTable(simulation), "at the limit is within it")
        assertTrue(nine.withHardShotLimit(speed - 0.01).ballLeavesTable(simulation))
        assertTrue(nine.withHardShotLimit(0.31).ballLeavesTable(simulation))
        assertTrue(nine.withHardShotLimit(1.0).ballLeavesTable(simulation.copy(maxCushionImpactSpeedMps = 1.5)))
        assertFalse(nine.withHardShotLimit(1.0).ballLeavesTable(simulation.copy(maxCushionImpactSpeedMps = 0.0)))
    }

    @Test
    fun theLimitDoesNotChangeTheSimulationItself() {
        val free = straightShot(3.0).first
        val limited = straightShot(3.0, nine.withHardShotLimit(0.5)).first
        assertEquals(free, limited.copy(resultingLayout = free.resultingLayout))
        assertEquals(free.maxCushionImpactSpeedMps, limited.maxCushionImpactSpeedMps)
    }

    // ---------------------------------------------------------------------------------------------
    // The run-out planner
    // ---------------------------------------------------------------------------------------------

    private val seeds = 3001..3012
    private val oneShotSeeds = 3001..3040

    @Test
    fun aLimitBelowThePowerStrokeChangesThePlanAndNoStepExceedsIt() {
        var changed = 0
        for (seed in seeds) {
            val table = randomLayout(seed, (0..9).toList())
            val free = MultiShotPlanner.planRunout(table, nineBall, profile, horizonShots = 2).firstOrNull() ?: continue
            val fastest = free.steps.maxOf { cushionSpeed(it) }
            if (fastest < 1.0) continue
            val limit = 0.8 * fastest
            val limitedTable = withLimit(table, limit)
            val limitedPlans = MultiShotPlanner.planRunout(limitedTable, nineBall, profile, horizonShots = 2)
            for (plan in limitedPlans) {
                assertPlanInvariants(plan, limitedTable, nineBall, "seed $seed, limit $limit")
                for (step in plan.steps) {
                    assertTrue(cushionSpeed(step) <= limit, "seed $seed: step ${step.stepNumber} meets a cushion at ${cushionSpeed(step)} > $limit")
                    assertTrue(step.legalAsPlanned)
                }
            }
            val best = limitedPlans.firstOrNull()
            if (best == null || strokeOf(best) != strokeOf(free)) changed++
            assertNotEquals(strokeOf(free), best?.let { strokeOf(it) }, "seed $seed: the power stroke is gone")
            println("seed $seed: fastest cushion contact ${"%.2f".format(fastest)} m/s, limit ${"%.2f".format(limit)}: " +
                (best?.steps?.joinToString { "#${it.targetBall.number} u=${it.recommendedSpeedUnits} ${"%.2f".format(cushionSpeed(it))}" } ?: "no plan"))
        }
        assertTrue(changed >= 2, "Only $changed layouts exercised the limit; change the seeds")
    }

    @Test
    fun aLimitAboveEveryCushionSpeedPlansExactlyAsWithNone() {
        var compared = 0
        for (seed in seeds) {
            val table = randomLayout(seed, (0..9).toList())
            val free = MultiShotPlanner.planRunout(table, nineBall, profile, horizonShots = 2)
            val loose = MultiShotPlanner.planRunout(withLimit(table, 50.0), nineBall, profile, horizonShots = 2)
            assertEquals(free.map { strokeOf(it) }, loose.map { strokeOf(it) }, "seed $seed")
            assertEquals(
                free.map { it.cumulativeRunoutProbability },
                loose.map { it.cumulativeRunoutProbability },
                "seed $seed",
            )
            assertEquals(
                free.map { plan -> plan.steps.map { it.uncertainty.makeProbability } },
                loose.map { plan -> plan.steps.map { it.uncertainty.makeProbability } },
                "seed $seed",
            )
            compared += free.size
        }
        assertTrue(compared > 5, "$compared plans compared")
    }

    @Test
    fun aLowLimitLeavesOnlyPlansWhoseStrokesStayUnderIt() {
        val table = randomLayout(3001, (0..9).toList())
        val limitedTable = withLimit(table, 0.5)
        for (plan in MultiShotPlanner.planRunout(limitedTable, nineBall, profile, horizonShots = 3)) {
            assertTrue(plan.steps.all { cushionSpeed(it) <= 0.5 })
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The one-shot planner
    // ---------------------------------------------------------------------------------------------

    private fun cushionSpeed(table: TableLayout, shot: ShotRecommendation): Double {
        val tip = SpinPhysics.tipForImpactState(
            shot.recommendedSpin, shot.recommendedCueSpeedMps, shot.aim.cueToGhostDistanceMeters, table.table,
        ) ?: TipOffset.fromPreset(shot.recommendedSpin)
        return TableCollisionSimulator.simulatePostImpact(table, shot.targetBall, shot.aim, shot.recommendedCueSpeedMps, tip)
            .maxCushionImpactSpeedMps
    }

    @Test
    fun theOneShotPlannerDropsStrokesAboveTheLimit() {
        var exercised = 0
        for (seed in oneShotSeeds) {
            val table = randomLayout(seed, (0..9).toList())
            val free = OneShotPlanner.rankShots(table, nineBall, playerProfile = profile)
            val fastest = free.maxOfOrNull { cushionSpeed(table, it) } ?: continue
            if (fastest < 1.5) continue
            val limit = 0.7 * fastest
            val limitedTable = withLimit(table, limit)
            val limited = OneShotPlanner.rankShots(limitedTable, nineBall, playerProfile = profile)
            for (shot in limited) {
                assertTrue(cushionSpeed(limitedTable, shot) <= limit, "seed $seed: #${shot.targetBall.number} ${shot.pocket.id}")
            }
            fun keys(shots: List<ShotRecommendation>) =
                shots.map { listOf(it.targetBall.number, it.pocket.id, it.recommendedSpin, it.recommendedSpeedUnits) }
            assertNotEquals(keys(free), keys(limited), "seed $seed")
            exercised++
        }
        assertTrue(exercised >= 2, "Only $exercised layouts exercised the limit; change the seeds")
    }

    @Test
    fun theOneShotPlannerIsUnchangedByALimitNoStrokeReaches() {
        for (seed in seeds) {
            val table = randomLayout(seed, (0..9).toList())
            val free = OneShotPlanner.rankShots(table, nineBall, playerProfile = profile)
            val loose = OneShotPlanner.rankShots(withLimit(table, 50.0), nineBall, playerProfile = profile)
            assertEquals(
                free.map { listOf(it.targetBall.number, it.pocket.id, it.recommendedSpin, it.recommendedSpeedUnits, it.score) },
                loose.map { listOf(it.targetBall.number, it.pocket.id, it.recommendedSpin, it.recommendedSpeedUnits, it.score) },
                "seed $seed",
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The fallback advisor
    // ---------------------------------------------------------------------------------------------

    private val wall = listOf(2, 3, 4, 5, 6).mapIndexed { i, n -> n to (1.75 to 0.635 + (i - 2) * 0.06) }
    private val kickLayout = layout(*(listOf(0 to (0.60 to 0.635), 1 to (2.00 to 0.635), 9 to (0.40 to 1.10)) + wall).toTypedArray())

    /** The fastest cushion contact of the kick [advice] describes, replayed from its first line. */
    private fun kickCushionSpeed(table: TableLayout, advice: FallbackAdvice): Double {
        val cue = assertNotNull(table.cueBall())
        val target = assertNotNull(table.ballByNumber(advice.targetBallNumbers.single()))
        val direction = (advice.lines[0].to - advice.lines[0].from).normalized()
        return TableCollisionSimulator.traceCueBallMeasured(
            table = table.table,
            cueState = BallState(cue.position, direction * profile.speedForUnits(advice.speedUnits)),
            cueRadius = cue.radiusMeters,
            spin = CueBallSpinPreset.STUN,
            initialDeflectionAngleRad = 0.0,
            rollingDeflectionAngleRad = 0.0,
            obstacleBalls = listOf(target),
            maxCushions = 1,
        ).maxCushionImpactSpeedMps
    }

    @Test
    fun aKickIsNotOfferedAtASpeedThatBreaksTheLimit() {
        val free = assertNotNull(FallbackShotAdvisor.advise(kickLayout, nineBall, profile))
        assertEquals(FallbackKind.KICK, free.kind)
        val freeSpeed = kickCushionSpeed(kickLayout, free)
        assertTrue(freeSpeed > 0.5, "The kick meets a cushion at $freeSpeed m/s")

        val limit = 0.8 * freeSpeed
        val limitedLayout = withLimit(kickLayout, limit)
        val limited = FallbackShotAdvisor.advise(limitedLayout, nineBall, profile)
        if (limited != null && limited.kind == FallbackKind.KICK) {
            assertTrue(kickCushionSpeed(limitedLayout, limited) <= limit, "The kick that is offered keeps under $limit m/s")
            assertNotEquals(free.speedUnits, limited.speedUnits)
        }
        // No kick of the grid is gentle enough for a limit just above the lowest allowed one.
        val tiny = FallbackShotAdvisor.advise(withLimit(kickLayout, 0.31), nineBall, profile)
        assertTrue(tiny == null || tiny.kind != FallbackKind.KICK, "A kick at 0.31 m/s: $tiny")
        // A limit no kick reaches changes nothing.
        assertEquals(free, FallbackShotAdvisor.advise(withLimit(kickLayout, 50.0), nineBall, profile))
    }

    /** The fastest cushion contact of the safety [advice] describes, replayed from its first line. */
    private fun safetyCushionSpeed(table: TableLayout, advice: FallbackAdvice): Double {
        val cue = assertNotNull(table.cueBall())
        val target = assertNotNull(table.ballByNumber(advice.targetBallNumbers.single()))
        val ghost = advice.lines[0].to
        val aim = GhostBallAiming.computeAimGeometryToPoint(
            cueBall = cue,
            objectBall = target,
            targetPoint = target.position + (target.position - ghost).normalized(),
            otherBalls = table.balls,
            table = table.table,
        )
        val simulation = TableCollisionSimulator.simulatePostImpact(
            table, target, aim, profile.speedForUnits(advice.speedUnits), advice.tip,
        )
        val rest = assertNotNull(advice.cueBallRest)
        assertEquals(0.0, simulation.resultingLayout.cueBall()!!.position.distanceTo(rest), 1e-6, "The replay is the advised safety")
        return simulation.maxCushionImpactSpeedMps
    }

    @Test
    fun aSafetyIsNotOfferedAtASpeedThatBreaksTheLimit() {
        var exercised = 0
        for (seed in 1..200) {
            val table = randomLayout(seed, listOf(0, 1, 2, 3, 4, 5, 9))
            val free = FallbackShotAdvisor.advise(table, nineBall, profile) ?: continue
            if (free.kind != FallbackKind.SAFETY) continue
            val freeSpeed = safetyCushionSpeed(table, free)
            if (freeSpeed < 0.45) continue
            val limit = 0.8 * freeSpeed
            val limitedTable = withLimit(table, limit)
            val limited = FallbackShotAdvisor.advise(limitedTable, nineBall, profile)
            if (limited != null && limited.kind == FallbackKind.SAFETY) {
                assertTrue(safetyCushionSpeed(limitedTable, limited) <= limit, "seed $seed: the safety that is offered keeps under $limit m/s")
            }
            assertNotEquals(free, limited, "seed $seed: the safety that breaks the limit is gone")
            // A limit above every cushion contact changes nothing.
            assertEquals(free.copy(resultingLayout = null), FallbackShotAdvisor.advise(withLimit(table, 50.0), nineBall, profile)?.copy(resultingLayout = null), "seed $seed")
            assertEquals(free.resultingLayout?.balls, FallbackShotAdvisor.advise(withLimit(table, 50.0), nineBall, profile)?.resultingLayout?.balls)
            exercised++
        }
        assertTrue(exercised >= 3, "Only $exercised layouts exercised the limit; change the seeds")
    }

    // ---------------------------------------------------------------------------------------------
    // The rolling planner
    // ---------------------------------------------------------------------------------------------

    @Test
    fun anEditAboveTheLimitIsRefusedWithTheTableReason() {
        var refused = 0
        for (seed in 3001..3080) {
            val table = randomLayout(seed, (0..9).toList())
            val power = MultiShotPlanner.planRunout(table, nineBall, profile, horizonShots = 1).firstOrNull()?.steps?.first() ?: continue
            val speed = cushionSpeed(power)
            if (speed < 0.6) continue
            val limitedTable = withLimit(table, 0.8 * speed)
            val start = RollingRunoutPlanner.start(limitedTable, nineBall, profile, 1)
            if (start.window == null) continue
            assertNull(RollingRunoutPlanner.advanceRefusal(start), "Precondition: the planner's own shot keeps under the limit")

            val edited = RollingRunoutPlanner.setOverride(start, StepOverride.of(power))
            val step = assertNotNull(edited.focusStep, "An edit above the limit is still shown")
            assertTrue(cushionSpeed(step) > 0.8 * speed, "The edited stroke is the fast one")
            assertFalse(step.legalAsPlanned)
            assertFalse(edited.canAdvance)
            val reason = assertNotNull(RollingRunoutPlanner.advanceRefusal(edited))
            assertTrue(reason.startsWith("A ball hits a cushion faster than this table allows"), reason)

            val tried = RollingRunoutPlanner.acceptAndAdvance(edited)
            assertEquals(reason, tried.refusalReason)
            assertTrue(tried.acceptedSteps.isEmpty())

            val reset = RollingRunoutPlanner.clearOverride(edited)
            assertNull(RollingRunoutPlanner.advanceRefusal(reset), "Resetting the step gives back one the table allows")
            refused++
        }
        assertTrue(refused >= 2, "Only $refused layouts produced an edit above the limit; change the seeds")
    }

    @Test
    fun theSameEditOnATableWithNoLimitIsAccepted() {
        for (seed in seeds) {
            val table = randomLayout(seed, (0..9).toList())
            val free = MultiShotPlanner.planRunout(table, nineBall, profile, horizonShots = 2).firstOrNull() ?: continue
            if (cushionSpeed(free.steps.first()) < 1.0) continue
            val start = RollingRunoutPlanner.start(table, nineBall, profile, 2)
            val edited = RollingRunoutPlanner.setOverride(start, StepOverride.of(free.steps.first()))
            assertNull(RollingRunoutPlanner.advanceRefusal(edited), "seed $seed")
            return
        }
        error("No layout had a fast first stroke; change the seeds")
    }
}
