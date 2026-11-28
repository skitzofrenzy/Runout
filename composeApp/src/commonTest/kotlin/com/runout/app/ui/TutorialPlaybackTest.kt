package com.runout.app.ui

import com.runout.app.tools.WalkthroughVisualStage
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.ShotAnimationTimeline
import com.runout.engine.physics.ShotTimelineAnimator
import com.runout.engine.physics.TipOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Playback speed, skipping to events, the moment each stage shows, and the outcome line of the tutorial player. */
class TutorialPlaybackTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private fun layout() = TableLayout(
        table,
        listOf(
            Ball(0, Vec2(0.85, 0.78), r),
            Ball(1, Vec2(1.78, 0.86), r),
        ),
    )

    private fun timeline(speed: Double = 2.0): ShotAnimationTimeline =
        assertNotNull(ShotTimelineAnimator.buildTimeline(layout(), 1, PocketId.FOOT_RIGHT, speed, TipOffset()))

    private fun stage(number: Int, progress: Double) =
        WalkthroughVisualStage(number, "Stage $number", "text", "badge", progress)

    @Test
    fun realTimeAdvancesAShotByTheTimeThatPassed() {
        // A shot of 5 s played at 1x takes 5 s of 60 frames a second.
        var progress = 0.0
        repeat(300) { progress = advanceProgress(progress, 1.0 / 60.0, PlaybackSpeed.REAL_TIME, 5.0) }
        assertEquals(1.0, progress, 1e-9)
        progress = 0.0
        repeat(150) { progress = advanceProgress(progress, 1.0 / 60.0, PlaybackSpeed.REAL_TIME, 5.0) }
        assertEquals(0.5, progress, 1e-9)
    }

    @Test
    fun doubleAndQuadrupleSpeedPlayTheSameMotionFaster() {
        val step = 0.05
        val real = advanceProgress(0.1, step, PlaybackSpeed.REAL_TIME, 4.0) - 0.1
        assertEquals(2.0 * real, advanceProgress(0.1, step, PlaybackSpeed.DOUBLE, 4.0) - 0.1, 1e-12)
        assertEquals(4.0 * real, advanceProgress(0.1, step, PlaybackSpeed.QUADRUPLE, 4.0) - 0.1, 1e-12)
        assertEquals(listOf(1.0, 2.0, 4.0), PlaybackSpeed.entries.map { it.factor })
        assertEquals(listOf("1×", "2×", "4×"), PlaybackSpeed.entries.map { it.label })
    }

    @Test
    fun progressStopsAtTheEndAndAStalledFrameDoesNotSkipAhead() {
        assertEquals(1.0, advanceProgress(0.99, 0.05, PlaybackSpeed.QUADRUPLE, 1.0), 0.0)
        assertEquals(0.0, advanceProgress(0.0, -1.0, PlaybackSpeed.REAL_TIME, 5.0), 0.0)
        // A frame that took two seconds moves the shot by no more than a tenth of a second.
        assertEquals(0.1 / 5.0, advanceProgress(0.0, 2.0, PlaybackSpeed.REAL_TIME, 5.0), 1e-12)
        assertEquals(1.0, advanceProgress(0.3, 0.01, PlaybackSpeed.REAL_TIME, 0.0), 0.0)
    }

    @Test
    fun scrubberProgressIsLinearInTime() {
        val timeline = timeline()
        for (p in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            assertEquals(p * timeline.totalDurationSeconds, timeline.sampleAtProgress(p).timestampSeconds, 1e-12)
        }
        // Playing for the length of the shot in real time reaches its end, at every speed in proportion.
        var progress = 0.0
        var elapsed = 0.0
        while (progress < 1.0) {
            progress = advanceProgress(progress, 1.0 / 60.0, PlaybackSpeed.DOUBLE, timeline.totalDurationSeconds)
            elapsed += 1.0 / 60.0
        }
        assertEquals(timeline.totalDurationSeconds / 2.0, elapsed, 1.0 / 60.0 + 1e-9)
    }

    @Test
    fun skipToTheNextEventLandsOnTheNextEventAndEndsAtTheEnd() {
        val timeline = timeline()
        var progress = 0.0
        val visited = ArrayList<Double>()
        repeat(timeline.eventTimesSeconds.size + 2) {
            val next = progressOfNextEvent(timeline, progress)
            assertTrue(next >= progress)
            visited += timeline.timeAtProgress(next)
            progress = next
        }
        val expected = timeline.eventTimesSeconds
        val landed = visited.take(expected.size)
        assertEquals(expected.size, landed.size)
        for ((a, b) in expected.zip(landed)) assertEquals(a, b, 1e-9)
        assertEquals(1.0, progress, 1e-12)
        assertEquals(1.0, progressOfNextEvent(timeline, 1.0), 0.0)
        // From the middle of a stretch with no event it goes to the next one, not the one before.
        val times = timeline.eventTimesSeconds
        val between = timeline.progressAtTime((times[1] + times[2]) / 2.0)
        assertEquals(timeline.progressAtTime(times[2]), progressOfNextEvent(timeline, between), 1e-12)
    }

    @Test
    fun stagesShowTheStrikeAndTheContactAsTheSimulationTimesThem() {
        val timeline = timeline()
        assertEquals(0.0, stageMomentSeconds(timeline, stage(1, 0.0)), 0.0)
        assertEquals(timeline.totalDurationSeconds, stageMomentSeconds(timeline, stage(4, 1.0)), 0.0)

        val strike = stageMomentSeconds(timeline, stage(2, 0.20))
        assertTrue(strike < timeline.strikeDurationSeconds)
        assertTrue(timeline.sampleAtTime(strike).cueStickVisible)

        val contact = stageMomentSeconds(timeline, stage(3, 0.45))
        assertTrue(contact > timeline.impactTimeSeconds && contact < timeline.impactTimeSeconds + 0.1)
        // The ball has just left the contact: the object ball moves and has not gone far.
        val frame = timeline.sampleAtTime(contact)
        assertTrue(frame.targetBallSpeedMps > 0.0)
        val moved = frame.targetBallPositionMeters!!.distanceTo(Vec2(1.78, 0.86))
        assertTrue(moved in 0.0..0.1, "object ball $moved m from its place")
    }

    @Test
    fun theOutcomeLineSaysWhatTheSimulationDoes() {
        val potted = timeline(2.0)
        assertEquals("Simulation: #1 drops in the Foot Right pocket", shotOutcomeLabel(potted))
        val missed = timeline(1.0)
        assertEquals("Simulation: #1 misses the pocket", shotOutcomeLabel(missed))
        val short = timeline(0.3)
        assertEquals("Simulation: the cue ball stops short of #1", shotOutcomeLabel(short))
    }
}
