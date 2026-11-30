package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.AssumedSurfacePreset
import com.runout.engine.model.Ball
import com.runout.engine.model.ClothParams
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallState
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.planner.FallbackShotAdvisor
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Analytic checks for the shared geometric rolling-distance speed scale in [PlayerProfile]
 * and enforcement of [PlayerProfile.maxSuggestedSpeedUnits] across planners.
 */
class SpeedScaleAnalyticTest {

    @Test
    fun unitFiveLagSpeedRollsTwoNineFootLengthsWithinOneMillimetreOnReferenceCloth() {
        val referenceCloth = ClothParams(rollingResistanceMuR = PlayerProfile.REFERENCE_CLOTH_MU_R)
        val lagSpeed = PlayerProfile.speedForUnits(5.0)

        // Closed-form helper matches analytic v^2 / (2 * mu_r * g) = 5.08 m within 1 mm (exact to floating point).
        val closedFormDistance = PlayerProfile.rollingDistanceMeters(5.0, referenceCloth)
        assertEquals(5.08, closedFormDistance, 1e-3, "Unit 5 must roll 5.08 m on reference cloth within 1 mm")
        assertEquals(5.08, closedFormDistance, 1e-9)

        val analyticDistance = MotionPhysics.rollingStoppingDistanceMeters(lagSpeed, referenceCloth.rollingResistanceMuR)
        assertEquals(5.08, analyticDistance, 1e-3)

        // Full BallMotion rolling-phase integration agrees with 5.08 m within 1 mm.
        val motion = BallMotion(referenceCloth)
        val rollingStart = BallState(
            position = Vec2.ZERO,
            velocity = Vec2(lagSpeed, 0.0),
            spinVelocity = Vec2(lagSpeed, 0.0),
        )
        val stopped = motion.endOfPhase(rollingStart)
        assertEquals(5.08, stopped.position.x, 1e-3, "Simulated rolling stop distance must be 5.08 m within 1 mm")
        assertEquals(1.00, lagSpeed, 0.01, "Unit 5 lag speed is ~1.00 m/s")
    }

    @Test
    fun topOfScaleIsFourPointTwoAndGeometricStepRatioHoldsAcrossEveryQuarterUnit() {
        assertEquals(4.20, PlayerProfile.speedForUnits(10.0), 1e-12)
        assertEquals(4.20, PlayerProfile.speedForScale(10), 1e-12)

        val expectedUnitRatio = (4.20 / PlayerProfile.LAG_ANCHOR_SPEED_MPS).pow(1.0 / 5.0)
        val expectedStepRatio = expectedUnitRatio.pow(PlayerProfile.SPEED_UNIT_STEP)
        val expectedDistanceUnitRatio = expectedUnitRatio * expectedUnitRatio
        assertEquals(expectedUnitRatio, PlayerProfile.SPEED_RATIO_PER_UNIT, 1e-12)

        val units = PlayerProfile.SPEED_UNITS
        assertEquals(41, units.size, "0.0..10.0 in 0.25 steps has 41 marks")
        assertEquals(0.0, units.first(), 1e-12)
        assertEquals(10.0, units.last(), 1e-12)

        val referenceCloth = ClothParams()
        for (i in 1 until units.size) {
            val prevSpeed = PlayerProfile.speedForUnits(units[i - 1])
            val currSpeed = PlayerProfile.speedForUnits(units[i])
            assertTrue(currSpeed > prevSpeed, "Speed must increase strictly from ${units[i - 1]} to ${units[i]}")
            assertEquals(expectedStepRatio, currSpeed / prevSpeed, 1e-12)

            val prevDist = PlayerProfile.rollingDistanceMeters(units[i - 1], referenceCloth)
            val currDist = PlayerProfile.rollingDistanceMeters(units[i], referenceCloth)
            assertTrue(currDist > prevDist, "Rolling distance must increase strictly from ${units[i - 1]} to ${units[i]}")
        }

        for (u in 0..9) {
            val d0 = PlayerProfile.rollingDistanceMeters(u.toDouble(), referenceCloth)
            val d1 = PlayerProfile.rollingDistanceMeters((u + 1).toDouble(), referenceCloth)
            assertEquals(expectedDistanceUnitRatio, d1 / d0, 1e-11)
        }
    }

