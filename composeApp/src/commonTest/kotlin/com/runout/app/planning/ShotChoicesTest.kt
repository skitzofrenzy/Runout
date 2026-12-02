package com.runout.app.planning

import com.runout.app.planning.ShotChoiceFixtures.crowded
import com.runout.app.planning.ShotChoiceFixtures.footLeft
import com.runout.app.planning.ShotChoiceFixtures.headRight
import com.runout.app.planning.ShotChoiceFixtures.openTable
import com.runout.app.planning.ShotChoiceFixtures.plan
import com.runout.app.planning.ShotChoiceFixtures.sharedPocket
import com.runout.app.planning.ShotChoiceFixtures.twins
import com.runout.app.planning.ShotChoiceFixtures.worked
import com.runout.app.ui.POCKET_CHOOSER_MAX_ROWS
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.StepOverride
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The shots on offer at the focus: which pockets light up, the rows of a chooser and of the breakdown, and what choosing does. */
class ShotChoicesTest {

    // ---- which pockets and balls are on offer -------------------------------------------------------------------------

    @Test
    fun everyPocketWithAMakableLegalBallIsOnOfferAndNoOtherBallIs() {
        val plan = plan(sharedPocket)
        val choices = ShotChoices(ShotChoiceCalculator.quick(plan).map { ShotChoice(it) })

        assertTrue(choices.pockets.isNotEmpty())
        assertEquals(choices.pockets, choices.pockets.sortedBy { it.ordinal }, "in pocket order")
        assertTrue(choices.all.all { it.ballNumber in 1..7 }, "solids only: the 8 and the stripes are not legal")
        assertTrue(choices.all.all { it.make > 0.0 }, "makable only")
        assertEquals(choices.all.map { it.pocketId }.toSet(), choices.pockets.toSet())
    }

    @Test
    fun aPocketWithTwoMakableBallsListsBothAndOtherPocketsTheirOwn() {
        val choices = ShotChoices(ShotChoiceCalculator.quick(plan(sharedPocket)).map { ShotChoice(it) })

        assertEquals(setOf(2, 4), choices.into(headRight).map { it.ballNumber }.toSet())
        for (pocket in choices.pockets) assertTrue(choices.into(pocket).all { it.pocketId == pocket })
        assertTrue(choices.pockets.any { choices.into(it).size == 1 }, "some pocket takes one ball only")
    }

    @Test
    fun twoBallsWithOneNumberAreTwoShotsKeptApartById() {
        val choices = ShotChoices(ShotChoiceCalculator.quick(plan(twins)).map { ShotChoice(it) })

        val into = choices.into(footLeft)
        assertEquals(2, into.size)
        assertEquals(listOf(3, 3), into.map { it.ballNumber })
        assertEquals(setOf(3, 103), into.map { it.ballId }.toSet())
        assertEquals(2, into.map { it.key }.toSet().size, "the two 3s are two shots, not one")
        assertEquals(2, choices.rows(ChoiceDemand.Pocket(footLeft), 4).rows.map { it.key }.toSet().size)
    }

    // ---- the rows ---------------------------------------------------------------------------------------------------

    @Test
    fun whileTheFiguresAreWorkedOutTheRowsKeepTheOrderOfTheStrokeFreeMakeChance() {
        val plan = plan(sharedPocket)
        val choices = ShotChoiceCache().merge(plan, ShotChoiceCalculator.quick(plan), planRunout = null)

        val rows = choices.rows(ChoiceDemand.Pocket(headRight), 4)

        assertTrue(rows.workingOut)
        assertEquals(choices.into(headRight).map { it.key }, rows.rows.map { it.key })
        assertTrue(rows.rows.all { it.figures == ChoiceFigures.PENDING && it.position == null })
    }

