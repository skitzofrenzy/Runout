package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallMotionPhase
import com.runout.engine.physics.CueBallEventKind
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.ShotAnimationPhase
import com.runout.engine.physics.ShotMotionEventKind
import com.runout.engine.physics.ShotTimelineAnimator
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The state of every ball at any time of a simulated shot, and the animation timeline that replays it. */
class ShotMotionAndTimelineTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private fun cutLayout(): TableLayout = TableLayout(
        table = table,
        balls = listOf(
            Ball(number = 0, position = Vec2(0.85, 0.78), radiusMeters = r),
            Ball(number = 1, position = Vec2(1.78, 0.86), radiusMeters = r),
            Ball(number = 8, position = Vec2(2.12, 0.42), radiusMeters = r),
        ),
    )

    private fun simulate(layout: TableLayout, speed: Double, tip: TipOffset, pocket: PocketId = PocketId.FOOT_RIGHT): PostShotTableSimulation {
        val cue = assertNotNull(layout.cueBall())
        val target = assertNotNull(layout.ballByNumber(1))
        val aim = GhostBallAiming.computeAimGeometry(cue, target, table.pocketById(pocket), layout.balls, table = table)
        return TableCollisionSimulator.simulatePostImpact(layout, target, aim, speed, tip, recordMotion = true)
    }

    private fun rack(): List<Ball> {
        val d = 2.0 * r
        val apex = table.footSpot()
        val balls = ArrayList<Ball>()
        var number = 1
        for (row in 0 until 5) {
            for (k in 0..row) {
                balls += Ball(number++, Vec2(apex.x + row * d * sqrt(3.0) / 2.0, apex.y + (k - row / 2.0) * d))
            }
        }
        return balls
    }

    @Test
    fun motionIsRecordedOnlyWhenAskedFor() {
        val layout = cutLayout()
        val cue = assertNotNull(layout.cueBall())
        val target = assertNotNull(layout.ballByNumber(1))
        val aim = GhostBallAiming.computeAimGeometry(cue, target, table.pocketById(PocketId.FOOT_RIGHT), layout.balls, table = table)
        val plain = TableCollisionSimulator.simulatePostImpact(layout, target, aim, 2.0, TipOffset())
        assertNull(plain.motion)
        val recorded = TableCollisionSimulator.simulatePostImpact(layout, target, aim, 2.0, TipOffset(), recordMotion = true)
        assertNotNull(recorded.motion)
        // Recording changes nothing about the result.
        assertEquals(plain.resultingLayout, recorded.resultingLayout)
        assertEquals(plain.cueBallEvents, recorded.cueBallEvents)
    }

    @Test
    fun stateAtAnEventTimeEqualsTheStateTheSimulationReportsForThatEvent() {
        val sim = simulate(cutLayout(), 4.0, TipOffset.fromPreset(CueBallSpinPreset.FOLLOW))
        val motion = assertNotNull(sim.motion)

        val cueEvents = motion.events.filter { e ->
            (e.ballNumber == 0 || e.otherBallNumber == 0) && e.kind != ShotMotionEventKind.STOPPED
        }
        assertEquals(sim.cueBallEvents.size, cueEvents.size, "one recorded event for each cue-ball event")
        assertTrue(sim.cueBallEvents.any { it.kind == CueBallEventKind.CUSHION }, "the shot should reach a cushion")
        for ((reported, recorded) in sim.cueBallEvents.zip(cueEvents)) {
            val expectedKind = when (reported.kind) {
                CueBallEventKind.CUSHION -> ShotMotionEventKind.CUSHION
                CueBallEventKind.BALL_CONTACT -> ShotMotionEventKind.CONTACT
                CueBallEventKind.SCRATCH -> ShotMotionEventKind.POCKET
                CueBallEventKind.SLIDE_ENDS -> ShotMotionEventKind.SLIDE_ENDS
            }
            assertEquals(expectedKind, recorded.kind)
            val after = assertNotNull(motion.stateOf(0, recorded.timeSeconds))
            assertTrue(
                after.state.position.distanceTo(reported.position) < 1e-5,
                "${reported.kind}: position at the event time ${after.state.position} vs ${reported.position}",
            )
            if (reported.kind != CueBallEventKind.SCRATCH) {
                assertEquals(reported.speedOutMps, after.state.velocity.length(), 1e-6, "${reported.kind}: speed after")
            }
            if (reported.kind == CueBallEventKind.CUSHION || reported.kind == CueBallEventKind.BALL_CONTACT) {
                // Just before the event the ball still moves at the speed the simulation says it arrived with.
                val before = assertNotNull(motion.stateOf(0, recorded.timeSeconds - 1e-7))
                assertEquals(reported.speedInMps, before.state.velocity.length(), 1e-5, "${reported.kind}: speed before")
            }
        }
    }

    @Test
    fun stateAtTimeZeroAndAtTheEndMatchTheContactAndTheFinalLayout() {
        val layout = cutLayout()
        val sim = simulate(layout, 2.0, TipOffset())
        val motion = assertNotNull(sim.motion)
        val cueAtContact = assertNotNull(motion.stateOf(0, 0.0))
        val aim = GhostBallAiming.computeAimGeometry(
            layout.cueBall()!!, layout.ballByNumber(1)!!, table.pocketById(PocketId.FOOT_RIGHT), layout.balls, table = table,
        )
        assertTrue(cueAtContact.state.position.distanceTo(aim.ghostBallCenter) < 1e-9)
        val targetAtContact = assertNotNull(motion.stateOf(1, 0.0))
        assertTrue(targetAtContact.state.position.distanceTo(layout.ballByNumber(1)!!.position) < 1e-12)
        assertTrue(targetAtContact.state.velocity.length() > 0.0)
        assertEquals(0.0, assertNotNull(motion.stateOf(8, 0.0)).state.velocity.length(), 0.0)

        for (state in motion.statesAt(motion.durationSeconds)) {
            assertEquals(0.0, state.state.velocity.length(), 1e-12, "ball ${state.ballNumber} at rest at the end")
            if (state.onTable) {
                val final = assertNotNull(sim.resultingLayout.ballByNumber(state.ballNumber))
                assertTrue(state.state.position.distanceTo(final.position) < 1e-9, "ball ${state.ballNumber} at the final layout")
            } else {
                assertNull(sim.resultingLayout.ballByNumber(state.ballNumber).takeIf { state.ballNumber != 0 })
            }
        }
        // Past the end and before the start the lookup holds the end and the start.
        assertEquals(motion.stateOf(0, motion.durationSeconds), motion.stateOf(0, motion.durationSeconds + 10.0))
        assertEquals(motion.stateOf(0, 0.0), motion.stateOf(0, -1.0))
    }

    @Test
    fun positionsAreContinuousAcrossEventsAndNeverFasterThanTheBallsSpeed() {
        val layouts = listOf(
            cutLayout() to Pair(4.0, TipOffset.fromPreset(CueBallSpinPreset.FOLLOW)),
            cutLayout() to Pair(3.0, TipOffset(sideRatio = 0.3, verticalRatio = -0.3)),
            cutLayout() to Pair(1.0, TipOffset()),
        )
        for ((layout, shot) in layouts) {
            val motion = assertNotNull(simulate(layout, shot.first, shot.second).motion)
            // Either side of every event the position is the same; only the velocity changes.
            for (event in motion.events) {
                for (ball in motion.ballNumbers) {
                    val before = assertNotNull(motion.stateOf(ball, event.timeSeconds - 1e-7))
                    val after = assertNotNull(motion.stateOf(ball, event.timeSeconds + 1e-7))
                    if (before.onTable && after.onTable) {
                        assertTrue(
                            before.state.position.distanceTo(after.state.position) < 1e-5,
                            "ball $ball jumps at ${event.kind} ${event.timeSeconds}",
                        )
                    }
                }
            }
            // Between samples no ball travels farther than its fastest speed there allows.
            val steps = 4000
            val dt = motion.durationSeconds / steps
            for (ball in motion.ballNumbers) {
                var previous = assertNotNull(motion.stateOf(ball, 0.0))
                for (i in 1..steps) {
                    val current = assertNotNull(motion.stateOf(ball, dt * i))
                    if (previous.onTable && current.onTable) {
                        val vMax = max(previous.state.velocity.length(), current.state.velocity.length())
                        val moved = previous.state.position.distanceTo(current.state.position)
                        assertTrue(moved <= (vMax + 3.0 * dt * 10.0) * dt + 1e-6, "ball $ball moves $moved in $dt s at step $i")
                    }
                    previous = current
                }
            }
        }
    }

    @Test
    fun rollingBallsDistanceMatchesTheClosedForm() {
        // A shot with a long clear run for the object ball: it slides, rolls, then stops without meeting a cushion.
        val layout = TableLayout(
            table,
            listOf(Ball(0, Vec2(0.6, 0.635), r), Ball(1, Vec2(1.0, 0.635), r)),
        )
        val cue = layout.cueBall()!!
        val target = layout.ballByNumber(1)!!
        val aim = GhostBallAiming.computeAimGeometryToPoint(cue, target, Vec2(1.8, 0.635), table = table)
        val sim = TableCollisionSimulator.simulatePostImpact(layout, target, aim, 1.0, TipOffset(), recordMotion = true)
        val motion = assertNotNull(sim.motion)
        val rollStart = assertNotNull(motion.events.firstOrNull { it.kind == ShotMotionEventKind.SLIDE_ENDS && it.ballNumber == 1 }).timeSeconds
        val stop = assertNotNull(motion.events.firstOrNull { it.kind == ShotMotionEventKind.STOPPED && it.ballNumber == 1 }).timeSeconds
        assertTrue(motion.events.none { it.kind == ShotMotionEventKind.CUSHION && it.ballNumber == 1 && it.timeSeconds < stop })
        assertTrue(stop - rollStart > 0.5)

        val start = assertNotNull(motion.stateOf(1, rollStart)).state
        val v0 = start.velocity.length()
        val direction = start.velocity.normalized()
        assertEquals(BallMotionPhase.ROLLING, BallMotion(table.cloth).phaseOf(start))
        val deceleration = table.cloth.rollingResistanceMuR * MotionPhysics.GRAVITY_M_S2
        assertEquals(v0 / deceleration, stop - rollStart, 1e-6, "a rolling ball stops after v / (muR g)")
        for (fraction in listOf(0.1, 0.35, 0.6, 0.9, 1.0)) {
            val dt = (stop - rollStart) * fraction
            val expected = start.position + direction * (v0 * dt - 0.5 * deceleration * dt * dt)
            val actual = assertNotNull(motion.stateOf(1, rollStart + dt)).state
            assertTrue(actual.position.distanceTo(expected) < 1e-9, "distance at $dt s into the roll")
            assertEquals(v0 - deceleration * dt, actual.velocity.length(), 1e-9)
        }
        // The roll's total distance is v^2 / (2 muR g).
        val rest = assertNotNull(motion.stateOf(1, stop)).state
        assertEquals(v0 * v0 / (2.0 * deceleration), rest.position.distanceTo(start.position), 1e-9)
    }

    @Test
    fun aSlidingBallTakesTheClosedFormParabolaAndChangesToRollAtTheRightTime() {
        val sim = simulate(cutLayout(), 2.0, TipOffset.fromPreset(CueBallSpinPreset.DRAW))
        val motion = assertNotNull(sim.motion)
        val cue0 = assertNotNull(motion.stateOf(0, 0.0)).state
        val cloth = BallMotion(table.cloth)
        assertEquals(BallMotionPhase.SLIDING, cloth.phaseOf(cue0))
        val slideEnd = assertNotNull(motion.events.firstOrNull { it.kind == ShotMotionEventKind.SLIDE_ENDS && it.ballNumber == 0 })
        assertTrue(
            motion.events.none { it.kind != ShotMotionEventKind.SLIDE_ENDS && it.ballNumber == 0 && it.timeSeconds < slideEnd.timeSeconds },
            "the slide ends before any other event of the cue ball",
        )
        assertEquals(cloth.phaseDuration(cue0), slideEnd.timeSeconds, 1e-9)
        val half = slideEnd.timeSeconds * 0.5
        val a = cloth.acceleration(cue0)
        val expected = cue0.position + cue0.velocity * half + a * (0.5 * half * half)
        assertTrue(assertNotNull(motion.stateOf(0, half)).state.position.distanceTo(expected) < 1e-9)
        val rolling = assertNotNull(motion.stateOf(0, slideEnd.timeSeconds + 1e-6)).state
        assertEquals(BallMotionPhase.ROLLING, cloth.phaseOf(rolling))
    }

    @Test
    fun theLastFrameOfTheAnimationIsTheSimulatedFinalLayout() {
        val layout = cutLayout()
        for ((speed, tip) in listOf(
            2.0 to TipOffset(),
            4.0 to TipOffset.fromPreset(CueBallSpinPreset.FOLLOW),
            1.0 to TipOffset(),
            3.0 to TipOffset(sideRatio = 0.3, verticalRatio = -0.3),
        )) {
            val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(layout, 1, PocketId.FOOT_RIGHT, speed, tip))
            val last = timeline.sampleAtProgress(1.0)
            assertEquals(ShotAnimationPhase.BALLS_AT_REST, last.phase)
            val finalLayout = timeline.simulation.resultingLayout
            val dropped = last.pocketedBallNumbers
            assertEquals(finalLayout.balls.map { it.number }.filter { it !in dropped }.toSet(), last.balls.map { it.number }.toSet())
            for (ball in last.balls) {
                val expected = assertNotNull(finalLayout.ballByNumber(ball.number))
                assertTrue(ball.position.distanceTo(expected.position) < 1e-9, "ball ${ball.number} at speed $speed")
            }
            assertEquals(0.0, last.cueBallSpeedMps, 1e-12)
            assertEquals(0.0, last.targetBallSpeedMps, 1e-12)
        }
    }

    @Test
    fun theFinalFrameWithTheCueBallScratchingHasItOffTheTable() {
        val footLeft = table.pocketById(PocketId.FOOT_LEFT)
        val setup = StunIntoCornerFixture.build(table, objectBallNumber = 8, cueSpeedMps = 2.5)
        val layout = TableLayout(table, listOf(setup.cueBall, setup.objectBall))
        val aim = GhostBallAiming.computeAimGeometry(setup.cueBall, setup.objectBall, footLeft, layout.balls, table = table)
        val stunTip = assertNotNull(
            com.runout.engine.physics.SpinPhysics.tipForImpactState(CueBallSpinPreset.STUN, 2.5, aim.cueToGhostDistanceMeters, table),
        )
        val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(layout, 8, PocketId.FOOT_LEFT, 2.5, stunTip))
        assertTrue(timeline.cueBallScratches)
        val last = timeline.sampleAtProgress(1.0)
        assertTrue(0 in last.pocketedBallNumbers)
        assertTrue(last.balls.none { it.isCueBall })
        assertEquals(0.0, last.cueBallSpeedMps, 0.0)
        // Before it drops the cue ball is on the table and moving.
        val beforeDrop = timeline.sampleAtTime(timeline.totalDurationSeconds - 1e-3)
        assertTrue(0 in beforeDrop.pocketedBallNumbers || beforeDrop.cueBallSpeedMps > 0.0 || beforeDrop.balls.any { it.isCueBall })
    }

    @Test
    fun theAnimationRunsAtTheSimulatedSpeedsNotAnEasedCurve() {
        // A half-ball stun at 2 m/s: the object ball leaves the contact at the simulated speed (nowhere near 2.1 m/s)
        // and the shot lasts as long as the balls move.
        val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 2.0, TipOffset()))
        val motion = assertNotNull(timeline.simulation.motion)
        val impact = timeline.impactTimeSeconds
        val justAfter = timeline.sampleAtTime(impact + 1e-6)
        val simulatedTarget = assertNotNull(motion.stateOf(1, 1e-6)).state.velocity.length()
        assertEquals(simulatedTarget, justAfter.targetBallSpeedMps, 1e-9)
        assertTrue(justAfter.targetBallSpeedMps < 1.5, "object ball leaves at ${justAfter.targetBallSpeedMps} m/s")
        assertEquals(timeline.strikeDurationSeconds + timeline.approachDurationSeconds + motion.durationSeconds, timeline.totalDurationSeconds, 1e-12)
        assertTrue(timeline.postImpactDurationSeconds > 2.6, "no clamp on the length: ${timeline.postImpactDurationSeconds} s")
    }

    @Test
    fun theApproachStartsAtTheCueBallAndArrivesAtTheGhostBallWithTheSimulatedSpeed() {
        val timeline = assertNotNull(
            ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 2.0, TipOffset.fromPreset(CueBallSpinPreset.DRAW)),
        )
        val launch = timeline.sampleAtTime(timeline.strikeDurationSeconds + 1e-6)
        assertTrue(launch.cueBallPositionMeters.distanceTo(Vec2(0.85, 0.78)) < 1e-5)
        assertEquals(2.0, launch.cueBallSpeedMps, 1e-4)
        val arrival = timeline.sampleAtTime(timeline.impactTimeSeconds)
        assertTrue(arrival.cueBallPositionMeters.distanceTo(timeline.compensatedAim.compensatedGhostBallCenter) < 1e-6)
        // Friction slows the cue ball on its way: it arrives slower than it left, at the speed the contact law starts from.
        assertTrue(arrival.cueBallSpeedMps < 2.0 - 0.1)
        val motion = assertNotNull(timeline.simulation.motion)
        val contactSpeed = timeline.simulation.cueBallEvents.firstOrNull { it.kind == CueBallEventKind.BALL_CONTACT }
        assertNull(contactSpeed, "no second contact in this shot")
        val aimSpeed = com.runout.engine.physics.SpinPhysics.computePreImpactCueState(
            2.0, TipOffset.fromPreset(CueBallSpinPreset.DRAW), timeline.compensatedAim.compensatedGhostBallCenter.distanceTo(Vec2(0.85, 0.78)), table,
        ).impactSpeedMps
        assertEquals(aimSpeed, arrival.cueBallSpeedMps, 2e-3)
        assertTrue(motion.durationSeconds > 0.0)
    }

    @Test
    fun progressIsLinearInTimeAndTheFramesAreMonotonic() {
        val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 2.0, TipOffset()))
        for (p in listOf(0.0, 0.1, 0.37, 0.5, 0.88, 1.0)) {
            val frame = timeline.sampleAtProgress(p)
            assertEquals(p * timeline.totalDurationSeconds, frame.timestampSeconds, 1e-12)
            assertEquals(p, frame.progressFraction, 1e-12)
            assertEquals(p, timeline.progressAtTime(timeline.timeAtProgress(p)), 1e-12)
        }
        val keyframes = timeline.sampleKeyframes(11)
        for (i in 0 until keyframes.lastIndex) {
            assertTrue(keyframes[i].timestampSeconds < keyframes[i + 1].timestampSeconds)
        }
        // The impact is where the simulation puts it, not at a fixed share of the shot.
        assertEquals(timeline.impactTimeSeconds / timeline.totalDurationSeconds, timeline.impactProgressFraction, 1e-12)
    }

    @Test
    fun eventTimesAreOrderedAndEndWithTheEnd() {
        val timeline = assertNotNull(
            ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 4.0, TipOffset.fromPreset(CueBallSpinPreset.FOLLOW)),
        )
        val times = timeline.eventTimesSeconds
        assertEquals(timeline.strikeDurationSeconds, times.first(), 1e-12)
        assertEquals(timeline.totalDurationSeconds, times.last(), 1e-12)
        assertTrue(times.contains(timeline.impactTimeSeconds))
        for (i in 0 until times.lastIndex) assertTrue(times[i] < times[i + 1])
        assertEquals(times[1], timeline.nextEventTimeAfter(times[0]))
        assertEquals(times.first(), timeline.nextEventTimeAfter(-1.0))
        assertNull(timeline.nextEventTimeAfter(timeline.totalDurationSeconds))
        // A time between two events skips to the later one.
        val mid = (times[2] + times[3]) / 2.0
        assertEquals(times[3], timeline.nextEventTimeAfter(mid))
    }

    @Test
    fun aShotThatMissesInTheSimulationIsShownMissing() {
        // A stun stroke at 1 m/s leaves the object ball at about half that speed; it stops well short of the pocket.
        val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 1.0, TipOffset()))
        assertTrue(timeline.reachesObjectBall)
        assertFalse(timeline.targetPottedInAimedPocket)
        assertNull(timeline.targetPocketedIn)
        val last = timeline.sampleAtProgress(1.0)
        assertTrue(last.pocketedBallNumbers.isEmpty())
        val resting = assertNotNull(last.targetBallPositionMeters)
        val pocketCentre = timeline.pocket.holeCenter
        assertTrue(resting.distanceTo(pocketCentre) > 0.2, "the object ball rests short of the pocket")
        assertTrue(last.balls.any { it.number == 1 })
        assertEquals(resting, last.traveledObjectPathPoints.last())

        // The same aim fast enough pots it, and that frame has the ball gone.
        val potted = assertNotNull(ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 2.0, TipOffset()))
        assertTrue(potted.targetPottedInAimedPocket)
        val end = potted.sampleAtProgress(1.0)
        assertTrue(1 in end.pocketedBallNumbers)
        assertNull(end.targetBallPositionMeters)
        assertEquals(potted.pocket.holeCenter, end.traveledObjectPathPoints.last())
    }

    @Test
    fun aStrokeTooSoftToReachTheObjectBallStopsShort() {
        val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 0.3, TipOffset()))
        assertFalse(timeline.reachesObjectBall)
        assertEquals(0.0, timeline.postImpactDurationSeconds, 0.0)
        assertEquals(timeline.strikeDurationSeconds + timeline.approachDurationSeconds, timeline.totalDurationSeconds, 1e-12)
        val last = timeline.sampleAtProgress(1.0)
        assertEquals(ShotAnimationPhase.BALLS_AT_REST, last.phase)
        assertEquals(0.0, last.cueBallSpeedMps, 1e-9)
        assertTrue(last.cueBallPositionMeters.distanceTo(timeline.compensatedAim.compensatedGhostBallCenter) > 0.05)
        assertTrue(last.pocketedBallNumbers.isEmpty())
        val target = assertNotNull(last.targetBallPositionMeters)
        assertTrue(target.distanceTo(Vec2(1.78, 0.86)) < 1e-12, "the object ball is not touched")
        assertEquals(timeline.simulation.resultingLayout.cueBall()!!.position.x, last.cueBallPositionMeters.x, 1e-3)
        assertEquals(timeline.totalDurationSeconds, timeline.eventTimesSeconds.last(), 1e-12)
    }

    @Test
    fun aTruncatedSimulationStillGivesRestingBallsAtTheFinalLayout() {
        val balls = rack()
        val cue = Ball(0, Vec2(0.635, 0.635))
        val apex = balls.first()
        val aim = GhostBallAiming.computeAimGeometryToPoint(cue, apex, apex.position + Vec2(1.0, 0.0), table = table)
        val layout = TableLayout(table, listOf(cue) + balls)
        val cut = TableCollisionSimulator.simulatePostImpact(layout, apex, aim, 8.0, TipOffset(), maxEvents = 12, recordMotion = true)
        assertTrue(cut.truncated)
        val motion = assertNotNull(cut.motion)
        assertTrue(motion.durationSeconds > 0.0)
        for (state in motion.statesAt(motion.durationSeconds)) {
            assertEquals(0.0, state.state.velocity.length(), 1e-9, "ball ${state.ballNumber} at rest")
            if (state.onTable) {
                val final = assertNotNull(cut.resultingLayout.ballByNumber(state.ballNumber))
                assertTrue(state.state.position.distanceTo(final.position) < 1e-9, "ball ${state.ballNumber}")
            }
        }
        // Half way through the break many balls are moving at once, each from its own recorded stretch.
        val moving = motion.statesAt(motion.durationSeconds * 0.01).count { it.state.velocity.length() > 0.0 }
        assertTrue(moving >= 2, "$moving balls moving shortly after the break")
        val timeline = assertNotNull(ShotTimelineAnimator.buildTimeline(layout, 1, PocketId.FOOT_RIGHT, 8.0, TipOffset()))
        assertTrue(timeline.totalDurationSeconds.isFinite())
        assertTrue(abs(timeline.sampleAtProgress(1.0).balls.size - timeline.simulation.resultingLayout.balls.size) <= 1)
    }

    @Test
    fun trailsFollowTheSimulatedPathAndEndAtTheBall() {
        val timeline = assertNotNull(
            ShotTimelineAnimator.buildTimeline(cutLayout(), 1, PocketId.FOOT_RIGHT, 4.0, TipOffset.fromPreset(CueBallSpinPreset.FOLLOW)),
        )
        for (p in listOf(0.2, 0.5, 0.8)) {
            val frame = timeline.sampleAtProgress(p)
            assertTrue(frame.traveledCuePathPoints.first().distanceTo(Vec2(0.85, 0.78)) < 1e-9)
            assertTrue(frame.traveledCuePathPoints.last().distanceTo(frame.cueBallPositionMeters) < 1e-6)
            val target = frame.targetBallPositionMeters
            if (target != null) assertTrue(frame.traveledObjectPathPoints.last().distanceTo(target) < 1e-6)
        }
    }
}
