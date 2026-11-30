package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RestTargetCandidate
import com.runout.engine.planner.RestTargetResult
import com.runout.engine.planner.RestTargetSolver
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotOutcome
import com.runout.engine.profile.UpdateSource
import com.runout.engine.profile.fromPlannedStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Choosing where the cue ball stops, against the real planner and solver and, where a case needs a fixed answer, a stand-in solver. */
class ChooseStopTest {
    private val scenario = SampleLayouts.all.first()
    private val profile = PlayerProfile()

    private fun started(horizon: Int = 2): RollingPlanState = assertNotNull(
        applyPlanCommand(null, PlanCommand.Restart(scenario.layout, scenario.rulesState, profile, horizon, deepAnalysis = false)),
    )

    private fun restOf(step: PlannedShotStep): Vec2 = assertNotNull(step.resultingLayout?.cueBall()).position

    /** A spot 2 cm from where the planner's own stroke stops: some stroke reaches it. */
    private fun reachableSpot(state: RollingPlanState): Vec2 = restOf(assertNotNull(state.focusStep)) + Vec2(0.02, 0.0)

    private val farOffTheTable = Vec2(12.0, 9.0)

    private fun choose(
        state: RollingPlanState?,
        target: Vec2,
        results: Map<Int, ChosenStopResult> = emptyMap(),
        solve: StopSolver = ::solveChosenStop,
        shouldStop: () -> Boolean = { false },
    ): StopStep = applyStopCommand(state, PlanCommand.ChooseStop(target), results, solve, ::applyPlanCommand, shouldStop)

    private fun pick(state: RollingPlanState?, index: Int, target: Vec2, results: Map<Int, ChosenStopResult>, solve: StopSolver = ::solveChosenStop) =
        applyStopCommand(state, PlanCommand.PickStop(index, target), results, solve, ::applyPlanCommand, { false })

    private fun standIn(result: RestTargetResult): StopSolver = { _, _, _, _, _, _ -> result }

    private fun assertNear(expected: Vec2, actual: Vec2, message: String) =
        assertTrue(expected.distanceTo(actual) < 1e-6, "$message: expected $expected, got $actual")

    // ---- A stroke that reaches the spot ---------------------------------------------------------------------------

    @Test
    fun aSpotAStrokeReachesBecomesTheFocusedStepsEditAndKeepsTheAcceptedShots() {
        val atFirst = started(horizon = 3)
        assertTrue(atFirst.canAdvance)
        val state = assertNotNull(applyPlanCommand(atFirst, PlanCommand.Advance))
        val natural = assertNotNull(state.focusStep)
        val target = reachableSpot(state)

        val done = choose(state, target)

        val result = assertNotNull(done.results[2], "the result belongs to the focused step, the second")
        assertEquals(ChosenStopOutcome.APPLIED, result.outcome)
        assertTrue(result.reachable)
        val applied = assertNotNull(result.applied)
        assertTrue(applied.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS)
        assertEquals(applied.missMeters, assertNotNull(result.missMeters))

        val after = assertNotNull(done.state)
        val focus = assertNotNull(after.focusStep)
        assertEquals(applied.tip, focus.recommendedTip, "the step plays the solver's tip")
        assertEquals(applied.speedUnits, focus.recommendedSpeedUnits, "the step plays the solver's speed")
        assertEquals(natural.targetBall.number, focus.targetBall.number, "the object ball stays the plan's")
        assertEquals(natural.pocketId, focus.pocketId, "the pocket stays the plan's")
        assertTrue(after.isFocusEdited)
        assertTrue(after.showsFocusEdit)
        assertEquals(state.acceptedSteps, after.acceptedSteps, "the accepted shots are kept")
        assertEquals(1, after.focusIndex)
        assertNear(applied.achievedRest, restOf(focus), "the step really stops where the solver said")
        assertTrue(result.holdsFor(after))
    }

