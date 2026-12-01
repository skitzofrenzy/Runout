package com.runout.engine

import com.runout.engine.PlannerScenarios.f2
import com.runout.engine.PlannerScenarios.layout
import com.runout.engine.PlannerScenarios.nineBall
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutionErrorModel
import com.runout.engine.planner.FallbackShotAdvisor
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The cue-line error grows linearly with the stroke speed (Schmidt et al. 1979): [PlayerProfile.cueLineSpreadAt]. These
 * tests pin the formula, its effect on the make probability, the pruning bound that has to stay valid for every speed the
 * planner may try, and the controlled-speed ceiling of the planners.
 */
class SpeedAccuracyLawTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val footLeft: PocketSpec = table.pocketById(PocketId.FOOT_LEFT)
    private val sideLeft: PocketSpec = table.pocketById(PocketId.SIDE_LEFT)
    private val vRef = PlayerProfile.REFERENCE_STROKE_SPEED_MPS
    private val slopes = listOf(0.0, 0.5, 1.0)

    private fun profileWith(slope: Double, base: PlayerProfile = PlannerScenarios.intermediate): PlayerProfile =
        base.copy(speedAccuracySlope = slope)

    // ---- The formula ------------------------------------------------------------------------------------------------

    @Test
    fun spreadAtTheReferenceSpeedIsTheAimError() {
        for (slope in slopes) {
            val profile = profileWith(slope)
            assertEquals(profile.aimErrorStdRad, profile.cueLineSpreadAt(vRef), 1e-12, "slope $slope")
        }
    }

    @Test
    fun spreadAtTwiceTheReferenceSpeedIsOneAndAHalfTimesWithTheDefaultSlope() {
        val profile = profileWith(0.5)
        assertEquals(1.5 * profile.aimErrorStdRad, profile.cueLineSpreadAt(2.0 * vRef), 1e-12)
        assertEquals(0.75 * profile.aimErrorStdRad, profile.cueLineSpreadAt(0.5 * vRef), 1e-12)
    }

    @Test
    fun withoutASlopeTheSpreadIsConstant() {
        val profile = profileWith(0.0)
        for (speed in listOf(0.2, 1.0, vRef, 3.0, 4.2)) {
            assertEquals(profile.aimErrorStdRad, profile.cueLineSpreadAt(speed), 1e-12, "speed $speed")
        }
    }

    @Test
    fun withASlopeOfOneTheSpreadIsProportionalToTheSpeed() {
        val profile = profileWith(1.0)
        assertEquals(2.0 * profile.aimErrorStdRad, profile.cueLineSpreadAt(2.0 * vRef), 1e-12)
        assertEquals(0.5 * profile.aimErrorStdRad, profile.cueLineSpreadAt(0.5 * vRef), 1e-12)
    }

    @Test
    fun spreadNeverFallsAsTheStrokeGetsHarderAndStaysPositive() {
        for (slope in listOf(0.0, 0.5, 1.0, 1.5, 2.0)) {
            val profile = profileWith(slope)
            var previous = 0.0
            for (units in PlayerProfile.SPEED_UNITS) {
                val spread = profile.cueLineSpreadAt(profile.speedForUnits(units))
                assertTrue(spread >= PlayerProfile.MIN_CUE_LINE_SPREAD_RAD, "slope $slope, unit $units: $spread")
                assertTrue(spread >= previous, "slope $slope, unit $units: $spread fell below $previous")
                previous = spread
            }
        }
    }

    @Test
    fun aZeroErrorProfileStillHasAPositiveSpread() {
        val profile = PlayerProfile(aimErrorStdRad = 0.0, speedAccuracySlope = 1.0)
        assertEquals(PlayerProfile.MIN_CUE_LINE_SPREAD_RAD, profile.cueLineSpreadAt(0.0), 0.0)
        assertEquals(PlayerProfile.MIN_CUE_LINE_SPREAD_RAD, profile.cueLineSpreadAt(Double.NaN), 0.0)
    }

    @Test
    fun theSlopeIsLimitedToZeroToTwoAndDefaultsForEveryLevel() {
        assertEquals(0.5, PlayerProfile().speedAccuracySlope)
        assertFailsWith<IllegalArgumentException> { PlayerProfile(speedAccuracySlope = -0.01) }
        assertFailsWith<IllegalArgumentException> { PlayerProfile(speedAccuracySlope = 2.01) }
        assertFailsWith<IllegalArgumentException> { PlayerProfile(speedAccuracySlope = Double.NaN) }
        PlayerProfile(speedAccuracySlope = 0.0)
        PlayerProfile(speedAccuracySlope = 2.0)
        for (level in ExperienceLevel.entries) {
            val profile = PlayerProfile.fromQuestionnaire(level, ShaftType.STANDARD, 3, 3)
            assertEquals(PlayerProfile.DEFAULT_SPEED_ACCURACY_SLOPE, profile.speedAccuracySlope, level.name)
        }
    }

    @Test
    fun theCueLineErrorOfACentreBallStrokeIsTheSpreadAtItsSpeed() {
        val (aim, _) = cornerShot(1.0, 1.0 - 2.0 * r, 0.0)
        for (slope in slopes) {
            val profile = profileWith(slope)
            for (speed in listOf(0.8, vRef, 3.5)) {
                assertEquals(
                    profile.cueLineSpreadAt(speed),
                    ExecutionErrorModel.cueLineErrorStdRad(profile, aim, speed, TipOffset(), table),
                    1e-12,
                    "slope $slope, speed $speed",
                )
            }
        }
    }

    @Test
    fun sideSpinAddsToTheSpreadOfItsSpeedInQuadrature() {
        val (aim, _) = cornerShot(1.0, 1.0, 30.0)
        val profile = profileWith(0.5)
        val sideTip = TipOffset(sideRatio = 0.3, verticalRatio = 0.0)
        for (speed in listOf(1.0, vRef, 3.0)) {
            val plain = ExecutionErrorModel.cueLineErrorStdRad(profile, aim, speed, TipOffset(), table)
            val withSpin = ExecutionErrorModel.cueLineErrorStdRad(profile, aim, speed, sideTip, table)
            assertTrue(withSpin > plain, "speed $speed: $withSpin vs $plain")
        }
    }

    // ---- The make probability ---------------------------------------------------------------------------------------

    private val cornerAxis = Vec2(1.0, -1.0).normalized()

    /** Straight, or cut by [cutDeg], pot into the foot-left corner; the second element is the object ball. */
    private fun cornerShot(objectToMouth: Double, cueToGhost: Double, cutDeg: Double): Pair<AimGeometry, Ball> =
        shot(footLeft, cornerAxis, objectToMouth, cueToGhost, cutDeg)

    private fun shot(
        pocket: PocketSpec,
        approach: Vec2,
        objectToMouth: Double,
        cueToGhost: Double,
        cutDeg: Double,
    ): Pair<AimGeometry, Ball> {
        val objectPos = pocket.mouthCenter - approach * objectToMouth
        val objectBall = Ball(1, objectPos, r)
        val aimPoint = PocketGeometry.aimPoint(objectPos, pocket, r)
        val objectDir = (aimPoint - objectPos).normalized()
        val ghost = objectPos - objectDir * (2.0 * r)
        val cuePos = ghost - objectDir.rotate(cutDeg * PI / 180.0) * cueToGhost
        return GhostBallAiming.computeAimGeometry(Ball(0, cuePos, r), objectBall, pocket, table = table) to objectBall
    }

    private fun make(
        shot: Pair<AimGeometry, Ball>,
        pocket: PocketSpec,
        profile: PlayerProfile,
        speed: Double,
        tip: TipOffset = TipOffset(),
        others: List<Ball> = emptyList(),
    ): Double = ExecutionErrorModel.makeProbability(table, shot.second, r, pocket, shot.first, speed, tip, profile, others)

    @Test
    fun aStraightInPotIsHarderAtTwiceTheReferenceSpeedAndTheProfileSlopeIsWhatMakesItSo() {
        val straight = cornerShot(1.0, 1.0 - 2.0 * r, 0.0)
        val rows = StringBuilder()
        for (base in listOf(PlannerScenarios.beginner, PlannerScenarios.intermediate, PlannerScenarios.advanced)) {
            for (slope in slopes) {
                val profile = profileWith(slope, base)
                val at = listOf(1.0, 1.5, 2.0).map { make(straight, footLeft, profile, it * vRef) }
                rows.append("${base.experienceLevel} slope $slope: ${at.joinToString { f2(it) }}\n")
            }
            val flat = profileWith(0.0, base)
            val sloped = profileWith(0.5, base)
            // With a slope the pot is harder the faster it is hit.
            assertTrue(make(straight, footLeft, sloped, 2.0 * vRef) < make(straight, footLeft, sloped, vRef) - 0.01, "${base.experienceLevel}")
            // The speed itself costs a pot only through the jaw tolerance and the speed error; the slope costs more.
            assertTrue(
                make(straight, footLeft, sloped, 2.0 * vRef) < make(straight, footLeft, flat, 2.0 * vRef) - 0.01,
                "${base.experienceLevel}: the slope lowers the make probability at twice the reference speed",
            )
            // At the reference speed the slope changes nothing.
            assertEquals(make(straight, footLeft, flat, vRef), make(straight, footLeft, sloped, vRef), 1e-12)
            // A softer stroke is steadier.
            assertTrue(make(straight, footLeft, sloped, 0.5 * vRef) >= make(straight, footLeft, flat, 0.5 * vRef) - 1e-12)
        }
        println("speed-accuracy: straight-in 1 m / 1 m at 1, 1.5, 2 x reference speed\n$rows")
    }

    @Test
    fun withoutASlopeTheMakeProbabilityOnlyMovesWithTheJawToleranceAndTheSpeedError() {
        val straight = cornerShot(1.0, 1.0 - 2.0 * r, 0.0)
        val flat = profileWith(0.0)
        // The same pot with the slope switched on loses far more than the old effects do.
        val flatDrop = make(straight, footLeft, flat, vRef) - make(straight, footLeft, flat, 2.0 * vRef)
        val slopedDrop = make(straight, footLeft, profileWith(0.5), vRef) - make(straight, footLeft, profileWith(0.5), 2.0 * vRef)
        assertTrue(slopedDrop > flatDrop + 0.01, "flat drop $flatDrop, sloped drop $slopedDrop")
    }

    @Test
    fun theLandingCloudWidensWithTheSlopeAtAHardStrokeAndNarrowsAtASoftOne() {
        val layout = layout(0 to (1.00 to 0.64), 1 to (1.80 to 0.64))
        val target = layout.ballByNumber(1) ?: error("ball 1")
        val geometry = GhostBallAiming.computeAimGeometry(layout.cueBall() ?: error("cue"), target, footLeft, table = table)
        val aim = SpinPhysics.solveCompensatedAim(geometry, r, r, 1.5, TipOffset(), ShaftType.STANDARD, table)
            ?.geometricAim ?: error("aim")
        fun spread(slope: Double, speed: Double) =
            ExecutionErrorModel.evaluateShotUncertainty(layout, target, footLeft, aim, speed, TipOffset(), profileWith(slope))
                .landingSpreadRadiusMeters
        assertTrue(spread(1.0, 2.8) > spread(0.0, 2.8), "a hard stroke: ${spread(1.0, 2.8)} vs ${spread(0.0, 2.8)}")
        assertTrue(spread(1.0, 1.0) < spread(0.0, 1.0), "a soft stroke: ${spread(1.0, 1.0)} vs ${spread(0.0, 1.0)}")
    }

    // ---- The pruning bound ------------------------------------------------------------------------------------------

    private val boundTips = listOf(
        TipOffset(),
        TipOffset(sideRatio = 0.0, verticalRatio = 0.35),
        TipOffset(sideRatio = 0.0, verticalRatio = -0.40),
        TipOffset(sideRatio = 0.16, verticalRatio = 0.20),
        TipOffset(sideRatio = -0.16, verticalRatio = 0.0),
    )

    /** A spread of pots: straight, cut, long, short, into a corner and a side pocket, with and without a blocking ball. */
    private fun boundShots(): List<Triple<Pair<AimGeometry, Ball>, PocketSpec, List<Ball>>> {
        val shots = ArrayList<Triple<Pair<AimGeometry, Ball>, PocketSpec, List<Ball>>>()
        for (cut in listOf(0.0, 20.0, 45.0, 65.0)) {
            for (objectToMouth in listOf(0.3, 0.8, 1.5)) {
                for (cueToGhost in listOf(0.4, 1.0, 2.0)) {
                    val s = cornerShot(objectToMouth, cueToGhost, cut)
                    shots += Triple(s, footLeft, emptyList())
                    // A ball beside the object ball's path to the pocket narrows the window.
                    val beside = Ball(2, s.second.position + Vec2(0.0, 2.2 * r) + cornerAxis * 0.2, r)
                    shots += Triple(s, footLeft, listOf(beside))
                }
            }
        }
        val sideApproach = Vec2(0.0, -1.0)
        for (cut in listOf(0.0, 15.0)) {
            for (objectToMouth in listOf(0.3, 0.6)) {
                shots += Triple(shot(sideLeft, sideApproach, objectToMouth, 0.8, cut), sideLeft, emptyList())
            }
        }
        return shots
    }

    @Test
    fun theUpperBoundAtTheSlowestSpeedBoundsTheMakeProbabilityAtEveryGridSpeed() {
        var checked = 0
        var tightest = Double.POSITIVE_INFINITY
        for (slope in slopes) {
            val profile = profileWith(slope)
            val grid = PlayerProfile.SPEED_UNITS.map { profile.speedForUnits(it) }
            val slowestSpread = profile.cueLineSpreadAt(grid.min())
            for ((s, pocket, others) in boundShots()) {
                val (aim, target) = s
                if (!aim.isShotPlayable) continue
                val bound = ExecutionErrorModel.makeProbabilityUpperBound(aim, pocket, target.radiusMeters, r, slowestSpread)
                for (tip in boundTips) for (speed in grid) {
                    val compensated = SpinPhysics.solveCompensatedAim(aim, r, r, speed, tip, ShaftType.STANDARD, table) ?: continue
                    val p = make(compensated.geometricAim to target, pocket, profile, speed, tip, others)
                    assertTrue(p <= bound, "slope $slope, speed $speed, tip $tip: make $p exceeds bound $bound")
                    tightest = minOf(tightest, bound - p)
                    checked++
                }
            }
        }
        assertTrue(checked > 3000, "checked $checked strokes")
        println("speed-accuracy: bound checked over $checked strokes, smallest margin $tightest")
    }

    @Test
    fun aBoundAtTheReferenceSpreadIsNotABoundWhenTheSlopeLetsSoftStrokesBeSteadier() {
        // Why the planner has to pass the spread of its slowest stroke: with a slope, a soft stroke beats the bound
        // computed from the aim error alone.
        val profile = profileWith(1.0)
        val s = cornerShot(1.2, 1.2 - 2.0 * r, 0.0)
        // The bound from the ball's own entry windows (the one tight enough for this to show).
        val windows = PocketEntry.Cache(table)
        val bound = ExecutionErrorModel.makeProbabilityUpperBound(s.first, footLeft, r, r, profile.aimErrorStdRad, windows)
        val soft = make(s, footLeft, profile, profile.speedForUnits(6.0))
        assertTrue(soft > bound, "soft stroke $soft, bound at the reference spread $bound")
        val honest = ExecutionErrorModel.makeProbabilityUpperBound(
            s.first, footLeft, r, r, profile.cueLineSpreadAt(profile.speedForUnits(0.5)), windows,
        )
        assertTrue(soft <= honest, "soft stroke $soft, bound at the slowest spread $honest")
    }

    // ---- The controlled-speed ceiling -------------------------------------------------------------------------------

    private val ceilingUnits = 6.0
    private val cautious = PlayerProfile(maxSuggestedSpeedUnits = ceilingUnits)

    @Test
    fun theCeilingFiltersAGridAndKeepsAStrokeWhenNothingIsLeft() {
        assertEquals(listOf(2.0, 4.0, 6.0), cautious.suggestedSpeedUnits(listOf(2.0, 4.0, 6.0, 6.5, 8.0)))
        assertEquals(listOf(ceilingUnits), cautious.suggestedSpeedUnits(listOf(7.0, 9.0)))
        // Not snapped up to the next speed mark: a ceiling of 6.3 is not 6.5.
        assertEquals(listOf(6.0), PlayerProfile(maxSuggestedSpeedUnits = 6.3).suggestedSpeedUnits(listOf(6.0, 6.5)))
        assertTrue(cautious.speedForUnits(ceilingUnits) <= cautious.maxControlledSpeedMps + 1e-12)
    }

    private val rackish = PlannerScenarios.photoOne

    @Test
    fun theRunoutPlannerNeverSuggestsAStrokeAboveTheCeiling() {
        for (profile in listOf(cautious, PlayerProfile(maxSuggestedSpeedUnits = 7.2))) {
            val plans = MultiShotPlanner.planRunout(rackish, nineBall, profile, horizonShots = 2)
            assertTrue(plans.isNotEmpty(), "a plan exists with a ceiling of ${profile.maxSuggestedSpeedUnits}")
            for (plan in plans) for (step in plan.steps) {
                assertTrue(
                    step.recommendedSpeedUnits <= profile.maxSuggestedSpeedUnits + 1e-9 &&
                        step.cueSpeedMps <= profile.maxControlledSpeedMps + 1e-9,
                    "step ${step.stepNumber}: ${step.recommendedSpeedUnits} units, ${step.cueSpeedMps} m/s above ${profile.maxSuggestedSpeedUnits}",
                )
            }
        }
    }

    @Test
    fun theOneShotPlannerNeverSuggestsAStrokeAboveTheCeiling() {
        val ranked = OneShotPlanner.rankShots(rackish, nineBall, playerProfile = cautious)
        assertTrue(ranked.isNotEmpty())
        for (recommendation in ranked) {
            assertTrue(
                recommendation.recommendedSpeedUnits <= ceilingUnits + 1e-9 &&
                    recommendation.recommendedCueSpeedMps <= cautious.maxControlledSpeedMps + 1e-9,
                "${recommendation.recommendedSpeedUnits} units",
            )
        }
    }

    @Test
    fun theFallbackAdvisorNeverSuggestsAStrokeAboveTheCeiling() {
        val photoNoPot = layout(
            0 to (1.9110 to 0.0905),
            2 to (2.3144 to 1.1407),
            3 to (2.4775 to 1.2216),
            4 to (2.0251 to 0.2145),
            5 to (2.4734 to 0.3367),
            6 to (2.3695 to 0.3696),
            7 to (1.7781 to 0.8171),
            8 to (0.5870 to 1.0030),
            9 to (1.6620 to 0.5606),
        )
        val advice = assertNotNull(FallbackShotAdvisor.advise(photoNoPot, nineBall, cautious))
        assertTrue(advice.speedUnits <= ceilingUnits + 1e-9, "${advice.kind} at ${advice.speedUnits}")
    }

    @Test
    fun aSpeedTheUserChoosesAboveTheCeilingIsEvaluatedNotClamped() {
        val duel = layout(0 to (1.20 to 0.40), 1 to (2.00 to 0.30))
        val soft = MultiShotPlanner.planRunout(
            duel, nineBall, cautious, horizonShots = 1,
            customFirstShotSpeedUnits = 5.0, customFirstShotTargetBallNumber = 1, customFirstShotPocketId = PocketId.FOOT_LEFT,
            allowHighScratchFirstShot = true,
        )
        val hard = MultiShotPlanner.planRunout(
            duel, nineBall, cautious, horizonShots = 1,
            customFirstShotSpeedUnits = 9.0, customFirstShotTargetBallNumber = 1, customFirstShotPocketId = PocketId.FOOT_LEFT,
            allowHighScratchFirstShot = true,
        )
        val softStep = assertNotNull(soft.firstOrNull()).steps.first()
        val hardStep = assertNotNull(hard.firstOrNull()).steps.first()
        assertEquals(5.0, softStep.recommendedSpeedUnits, 1e-9)
        assertEquals(9.0, hardStep.recommendedSpeedUnits, 1e-9)
        assertTrue(hardStep.cueSpeedMps > cautious.maxControlledSpeedMps, "the override is above the ceiling")
        assertTrue(
            hardStep.uncertainty.makeProbability < softStep.uncertainty.makeProbability,
            "hard ${hardStep.uncertainty.makeProbability} vs soft ${softStep.uncertainty.makeProbability}",
        )

        val ranked = OneShotPlanner.rankShots(duel, nineBall, playerProfile = cautious, cueSpeedUnitsOverride = 9.0)
        assertTrue(ranked.isNotEmpty() && ranked.all { it.recommendedSpeedUnits == 9.0 })
    }

    @Test
    fun anEasyPotIsPlayedSofterWhenTheSlopeIsOn() {
        val duel = layout(0 to (1.20 to 0.40), 1 to (2.00 to 0.30))
        val flat = MultiShotPlanner.planRunout(duel, nineBall, profileWith(0.0), horizonShots = 1)
        val sloped = MultiShotPlanner.planRunout(duel, nineBall, profileWith(1.0), horizonShots = 1)
        val flatSpeed = assertNotNull(flat.firstOrNull()).steps.first().recommendedSpeedUnits
        val slopedSpeed = assertNotNull(sloped.firstOrNull()).steps.first().recommendedSpeedUnits
        assertTrue(slopedSpeed <= flatSpeed + 1e-9, "sloped $slopedSpeed vs flat $flatSpeed")
    }
}