    @Test
    fun onceWorkedOutTheRowsAreSortedByThePlannersScoreAndTheFiguresAreThePlanners() {
        val plan = plan(sharedPocket)
        val choices = worked(plan, ChoiceDemand.Pocket(headRight))

        val rows = choices.rows(ChoiceDemand.Pocket(headRight), 4)

        assertFalse(rows.workingOut)
        assertEquals(2, rows.rows.size)
        val scores = rows.rows.map { assertNotNull(it.shot.score) }
        assertEquals(scores.sortedDescending(), scores)
        for (row in rows.rows) {
            val step = assertNotNull(row.shot.step, "the planner's stroke")
            assertEquals(step.uncertainty.makeProbability, row.make, 1e-12)
            assertEquals(step.positionChance, row.position)
            assertEquals(ChoiceFigures.WORKED, row.figures)
        }
    }

    @Test
    fun theRowsOfAPocketNeverAreMoreThanTheLimitAndTheListNeverMoreThanSix() {
        val plan = plan(crowded, openTable)
        val choices = worked(plan, ChoiceDemand.All)

        assertTrue(choices.all.size > 6, "an open table with fifteen balls offers more than six shots: ${choices.all.size}")
        assertEquals(6, choices.rows(ChoiceDemand.All, 6).rows.size)
        assertEquals(3, choices.rows(ChoiceDemand.All, 3).rows.size)
        assertTrue(choices.pockets.all { choices.rows(ChoiceDemand.Pocket(it), POCKET_CHOOSER_MAX_ROWS).rows.size <= POCKET_CHOOSER_MAX_ROWS })
    }

    @Test
    fun theShotOnTheTableAndThePlannersPickAreAlwaysWorkedOutAndListed() {
        val plan = plan(crowded, openTable)
        val choices = ShotChoiceCache().merge(plan, ShotChoiceCalculator.quick(plan), planRunout = null)

        val wanted = choices.wantedFor(ChoiceDemand.All)

        assertTrue(wanted.size <= ChoiceDemand.ALL_EVALUATION_LIMIT + 2)
        assertTrue(wanted.any { it.isOnTable })
        assertTrue(wanted.any { it.isPlanChoice })
        assertTrue(choices.wantedFor(ChoiceDemand.None).isEmpty(), "nothing is open: nothing is worked out")
    }

    @Test
    fun aShotWithNoStrokeThatPotsItIsLeftOutOnceTheFiguresAreIn() {
        val plan = plan(sharedPocket)
        val quick = ShotChoiceCalculator.quick(plan)
        val dead = ShotChoice(quick.first(), ChoiceFigures.UNPLAYABLE)
        val choices = ShotChoices(listOf(dead) + quick.drop(1).map { ShotChoice(it, ChoiceFigures.WORKED) })

        assertTrue(choices.rows(ChoiceDemand.All, 6).rows.none { it.key == dead.key })
    }

    // ---- what choosing does ------------------------------------------------------------------------------------------

    @Test
    fun choosingTheOtherTwinPinsItByIdAndNotByNumber() {
        val plan = plan(twins)
        val onTable = ShotChoiceCalculator.quick(plan).single { it.isOnTable }
        val other = ShotChoiceCalculator.quick(plan).single { it.targetBallId != onTable.targetBallId && it.pocketId == footLeft }
        assertEquals(onTable.targetBallNumber, other.targetBallNumber, "twins share a number")

        val action = chooseActionFor(plan, other, toggleSamePocket = false, editedPocket = null)

        val pin = action as ChooseAction.Pin
        assertEquals(StepOverride(pocketId = footLeft, targetBallNumber = 3, targetBallId = other.targetBallId), pin.override)
        assertEquals(103, pin.override.targetBallId)
    }

    @Test
    fun choosingTheShotOnTheTableChangesNothingAndATapOnItsPocketGivesTheStepBackItsOwnPocket() {
        val plan = plan(sharedPocket)
        val onTable = ShotChoiceCalculator.quick(plan).single { it.isOnTable }

        assertEquals(ChooseAction.None, chooseActionFor(plan, onTable, toggleSamePocket = false, editedPocket = null))
        assertEquals(
            ChooseAction.Pocket(onTable.pocketId),
            chooseActionFor(plan, onTable, toggleSamePocket = true, editedPocket = null),
        )
        assertEquals(
            ChooseAction.Pocket(null),
            chooseActionFor(plan, onTable, toggleSamePocket = true, editedPocket = onTable.pocketId),
        )
    }