    @Test
    fun theResultCarriesWhatTheShotCardNeeds() {
        val state = started(horizon = 3)
        val natural = assertNotNull(state.focusStep)
        val done = choose(state, reachableSpot(state))
        val result = assertNotNull(done.results[1])
        val after = assertNotNull(done.state)
        val focus = assertNotNull(after.focusStep)

        val applied = assertNotNull(result.applied)
        assertEquals(0, result.appliedIndex)
        assertEquals(focus.cueSpeedMps, assertNotNull(result.appliedSpeedMps), "the speed in m/s of the applied stroke")
        assertEquals(profile.maxSuggestedSpeedUnits, result.usualTopSpeedUnits)
        assertEquals(applied.speedUnits > profile.maxSuggestedSpeedUnits, result.aboveUsualTopSpeed)
        assertNull(result.closest, "a reached spot has no hint")
        assertTrue(result.candidates.size <= MAX_WAYS_TO_GET_THERE)

        val planner = assertNotNull(result.plannerStroke)
        assertEquals(natural.recommendedSpeedUnits, planner.speedUnits)
        assertEquals(natural.recommendedTip, planner.tip)
        assertNear(restOf(natural), planner.rest, "the planner's stop")
        assertTrue(planner.family in CueBallSpinPreset.entries)

        val plannerNext = assertNotNull(state.window?.steps?.get(1), "a three-shot window has a second shot")
        val plannerLeave = assertNotNull(result.plannerLeave)
        assertEquals(plannerNext.targetBall.number, plannerLeave.ballNumber)
        assertEquals(plannerNext.uncertainty.makeProbability, plannerLeave.makeProbability)
        val plannerAim = plannerNext.compensatedAim.geometricAim
        assertEquals(plannerAim.cueBallPos.distanceTo(plannerAim.objectBallPos), plannerLeave.distanceMeters, 1e-12)

        val appliedNext = assertNotNull(after.window?.steps?.get(1), "the re-planned window has a second shot")
        val appliedLeave = assertNotNull(result.appliedLeave)
        assertEquals(appliedNext.targetBall.number, appliedLeave.ballNumber)
        assertEquals(appliedNext.uncertainty.makeProbability, appliedLeave.makeProbability)
        assertNear(applied.achievedRest, appliedNext.compensatedAim.geometricAim.cueBallPos, "the next shot is played from the chosen stop")
        assertTrue(appliedLeave.cutAngleRadians >= 0.0)
    }

    @Test
    fun theComparisonIsAlwaysWithThePlannersOwnStrokeEvenOnASecondSpot() {
        val state = started(horizon = 3)
        val natural = assertNotNull(state.focusStep)
        val first = choose(state, reachableSpot(state))
        val edited = assertNotNull(first.state)
        assertTrue(edited.isFocusEdited)

        val second = choose(edited, restOf(natural) + Vec2(-0.03, 0.02), first.results)
        val result = assertNotNull(second.results[1])
        assertEquals(natural.recommendedSpeedUnits, assertNotNull(result.plannerStroke).speedUnits)
        assertEquals(natural.recommendedTip, assertNotNull(result.plannerStroke).tip)
        assertEquals(assertNotNull(first.results[1]).plannerLeave, result.plannerLeave, "the planner's leave is the one it showed first")
        assertEquals(1, second.results.size, "one result for the step")
    }

    @Test
    fun aSecondSpotNoStrokeReachesReplacesTheFirstResultAndKeepsTheEdit() {
        val state = started(horizon = 2)
        val first = choose(state, reachableSpot(state))
        val edited = assertNotNull(first.state)
        val next = choose(edited, farOffTheTable, first.results)
        assertEquals(ChosenStopOutcome.NOT_REACHED, assertNotNull(next.results[1]).outcome)
        assertSame(edited, next.state, "the edit already made is left as it was")
        assertTrue(assertNotNull(next.results[1]).holdsFor(edited))
    }

    // ---- A spot no stroke reaches -------------------------------------------------------------------------------