    @Test
    fun roundTripUnitsToSpeedToUnitsAndQuarterUnitFormattingAreExact() {
        val profile = PlayerProfile()
        for (u in PlayerProfile.SPEED_UNITS) {
            val speed = profile.speedForUnits(u)
            assertEquals(u, profile.unitsForSpeed(speed), 1e-12, "Quarter-unit round trip failed at $u")
            assertEquals(u, PlayerProfile.unitsForSpeed(speed), 1e-12)
        }
        for (s in 0..10) {
            val speed = profile.speedForScale(s)
            assertEquals(profile.speedForUnits(s.toDouble()), speed, 1e-12)
            assertEquals(s, profile.scaleForSpeed(speed), "Integer round trip failed at $s")
        }

        // Clamping and quarter-unit snapping / formatting edge cases.
        assertEquals(0.0, PlayerProfile.snapSpeedUnits(-2.0), 1e-12)
        assertEquals(0.0, PlayerProfile.snapSpeedUnits(0.1), 1e-12)
        assertEquals(0.25, PlayerProfile.snapSpeedUnits(0.2), 1e-12)
        assertEquals(0.25, PlayerProfile.snapSpeedUnits(0.3), 1e-12)
        assertEquals(0.5, PlayerProfile.snapSpeedUnits(0.4), 1e-12)
        assertEquals(7.25, PlayerProfile.snapSpeedUnits(7.25), 1e-12)
        assertEquals(7.25, PlayerProfile.snapSpeedUnits(7.2), 1e-12)
        assertEquals(7.5, PlayerProfile.snapSpeedUnits(7.4), 1e-12)
        assertEquals(7.75, PlayerProfile.snapSpeedUnits(7.7), 1e-12)
        assertEquals(10.0, PlayerProfile.snapSpeedUnits(9.9), 1e-12)
        assertEquals(0.0, PlayerProfile.snapSpeedUnits(-0.2), 1e-12)
        // Every old half mark is still a mark.
        for (half in 0..20) assertEquals(half * 0.5, PlayerProfile.snapSpeedUnits(half * 0.5), 1e-12)
        assertEquals(5.0, PlayerProfile.snapSpeedUnits(Double.NaN), 1e-12)
        assertEquals(10.0, PlayerProfile.snapSpeedUnits(14.0), 1e-12)
        assertEquals(0.0, profile.unitsForSpeed(0.0), 1e-12)
        assertEquals(0.0, profile.unitsForSpeed(-1.0), 1e-12)
        assertEquals(10.0, profile.unitsForSpeed(9.0), 1e-12)

        assertEquals("0", PlayerProfile.formatSpeedUnits(0.0))
        assertEquals("0.25", PlayerProfile.formatSpeedUnits(0.25))
        assertEquals("0.5", PlayerProfile.formatSpeedUnits(0.5))
        assertEquals("0.75", PlayerProfile.formatSpeedUnits(0.75))
        assertEquals("7.25", PlayerProfile.formatSpeedUnits(7.25))
        assertEquals("7.5", PlayerProfile.formatSpeedUnits(7.5))
        assertEquals("7.75", PlayerProfile.formatSpeedUnits(7.75))
        assertEquals("8", PlayerProfile.formatSpeedUnits(8.0))
        assertEquals("8", PlayerProfile.formatSpeedUnits(8.1))
        assertEquals("3.5", PlayerProfile.formatSpeedUnits(3.5))
        assertEquals("5", PlayerProfile.formatSpeedUnits(5.0))
        assertEquals("10", PlayerProfile.formatSpeedUnits(10.0))
    }