    @Test
    fun anotherPocketForTheBallOnTheTableIsAPocketSwitchAndTheStrokeStays() {
        val plan = plan(sharedPocket)
        val onTable = ShotChoiceCalculator.quick(plan).single { it.isOnTable }
        val samePocketOther = ShotChoiceCalculator.quick(plan)
            .firstOrNull { it.targetBallId == onTable.targetBallId && it.pocketId != onTable.pocketId }
        assertNotNull(samePocketOther, "the 4 also goes into Head Right")

        assertEquals(
            ChooseAction.Pocket(samePocketOther.pocketId),
            chooseActionFor(plan, samePocketOther, toggleSamePocket = false, editedPocket = null),
        )
    }

    @Test
    fun theWayBackIsTheShotTheRowMarkedPlansChoiceStandsFor() {
        val plan = plan(twins)
        val pick = ShotChoiceCalculator.quick(plan).single { it.isPlanChoice }
        val other = ShotChoiceCalculator.quick(plan).first { it.targetBallId != pick.targetBallId && it.pocketId == footLeft }
        val edited = RollingRunoutPlanner.withDefaultFocusStep(
            RollingRunoutPlanner.setOverride(
                plan,
                StepOverride(pocketId = other.pocketId, targetBallNumber = other.targetBallNumber, targetBallId = other.targetBallId),
            ),
        )
        assertTrue(edited.showsFocusEdit)
        assertEquals(other.targetBallId, edited.focusStep?.targetBall?.id)
        val after = ShotChoiceCalculator.quick(edited)
        assertEquals(1, after.count { it.isPlanChoice })
        assertEquals(1, after.count { it.isOnTable })
        assertTrue(after.single { it.isOnTable }.targetBallId == other.targetBallId)

        val action = chooseActionFor(edited, after.single { it.isPlanChoice }, toggleSamePocket = false, editedPocket = null)

        assertEquals(ChooseAction.Reset, action)
        // Choosing the shot on the table again changes nothing.
        assertEquals(
            ChooseAction.None,
            chooseActionFor(edited, after.single { it.isOnTable }, toggleSamePocket = false, editedPocket = null),
        )
    }

    // ---- the cache ---------------------------------------------------------------------------------------------------

    @Test
    fun workedFiguresAreKeptForTheTableAndForgottenForAnother() {
        val plan = plan(sharedPocket)
        val cache = ShotChoiceCache()
        val shot = ShotChoiceCalculator.quick(plan).first { !it.isOnTable && !it.isPlanChoice }
        assertNull(cache.worked(plan, shot))

        cache.putWorked(plan, shot, assertNotNull(ShotChoiceCalculator.evaluate(plan, shot) { false }))

        assertEquals(ChoiceFigures.WORKED, cache.worked(plan, shot)?.figures)
        val moved = plan(twins)
        assertNull(cache.worked(moved, ShotChoiceCalculator.quick(moved).first()), "another table has its own figures")
        cache.adopt(moved)
        assertNull(cache.worked(plan, shot), "the figures of the first table are gone")
    }

    @Test
    fun theFiguresOfTheShotOnTheTableAreWorkedOutAgainWhenItsStrokeChanges() {
        val plan = plan(sharedPocket)
        val cache = ShotChoiceCache()
        val quick = ShotChoiceCalculator.quick(plan)
        val onTable = quick.single { it.isOnTable }
        val other = quick.first { !it.isOnTable && !it.isPlanChoice }
        cache.putWorked(plan, onTable, assertNotNull(ShotChoiceCalculator.evaluate(plan, onTable) { false }))
        cache.putWorked(plan, other, assertNotNull(ShotChoiceCalculator.evaluate(plan, other) { false }))

        val step = assertNotNull(plan.focusStep)
        val softer = RollingRunoutPlanner.withDefaultFocusStep(
            RollingRunoutPlanner.setOverride(plan, StepOverride.of(step).copy(speedUnits = if (step.recommendedSpeedUnits > 5.0) 3.0 else 7.0)),
        )
        val afterQuick = ShotChoiceCalculator.quick(softer)
        val afterOnTable = afterQuick.single { it.isOnTable }

        assertNull(cache.worked(softer, afterOnTable), "the stroke changed: the figures no longer hold")
        val untouched = afterQuick.first { it.targetBallId == other.targetBallId && it.pocketId == other.pocketId }
        assertNotNull(cache.worked(softer, untouched), "a shot that is not on the table keeps its figures")
    }