    @Test
    fun aSpotNoStrokeReachesAppliesNothingAndHintsTheClosestStop() {
        val state = started(horizon = 3)
        val done = choose(state, farOffTheTable)

        assertSame(state, done.state, "the plan is exactly as it was")
        val result = assertNotNull(done.results[1])
        assertEquals(ChosenStopOutcome.NOT_REACHED, result.outcome)
        assertFalse(result.reachable)
        assertNull(result.appliedIndex)
        assertNull(result.applied)
        assertNull(result.appliedLeave)
        assertNull(result.appliedSpeedMps)
        val closest = assertNotNull(result.closest, "the closest stop is a hint")
        assertTrue(closest.missMeters > RestTargetSolver.REACHABLE_MISS_METERS)
        assertEquals(closest.achievedRest.distanceTo(farOffTheTable), closest.missMeters, 1e-9)
        assertEquals(closest.missMeters, assertNotNull(result.missMeters))
        assertTrue(result.candidates.all { it.missMeters > RestTargetSolver.REACHABLE_MISS_METERS })
        assertEquals(emptyList(), result.reachableIndices)
        assertNotNull(result.plannerLeave, "the plan's own leave is still given")

        assertFalse(state.isFocusEdited, "no edited mark")
        assertNull(state.focusOverride, "no override")
        assertTrue(result.holdsFor(state))
        assertTrue(state.canAdvance, "Next is as it was")
    }

    @Test
    fun nextAfterAnUnreachableSpotContinuesTheUnchangedPlan() {
        val state = started(horizon = 2)
        val done = choose(state, farOffTheTable)
        val after = assertNotNull(applyPlanCommand(assertNotNull(done.state), PlanCommand.Advance))
        val expected = assertNotNull(applyPlanCommand(state, PlanCommand.Advance))
        assertEquals(expected.acceptedSteps, after.acceptedSteps)
        assertEquals(expected.window?.steps, after.window?.steps)
        assertEquals(emptyMap(), pruneStopResults(done.results, after), "the hint goes with the step")
    }

    @Test
    fun aSearchWithNoStrokeAtAllStillSaysNothingWasApplied() {
        val state = started()
        val done = choose(state, farOffTheTable, solve = standIn(RestTargetResult(emptyList(), reachable = false)))
        assertSame(state, done.state)
        val result = assertNotNull(done.results[1])
        assertEquals(ChosenStopOutcome.NOT_REACHED, result.outcome)
        assertNull(result.closest)
        assertNull(result.missMeters)
        assertTrue(result.candidates.isEmpty())
    }

    @Test
    fun aSearchThatFailsAppliesNothingAndSaysSo() {
        val state = started()
        val done = choose(state, reachableSpot(state), solve = { _, _, _, _, _, _ -> throw IllegalStateException("search failed") })
        assertSame(state, done.state)
        val result = assertNotNull(done.results[1])
        assertEquals(ChosenStopOutcome.FAILED, result.outcome)
        assertFalse(result.reachable)
        assertNull(result.missMeters)
        assertTrue(result.holdsFor(state))
    }

    @Test
    fun aStoppedSearchLeavesTheStateAndTheResultsAsTheyWere() {
        val state = started()
        val earlier = mapOf(7 to assertNotNull(choose(state, farOffTheTable).results[1]).copy(stepNumber = 7))
        val done = choose(state, reachableSpot(state), earlier, shouldStop = { true })
        assertSame(state, done.state)
        assertSame(earlier, done.results)
    }

    @Test
    fun withoutAPlanThereIsNothingToChoose() {
        val done = choose(null, farOffTheTable)
        assertNull(done.state)
        assertTrue(done.results.isEmpty())
    }

