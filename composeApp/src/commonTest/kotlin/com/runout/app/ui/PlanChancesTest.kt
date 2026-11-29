package com.runout.app.ui

import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.SafetySuccess
import com.runout.engine.planner.SimulatedRunout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The wording and rounding of the run-out and safety chances. */
class PlanChancesTest {
    private fun estimate(positionAware: Double, shots: Int, wholeRack: Boolean) = RunoutEstimate(
        nominal = positionAware,
        positionAware = positionAware,
        perStep = List(shots) { 1.0 },
        coversWholeRack = wholeRack,
    )

    @Test
    fun simpleModeRoundsAChanceToTheNearestFivePercent() {
        assertEquals(0, percentToNearestFive(0.0))
        assertEquals(0, percentToNearestFive(0.02))
        assertEquals(5, percentToNearestFive(0.03))
        assertEquals(40, percentToNearestFive(0.42))
        assertEquals(40, percentToNearestFive(0.38))
        assertEquals(60, percentToNearestFive(0.61))
        assertEquals(65, percentToNearestFive(0.63))
        assertEquals(95, percentToNearestFive(0.97))
        assertEquals(100, percentToNearestFive(0.99))
    }

    @Test
    fun aChanceOutsideZeroToOneIsClampedBeforeItIsRounded() {
        assertEquals(100, percentToNearestFive(1.5))
        assertEquals(0, percentToNearestFive(-0.2))
        assertEquals(100, wholePercent(1.5))
        assertEquals(0, wholePercent(-0.2))
        assertEquals(42, wholePercent(0.42))
    }

    @Test
    fun aSmallChanceThatWouldRoundToZeroIsNotShownAsZero() {
        assertEquals("about 40 %", roughChanceText(0.42))
        assertEquals("about 0 %", roughChanceText(0.0))
        assertEquals("under 5 %", roughChanceText(0.02))
        assertEquals("about 5 %", roughChanceText(0.03))
    }

    @Test
    fun theRunoutLineNamesTheWholeRackOrTheShotsTheWindowCovers() {
        val whole = estimate(0.42, shots = 6, wholeRack = true)
        assertEquals("Run-out chance 42 %", runoutChanceText(whole, simple = false))
        assertEquals("Run-out chance: about 40 %", runoutChanceText(whole, simple = true))

        val partial = estimate(0.61, shots = 5, wholeRack = false)
        assertEquals("Next 5 shots: 61 %", runoutChanceText(partial, simple = false))
        assertEquals("Next 5 shots: about 60 %", runoutChanceText(partial, simple = true))

        val single = estimate(0.61, shots = 1, wholeRack = false)
        assertEquals("This shot: 61 %", runoutChanceText(single, simple = false))
    }

    @Test
    fun theRunoutLineIsLeftOutWhenTheSwitchIsOffOrThereIsNoEstimate() {
        val shown = PlanChances(runoutEstimate = estimate(0.61, 5, false), displayMode = AppDisplayMode.PRO)
        assertEquals("Next 5 shots: 61 %", shown.runoutLine())
        assertNull(shown.copy(showRunoutChance = false).runoutLine())
        assertNull(shown.copy(runoutEstimate = null).runoutLine())
        assertEquals("Next 5 shots: about 60 %", shown.copy(displayMode = AppDisplayMode.SIMPLE).runoutLine())
    }

    @Test
    fun theSafetyFigureIsRoundedForSimpleAndProAddsTheLegalHitShare() {
        val success = SafetySuccess(successRate = 0.41, legalRate = 0.78, samplesRun = 32)
        assertEquals("Safety works about 40 %", safetyWorksText(success, simple = true))
        assertEquals("Safety works 41 % · legal hit 78 %", safetyWorksText(success, simple = false))
    }

    @Test
    fun theStandardErrorIsTheBinomialOneInWholePercentagePoints() {
        // 38 of 100: sqrt(0.38 * 0.62 / 100) = 4.85 points.
        assertEquals(5, standardErrorPoints(SimulatedRunout(38, 100, emptyList(), stopped = false)))
        // 50 of 100: sqrt(0.25 / 100) = 5 points exactly.
        assertEquals(5, standardErrorPoints(SimulatedRunout(50, 100, emptyList(), stopped = false)))
        // 5 of 25: sqrt(0.2 * 0.8 / 25) = 8 points.
        assertEquals(8, standardErrorPoints(SimulatedRunout(5, 25, emptyList(), stopped = false)))
        // A rack that is always or never cleared has no spread to report.
        assertEquals(0, standardErrorPoints(SimulatedRunout(100, 100, emptyList(), stopped = false)))
        assertEquals(0, standardErrorPoints(SimulatedRunout(0, 100, listOf(100), stopped = false)))
    }

    @Test
    fun theSimulatedLineGivesTheRateTheErrorAndTheShotWhereMostRacksBrokeDown() {
        // Failures at shots 4, 5 and 6; most at shot 4.
        val result = SimulatedRunout(successes = 38, trialsRun = 100, failureShotHistogram = listOf(0, 0, 0, 30, 20, 12), stopped = false)
        assertEquals(4, mostFailuresShot(result))
        assertEquals("Simulated: 38 % ± 5 · most failures at shot 4", simulatedRunoutText(result))
    }

    @Test
    fun theSimulatedLineLeavesOutTheShotWhenNothingFailedAndTakesTheFirstOnATie() {
        val perfect = SimulatedRunout(successes = 100, trialsRun = 100, failureShotHistogram = listOf(0, 0, 0), stopped = false)
        assertNull(mostFailuresShot(perfect))
        assertEquals("Simulated: 100 % ± 0", simulatedRunoutText(perfect))

        val tie = SimulatedRunout(successes = 90, trialsRun = 100, failureShotHistogram = listOf(0, 5, 5), stopped = false)
        assertEquals(2, mostFailuresShot(tie))

        assertEquals("Simulated: no racks played", simulatedRunoutText(SimulatedRunout(0, 0, emptyList(), stopped = true)))
    }
}