    @Test
    fun theStepButtonsMoveOneQuarterAndStopAtTheEndsOfTheScale() {
        assertEquals(7.25, PlayerProfile.steppedSpeedUnits(7.0, 1), 1e-12)
        assertEquals(7.5, PlayerProfile.steppedSpeedUnits(7.25, 1), 1e-12)
        assertEquals(6.75, PlayerProfile.steppedSpeedUnits(7.0, -1), 1e-12)
        assertEquals(10.0, PlayerProfile.steppedSpeedUnits(10.0, 1), 1e-12)
        assertEquals(0.0, PlayerProfile.steppedSpeedUnits(0.0, -1), 1e-12)
        // A value between marks is snapped first.
        assertEquals(7.5, PlayerProfile.steppedSpeedUnits(7.3, 1), 1e-12)

        // Stepping up from 0 visits every mark once, in order, and ends at 10.
        val visited = ArrayList<Double>()
        var units = PlayerProfile.MIN_SPEED_UNITS
        while (true) {
            visited += units
            val next = PlayerProfile.steppedSpeedUnits(units, 1)
            if (next == units) break
            units = next
        }
        assertEquals(PlayerProfile.SPEED_UNITS, visited)
        assertEquals(PlayerProfile.SPEED_UNIT_STEP_COUNT, PlayerProfile.SPEED_UNITS.size - 1)
        assertEquals(
            PlayerProfile.MAX_SPEED_UNITS,
            PlayerProfile.SPEED_UNIT_STEP_COUNT * PlayerProfile.SPEED_UNIT_STEP,
            1e-12,
        )
    }

    @Test
    fun theQuestionnaireCeilingsKeepTheirHalfUnitOffsetsPerRating() {
        fun ceiling(level: ExperienceLevel, rating: Int) =
            PlayerProfile.fromQuestionnaire(level, ShaftType.STANDARD, rating, 3).maxSuggestedSpeedUnits
        assertEquals(9.5, ceiling(ExperienceLevel.INTERMEDIATE, 3), 1e-12)
        assertEquals(10.0, ceiling(ExperienceLevel.INTERMEDIATE, 4), 1e-12)
        assertEquals(9.0, ceiling(ExperienceLevel.INTERMEDIATE, 2), 1e-12)
        assertEquals(8.0, ceiling(ExperienceLevel.BEGINNER, 3), 1e-12)
        assertEquals(7.0, ceiling(ExperienceLevel.BEGINNER, 1), 1e-12)
        assertEquals(20, PlayerProfile.TWENTY_POINT_SPEED_UNITS.size)
        assertEquals(0.5, PlayerProfile.TWENTY_POINT_SPEED_UNITS.first(), 1e-12)
    }

    @Test
    fun scaleIsIdenticalAcrossAllSkillLevelsAndRollingDistanceScalesWithCloth() {
        val beginner = PlayerProfile.fromQuestionnaire(ExperienceLevel.BEGINNER, ShaftType.STANDARD, 1, 1)
        val intermediate = PlayerProfile.fromQuestionnaire(ExperienceLevel.INTERMEDIATE, ShaftType.STANDARD, 3, 3)
        val advanced = PlayerProfile.fromQuestionnaire(ExperienceLevel.ADVANCED, ShaftType.LOW_DEFLECTION, 5, 5)

        for (u in PlayerProfile.SPEED_UNITS) {
            val v = PlayerProfile.speedForUnits(u)
            assertEquals(v, beginner.speedForUnits(u), 1e-12)
            assertEquals(v, intermediate.speedForUnits(u), 1e-12)
            assertEquals(v, advanced.speedForUnits(u), 1e-12)
        }
        assertTrue(beginner.maxSuggestedSpeedUnits < intermediate.maxSuggestedSpeedUnits)
        assertTrue(intermediate.maxSuggestedSpeedUnits < advanced.maxSuggestedSpeedUnits)

        val fastCloth = ClothParams.fromPreset(AssumedSurfacePreset.PRO_BROADCAST_FAST)
        val standardCloth = ClothParams.fromPreset(AssumedSurfacePreset.STANDARD_POOL_HALL)
        val slowCloth = ClothParams.fromPreset(AssumedSurfacePreset.SLOW_BAR_BOX_HEAVY)

        val dFast = intermediate.rollingDistanceMeters(5.0, fastCloth)
        val dStandard = intermediate.rollingDistanceMeters(5.0, standardCloth)
        val dSlow = intermediate.rollingDistanceMeters(5.0, slowCloth)

        assertTrue(dFast > dStandard && dStandard > dSlow, "Faster cloth must roll farther ($dFast > $dStandard > $dSlow)")
        assertEquals(
            dStandard * (standardCloth.rollingResistanceMuR / fastCloth.rollingResistanceMuR),
            dFast,
            1e-9,
        )
        assertEquals(
            dStandard * (standardCloth.rollingResistanceMuR / slowCloth.rollingResistanceMuR),
            dSlow,
            1e-9,
        )
    }