    @Test
    fun theSearchIsGivenTheTableAndStepTheFocusIsPlayedFrom() {
        val state = assertNotNull(applyPlanCommand(started(horizon = 2), PlanCommand.Advance))
        var seen: List<Any?>? = null
        val spy: StopSolver = { layout, rules, player, step, target, _ ->
            seen = listOf(layout, rules, player, step, target)
            RestTargetResult(emptyList(), reachable = false)
        }
        val spot = Vec2(1.0, 0.5)
        choose(state, spot, solve = spy)
        assertEquals(listOf(state.focusLayout, state.focusRules, state.profile, state.focusStep, spot), seen)
    }

    // ---- Reset, Next and Prev ------------------------------------------------------------------------------------

    @Test
    fun resetBringsBackThePlannersPickAndClearsTheResult() {
        val state = started(horizon = 3)
        val natural = assertNotNull(state.focusStep)
        val done = choose(state, reachableSpot(state))
        val edited = assertNotNull(done.state)
        assertTrue(edited.isFocusEdited)

        val reset = assertNotNull(applyPlanCommand(edited, PlanCommand.Edit(null)))

        assertFalse(reset.isFocusEdited)
        assertEquals(natural, reset.focusStep, "the planner's own step, not a fresh search")
        assertEquals(state.window, reset.window)
        assertEquals(emptyMap(), pruneStopResults(done.results, reset))
    }

    @Test
    fun nextStartsTheNextWindowFromTheChosenStrokesStopAndThePlayedRecordCarriesTheStroke() {
        val state = started(horizon = 3)
        val done = choose(state, reachableSpot(state))
        val applied = assertNotNull(assertNotNull(done.results[1]).applied)
        val edited = assertNotNull(done.state)
        assertTrue(edited.canAdvance, "a stroke that reaches the spot can be played on")

        val next = assertNotNull(applyPlanCommand(edited, PlanCommand.Advance))

        val accepted = next.acceptedSteps.single()
        assertEquals(applied.tip, accepted.recommendedTip)
        assertEquals(applied.speedUnits, accepted.recommendedSpeedUnits)
        assertNear(applied.achievedRest, next.focusLayout.cueBall()!!.position, "the next table has the cue ball where the stroke stops")
        assertNear(applied.achievedRest, assertNotNull(next.focusStep).compensatedAim.geometricAim.cueBallPos, "the next shot is planned from there")

        val record = ShotAttemptRecord.fromPlannedStep(
            step = accepted,
            layoutBefore = scenario.layout,
            rules = scenario.rulesState,
            profile = profile,
            tableProfileId = null,
            id = "chosen-stop",
            nowEpochMs = 0L,
            outcome = ShotOutcome(made = true, missReason = null, actualCueRest = BallSpot(0, 1.0, 0.5), layoutAfter = null),
            source = UpdateSource.DRAG,
        )
        assertEquals(applied.tip.sideRatio, record.planned.tipSide)
        assertEquals(applied.tip.verticalRatio, record.planned.tipVertical)
        assertEquals(accepted.cueSpeedMps, record.planned.cueSpeedMps)
        assertNear(applied.achievedRest, assertNotNull(record.planned.plannedCueRest).position, "the record's planned stop")
    }

    @Test
    fun theResultStaysWithItsStepAcrossNextAndPrevAndGoesWhenTheStepIsReset() {
        val state = assertNotNull(applyPlanCommand(started(horizon = 3), PlanCommand.Advance))
        val done = choose(state, reachableSpot(state))
        val edited = assertNotNull(done.state)
        val result = assertNotNull(done.results[2])
        assertTrue(edited.canAdvance)

        val ahead = assertNotNull(applyPlanCommand(edited, PlanCommand.Advance))
        assertFalse(result.holdsFor(ahead), "at the next step the result is not shown")
        assertEquals(done.results, pruneStopResults(done.results, ahead), "but it is kept for its step")

        val back = assertNotNull(applyPlanCommand(ahead, PlanCommand.Back))
        assertTrue(back.isFocusEdited, "Prev brings the edit back")
        assertTrue(result.holdsFor(back), "and the result with it")
        assertEquals(done.results, pruneStopResults(done.results, back))

        val reset = assertNotNull(applyPlanCommand(back, PlanCommand.Edit(null)))
        assertFalse(result.holdsFor(reset))
        assertEquals(emptyMap(), pruneStopResults(done.results, reset))
    }

