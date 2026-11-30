package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.StepOverride
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The cue ball and balls 1 to 9 spread over a 9 ft table with open pots: a rack long enough to need extending. */
internal fun nineBallRackLayout(): TableLayout {
    val table = TableSpec.nineFootPool()
    val xy = doubleArrayOf(
        1.28, 1.02, 1.59, 1.02, 1.13, 0.77, 1.44, 0.38, 2.28, 0.99,
        2.14, 0.35, 2.27, 0.60, 0.78, 0.76, 0.41, 0.30, 1.76, 0.39,
    )
    return TableLayout(
        table,
        (0..9).map { n -> Ball(number = n, position = Vec2(xy[2 * n], xy[2 * n + 1]), radiusMeters = table.ballRadiusMeters) },
    )
}

internal val nineBallRackRules = GameRulesState(GameType.NINE_BALL)

class RollingPlanSessionTest {
    private val scenario = SampleLayouts.all.first()
    private val profile = PlayerProfile()

    private fun restart(
        layout: TableLayout = scenario.layout,
        rules: GameRulesState = scenario.rulesState,
        horizon: Int = 2,
        deep: Boolean = false,
    ) = PlanCommand.Restart(layout, rules, profile, horizon, deep)

    @Test
    fun consecutiveEditsKeepOnlyTheLast() {
        val first = PlanCommand.Edit(StepOverride(speedUnits = 3.0))
        val second = PlanCommand.Edit(StepOverride(speedUnits = 6.0))
        assertEquals(listOf<PlanCommand>(second), coalescePlanCommands(listOf(first, second)))
    }

    @Test
    fun advanceAndBackAreNeverDropped() {
        val commands = listOf(
            PlanCommand.Edit(StepOverride(speedUnits = 3.0)),
            PlanCommand.Advance,
            PlanCommand.Edit(StepOverride(speedUnits = 6.0)),
            PlanCommand.Back,
            PlanCommand.Back,
        )
        assertEquals(commands, coalescePlanCommands(commands))
    }

    @Test
    fun aRestartDropsEverythingBeforeIt() {
        val commands = listOf(
            PlanCommand.Advance,
            PlanCommand.Edit(StepOverride(speedUnits = 3.0)),
            restart(),
            PlanCommand.Edit(StepOverride(speedUnits = 5.0)),
            PlanCommand.Edit(StepOverride(speedUnits = 6.0)),
        )
        assertEquals(
            listOf(restart(), PlanCommand.Edit(StepOverride(speedUnits = 6.0))),
            coalescePlanCommands(commands),
        )
    }

    @Test
    fun commandsWithoutASessionDoNothing() {
        assertNull(applyPlanCommand(null, PlanCommand.Advance))
        assertNull(applyPlanCommand(null, PlanCommand.Back))
        assertNull(applyPlanCommand(null, PlanCommand.Edit(null)))
    }

    @Test
    fun restartStartsASessionAndAdvanceAcceptsTheFocusedShot() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        assertEquals(0, started.focusIndex)
        assertEquals(scenario.layout, started.baseLayout)
        val first = assertNotNull(started.focusStep, "the sample table has a shot to plan")
        assertTrue(started.canAdvance, "the first sample shot can be accepted")

        val advanced = assertNotNull(applyPlanCommand(started, PlanCommand.Advance))
        assertEquals(1, advanced.acceptedSteps.size)
        assertEquals(first.targetBall.number, advanced.acceptedSteps.single().targetBall.number)
        assertEquals(first.stepNumber + 1, advanced.focusIndex + 1)

