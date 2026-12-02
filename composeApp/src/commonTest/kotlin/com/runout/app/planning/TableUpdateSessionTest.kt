package com.runout.app.planning

import com.runout.app.ui.AppDisplayMode
import com.runout.app.ui.SampleLayouts
import com.runout.app.ui.UnitSystem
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
import com.runout.engine.planner.ExecutionErrorModel
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.Stroke
import com.runout.engine.planner.StrokeSampler
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.UpdateSource
import com.runout.engine.rules.MissKind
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
        assertEquals("Shot recorded", shotRecordedMessage(AppDisplayMode.SIMPLE, past, units = UnitSystem.METRIC))
        assertEquals("Shot recorded · cue ball 24 cm past the plan", shotRecordedMessage(AppDisplayMode.PRO, past, units = UnitSystem.METRIC))
        assertEquals(
            "Shot recorded · cue ball 31 cm short of the plan",
            shotRecordedMessage(AppDisplayMode.PRO, CueRestComparison(0.31, CueRestSide.SHORT), units = UnitSystem.METRIC),
        )
        assertEquals("cue ball 9 cm off the plan", cueRestFact(CueRestComparison(0.09, CueRestSide.SIDEWAYS), units = UnitSystem.METRIC))
        assertEquals("cue ball on the plan", cueRestFact(CueRestComparison(0.004, CueRestSide.ON_PLAN), units = UnitSystem.METRIC))
        assertEquals("Shot recorded", shotRecordedMessage(AppDisplayMode.PRO, null, units = UnitSystem.METRIC))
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

    // ---- fouls --------------------------------------------------------------------------------------------------------

    private fun withoutTheCueBall(layout: TableLayout): TableLayout = layout.copy(balls = layout.balls.filter { it.number != 0 })

    /**
     * The step with its stroke set so soft that it strikes the target but nothing reaches a cushion, or `null` if no speed
     * does. Its execution-error evaluation is the one of the soft stroke, as an edit of the step would have it.
     */
    private fun softStep(state: RollingPlanState): PlannedShotStep? {
        val step = assertNotNull(state.focusStep)
        val pocket = state.focusLayout.table.pocketById(step.pocketId)
        return (1..40).map { 0.15 + it * 0.05 }.firstNotNullOfOrNull { speed ->
            val soft = step.copy(
                cueSpeedMps = speed,
                uncertainty = ExecutionErrorModel.evaluateShotUncertainty(
                    layout = state.focusLayout,
                    targetBall = step.targetBall,
                    pocket = pocket,
                    aim = step.compensatedAim.geometricAim,
                    cueSpeedMps = speed,
                    tip = step.recommendedTip,
                    playerProfile = profile,
                ),
            )
            val stroke = Stroke(soft.targetBall, soft.compensatedAim.geometricAim, soft.cueSpeedMps, soft.recommendedTip)
            val outcome = StrokeSampler.simulateExecuted(state.focusLayout, state.focusRules, stroke)
            soft.takeIf {
                outcome.firstContactBall != null && !outcome.cueBallScratched && !outcome.cushionAfterContact &&
                    outcome.potted.none { it.ballNumber == step.targetBall.number }
            }
        }
    }

    /** A missed update of [soft] whose table is the one the soft stroke leaves, as a player who moved every ball would enter it. */
    private fun softMiss(state: RollingPlanState, soft: PlannedShotStep): TableUpdateSession {
        val stroke = Stroke(soft.targetBall, soft.compensatedAim.geometricAim, soft.cueSpeedMps, soft.recommendedTip)
        val left = StrokeSampler.simulateExecuted(state.focusLayout, state.focusRules, stroke).resultingLayout
        return TableUpdateSession.start(soft, state.focusLayout, state.focusRules, made = false).copy(layout = left)
    }

    @Test
    fun aCueBallTakenOffTheTableIsPrefilledAsAScratchFromTheTable() {
        val update = startUpdate(planned(), made = true).editBalls { withoutTheCueBall(it) }

        assertEquals(FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE), update.foulEvidence())
    }

    @Test
    fun aCueBallAnsweredPottedInAPhotoIsPrefilledAsAScratch() {
        val state = planned()
        val update = startUpdate(state, made = false).withPhotoLayout(withoutTheCueBall(state.focusLayout))

        assertEquals(FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE), update.foulEvidence())
        assertEquals(UpdateSource.PHOTO, update.source)
    }

    @Test
    fun aBallAnsweredOffTheTableIsPrefilledAsABallOffTheTableAndTheLowestObjectBallIsNamed() {
        val state = planned()
        val balls = state.focusLayout.objectBalls().map { it.number }.sorted()
        val offTable = setOf(balls[1], balls[2])
        val seen = state.focusLayout.copy(balls = state.focusLayout.balls.filter { it.number !in offTable })

        val evidence = startUpdate(state, made = false).withPhotoLayout(seen, offTable).foulEvidence()

        assertEquals(FoulEvidence(FoulKind.BALL_OFF_TABLE, FoulMark.FROM_TABLE, balls[1]), evidence)
    }

    @Test
    fun aCueBallAnsweredOffTheTableIsABallOffTheTableNotAScratch() {
        val state = planned()

        val evidence = startUpdate(state, made = false)
            .withPhotoLayout(withoutTheCueBall(state.focusLayout), offTableBalls = setOf(0))
            .foulEvidence()

        assertEquals(FoulEvidence(FoulKind.BALL_OFF_TABLE, FoulMark.FROM_TABLE, ballNumber = 0), evidence)
    }

    @Test
    fun aScratchTakesPriorityOverABallOffTheTable() {
        val state = planned()
        val other = state.focusLayout.objectBalls().first().number
        val seen = state.focusLayout.copy(balls = state.focusLayout.balls.filter { it.number != 0 && it.number != other })

        val evidence = startUpdate(state, made = false).withPhotoLayout(seen, setOf(other)).foulEvidence()

        assertEquals(FoulKind.SCRATCH, evidence?.kind)
    }

    @Test
    fun aTableThatShowsNothingWrongPointsToNoFoul() {
        val state = planned()

        assertNull(startUpdate(state, made = true).foulEvidence())
        // Moving a ball is not evidence of anything: wrong ball first and other fouls are never guessed.
        val update = startUpdate(state, made = false)
        val cue = assertNotNull(update.layout.cueBall()).position
        assertNull(update.moveBall(0, Vec2(cue.x + 0.1, cue.y)).foulEvidence())
    }

    /**
     * The cue ball and the 1-ball 30 cm apart in the middle of the table, the 9 out of the way: a soft stroke that only
     * just reaches the 1 leaves every ball far closer to where it started than to any cushion.
     */
    private fun openMiddleTable(): TableLayout {
        val table = SampleLayouts.nineBallThreeBallRunoutStart().layout.table
        val radius = table.ballRadiusMeters
        val middle = Vec2(table.lengthMeters / 2.0, table.widthMeters / 2.0)
        return TableLayout(
            table = table,
            balls = listOf(
                Ball(0, Vec2(middle.x - 0.30, middle.y), radius),
                Ball(1, middle, radius),
                Ball(9, Vec2(middle.x + 0.60, middle.y + 0.25), radius),
            ),
        )
    }

    @Test
    fun aSoftMissWhereNoBallMovedFarEnoughToReachACushionIsSuggestedAsNoCushion() {
        val state = planned(openMiddleTable())
        val soft = assertNotNull(softStep(state), "the open table has a speed that strikes the ball and reaches no cushion")

        val evidence = softMiss(state, soft).foulEvidence()

        assertEquals(FoulEvidence(FoulKind.NO_CUSHION, FoulMark.SUGGESTED), evidence)
    }

    @Test
    fun noCushionIsNeverSuggestedAfterAMadeShot() {
        val state = planned(openMiddleTable())
        val soft = assertNotNull(softStep(state))

        assertNull(softMiss(state, soft).copy(made = true).foulEvidence())
    }

    @Test
    fun noCushionIsNotSuggestedWhenABallMovedFurtherThanItsNearestCushion() {
        val state = planned(openMiddleTable())
        val soft = assertNotNull(softStep(state))
        val update = softMiss(state, soft)
        // Put the cue ball by the head-left corner: from the middle of the table it cannot have got there without
        // travelling further than its distance to a cushion.
        val far = Vec2(0.10, 0.10)

        assertNull(update.copy(layout = update.layout.withBallPosition(0, far)).foulEvidence())
    }

    @Test
    fun noCushionIsNotSuggestedWhenThePlannedStrokeAsSetPotsTheBall() {
        val state = planned()
        val step = assertNotNull(state.focusStep)
        // The unedited plan pots the ball, so there is no planned miss to say that nothing reached a cushion.
        val update = TableUpdateSession.start(step, state.focusLayout, state.focusRules, made = false)
            .copy(layout = state.focusLayout)

        assertNull(update.foulEvidence())
    }

    @Test
    fun noCushionIsSuggestedExactlyWhenThePlansNominalMissReachesNoCushion() {
        val state = planned()
        val step = assertNotNull(state.focusStep)
        // A miss entered with every ball where it was, so nothing on the table rules a no-cushion foul out.
        fun evidenceFor(kind: MissKind?): FoulEvidence? {
            val judged = step.copy(uncertainty = step.uncertainty.copy(nominalMissKind = kind))
            return TableUpdateSession.start(judged, state.focusLayout, state.focusRules, made = false)
                .copy(layout = state.focusLayout)
                .foulEvidence()
        }

        assertEquals(FoulEvidence(FoulKind.NO_CUSHION, FoulMark.SUGGESTED), evidenceFor(MissKind.NO_CUSHION))
        assertNull(evidenceFor(MissKind.LEGAL), "a legal nominal miss suggests nothing")
        assertNull(evidenceFor(MissKind.SCRATCH), "a scratch is filled in from the table, not suggested from the plan")
        assertNull(evidenceFor(null), "a shot with no simulated miss suggests nothing")
    }

    @Test
    fun aConfirmedFoulIsStoredInTheRecordWhetherTheShotWasMadeOrMissed() {
        val state = planned()
        for (made in listOf(true, false)) {
            val result = startUpdate(state, made = made).withFoul(FoulKind.SCRATCH).finish(profile, null, "shot-f", 1L)
            assertEquals(FoulKind.SCRATCH, result.record.outcome.foul)
            assertEquals(made, result.record.made)
        }
        assertNull(startUpdate(state, made = true).finish(profile, null, "shot-l", 1L).record.outcome.foul)
    }

    @Test
    fun theFoulChosenOnThePlayedSheetStartsTheUpdate() {
        val state = planned()
        val update = TableUpdateSession.start(
            assertNotNull(state.focusStep), state.focusLayout, state.focusRules, made = false, foul = FoulKind.OTHER,
        )
        assertEquals(FoulKind.OTHER, update.foul)
        assertEquals(FoulKind.OTHER, update.finish(profile, null, "shot-o", 1L).record.outcome.foul)
    }

    @Test
    fun noCushionCannotBeRecordedForAMadeShot() {
        val state = planned()
        val made = startUpdate(state, made = true).withFoul(FoulKind.NO_CUSHION)
        assertNull(made.foul)
        assertNull(made.finish(profile, null, "shot-m", 1L).record.outcome.foul)
        assertEquals(FoulKind.NO_CUSHION, startUpdate(state, made = false).withFoul(FoulKind.NO_CUSHION).foul)
    }

    @Test
    fun aLegalShotHasNoAftermathAndAFoulHasOne() {
        val state = planned()
        assertNull(startUpdate(state, made = true).finish(profile, null, "shot-a", 1L).aftermath)
        val foul = startUpdate(state, made = false).withFoul(FoulKind.WRONG_BALL_FIRST).finish(profile, null, "shot-b", 1L)
        assertNotNull(foul.aftermath)
        assertEquals(foul.layoutAfter, foul.aftermath?.layout, "nothing is put back and the cue ball stays")
    }

    @Test
    fun aScratchOnAMadeShotLeavesNoCueBallAndABallInHandStartsOnTheHeadSpot() {
        val state = planned()
        val result = startUpdate(state, made = true).withFoul(FoulKind.SCRATCH).finish(profile, null, "shot-s", 1L)

        val aftermath = assertNotNull(result.aftermath)
        assertNull(aftermath.layout.cueBall(), "the cue ball went in")
        assertTrue(result.record.made == true, "the ball dropped, so it counts as made")
        val placement = BallInHandPlacement.start(aftermath.layout, aftermath.ballInHand)
        val head = state.focusLayout.table.headSpot()
        assertTrue(assertNotNull(placement.layout.cueBall()).position.distanceTo(head) < 0.2, "on or next to the head spot")
    }

    @Test
    fun aMadeNineWithAScratchIsPutBackOnTheFootSpotAndTheRackIsNotWon() {
        val table = TableSpec.nineFootPool()
        val layout = TableLayout(table, listOf(Ball(0, Vec2(0.7, 0.635)), Ball(9, Vec2(2.2, 0.45))))
        val state = planned(layout, GameRulesState(GameType.NINE_BALL))
        val result = startUpdate(state, made = true).withFoul(FoulKind.SCRATCH).finish(profile, null, "shot-n", 1L)

        val aftermath = assertNotNull(result.aftermath)

        assertTrue(aftermath.gameBallRespotted)
        assertEquals(table.footSpot(), aftermath.layout.ballByNumber(9)?.position)
        assertNull(aftermath.layout.cueBall())
        assertEquals(true, result.record.made)
    }

    @Test
    fun anEightBallFoulWithTheEightLosesTheRack() {
        val table = TableSpec.nineFootPool()
        val layout = TableLayout(table, listOf(Ball(0, Vec2(0.7, 0.635)), Ball(8, Vec2(2.2, 0.45))))
        val state = planned(layout, GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN))
        val result = startUpdate(state, made = true).withFoul(FoulKind.OTHER).finish(profile, null, "shot-e", 1L)

        val aftermath = assertNotNull(result.aftermath)

        assertTrue(aftermath.rackLost)
        assertFalse(aftermath.gameBallRespotted)
        assertNull(aftermath.layout.ballByNumber(8))
    }

    @Test
    fun theSnackbarAfterAFoulSaysBallInHandAndProNamesTheFoulWithoutTheCueBallDistance() {
        val past = CueRestComparison(0.24, CueRestSide.PAST)
        assertEquals(
            "Shot recorded · foul, ball in hand to your opponent",
            shotRecordedMessage(AppDisplayMode.SIMPLE, past, UnitSystem.METRIC, FoulKind.NO_CUSHION),
        )
        assertEquals(
            "Shot recorded · foul (no cushion), ball in hand to your opponent",
            shotRecordedMessage(AppDisplayMode.PRO, past, UnitSystem.METRIC, FoulKind.NO_CUSHION),
        )
        assertEquals(
            "Shot recorded · foul (ball off the table), ball in hand to your opponent",
            shotRecordedMessage(AppDisplayMode.PRO, null, UnitSystem.METRIC, FoulKind.BALL_OFF_TABLE),
        )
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

    @Test
    fun withImperialSetTheSnackbarFactIsInInches() {
        val past = CueRestComparison(0.24, CueRestSide.PAST)
        assertEquals("Shot recorded · cue ball 9.4 in past the plan", shotRecordedMessage(AppDisplayMode.PRO, past, units = UnitSystem.IMPERIAL))
        assertEquals(
            "Shot recorded · cue ball 12 in short of the plan",
            shotRecordedMessage(AppDisplayMode.PRO, CueRestComparison(0.31, CueRestSide.SHORT), units = UnitSystem.IMPERIAL),
        )
        assertEquals("cue ball 3.5 in off the plan", cueRestFact(CueRestComparison(0.09, CueRestSide.SIDEWAYS), units = UnitSystem.IMPERIAL))
        assertEquals("cue ball 0.4 in past the plan", cueRestFact(CueRestComparison(0.002, CueRestSide.PAST), units = UnitSystem.IMPERIAL))
        assertEquals("cue ball 1 cm past the plan", cueRestFact(CueRestComparison(0.002, CueRestSide.PAST), units = UnitSystem.METRIC))
    }
}
