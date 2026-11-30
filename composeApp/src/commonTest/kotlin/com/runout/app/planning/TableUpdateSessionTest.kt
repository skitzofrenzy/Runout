package com.runout.app.planning

import com.runout.app.ui.AppDisplayMode
import com.runout.app.ui.SampleLayouts
import com.runout.app.ui.cueRestFact
import com.runout.app.ui.shotRecordedMessage
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.UpdateSource
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TableUpdateSessionTest {
    private val profile = PlayerProfile()

    private fun planned(
        layout: TableLayout = SampleLayouts.nineBallThreeBallRunoutStart().layout,
        rules: GameRulesState = GameRulesState(GameType.NINE_BALL),
    ): RollingPlanState {
        val state = RollingRunoutPlanner.start(layout, rules, profile, horizon = 2)
        assertNotNull(state.focusStep, "the sample table must have a planned shot")
        return state
    }

    private fun startUpdate(state: RollingPlanState, made: Boolean, reason: MissReason? = null): TableUpdateSession =
        TableUpdateSession.start(
            step = assertNotNull(state.focusStep),
            layoutBefore = state.focusLayout,
            rulesBefore = state.focusRules,
            made = made,
            missReason = reason,
        )

    private fun spotsOf(layout: TableLayout): Map<Int, Vec2> = layout.balls.associate { it.number to it.position }

    private fun near(a: Vec2, b: Vec2, tolerance: Double = 1e-9) = a.distanceTo(b) < tolerance

    @Test
    fun madeStartsFromThePlansTableWithoutTheTargetAndTheCueAtThePlannedRest() {
        val state = planned()
        val step = assertNotNull(state.focusStep)
        val update = startUpdate(state, made = true)

        assertNull(update.layout.ballByNumber(step.targetBall.number), "a made ball is off the table")
        val rest = assertNotNull(step.resultingLayout?.cueBall()?.position)
        assertTrue(near(rest, assertNotNull(update.layout.cueBall()).position), "the cue ball starts at the planned rest")
        assertTrue(near(rest, update.plannedCueRest))
        // The same table acceptAndAdvance leaves as the focus.
        val accepted = RollingRunoutPlanner.acceptAndAdvance(state)
        assertEquals(spotsOf(accepted.focusLayout), spotsOf(update.layout))
        assertEquals(state.focusLayout.table, update.layout.table)
    }

    @Test
    fun missedKeepsTheTargetWhereItWasAndStartsTheCueBallAtThePlannedRest() {
        val state = planned()
        // The plan's own rest can sit on another ball (it is then pushed clear, see below), so the rest is set to a clear spot.
        val clearRest = Vec2(1.0, 0.2)
        val step = assertNotNull(state.focusStep).let { it.copy(resultingLayout = it.resultingLayout?.withBallPosition(0, clearRest)) }
        val update = TableUpdateSession.start(
            step = step,
            layoutBefore = state.focusLayout,
            rulesBefore = state.focusRules,
            made = false,
            missReason = MissReason.THIN,
        )

        val before = spotsOf(state.focusLayout)
        val target = step.targetBall.number
        assertEquals(before[target], update.layout.ballByNumber(target)?.position, "the target stays in place")
        for ((number, position) in before) {
            if (number != 0) assertEquals(position, update.layout.ballByNumber(number)?.position, "ball $number")
        }
        assertTrue(near(update.plannedCueRest, clearRest))
        assertTrue(near(update.plannedCueRest, assertNotNull(update.layout.cueBall()).position))
        assertEquals(MissReason.THIN, update.missReason)
        assertEquals(state.focusLayout.balls.size, update.layout.balls.size)
    }

    @Test
    fun aMissReasonIsDroppedWhenTheShotIsMade() {
        val update = startUpdate(planned(), made = true, reason = MissReason.THICK)
        assertNull(update.missReason)
    }

    @Test
    fun aCueRestThatSitsOnAnObjectBallIsPushedClearOfIt() {
        val state = planned()
        val step = assertNotNull(state.focusStep)
        // A missed shot leaves the target where it was; put the plan's rest right on top of another ball.
        val other = state.focusLayout.objectBalls().first { it.number != step.targetBall.number }
        val crowded = step.copy(resultingLayout = step.resultingLayout?.withBallPosition(0, other.position))
        val update = TableUpdateSession.start(crowded, state.focusLayout, state.focusRules, made = false)
        val cue = assertNotNull(update.layout.cueBall())
        assertTrue(cue.position.distanceTo(other.position) >= cue.radiusMeters + other.radiusMeters - 1e-9)
        assertFalse(update.layout.hasOverlappingBalls())
    }

    @Test
    fun cancelLeavesTheTableBeforeTheShotAndRecordsNothing() {
        val state = planned()
        val session = TableSession(layout = state.focusLayout, rules = state.focusRules)
        val update = startUpdate(state, made = true)
        val cue = assertNotNull(update.layout.cueBall())

        // Moving balls changes only the working table.
        val moved = update.moveBall(0, Vec2(cue.position.x + 0.1, cue.position.y))
        assertTrue(moved.layout != update.layout)
        assertEquals(state.focusLayout, moved.layoutBefore)
        assertEquals(state.focusRules, moved.rulesBefore)

        // Cancel is dropping the update: the session and the plan are exactly what they were, and no record was built.
        assertEquals(state.focusLayout, session.layout)
        assertEquals(state.focusRules, session.rules)
        assertTrue(state.acceptedSteps.isEmpty())
        assertEquals(state.baseLayout, update.layoutBefore)
    }

    @Test
    fun doneBuildsARecordWithThePlannedShotWhatHappenedAndTheBallsAfter() {
        val state = planned()
        val step = assertNotNull(state.focusStep)
        val update = startUpdate(state, made = false, reason = MissReason.TOO_HARD)
        val cueStart = assertNotNull(update.layout.cueBall()).position
        val cueEnd = Vec2(cueStart.x + 0.12, cueStart.y - 0.05)
        val dragged = update.moveBall(0, cueEnd)
        val finalCue = assertNotNull(dragged.layout.cueBall()).position

        val result = dragged.finish(profile, tableProfileId = "table-7", id = "shot-1", nowEpochMs = 1_700_000_000_000L)
        val record = result.record

        assertEquals("shot-1", record.id)
        assertEquals(1_700_000_000_000L, record.recordedAtEpochMs)
        assertEquals("table-7", record.tableProfileId)
        assertEquals(GameType.NINE_BALL, record.gameType)
        assertEquals(state.focusLayout.table.lengthMeters, record.tableLengthMeters)
        assertEquals(state.focusLayout.table.widthMeters, record.tableWidthMeters)
        assertEquals(UpdateSource.DRAG, record.source)
        assertEquals(false, record.made)
        assertEquals(MissReason.TOO_HARD, record.outcome.missReason)
        // The balls before the shot and the planned shot come from the step.
        assertEquals(state.focusLayout.balls.map { it.number }, record.layoutBefore.balls.map { it.number })
        assertEquals(step.targetBall.number, record.planned.targetBall)
        assertEquals(step.cueSpeedMps, record.planned.cueSpeedMps)
        assertEquals(step.uncertainty.makeProbability, record.planned.plannedMakeProbability)
        assertEquals(update.plannedCueRest.x, assertNotNull(record.planned.plannedCueRest).x)
        // What happened: the cue ball where it was left, and the whole table.
        val actual = assertNotNull(record.outcome.actualCueRest)
        assertEquals(0, actual.number)
        assertEquals(finalCue.x, actual.x)
        assertEquals(finalCue.y, actual.y)
        val after = assertNotNull(record.outcome.layoutAfter)
        assertEquals(dragged.layout.balls.map { it.number }, after.balls.map { it.number })
        assertEquals(profile.aimErrorStdRad, record.aimErrorStdRadAtTime)
        assertEquals(profile.speedAccuracySlope, record.speedAccuracySlopeAtTime)
        // What the plan continues from.
        assertEquals(dragged.layout, result.layoutAfter)
        assertEquals(state.focusRules, result.rulesAfter)
    }

    @Test
    fun madeAndDoneWithoutMovingTheCueBallRecordsItAtThePlannedRest() {
        val state = planned()
        val update = startUpdate(state, made = true)

        val result = update.finish(profile, tableProfileId = null, id = "shot-2", nowEpochMs = 5L)

        val record = result.record
        assertEquals(true, record.made)
        assertNull(record.outcome.missReason)
        assertNull(record.tableProfileId)
        val actual = assertNotNull(record.outcome.actualCueRest, "Done means this is the table now")
        assertEquals(update.plannedCueRest.x, actual.x)
        assertEquals(update.plannedCueRest.y, actual.y)
        assertEquals(CueRestSide.ON_PLAN, result.cueRestComparison?.side)
        assertNull(record.outcome.layoutAfter?.spotOf(update.step.targetBall.number), "the made ball is off the table")
    }

    @Test
    fun doneWithoutACueBallRecordsNoCueRest() {
        val update = startUpdate(planned(), made = true).editBalls { it.copy(balls = it.balls.filter { ball -> ball.number != 0 }) }
        val result = update.finish(profile, null, "shot-3", 1L)
        assertNull(result.record.outcome.actualCueRest)
        assertNull(result.cueRestComparison)
        assertEquals(true, result.record.made)
    }

    @Test
    fun rulesAfterAMadeEightBallShotAssignTheGroupAndAMissLeavesThemAlone() {
        val table = TableSpec.nineFootPool()
        val layout = TableLayout(
            table,
            listOf(
                Ball(0, Vec2(0.70, 0.60), table.ballRadiusMeters),
                Ball(3, Vec2(1.50, 0.30), table.ballRadiusMeters),
                Ball(11, Vec2(1.90, 0.95), table.ballRadiusMeters),
                Ball(8, Vec2(2.30, 0.60), table.ballRadiusMeters),
            ),
        )
        val open = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
        val state = planned(layout, open)
        val step = assertNotNull(state.focusStep)
        val expectedGroup = if (step.targetBall.isSolid) EightBallGroup.SOLIDS else EightBallGroup.STRIPES

        val made = startUpdate(state, made = true).finish(profile, null, "m", 1L)
        assertEquals(GameRulesState(GameType.EIGHT_BALL, expectedGroup), made.rulesAfter)
        assertEquals(made.rulesAfter, RollingRunoutPlanner.acceptAndAdvance(state).focusRules, "the planner's own rules")

        val missed = startUpdate(state, made = false, reason = MissReason.NOT_SURE).finish(profile, null, "x", 1L)
        assertEquals(open, missed.rulesAfter, "a miss assigns no group")
        assertEquals(EightBallGroup.OPEN, missed.rulesAfter.eightBallGroup)

        // Once a group is set a made ball does not change it, and other games never have one.
        val solids = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)
        val assigned = TableUpdateSession.start(step, layout, solids, made = true)
        assertEquals(solids, assigned.rulesAfter)
        val nine = planned()
        assertEquals(nine.focusRules, startUpdate(nine, made = true).rulesAfter)
    }

    @Test
    fun theCueBallComparisonReadsDistanceAndSideAlongThePlannedPath() {
        val state = planned()
        val update = startUpdate(state, made = true)
        val start = update.step.compensatedAim.geometricAim.cueBallPos
        val rest = update.plannedCueRest
        val length = start.distanceTo(rest)
        assertTrue(length > 0.05, "the sample shot sends the cue ball somewhere")
        val ux = (rest.x - start.x) / length
        val uy = (rest.y - start.y) / length

        fun compare(alongMeters: Double, acrossMeters: Double): Pair<Double, CueRestSide> {
            // A ball dragged to a spot may be refused by the table (overlap or edge), so compare the geometry directly.
            val spot = Vec2(rest.x + ux * alongMeters - uy * acrossMeters, rest.y + uy * alongMeters + ux * acrossMeters)
            val moved = update.copy(layout = update.layout.withBallPosition(0, spot))
            val comparison = assertNotNull(moved.cueRestComparison())
            return comparison.distanceMeters to comparison.side
        }

        assertEquals(CueRestSide.ON_PLAN, compare(0.01, 0.0).second)
        val past = compare(0.24, 0.02)
        assertEquals(CueRestSide.PAST, past.second)
        assertTrue(abs(past.first - kotlin.math.hypot(0.24, 0.02)) < 1e-9)
        assertEquals(CueRestSide.SHORT, compare(-0.20, 0.03).second)
        assertEquals(CueRestSide.SIDEWAYS, compare(0.03, 0.20).second)
        assertEquals(CueRestSide.SIDEWAYS, compare(0.03, -0.20).second)
    }

    @Test
    fun theSnackbarSaysShotRecordedAndProAddsTheCueBallFact() {
        val past = CueRestComparison(0.24, CueRestSide.PAST)
        assertEquals("Shot recorded", shotRecordedMessage(AppDisplayMode.SIMPLE, past))
        assertEquals("Shot recorded · cue ball 24 cm past the plan", shotRecordedMessage(AppDisplayMode.PRO, past))
        assertEquals(
            "Shot recorded · cue ball 31 cm short of the plan",
            shotRecordedMessage(AppDisplayMode.PRO, CueRestComparison(0.31, CueRestSide.SHORT)),
        )
        assertEquals("cue ball 9 cm off the plan", cueRestFact(CueRestComparison(0.09, CueRestSide.SIDEWAYS)))
        assertEquals("cue ball on the plan", cueRestFact(CueRestComparison(0.004, CueRestSide.ON_PLAN)))
        assertEquals("Shot recorded", shotRecordedMessage(AppDisplayMode.PRO, null))
    }

    @Test
    fun theTableAfterDoneBecomesTheNewStartOfThePlanWithTheAcceptedShotsCleared() {
        val state = planned()
        // The player had stepped on to the second shot before playing.
        val advanced = RollingRunoutPlanner.acceptAndAdvance(state)
        assertEquals(1, advanced.acceptedSteps.size, "the sample plan can be accepted once")
        val update = startUpdate(advanced, made = true)
        val result = update.finish(profile, null, "shot-4", 1L)

        val session = TableSession(layout = state.baseLayout, rules = state.baseRules)
            .afterPlayedShot(result.layoutAfter, result.rulesAfter)
        assertEquals(result.layoutAfter, session.layout)

        val restarted = assertNotNull(
            applyPlanCommand(
                advanced,
                PlanCommand.Restart(session.layout, session.rules, profile, horizon = 2, deepAnalysis = false),
            ),
        )
        assertTrue(restarted.acceptedSteps.isEmpty(), "the real table is the new start")
        assertEquals(session.layout, restarted.baseLayout)
        assertEquals(session.rules, restarted.baseRules)
        assertEquals(0, restarted.focusIndex)
    }

    @Test
    fun afterPlayedShotKeepsTheCalibrationProfileAndTheTable() {
        val state = planned()
        val session = TableSession(layout = state.baseLayout, rules = state.baseRules, activeProfileId = "saved-table")
        val result = startUpdate(state, made = true).finish(profile, "saved-table", "shot-5", 1L)

        val next = session.afterPlayedShot(result.layoutAfter, result.rulesAfter)
        assertEquals("saved-table", next.activeProfileId)
        assertEquals(session.table, next.table)
        assertEquals(-1, next.presetIndex)
        // A loaded layout, by contrast, replaces the table and ends the profile.
        assertNull(session.loadLayout(result.layoutAfter, result.rulesAfter).activeProfileId)
    }

    @Test
    fun editBallsOnTheWorkingTableCanPutTheTargetBallBack() {
        val state = planned()
        val step: PlannedShotStep = assertNotNull(state.focusStep)
        val update = startUpdate(state, made = true)
        assertNull(update.layout.ballByNumber(step.targetBall.number))

        val restored = update.editBalls { SampleLayouts.addMissingBall(it, step.targetBall.number) }
        assertNotNull(restored.layout.ballByNumber(step.targetBall.number))
        assertEquals(update.layoutBefore, restored.layoutBefore, "the table before the shot is never edited")
        assertEquals(update.layout.table, restored.layout.table)
    }
}