        val back = assertNotNull(applyPlanCommand(advanced, PlanCommand.Back))
        assertEquals(0, back.acceptedSteps.size)
        assertEquals(first.targetBall.number, back.focusStep?.targetBall?.number)
    }

    @Test
    fun restartWithTheSameSettingsRebasesAndDropsAcceptedShots() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        assertTrue(started.canAdvance, "the first sample shot can be accepted")
        val advanced = assertNotNull(applyPlanCommand(started, PlanCommand.Advance))
        assertTrue(advanced.acceptedSteps.isNotEmpty())

        val again = assertNotNull(applyPlanCommand(advanced, restart(horizon = 2)))
        assertTrue(again.acceptedSteps.isEmpty())
        assertEquals(0, again.focusIndex)
        assertEquals(scenario.layout, again.baseLayout)
    }

    @Test
    fun restartWithAnotherHorizonStartsAFreshSession() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        val wider = assertNotNull(applyPlanCommand(started, restart(horizon = 3)))
        assertEquals(3, wider.horizon)
        assertTrue(wider.acceptedSteps.isEmpty())
    }

    @Test
    fun editThenResetReturnsToThePlannersChoice() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 1)))
        val step = assertNotNull(started.focusStep)
        val override = StepOverride(speedUnits = if (step.recommendedSpeedUnits > 5.0) 3.0 else 7.0)

        val edited: RollingPlanState = assertNotNull(applyPlanCommand(started, PlanCommand.Edit(override)))
        assertTrue(edited.isFocusEdited)

        val reset = assertNotNull(applyPlanCommand(edited, PlanCommand.Edit(null)))
        assertTrue(!reset.isFocusEdited)
        assertNull(reset.focusOverride)
        assertSame(null, reset.focusOverride)
    }

    @Test
    fun consecutiveHorizonChangesKeepOnlyTheLastAndABeforeARestartIsDropped() {
        val a = PlanCommand.Horizon(2, false)
        val b = PlanCommand.Horizon(4, false)
        assertEquals(listOf<PlanCommand>(b), coalescePlanCommands(listOf(a, b)))
        assertEquals(listOf(restart(), b), coalescePlanCommands(listOf(a, restart(), b)))
        assertEquals(listOf<PlanCommand>(a, PlanCommand.Advance, b), coalescePlanCommands(listOf(a, PlanCommand.Advance, b)))
    }

    @Test
    fun aHorizonChangeKeepsTheAcceptedShots() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        assertTrue(started.canAdvance)
        val advanced = assertNotNull(applyPlanCommand(started, PlanCommand.Advance))
        assertEquals(1, advanced.acceptedSteps.size)

        val wider = assertNotNull(applyPlanCommand(advanced, PlanCommand.Horizon(3, false)))
        assertEquals(3, wider.horizon)
        assertEquals(advanced.acceptedSteps, wider.acceptedSteps)
        assertEquals(1, wider.focusIndex)
    }

    @Test
    fun aRestartTakesTheHorizonOfTheCommandAndDropsAcceptedShots() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        val advanced = assertNotNull(applyPlanCommand(started, PlanCommand.Advance))
        val restarted = assertNotNull(applyPlanCommand(advanced, restart(horizon = 3)))
        assertEquals(3, restarted.horizon)
        assertTrue(restarted.acceptedSteps.isEmpty())
    }

    @Test
    fun choosingAnAlternativeRouteIsNotAnEdit() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        val other = started.alternatives.firstOrNull() ?: return // a table with one route has nothing to choose
        val chosen = assertNotNull(applyPlanCommand(started, PlanCommand.ChooseAlternative(other)))
        assertTrue(!chosen.isFocusEdited)
        assertEquals(other.steps.first().targetBall.number, chosen.focusStep?.targetBall?.number)
        assertTrue(!chosen.showsFocusEdit)
    }

    @Test
    fun theDefaultFocusStepIsTheFocusUntilAnEditAndTheEditShowsInTheStateAlone() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 1)))
        assertSame(started.focusStep, started.defaultFocusStep)
        assertTrue(!started.showsFocusEdit)

        val natural = assertNotNull(started.focusStep)
        val override = StepOverride(speedUnits = if (natural.recommendedSpeedUnits > 5.0) 3.0 else 7.0)
        val edited = assertNotNull(applyPlanCommand(started, PlanCommand.Edit(override)))
        assertTrue(edited.showsFocusEdit)
        val pick = assertNotNull(edited.defaultFocusStep)
        assertEquals(natural.recommendedSpeedUnits, pick.recommendedSpeedUnits)

        val reset = assertNotNull(applyPlanCommand(edited, PlanCommand.Edit(null)))
        assertTrue(!reset.showsFocusEdit)
    }

    @Test
    fun aStoppedCommandReturnsTheStateItWasGiven() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 2)))
        val stopped = applyPlanCommand(started, restart(layout = moved(), horizon = 2), shouldStop = { true })
        assertSame(started, stopped)
    }

    private fun fullRackRestart(layout: TableLayout = nineBallRackLayout()) =
        PlanCommand.Restart(layout, nineBallRackRules, profile, horizon = 5, deepAnalysis = false, fullRack = true)

    @Test
    fun aFullRackRestartStartsWithAFiveShotWindowThatIsNotYetComplete() {
        val started = assertNotNull(applyPlanCommand(null, fullRackRestart()))
        assertTrue(started.fullRack)
        assertFalse(started.deepAnalysis)
        assertEquals(5, assertNotNull(started.window).steps.size)
        assertFalse(started.windowComplete, "the window stops short of the end of the rack until it is extended")
    }

    @Test
    fun extendingAFullRackWindowAddsOneShotAtATimeAndEndsComplete() {
        var state = assertNotNull(applyPlanCommand(null, fullRackRestart()))
        var size = assertNotNull(state.window).steps.size
        var calls = 0
        while (!state.windowComplete && calls < 20) {
            val next = extendPlanWindow(state) { false }
            calls++
            val grown = assertNotNull(next.window).steps.size
            assertTrue(grown in size..(size + 1), "one shot at most per call: $size to $grown")
            size = grown
            state = next
        }
        assertTrue(state.windowComplete, "the window reached the end of the rack")
        assertTrue(size > 5, "the window grew past five shots: $size")
    }

    @Test
    fun aStoppedExtensionHandsBackTheStateItWasGiven() {
        val started = assertNotNull(applyPlanCommand(null, fullRackRestart()))
        assertSame(started, extendPlanWindow(started) { true })
    }

    @Test
    fun aHorizonCommandSwitchesFullRackOnAndOffKeepingAcceptedShots() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 3)))
        assertFalse(started.fullRack)
        val advanced = assertNotNull(applyPlanCommand(started, PlanCommand.Advance))
        val full = assertNotNull(applyPlanCommand(advanced, PlanCommand.Horizon(5, false, fullRack = true)))
        assertTrue(full.fullRack)
        assertEquals(advanced.acceptedSteps, full.acceptedSteps)
        val shorter = assertNotNull(applyPlanCommand(full, PlanCommand.Horizon(2, false)))
        assertFalse(shorter.fullRack)
        assertTrue(shorter.windowComplete)
        assertEquals(2, shorter.horizon)
        assertEquals(advanced.acceptedSteps, shorter.acceptedSteps)
    }

    @Test
    fun aRestartThatTurnsFullRackOnOrOffRebasesTheRunningSession() {
        val plain = assertNotNull(applyPlanCommand(null, restart(horizon = 3)))
        val full = assertNotNull(applyPlanCommand(plain, fullRackRestart(scenario.layout).copy(rules = scenario.rulesState)))
        assertTrue(full.fullRack)
        val back = assertNotNull(applyPlanCommand(full, restart(horizon = 3)))
        assertFalse(back.fullRack)
        assertEquals(3, back.horizon)
    }

    @Test
    fun horizonCommandsThatDifferOnlyInFullRackAreNotMerged() {
        val a = PlanCommand.Horizon(5, false, fullRack = true)
        val b = PlanCommand.Horizon(5, false, fullRack = false)
        assertEquals(listOf<PlanCommand>(b), coalescePlanCommands(listOf(a, b)))
        assertEquals(listOf<PlanCommand>(a), coalescePlanCommands(listOf(b, a)))
    }

    private val spotA = Vec2(1.0, 0.5)
    private val spotB = Vec2(1.2, 0.6)

    @Test
    fun consecutiveSpotsKeepOnlyTheLastAndAPickBeforeASpotIsDropped() {
        val a = PlanCommand.ChooseStop(spotA)
        val b = PlanCommand.ChooseStop(spotB)
        assertEquals(listOf<PlanCommand>(b), coalescePlanCommands(listOf(a, b)))
        assertEquals(listOf<PlanCommand>(b), coalescePlanCommands(listOf(a, PlanCommand.PickStop(1, spotA), b)))
        val pickOne = PlanCommand.PickStop(1, spotA)
        val pickTwo = PlanCommand.PickStop(2, spotA)
        assertEquals(listOf<PlanCommand>(a, pickTwo), coalescePlanCommands(listOf(a, pickOne, pickTwo)))
    }

    @Test
    fun aSpotNeverReplacesAnEditButAnEditReplacesTheStopsBeforeIt() {
        val edit = PlanCommand.Edit(StepOverride(speedUnits = 3.0))
        val spot = PlanCommand.ChooseStop(spotA)
        assertEquals(listOf<PlanCommand>(edit, spot), coalescePlanCommands(listOf(edit, spot)), "the spot works from the step the edit leaves")
        val later = PlanCommand.Edit(StepOverride(speedUnits = 6.0))
        assertEquals(listOf<PlanCommand>(later), coalescePlanCommands(listOf(spot, PlanCommand.PickStop(1, spotA), later)))
        assertEquals(listOf<PlanCommand>(later), coalescePlanCommands(listOf(edit, spot, later)))
    }

    @Test
    fun stopsAreNeverDroppedByAdvanceOrBackAndARestartDropsTheOnesBeforeIt() {
        val spot = PlanCommand.ChooseStop(spotA)
        val commands = listOf(spot, PlanCommand.Advance, PlanCommand.ChooseStop(spotB), PlanCommand.Back)
        assertEquals(commands, coalescePlanCommands(commands))
        assertEquals(listOf(restart(), spot), coalescePlanCommands(listOf(spot, PlanCommand.Advance, restart(), spot)))
    }

    @Test
    fun aStopIsNoPlannerCallOfItsOwn() {
        val started = assertNotNull(applyPlanCommand(null, restart(horizon = 1)))
        assertSame(started, applyPlanCommand(started, PlanCommand.ChooseStop(spotA)))
        assertSame(started, applyPlanCommand(started, PlanCommand.PickStop(1, spotA)))
        assertNull(applyPlanCommand(null, PlanCommand.ChooseStop(spotA)))
    }

    private fun moved(): TableLayout {
        val ball = scenario.layout.balls.first { it.number == 2 }
        return scenario.layout.withBallPosition(2, ball.position.copy(y = ball.position.y + 0.05))
    }
}
