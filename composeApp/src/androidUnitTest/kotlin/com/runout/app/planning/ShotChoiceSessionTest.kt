package com.runout.app.planning

import com.runout.app.planning.ShotChoiceFixtures.footLeft
import com.runout.app.planning.ShotChoiceFixtures.profile
import com.runout.app.planning.ShotChoiceFixtures.solids
import com.runout.app.planning.ShotChoiceFixtures.twins
import com.runout.engine.planner.RollingPlanState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
}