    @Test
    fun plannersRespectMaxSuggestedSpeedUnitsUnlessExplicitlyOverridden() {
        val table = TableSpec.nineFootPool()
        val r = table.ballRadiusMeters
        val layout = TableLayout(
            table = table,
            balls = listOf(
                Ball(0, Vec2(1.10, 0.60), r),
                Ball(1, Vec2(1.55, 0.45), r),
                Ball(2, Vec2(2.05, 0.85), r),
                Ball(3, Vec2(1.70, 1.00), r),
            ),
        )
        val nineBall = GameRulesState(GameType.NINE_BALL)
        val cappedProfile = PlayerProfile(maxSuggestedSpeedUnits = 6.0)

        val multiPlans = MultiShotPlanner.planRunout(layout, nineBall, cappedProfile, horizonShots = 3)
        assertTrue(multiPlans.isNotEmpty())
        for (plan in multiPlans) {
            for (step in plan.steps) {
                assertTrue(
                    step.recommendedSpeedUnits <= cappedProfile.maxSuggestedSpeedUnits + 1e-9,
                    "MultiShotPlanner suggested ${step.recommendedSpeedUnits} > cap ${cappedProfile.maxSuggestedSpeedUnits}",
                )
            }
        }

        // Explicit speed override is still honoured even above maxSuggestedSpeedUnits.
        val overridden = MultiShotPlanner.planRunout(
            layout = layout,
            rulesState = nineBall,
            playerProfile = cappedProfile,
            horizonShots = 1,
            customFirstShotSpeedUnits = 8.5,
        )
        assertTrue(overridden.isNotEmpty())
        assertEquals(8.5, overridden.first().steps.first().recommendedSpeedUnits, 1e-9)

        // An override between two marks snaps to the nearest quarter, not the nearest half.
        val quarterOverride = MultiShotPlanner.planRunout(
            layout = layout,
            rulesState = nineBall,
            playerProfile = cappedProfile,
            horizonShots = 1,
            customFirstShotSpeedUnits = 6.3,
        )
        assertTrue(quarterOverride.isNotEmpty())
        assertEquals(6.25, quarterOverride.first().steps.first().recommendedSpeedUnits, 1e-9)

        // Every speed the planner recommends sits on a quarter mark.
        for (plan in multiPlans) for (step in plan.steps) {
            assertEquals(
                step.recommendedSpeedUnits,
                PlayerProfile.snapSpeedUnits(step.recommendedSpeedUnits),
                1e-9,
                "recommended speed ${step.recommendedSpeedUnits} is not a quarter mark",
            )
        }

        val oneShotRanked = OneShotPlanner.rankShots(layout, nineBall, playerProfile = cappedProfile)
        assertTrue(oneShotRanked.isNotEmpty())
        assertTrue(
            oneShotRanked.all { it.recommendedSpeedUnits <= cappedProfile.maxSuggestedSpeedUnits + 1e-9 },
            "OneShotPlanner must respect maxSuggestedSpeedUnits",
        )

        // FallbackShotAdvisor also respects maxSuggestedSpeedUnits on safeties/kicks/combinations.
        val safetyLayout = TableLayout(
            table = table,
            balls = listOf(
                Ball(0, Vec2(0.95, 1.00), r),
                Ball(1, Vec2(1.00, r + 0.001), r),
                Ball(9, Vec2(1.10, 0.45), r),
            ),
        )
        val fallback = FallbackShotAdvisor.advise(safetyLayout, nineBall, cappedProfile)
        assertTrue(fallback != null && fallback.speedUnits <= cappedProfile.maxSuggestedSpeedUnits + 1e-9)
        assertTrue(abs(PlayerProfile.speedForUnits(6.0) - cappedProfile.maxControlledSpeedMps) < 1e-12)
    }
}
