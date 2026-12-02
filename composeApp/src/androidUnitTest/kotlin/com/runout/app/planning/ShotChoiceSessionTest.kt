package com.runout.app.planning

import com.runout.app.planning.ShotChoiceFixtures.footLeft
import com.runout.app.planning.ShotChoiceFixtures.headRight
import com.runout.app.planning.ShotChoiceFixtures.profile
import com.runout.app.planning.ShotChoiceFixtures.sharedPocket
import com.runout.app.planning.ShotChoiceFixtures.solids
import com.runout.app.planning.ShotChoiceFixtures.twins
import com.runout.engine.model.PocketId
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Choosing another shot through the planning session on the real planner: the choice is pinned with the ball's id (a table
 * with two 3s), the step reads as edited, and Reset step brings the planner's own shot back.
 */
class ShotChoiceSessionTest {
    private fun restart() = PlanCommand.Restart(twins, solids, profile, horizon = 2, deepAnalysis = false)

    private suspend fun RollingPlanSession.awaitIdle() = withTimeout(120_000L) {
        while (isBusy) delay(10)
    }

    /** The other 3 into Foot Left: the shot the planner did not pick, whose id is not its number. */
    private fun otherTwin(plan: RollingPlanState) =
        ShotChoiceCalculator.quick(plan).single { !it.isOnTable && it.pocketId == footLeft && it.targetBallId != it.targetBallNumber }

    @Test
    fun choosingTheOtherTwinPinsItByIdMarksTheStepEditedAndResetStepBringsThePlannersShotBack() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        session.submit(restart())
        session.awaitIdle()
        val plan = assertNotNull(session.state)
        val picked = assertNotNull(plan.focusStep)
        assertEquals(3, picked.targetBall.id, "the planner plays the 3 with id 3")
        val other = otherTwin(plan)
        assertEquals(3, other.targetBallNumber)
        assertEquals(103, other.targetBallId)

        val action = chooseActionFor(plan, other, toggleSamePocket = false, editedPocket = session.editedOverride?.pocketId)
        session.edit { (action as ChooseAction.Pin).override }
        // The step reads as edited at once, before the plan lands.
        assertEquals(103, session.editedOverride?.targetBallId)
        session.awaitIdle()

        val edited = assertNotNull(session.state)
        val step = assertNotNull(edited.focusStep)
        assertEquals(103, step.targetBall.id, "the planner plays the ball with the chosen id, not the first 3")
        assertEquals(footLeft, step.pocketId)
        assertTrue(edited.showsFocusEdit)
        assertTrue(1 in edited.userEditedStepNumbers)
        assertEquals(103, session.editedOverride?.targetBallId)
        val ids = edited.window!!.steps.map { it.targetBall.id }
        assertEquals(ids.size, ids.toSet().size, "the rest of the window plays other balls: $ids")

        session.resetFocusedStep()
        session.awaitIdle()

        val reset = assertNotNull(session.state)
        assertFalse(reset.showsFocusEdit)
        assertNull(session.editedOverride)
        assertEquals(picked.targetBall.id, reset.focusStep?.targetBall?.id)
        assertEquals(picked.pocketId, reset.focusStep?.pocketId)
        consumer.cancel()
    }

    @Test
    fun choosingThePlannersOwnShotAfterAChoiceIsTheSameAsResetStep() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        session.submit(restart())
        session.awaitIdle()
        val plan = assertNotNull(session.state)
        val picked = assertNotNull(plan.focusStep)
        val pin = chooseActionFor(plan, otherTwin(plan), toggleSamePocket = false, editedPocket = null) as ChooseAction.Pin
        session.edit { pin.override }
        session.awaitIdle()
        val edited = assertNotNull(session.state)
        assertTrue(edited.showsFocusEdit)

        val pick = ShotChoiceCalculator.quick(edited).single { it.isPlanChoice }
        assertEquals(picked.targetBall.id, pick.targetBallId)
        val action = chooseActionFor(edited, pick, toggleSamePocket = false, editedPocket = session.editedOverride?.pocketId)
        assertEquals(ChooseAction.Reset, action)
        session.resetFocusedStep()
        session.awaitIdle()

        val back = assertNotNull(session.state)
        assertFalse(back.showsFocusEdit)
        assertEquals(picked.targetBall.id, back.focusStep?.targetBall?.id)
        consumer.cancel()
    }

    // ---- the row and the step agree -----------------------------------------------------------------------------------

    private fun restart(horizon: Int) = PlanCommand.Restart(sharedPocket, solids, profile, horizon = horizon, deepAnalysis = false)

    @Test
    fun anotherBallsRowShowsTheMakeAndPositionOfTheStepOnceItIsChosen() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        session.submit(restart(horizon = 3))
        session.awaitIdle()
        val plan = assertNotNull(session.state)
        val shot = ShotChoiceCalculator.quick(plan).single { it.targetBallNumber == 3 && it.pocketId == PocketId.HEAD_LEFT }
        assertFalse(shot.isOnTable)

        val row = assertNotNull(ShotChoiceCalculator.evaluate(plan, shot) { false })

        val pin = chooseActionFor(plan, shot, toggleSamePocket = false, editedPocket = null) as ChooseAction.Pin
        session.edit { pin.override }
        session.awaitIdle()

        val step = assertNotNull(assertNotNull(session.state).focusStep)
        assertEquals(3, step.targetBall.number)
        assertEquals(PocketId.HEAD_LEFT, step.pocketId)
        assertEquals(step.uncertainty.makeProbability, row.make, 1e-12, "the row's make is the step's")
        assertEquals(step.positionChance, row.position, "and so is its position")
        assertEquals(ChoiceFigures.WORKED, row.figures)
        // The fixture is a shot whose one-shot stroke (what the rows used to show) is not the stroke the plan plays.
        val oneShot = assertNotNull(RollingRunoutPlanner.evaluateCandidate(plan, shot) { false })
        assertNotEquals(oneShot.makeProbability, step.uncertainty.makeProbability, 1e-6)
        consumer.cancel()
    }

    @Test
    fun anotherPocketForTheBallOnTheTablesRowShowsTheStepAPocketSwitchPlays() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        session.submit(restart(horizon = 2))
        session.awaitIdle()
        val plan = assertNotNull(session.state)
        val onTable = ShotChoiceCalculator.quick(plan).single { it.isOnTable }
        val shot = ShotChoiceCalculator.quick(plan).single { it.targetBallId == onTable.targetBallId && it.pocketId == headRight }
        assertEquals(ChooseAction.Pocket(headRight), chooseActionFor(plan, shot, toggleSamePocket = false, editedPocket = null))

        val row = assertNotNull(ShotChoiceCalculator.evaluate(plan, shot) { false })
        session.edit { it.copy(pocketId = headRight) }
        session.awaitIdle()

        val step = assertNotNull(assertNotNull(session.state).focusStep)
        assertEquals(headRight, step.pocketId)
        assertEquals(step.uncertainty.makeProbability, row.make, 1e-12)
        assertEquals(step.positionChance, row.position)
        consumer.cancel()
    }
}