    @Test
    fun anotherEditOfTheStepReplacesTheChosenStroke() {
        val state = started(horizon = 2)
        val done = choose(state, reachableSpot(state))
        val edited = assertNotNull(done.state)
        val result = assertNotNull(done.results[1])
        val other = if (assertNotNull(edited.focusStep).recommendedSpeedUnits > 5.0) 3.0 else 7.0
        val changed = assertNotNull(applyPlanCommand(edited, PlanCommand.Edit(assertNotNull(edited.focusOverride).copy(speedUnits = other))))
        assertTrue(changed.isFocusEdited, "the step stays edited")
        assertFalse(result.holdsFor(changed))
        assertEquals(emptyMap(), pruneStopResults(done.results, changed))
    }

    @Test
    fun aChangeOfPlanLengthKeepsTheResult() {
        val state = started(horizon = 2)
        val done = choose(state, reachableSpot(state))
        val edited = assertNotNull(done.state)
        val longer = assertNotNull(applyPlanCommand(edited, PlanCommand.Horizon(3, deepAnalysis = false)))
        assertTrue(assertNotNull(done.results[1]).holdsFor(longer))
        assertEquals(done.results, pruneStopResults(done.results, longer))
    }

    @Test
    fun aRestartDropsTheResultWithTheEdit() {
        val state = started(horizon = 2)
        val done = choose(state, reachableSpot(state))
        val restarted = assertNotNull(
            applyPlanCommand(assertNotNull(done.state), PlanCommand.Restart(scenario.layout, scenario.rulesState, profile, 2, deepAnalysis = false)),
        )
        assertFalse(restarted.isFocusEdited)
        assertEquals(emptyMap(), pruneStopResults(done.results, restarted))
        assertEquals(emptyMap(), pruneStopResults(done.results, null))
    }

    // ---- Other ways to get there ---------------------------------------------------------------------------------

    /** The real best stroke, with a second way that reaches the spot and a third that does not, in the order a search gives them. */
    private fun waysFor(state: RollingPlanState, target: Vec2): List<RestTargetCandidate> {
        val best = assertNotNull(solveChosenStop(state.focusLayout, state.focusRules, profile, assertNotNull(state.focusStep), target) { false }.candidates.firstOrNull())
        val faster = best.copy(speedUnits = best.speedUnits + 0.5, missMeters = 0.05, family = CueBallSpinPreset.FOLLOW)
        val unreachable = best.copy(speedUnits = best.speedUnits + 1.0, missMeters = 0.25, family = CueBallSpinPreset.DRAW)
        return listOf(best.copy(missMeters = 0.01), faster, unreachable)
    }

    @Test
    fun pickingAnotherReachableWayAppliesItAndKeepsTheOthersToPickFrom() {
        val state = started(horizon = 3)
        val target = reachableSpot(state)
        val ways = waysFor(state, target)
        val solver = standIn(RestTargetResult(ways, reachable = true))
        val first = choose(state, target, solve = solver)
        val firstResult = assertNotNull(first.results[1])
        assertEquals(0, firstResult.appliedIndex)
        assertEquals(listOf(0, 1), firstResult.reachableIndices)
        assertTrue(firstResult.canPick(1))
        assertFalse(firstResult.canPick(0), "the applied way is not a pick")
        assertFalse(firstResult.canPick(2), "a way that does not reach the spot is not a pick")

        val second = pick(first.state, 1, target, first.results, solver)

        val result = assertNotNull(second.results[1])
        assertEquals(1, result.appliedIndex)
        assertEquals(ChosenStopOutcome.APPLIED, result.outcome)
        assertEquals(ways, result.candidates, "the same ways, in the same order")
        assertEquals(firstResult.plannerStroke, result.plannerStroke, "still compared with the planner's own stroke")
        assertEquals(firstResult.plannerLeave, result.plannerLeave)
        val after = assertNotNull(second.state)
        assertEquals(ways[1].speedUnits, assertNotNull(after.focusStep).recommendedSpeedUnits)
        assertEquals(ways[1].tip, assertNotNull(after.focusStep).recommendedTip)
        assertTrue(after.isFocusEdited)
        assertTrue(result.holdsFor(after))
        assertEquals(assertNotNull(after.focusStep).cueSpeedMps, assertNotNull(result.appliedSpeedMps))
        assertEquals(after.window?.steps?.get(1)?.targetBall?.number, result.appliedLeave?.ballNumber)
    }

