package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import com.runout.app.planning.ChosenStopOutcome
import com.runout.app.planning.ChosenStopResult
import com.runout.app.planning.PlanCommand
import com.runout.app.planning.applyPlanCommand
import com.runout.app.planning.applyStopCommand
import com.runout.app.planning.solveChosenStop
import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingPlanState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where the cue ball stop handle sits, when it is offered, and how a touch and a dropped spot are read. */
class StopHandleGeometryTest {
    private val table = TableSpec.nineFootPool()
    private val scenario = SampleLayouts.all.first()

    private fun planned(horizon: Int = 2): RollingPlanState = assertNotNull(
        applyPlanCommand(
            null,
            PlanCommand.Restart(scenario.layout, scenario.rulesState, PlayerProfile(), horizon, deepAnalysis = false),
        ),
    )

    private fun spot(
        plan: RollingPlanState?,
        showAllSteps: Boolean = false,
        updatingTable: Boolean = false,
        draggingBall: Boolean = false,
        replanning: Boolean = false,
        planFailed: Boolean = false,
    ): Vec2? = cueStopHandleSpot(plan, showAllSteps, updatingTable, draggingBall, replanning, planFailed)

    // ---- Where the handle is shown -----------------------------------------------------------------------------

    @Test
    fun theHandleSitsWhereThePlannedStrokeLeavesTheCueBall() {
        val plan = planned()
        val step = assertNotNull(plan.focusStep)
        val expected = assertNotNull(step.resultingLayout?.cueBall()).position
        assertEquals(expected, spot(plan))
    }

    @Test
    fun theHandleIsHiddenWithNoPlan() {
        assertNull(spot(null), "before the first plan, while planning again after a move, on Planning Paused")
    }

    @Test
    fun theHandleIsHiddenInAllMode() {
        assertNull(spot(planned(), showAllSteps = true))
    }

    @Test
    fun theHandleIsHiddenWhileTheBallsAreMovedAfterAShot() {
        assertNull(spot(planned(), updatingTable = true))
    }

    @Test
    fun theHandleIsHiddenWhileABallIsDragged() {
        assertNull(spot(planned(), draggingBall = true))
    }

    @Test
    fun theHandleIsHiddenWhileThePlanIsWorkedOutForAnotherReasonAndAfterAFailure() {
        assertNull(spot(planned(), replanning = true))
        assertNull(spot(planned(), planFailed = true))
    }

    @Test
    fun theHandleIsHiddenWhenTheRackIsComplete() {
        var plan = planned(horizon = 1)
        var guard = 0
        while (!plan.isRackComplete && guard++ < 20) {
            plan = assertNotNull(applyPlanCommand(plan, PlanCommand.Advance))
        }
        assertTrue(plan.isRackComplete, "the rack was played out")
        assertNull(spot(plan))
    }

    @Test
    fun theHandleIsHiddenOnTheLastBallOfTheRack() {
        // The last shot has no position figure: there is no leave to choose.
        var plan = planned(horizon = 1)
        var guard = 0
        while (guard++ < 20) {
            val step = plan.focusStep ?: break
            if (step.positionSuccessProbability == null) break
            plan = assertNotNull(applyPlanCommand(plan, PlanCommand.Advance))
        }
        val last = assertNotNull(plan.focusStep, "the plan reached its last shot")
        assertNull(last.positionSuccessProbability)
        assertNull(spot(plan))
    }

    // ---- The overlay for a result ------------------------------------------------------------------------------

    @Test
    fun theOverlayMarksTheSpotThePlannersStopAndTheClosestStop() {
        val plan = planned()
        val applied = result(plan, ChosenStopOutcome.APPLIED)
        val overlay = chooseStopOverlayFor(plan, applied, units = UnitSystem.METRIC)
        assertEquals(applied.target, overlay.spot)
        assertEquals(applied.plannerStroke?.rest, overlay.plannerStop)
        assertNull(overlay.closestStop, "a reached spot has no hint")
        assertEquals(plan.window?.steps?.get(1)?.targetBall?.number, overlay.nextBallNumber)
        assertTrue(overlay.stateDescription.startsWith("Your spot, stops "))

        val missed = chooseStopOverlayFor(plan, result(plan, ChosenStopOutcome.NOT_REACHED), units = UnitSystem.METRIC)
        assertNotNull(missed.closestStop)
        assertNull(missed.plannerStop, "the planner's ring shows only while the player's stroke is applied")
        assertEquals("Planned by Runout", missed.stateDescription)

        val none = chooseStopOverlayFor(plan, null, units = UnitSystem.METRIC)
        assertNull(none.spot)
        assertEquals("Planned by Runout", none.stateDescription)
    }

    private fun result(plan: RollingPlanState, outcome: ChosenStopOutcome): ChosenStopResult {
        val rest = assertNotNull(assertNotNull(plan.focusStep).resultingLayout?.cueBall()).position
        val target = if (outcome == ChosenStopOutcome.APPLIED) rest + Vec2(0.02, 0.0) else Vec2(12.0, 9.0)
        val done = applyStopCommand(
            plan,
            PlanCommand.ChooseStop(target),
            emptyMap(),
            ::solveChosenStop,
            ::applyPlanCommand,
            { false },
        )
        val found = assertNotNull(done.results[1])
        assertEquals(outcome, found.outcome)
        return found
    }

    // ---- Touch and spot ----------------------------------------------------------------------------------------

    @Test
    fun theTouchTargetIs48DpAndGrowsWithTheRingWhenZoomedIn() {
        val density = 3f
        assertEquals(24f * density, stopHandleTargetRadiusPx(ringRadiusPx = 10f, density = density), 0.001f)
        // A ring larger than the minimum: the ring and its ticks plus 8 dp.
        assertEquals(100f + 14f * density, stopHandleTargetRadiusPx(ringRadiusPx = 100f, density = density), 0.001f)
    }

    @Test
    fun aTouchIsOnTheHandleWithinItsTargetOnly() {
        val handle = Offset(100f, 100f)
        assertTrue(isOnStopHandle(Offset(100f, 160f), handle, targetRadiusPx = 72f))
        assertTrue(isOnStopHandle(Offset(172f, 100f), handle, targetRadiusPx = 72f), "the edge counts")
        assertFalse(isOnStopHandle(Offset(100f, 173f), handle, targetRadiusPx = 72f))
    }

    @Test
    fun aDroppedSpotIsHeldToTheClothOneBallRadiusInsideTheNoses() {
        val r = table.ballRadiusMeters
        assertEquals(Vec2(r, r), clampStopSpot(Vec2(-1.0, -1.0), table))
        assertEquals(Vec2(table.lengthMeters - r, table.widthMeters - r), clampStopSpot(Vec2(9.0, 9.0), table))
        val inside = Vec2(1.0, 0.5)
        assertEquals(inside, clampStopSpot(inside, table))
    }

    @Test
    fun aSpotWithinTwoCentimetresOfTheStopAsksForNothing() {
        val handle = Vec2(1.0, 0.5)
        assertFalse(isWorthSearching(handle, Vec2(1.019, 0.5)))
        assertTrue(isWorthSearching(handle, Vec2(1.021, 0.5)))
        assertTrue(isWorthSearching(handle, Vec2(1.0, 0.7)))
    }
}