    @Test
    fun theCachedMarksFollowTheCurrentPlan() {
        val plan = plan(sharedPocket)
        val cache = ShotChoiceCache()
        val quick = ShotChoiceCalculator.quick(plan)
        val other = quick.first { !it.isOnTable && !it.isPlanChoice }
        cache.putWorked(plan, other, assertNotNull(ShotChoiceCalculator.evaluate(plan, other) { false }))

        val merged = cache.merge(plan, quick, planRunout = null)

        val row = merged.all.single { it.key == ChoiceKey(other.targetBallId, other.pocketId) }
        assertFalse(row.isOnTable)
        assertFalse(row.isPlanChoice)
        assertEquals(ChoiceFigures.WORKED, row.figures)
    }

    // ---- the run-out chance of the plan pinned to a shot -----------------------------------------------------------------

    @Test
    fun thePlanPinnedToAShotHasItsOwnRunoutChanceFromThePlannersEstimate() {
        val plan = plan(sharedPocket, horizon = 2)
        val other = ShotChoiceCalculator.quick(plan).first { !it.isOnTable && !it.isPlanChoice }

        val estimate = assertNotNull(ShotChoiceCalculator.runout(plan, other) { false })

        assertTrue(estimate.positionAware in 0.0..1.0)
        assertTrue(estimate.shotsCovered in 1..2, "the window of a two-shot plan")
        assertNull(ShotChoiceCalculator.runout(plan, other) { true }, "stopped: nothing partial")
    }

    @Test
    fun thePlanAShotsFiguresWereReadFromIsKeptSoItsRunoutNeedNotPlanItAgain() {
        val plan = plan(sharedPocket, horizon = 2)
        val cache = ShotChoiceCache()
        val shot = ShotChoiceCalculator.quick(plan).first { !it.isOnTable && !it.isPlanChoice }
        val worked = assertNotNull(ShotChoiceCalculator.evaluatePinned(plan, shot) { false })
        assertNull(cache.pinnedPlan(plan, shot))

        cache.putWorked(plan, shot, worked.choice, worked.plan)

        assertSame(worked.plan, cache.pinnedPlan(plan, shot))
        val planned = assertNotNull(ShotChoiceCalculator.runout(plan, shot) { false })
        val reused = assertNotNull(ShotChoiceCalculator.runout(plan, shot, worked.plan) { false })
        assertEquals(planned.positionAware, reused.positionAware, 1e-12, "the same plan gives the same estimate")
        cache.putWorked(plan, shot, worked.choice)
        assertNull(cache.pinnedPlan(plan, shot), "figures put without a plan leave none behind")
        cache.putWorked(plan, shot, worked.choice, worked.plan)
        cache.adopt(plan(twins))
        assertNull(cache.pinnedPlan(plan, shot), "another table forgets it")
    }

    @Test
    fun theShotOnTableIsReadFromThePlanOnScreenWithoutPlanningItAgain() {
        val plan = plan(sharedPocket, horizon = 2)
        val onTable = ShotChoiceCalculator.quick(plan).single { it.isOnTable }

        val pinned = assertNotNull(ShotChoiceCalculator.evaluatePinned(plan, onTable) { false })

        assertSame(plan, pinned.plan)
        val step = assertNotNull(plan.focusStep)
        assertEquals(step.uncertainty.makeProbability, pinned.choice.make, 1e-12)
        assertEquals(step.positionChance, pinned.choice.position)
    }
}