    @Test
    fun aPickThatIsOutOfRangeUnreachableOrAlreadyAppliedChangesNothing() {
        val state = started(horizon = 2)
        val target = reachableSpot(state)
        val solver = standIn(RestTargetResult(waysFor(state, target), reachable = true))
        val first = choose(state, target, solve = solver)
        val edited = assertNotNull(first.state)

        for (index in listOf(-1, 0, 2, 3, 99)) {
            val done = pick(edited, index, target, first.results, solver)
            assertSame(edited, done.state, "pick $index")
            assertSame(first.results, done.results, "pick $index")
        }
    }

    @Test
    fun aPickFromAResultThatIsNoLongerOnScreenChangesNothing() {
        val state = started(horizon = 2)
        val target = reachableSpot(state)
        val solver = standIn(RestTargetResult(waysFor(state, target), reachable = true))
        val first = choose(state, target, solve = solver)
        val edited = assertNotNull(first.state)

        val otherSpot = target + Vec2(0.0, 0.05)
        assertSame(edited, pick(edited, 1, otherSpot, first.results, solver).state, "the pick was made from another spot's result")
        assertSame(edited, pick(edited, 1, target, emptyMap(), solver).state, "there is no result")
        val reset = assertNotNull(applyPlanCommand(edited, PlanCommand.Edit(null)))
        assertSame(reset, pick(reset, 1, target, first.results, solver).state, "the step was reset")
    }

    @Test
    fun aHintCanNeverBePicked() {
        val state = started()
        val solver = standIn(RestTargetResult(waysFor(state, reachableSpot(state)).map { it.copy(missMeters = 0.2) }, reachable = false))
        val first = choose(state, farOffTheTable, solve = solver)
        val result = assertNotNull(first.results[1])
        assertEquals(ChosenStopOutcome.NOT_REACHED, result.outcome)
        for (index in result.candidates.indices) assertFalse(result.canPick(index))
        assertSame(state, pick(state, 1, farOffTheTable, first.results, solver).state)
    }

    @Test
    fun aWayThePlannerDoesNotTakeAsItIsIsNotApplied() {
        val state = started()
        val spot = reachableSpot(state)
        val ways = waysFor(state, spot)
        // A re-plan that quietly drops the override, as a planner that did not take it would.
        val refusing: PlanCommandRunner = { s, command, stop -> if (command is PlanCommand.Edit) s else applyPlanCommand(s, command, stop) }
        val done = applyStopCommand(
            state, PlanCommand.ChooseStop(spot), emptyMap(), standIn(RestTargetResult(ways, reachable = true)), refusing, { false },
        )
        assertSame(state, done.state)
        assertEquals(ChosenStopOutcome.FAILED, assertNotNull(done.results[1]).outcome)
    }

    @Test
    fun theWaysAreTheSolversInItsOrderUpToThree() {
        val state = started(horizon = 2)
        val done = choose(state, reachableSpot(state))
        val result = assertNotNull(done.results[1])
        val direct = solveChosenStop(state.focusLayout, state.focusRules, profile, assertNotNull(state.focusStep), reachableSpot(state)) { false }
        assertEquals(direct.candidates, result.candidates)
        assertNotEquals(0, result.candidates.size)
        assertTrue(result.candidates.size <= 3)
    }
}
