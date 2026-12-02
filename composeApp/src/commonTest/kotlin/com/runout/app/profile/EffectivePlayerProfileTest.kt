package com.runout.app.profile

import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.profile.AimErrorFit
import com.runout.engine.profile.SpeedEstimate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class EffectivePlayerProfileTest {
    private val questionnaire = PlayerProfile.fromQuestionnaire(
        experience = ExperienceLevel.BEGINNER,
        shaft = ShaftType.LOW_DEFLECTION,
        speedControlRating = 4,
        spinRating = 2,
    )

    private fun fit(sigma: Double = 0.0031, slope: Double = 0.75, shots: Int = 46) = AimErrorFit(
        aimErrorStdRad = sigma,
        speedAccuracySlope = slope,
        aimErrorLowRad = sigma * 0.8,
        aimErrorHighRad = sigma * 1.25,
        lowAtGridEdge = false,
        highAtGridEdge = false,
        recordCount = shots,
        madeCount = shots / 2,
    )

    private fun speed(ratio: Double, count: Int) = SpeedEstimate(
        medianRatio = ratio,
        count = count,
        intervalLow = ratio - 0.05,
        intervalHigh = ratio + 0.05,
        medianPlannedSpeedMps = 1.5,
    )

    // ---- The effective profile ---------------------------------------------------------------------------------

    @Test
    fun withTheSettingOffTheQuestionnaireProfileComesBackUnchangedWhateverTheFit() {
        assertSame(questionnaire, effectivePlayerProfile(questionnaire, useMyStats = false, fit = fit()))
    }

    @Test
    fun withoutAFitTheQuestionnaireProfileComesBackUnchangedWhateverTheSetting() {
        assertSame(questionnaire, effectivePlayerProfile(questionnaire, useMyStats = true, fit = null))
        assertSame(questionnaire, effectivePlayerProfile(questionnaire, useMyStats = false, fit = null))
    }

    @Test
    fun withAFitAndTheSettingOnTheAimErrorAndSlopeAreTheFittedOnesAndNothingElseMoves() {
        val fitted = fit(sigma = 0.0031, slope = 0.75)

        val effective = effectivePlayerProfile(questionnaire, useMyStats = true, fit = fitted)

        assertEquals(0.0031, effective.aimErrorStdRad)
        assertEquals(0.75, effective.speedAccuracySlope)
        // Everything else, the ceiling and the speed scale included, is the questionnaire's.
        assertEquals(
            questionnaire,
            effective.copy(
                aimErrorStdRad = questionnaire.aimErrorStdRad,
                speedAccuracySlope = questionnaire.speedAccuracySlope,
            ),
        )
        assertEquals(questionnaire.maxSuggestedSpeedUnits, effective.maxSuggestedSpeedUnits)
        assertEquals(questionnaire.maxControlledSpeedMps, effective.maxControlledSpeedMps)
        PlayerProfile.SPEED_UNITS.forEach { units ->
            assertEquals(questionnaire.speedForUnits(units), effective.speedForUnits(units), "speed unit $units")
        }
    }

    @Test
    fun equalInputsGiveEqualProfilesSoAnUnchangedProfileDoesNotPlanAgain() {
        val first = effectivePlayerProfile(questionnaire, useMyStats = true, fit = fit())
        val again = effectivePlayerProfile(questionnaire, useMyStats = true, fit = fit())
        assertEquals(first, again)

        assertNotEquals(first, effectivePlayerProfile(questionnaire, useMyStats = true, fit = fit(sigma = 0.0034)))
        assertNotEquals(first, effectivePlayerProfile(questionnaire, useMyStats = true, fit = fit(slope = 0.5)))
        assertNotEquals(first, effectivePlayerProfile(questionnaire, useMyStats = false, fit = fit()))
        // Only the numbers the planner uses matter: another sample size or interval is the same profile.
        assertEquals(first, effectivePlayerProfile(questionnaire, useMyStats = true, fit = fit(shots = 80)))
    }

    // ---- Speed advice ------------------------------------------------------------------------------------------

    @Test
    fun aTableThatRunsFifteenPercentLongOverTwelveShotsAdvisesSpeedFourAndAHalfFromPlanSpeedFive() {
        val advice = SpeedAdvice.forActiveTable(true, "table-a", mapOf("table-a" to speed(1.15, 12)))

        assertNotNull(advice)
        assertEquals(4.5, advice.advisedUnits(5.0))
        assertEquals(
            "Play this a touch softer: about speed 4.5 (your shots run long on this table)",
            advice.simpleLine(5.0),
        )
        assertEquals(
            "Play speed 4.5 (plan 5 · your strokes run +15 % here, 12 shots)",
            advice.proLine(5.0),
        )
    }

    @Test
    fun aTableThatRunsShortAdvisesPlayingHarder() {
        val advice = SpeedAdvice.forActiveTable(true, "table-a", mapOf("table-a" to speed(0.87, 10)))

        assertNotNull(advice)
        assertEquals(5.5, advice.advisedUnits(5.0))
        assertEquals(
            "Play this a touch harder: about speed 5.5 (your shots run short on this table)",
            advice.simpleLine(5.0),
        )
        assertEquals("Play speed 5.5 (plan 5 · your strokes run -13 % here, 10 shots)", advice.proLine(5.0))
    }

    @Test
    fun theAdvisedSpeedIsThePlanSpeedDividedByTheRatioOnTheQuarterUnitScale() {
        val advice = SpeedAdvice(ratio = 1.15, shots = 12)
        listOf(3.0, 4.5, 6.0, 7.25, 8.5).forEach { planUnits ->
            val expected = PlayerProfile.unitsForSpeed(PlayerProfile.speedForUnits(planUnits) / 1.15)
            assertEquals(expected, advice.advisedUnits(planUnits), "plan speed $planUnits")
        }
    }

    @Test
    fun theAdvisedSpeedLandsOnAQuarterMark() {
        // 5 / 1.05 = 0.95 m/s: the scale unit 4.83, so the nearest quarter mark is 4.75 (the nearest half mark, 5, said nothing).
        val advice = SpeedAdvice(ratio = 1.05, shots = 12)
        assertEquals(4.75, advice.advisedUnits(5.0))
        assertEquals(
            "Play this a touch softer: about speed 4.75 (your shots run long on this table)",
            advice.simpleLine(5.0),
        )
        assertEquals("Play speed 4.75 (plan 5 · your strokes run +5 % here, 12 shots)", advice.proLine(5.0))
    }

    @Test
    fun aTendencyUnderTheThresholdOrOverTooFewShotsGivesNoLine() {
        assertNull(SpeedAdvice.forActiveTable(true, "table-a", mapOf("table-a" to speed(1.05, 12))))
        assertNull(SpeedAdvice.forActiveTable(true, "table-a", mapOf("table-a" to speed(1.15, 7))))
        assertNotNull(
            SpeedAdvice.forActiveTable(true, "table-a", mapOf("table-a" to speed(1.08, 8))),
            "the thresholds themselves count",
        )
    }

    @Test
    fun anotherTablesTendencyDoesNotApplyAndAnUnsavedTableGetsNone() {
        val onlyOtherTable = mapOf("table-b" to speed(1.15, 12))
        assertNull(SpeedAdvice.forActiveTable(true, "table-a", onlyOtherTable))
        assertNull(SpeedAdvice.forActiveTable(true, null, mapOf("table-a" to speed(1.15, 12))))
    }

    @Test
    fun theSwitchTurnsTheAdviceOff() {
        assertNull(SpeedAdvice.forActiveTable(false, "table-a", mapOf("table-a" to speed(1.15, 12))))
    }

    @Test
    fun noLineWhenTheAdvisedUnitIsThePlansOwnUnit() {
        // Unit 10 is the top of the scale: a stroke a little harder than the plan's has nowhere to go.
        val advice = SpeedAdvice(ratio = 0.92, shots = 12)
        assertNull(advice.advisedUnits(10.0))
        assertNull(advice.simpleLine(10.0))
        assertNull(advice.proLine(10.0))
    }
}
