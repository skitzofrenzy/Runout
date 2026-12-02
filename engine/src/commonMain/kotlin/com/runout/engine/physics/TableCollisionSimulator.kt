package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Path traced by an object ball that was struck and displaced during a cue-ball collision
 * or cluster scatter.
 *
 * [points] has a vertex at the start, at every contact with a ball or cushion, and at the end; between them a ball may
 * curve (a slide with spin), so [sampledPoints] is the path itself, sampled closely enough that every chord stays within
 * 1 mm of the curve. Draw [sampledPoints]; use [points] for the sequence of contacts.
 *
 * [ballContactIds] are the [com.runout.engine.model.Ball.id]s of the balls this ball touched during the simulation, in
 * order (the cue ball's contact that launched an object ball is not one of them): for the object ball of a pot, a kiss
 * that changed its line.
 */
data class DisplacedBallPath(
    val ballNumber: Int,
    val points: List<Vec2>,
    val pocketedIn: PocketId? = null,
    val sampledPoints: List<Vec2> = points,
    /** [com.runout.engine.model.Ball.id] of the ball; tells two balls of one number apart. */
    val ballId: Int = ballNumber,
    val ballContactIds: List<Int> = emptyList(),
)

/**
 * Kind of discrete event recorded along the post-impact cue-ball path.
 */
enum class CueBallEventKind {
    CUSHION,
    BALL_CONTACT,
    SCRATCH,

    /** The cue ball stops slipping on the cloth and starts to roll; its path stops curving here. */
    SLIDE_ENDS,
}

/**
 * Discrete post-impact cue-ball event (cushion rebound, secondary ball contact, end of a slide, or scratch)
 * with speed (m/s) and the spin before and after the event.
 *
 * - [sideSpinBefore] / [sideSpinAfter] are the cue ball's english just before and after the event, written as the
 *   side offset of the tip (fraction of the ball radius, negative left) that would give its spin about the vertical
 *   axis to a ball moving at its speed then ([BallState.sideSpinAsTipOffset]): it shrinks as the spin wears off and
 *   grows as the ball slows. A cushion changes it ([CushionContact]); so does a ball contact, a little.
 * - [verticalSpinBefore] / [verticalSpinAfter] are vertical spin factors along the direction of travel
 *   (`k`, see [BallState.spinFactorAlongTravel]) just before and after the event. A ball usually leaves a cushion
 *   sliding, so the value after a cushion is the real one, not natural roll.
 * - [cushionIndex] counts the cue ball's cushion contacts from 1; [otherBallNumber] is the ball struck.
 */
data class CueBallPathEvent(
    val kind: CueBallEventKind,
    val position: Vec2,
    val speedInMps: Double,
    val speedOutMps: Double,
    val sideSpinBefore: Double = 0.0,
    val sideSpinAfter: Double = 0.0,
    val otherBallNumber: Int? = null,
    val cushionIndex: Int = 0,
    val verticalSpinBefore: Double = 0.0,
    val verticalSpinAfter: Double = 0.0,
    /** [com.runout.engine.model.Ball.id] of the ball struck (see [otherBallNumber]). */
    val otherBallId: Int? = otherBallNumber,
)

/**
 * Full multi-ball result of simulating post-impact cue-ball motion against remaining object balls
 * and cushions, yielding the evolved [resultingLayout] and scattered [disturbedBalls] paths.
 *
 * [truncated] is true when the event budget ran out with balls still moving. The balls were then each run on to rest
 * against the cushions and pockets alone, without further contacts between balls, so [resultingLayout] holds rest
 * positions, but the later part of the shot is not the full simulation.
 *
 * [maxCushionImpactSpeedMps] is the fastest any ball (the cue ball, the object ball or any other ball that moves) met a
 * cushion in this simulation, measured as the full speed of the ball's centre (normal and tangential parts together)
 * just before the contact, `0` when no ball touched a cushion. A contact counts when it presses on the ball, as a bounce
 * does (see [CushionContact.MIN_APPROACH_SPEED_MPS]); a ball drifting along a rail does not. A jaw facing or a jaw tip
 * counts as a cushion. See [com.runout.engine.model.TableSpec.ballLeavesTable].
 */
data class PostShotTableSimulation(
    val cueBallTrajectory: CueBallTrajectory,
    val disturbedBalls: List<DisplacedBallPath>,
    val resultingLayout: TableLayout,
    val targetBallTrajectory: DisplacedBallPath? = null,
    val targetBallPotted: Boolean,
    val cueBallStoppedBeforeImpact: Boolean = false,
    val cueBallEvents: List<CueBallPathEvent> = emptyList(),
    val truncated: Boolean = false,
    val motion: ShotMotion? = null,
    val maxCushionImpactSpeedMps: Double = 0.0,
)

/** Kind of an event of a simulated shot, see [ShotMotionEvent]. */
enum class ShotMotionEventKind {
    /** Two balls meet; [ShotMotionEvent.otherBallNumber] is the second. */
    CONTACT,

    /** A ball strikes a cushion (or a jaw facing or jaw tip of a pocket, which acts as one). */
    CUSHION,

    /** A ball's centre passes a pocket's fall edge: it drops and leaves the table. */
    POCKET,

    /** A sliding ball stops slipping on the cloth and starts to roll. */
    SLIDE_ENDS,

    /** A ball comes to rest. */
    STOPPED,
}

/** One event of a simulated shot at [timeSeconds] after the cue ball met the object ball. */
data class ShotMotionEvent(
    val timeSeconds: Double,
    val kind: ShotMotionEventKind,
    val ballNumber: Int,
    val otherBallNumber: Int? = null,
    val ballId: Int = ballNumber,
    val otherBallId: Int? = otherBallNumber,
)

/**
 * One ball at an instant of a simulated shot ([ShotMotion.stateOf]). [state] is the ball's full motion state then;
 * a ball that has dropped into a pocket has [onTable] false, [pocketedIn] set and [state] at rest at the hole centre.
 */
data class BallStateAtTime(
    val ballNumber: Int,
    val radiusMeters: Double,
    val state: BallState,
    val onTable: Boolean = true,
    val pocketedIn: PocketId? = null,
    val ballId: Int = ballNumber,
)

/** A ball follows [state] under [BallMotion] from [startSeconds] until the next segment of its timeline starts. */
internal class MotionSegment(val startSeconds: Double, val state: BallState)

/** Everything recorded about one ball over a simulated shot. */
internal class BallMotionTimeline(
    val ballNumber: Int,
    val ballId: Int,
    val radiusMeters: Double,
    val segments: List<MotionSegment>,
    val pocketedAtSeconds: Double?,
    val pocketedIn: PocketId?,
    val pocketState: BallState?,
)

/**
 * The motion of every ball of a simulated shot, kept as it was simulated: for each ball a list of closed-form
 * stretches ([BallMotion]), each starting at an event with the state the event left the ball in. The state of any ball
 * at any time is then found by evaluating that ball's stretch at the time (a binary search and the closed form of
 * [BallMotion.advance], no stepping), so what an animation shows is exactly what the simulation computed: its speeds,
 * the change from slide to roll, the loss at a cushion, a miss.
 *
 * Time zero is the moment the cue ball meets the object ball. After [durationSeconds] every ball is at rest.
 * Recorded by [TableCollisionSimulator.simulatePostImpact] with `recordMotion = true`.
 */
class ShotMotion internal constructor(
    private val motion: BallMotion,
    private val timelines: List<BallMotionTimeline>,
    val durationSeconds: Double,
    val events: List<ShotMotionEvent>,
) {
    /** Numbers of the balls recorded: the cue ball, the object ball and every other ball that was on the table. */
    val ballNumbers: List<Int> get() = timelines.map { it.ballNumber }

    /** [com.runout.engine.model.Ball.id]s of the balls recorded, in the order of [ballNumbers]. */
    val ballIds: List<Int> get() = timelines.map { it.ballId }

    private fun timelineOf(ballId: Int): BallMotionTimeline? = timelines.firstOrNull { it.ballId == ballId }

    /**
     * State of the ball whose id is [ballId] at [timeSeconds] (before zero the state at zero, after [durationSeconds]
     * the state at the end), or `null` for a ball that was not simulated.
     */
    fun stateOf(ballId: Int, timeSeconds: Double): BallStateAtTime? {
        val timeline = timelineOf(ballId) ?: return null
        val ballNumber = timeline.ballNumber
        val time = timeSeconds.coerceIn(0.0, durationSeconds)
        val pocketedAt = timeline.pocketedAtSeconds
        val pocketState = timeline.pocketState
        if (pocketedAt != null && pocketState != null && time >= pocketedAt) {
            return BallStateAtTime(
                ballNumber, timeline.radiusMeters, pocketState, onTable = false, pocketedIn = timeline.pocketedIn,
                ballId = ballId,
            )
        }
        val segment = segmentAt(timeline, time) ?: return null
        val state = motion.advance(segment.state, time - segment.startSeconds)
        return BallStateAtTime(ballNumber, timeline.radiusMeters, state, ballId = ballId)
    }

    /** [stateOf] for every ball recorded. */
    fun statesAt(timeSeconds: Double): List<BallStateAtTime> = timelines.mapNotNull { stateOf(it.ballId, timeSeconds) }

    /**
     * Path of the ball whose id is [ballId] from time zero to [timeSeconds] (to its drop into a pocket if that comes first): the
     * position at each event and, while the ball slides on a curve, enough points between them that every chord stays
     * within [BallMotion.PATH_SAMPLE_TOLERANCE_METERS] of the curve; the last point is the position at [timeSeconds].
     */
    fun pathUntil(ballId: Int, timeSeconds: Double): List<Vec2> {
        val timeline = timelineOf(ballId) ?: return emptyList()
        val until = minOf(timeSeconds.coerceIn(0.0, durationSeconds), timeline.pocketedAtSeconds ?: Double.POSITIVE_INFINITY)
        val points = ArrayList<Vec2>()
        fun add(p: Vec2) {
            if (points.isEmpty() || points.last().distanceTo(p) > 1e-4) points += p
        }
        for ((index, segment) in timeline.segments.withIndex()) {
            if (segment.startSeconds > until) break
            val end = minOf(timeline.segments.getOrNull(index + 1)?.startSeconds ?: until, until)
            val span = end - segment.startSeconds
            add(segment.state.position)
            if (span <= 0.0) continue
            val slideEnd = motion.phaseDuration(segment.state)
            if (motion.phaseOf(segment.state) == BallMotionPhase.SLIDING) {
                val slideSpan = minOf(span, slideEnd)
                val pieces = motion.chordPieces(segment.state, slideSpan)
                for (k in 1 until pieces) add(motion.advance(segment.state, slideSpan * k / pieces).position)
                if (span > slideEnd) add(motion.advance(segment.state, slideEnd).position)
            }
            add(motion.advance(segment.state, span).position)
        }
        if (points.isEmpty()) timeline.segments.firstOrNull()?.let { add(it.state.position) }
        return points
    }

    private fun segmentAt(timeline: BallMotionTimeline, time: Double): MotionSegment? {
        val segments = timeline.segments
        var low = 0
        var high = segments.lastIndex
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (segments[mid].startSeconds <= time) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return if (found >= 0) segments[found] else segments.firstOrNull()
    }
}

/**
 * Event-based simulation of every ball on the table after the cue ball meets the object ball.
 *
 * Each ball carries a [BallState] (velocity and spin) and moves in closed form ([BallMotion]): a slide along a
 * parabola until the slip is gone, then a straight roll to rest. The simulation jumps from event to event: the end
 * of a slide, a ball coming to rest, a cushion or a jaw facing (the root of a quadratic), a jaw tip, a fall edge or two
 * balls touching ([BallMotion.contactTime]). Ball-ball contacts use [BallBallContact] with both balls' real velocities,
 * spins and masses ([Ball.massKg]) and the table's ball-ball friction and restitution ([TableSpec.ballContact]), and
 * leave both sliding with their spin; cushions use [CushionContact].
 *
 * **Pockets.** Balls move on the [PlayingSurface]: the cushion-nose rectangle and every pocket's mouth up to its fall
 * edge. A cushion line counts only where the nose is not cut away by a mouth. Past the mouth line a ball rolls on the
 * shelf, meets the jaw facings and the jaw tips as walls ([PocketGeometry.facing]; [CushionContact] with the table's
 * cushion friction and [PocketGeometry.FACING_RESTITUTION_RATIO] of its restitution), and can come to rest there, on
 * the table. It drops when its centre passes the fall edge ([PocketGeometry.isPastFallEdge]), whatever its speed, even
 * if it would still touch a facing. Facings and fall edges are only searched for a ball whose path over its current
 * phase comes near the pocket.
 *
 * **Balls on a cushion line.** A ball whose centre is on a cushion line (within
 * [BallMotion.BOUND_CONTACT_TOLERANCE_METERS]), such as a ball frozen to a cushion, strikes the cushion at once when
 * it moves into it, or drops if that point of the cushion line lies in a pocket mouth. Every cushion contact leaves the
 * ball with no velocity into the cushion, so such a contact happens once. A ball resting on a cushion line whose slide
 * pushes it into the cushion is resolved at once by [CushionContact.pressedAgainst] and then slides along the
 * cushion. When a ball touches two cushion lines at once the two contacts are applied one after the other.
 *
 * **Event budget.** Each slide end, stop, cushion, contact and pocket drop is one event; the default budget grows with
 * the number of balls ([defaultMaxEvents]). If it runs out with balls still moving, each ball is run on to rest
 * against the cushions and pockets alone, and the result is marked truncated.
 */
object TableCollisionSimulator {
    private const val MIN_DISPLACEMENT_RECORD_METERS: Double = 0.002
    private const val PATH_POINT_DEDUP_METERS: Double = 1e-4

    /** Gap left between two balls after a contact so the pair is not found touching again at once, metres. */
    private const val CONTACT_SEPARATION_METERS: Double = 1e-6

    /**
     * Events allowed per moving ball, once the budget has run out, to run each ball on to rest against the cushions
     * and pockets alone.
     */
    private const val FINISH_EVENTS_PER_BALL: Int = 48

    private class SimBall(
        val number: Int,
        val radius: Double,
        val initialPos: Vec2,
        var state: BallState,
        val massKg: Double = Ball.DEFAULT_POOL_BALL_MASS_KG,
        var active: Boolean = true,
        var pocketedIn: PocketId? = null,
        var railBounces: Int = 0,
        var ballCollisions: Int = 0,
        val id: Int = number,
    ) {
        val samples: MutableList<Vec2> = mutableListOf(initialPos)
        val vertices: MutableList<Vec2> = mutableListOf(initialPos)
        val contactIds: MutableList<Int> = mutableListOf()
    }

    /**
     * Records the motion of a simulation: after every event the balls whose motion changed start a new stretch of their
     * timeline with the state the event left them in. Balls that did not move are not recorded again.
     */
    private class MotionRecorder(private val balls: List<SimBall>) {
        private val segments = List(balls.size) { ArrayList<MotionSegment>() }
        private val pocketedAt = arrayOfNulls<Double>(balls.size)
        private val pocketState = arrayOfNulls<BallState>(balls.size)
        val events = ArrayList<ShotMotionEvent>()

        fun event(time: Double, kind: ShotMotionEventKind, ball: SimBall, other: SimBall? = null) {
            events += ShotMotionEvent(time, kind, ball.number, other?.number, ball.id, other?.id)
        }

        fun snapshot(time: Double) {
            for (index in balls.indices) {
                val ball = balls[index]
                if (!ball.active) {
                    if (pocketedAt[index] == null) {
                        pocketedAt[index] = time
                        pocketState[index] = ball.state
                    }
                    continue
                }
                val last = segments[index].lastOrNull()?.state
                val state = ball.state
                if (last == null || state.position != last.position || state.velocity != last.velocity ||
                    state.spinVelocity != last.spinVelocity
                ) {
                    segments[index] += MotionSegment(time, state)
                }
            }
        }

        /** Ends the recording at [time]: a ball still on the table is held where the simulation left it. */
        fun finish(time: Double, motion: BallMotion): ShotMotion {
            for (index in balls.indices) {
                val ball = balls[index]
                if (!ball.active) continue
                val last = segments[index].lastOrNull()
                val atRest = last != null && last.state.velocity == Vec2.ZERO && last.state.position.distanceTo(ball.state.position) < 1e-12
                if (!atRest) segments[index] += MotionSegment(time, BallState(ball.state.position))
            }
            val timelines = balls.indices.map { index ->
                BallMotionTimeline(
                    ballNumber = balls[index].number,
                    ballId = balls[index].id,
                    radiusMeters = balls[index].radius,
                    segments = segments[index],
                    pocketedAtSeconds = pocketedAt[index],
                    pocketedIn = balls[index].pocketedIn,
                    pocketState = pocketState[index],
                )
            }
            return ShotMotion(motion, timelines, time, events.sortedBy { it.timeSeconds })
        }
    }

    /** What the event loop reports besides the balls' own states. */
    private class RunOutcome(
        val cueScratchPocket: PocketId?,
        val truncated: Boolean,
        val endSeconds: Double,
        val maxCushionImpactSpeedMps: Double,
    )

    private sealed interface SimEvent {
        val time: Double

        data class PhaseEnd(override val time: Double) : SimEvent

        /**
         * The ball meets the cushion line on the side given by [inwardX] (`+1` the head cushion `x = R`, `-1` the foot
         * cushion, `0` neither) and [inwardY] (`+1` the left cushion `y = R`, `-1` the right one, `0` neither): the
         * sign is that of the cushion's inward normal. [pressed] marks a ball at rest against the cushion that its
         * slide pushes into it ([CushionContact.pressedAgainst]) rather than one moving into it.
         */
        data class RailHit(
            override val time: Double,
            val ballIndex: Int,
            val inwardX: Int,
            val inwardY: Int,
            val pressed: Boolean = false,
        ) : SimEvent

        /**
         * The ball meets a jaw facing or a jaw tip of a pocket, whose unit normal at the contact, pointing into the mouth,
         * is [normal]. [pressed] marks a ball at rest against a facing that its slide pushes into it.
         */
        data class WallHit(
            override val time: Double,
            val ballIndex: Int,
            val normal: Vec2,
            val pressed: Boolean = false,
        ) : SimEvent

        /** The ball's centre reaches [pocket]'s fall edge: it drops. */
        data class PocketDrop(
            override val time: Double,
            val ballIndex: Int,
            val pocket: PocketSpec,
        ) : SimEvent

        data class BallCollision(
            override val time: Double,
            val indexA: Int,
            val indexB: Int,
        ) : SimEvent
    }

    /**
     * Simulates the table after the cue ball, struck at [cueSpeedMps] with [tip] along [aim], meets [targetBall]:
     * the contact ([SpinPhysics.computePostImpactCueState]) launches the object ball along
     * [AimGeometry.objectBallDirection] and sends the cue ball off from [AimGeometry.ghostBallCenter] with its speed and
     * spin, and every ball left on [layout] then moves, collides and comes to rest. An object ball whose centre already
     * lies past a fall edge ([PocketGeometry.containsRestingBall]) drops at the start, as the cue ball does; one resting
     * on a pocket's shelf stays on the table.
     *
     * With [recordMotion] the result carries [PostShotTableSimulation.motion], the state of every ball at any time
     * (recorded as the simulation runs; a shot whose cue ball stops short of the object ball has none). It costs a list
     * entry per ball per event, so planners leave it off.
     */
    fun simulatePostImpact(
        layout: TableLayout,
        targetBall: Ball,
        aim: GhostBallAim,
        cueSpeedMps: Double,
        tip: TipOffset,
        maxEvents: Int = defaultMaxEvents(layout.balls.size),
        recordMotion: Boolean = false,
    ): PostShotTableSimulation {
        val table = layout.table
        val surface = table.playingSurface
        val preset = tip.toSpinPreset()
        val cueRadius = layout.cueBall()?.radiusMeters ?: table.ballRadiusMeters
        val preImpact = SpinPhysics.computePreImpactCueState(
            cueSpeedMps = cueSpeedMps,
            tip = tip,
            cueToGhostDistanceMeters = aim.cueToGhostDistanceMeters,
            table = table,
        )
        if (preImpact.state == SpinPhysics.ImpactSpinState.STOPPED_SHORT) {
            val cueStop = surface.constrain(aim.cueBallPos + aim.aimDirection * preImpact.travelledDistanceMeters, cueRadius)
            val scratchAtStop = surface.pocketAt(cueStop)?.id
            val cueTrajectory = CueBallTrajectory(
                spin = preset,
                points = listOf(aim.cueBallPos, cueStop),
                initialDeflectionAngleRad = 0.0,
                hitsScratchPocket = scratchAtStop,
            )
            val evolvedBalls = layout.balls.map { ball ->
                if (ball.isCueBall) ball.copy(position = cueStop) else ball
            }
            return PostShotTableSimulation(
                cueBallTrajectory = cueTrajectory,
                disturbedBalls = emptyList(),
                resultingLayout = TableLayout(table = table, balls = evolvedBalls),
                targetBallTrajectory = DisplacedBallPath(
                    ballNumber = targetBall.number,
                    points = listOf(targetBall.position),
                    pocketedIn = null,
                    ballId = targetBall.id,
                ),
                targetBallPotted = false,
                cueBallStoppedBeforeImpact = true,
            )
        }

        val cueMassKg = layout.cueBall()?.massKg ?: Ball.DEFAULT_POOL_BALL_MASS_KG
        val post = SpinPhysics.computePostImpactCueState(
            aim, cueSpeedMps, tip, table, cueBallMassKg = cueMassKg, objectBallMassKg = targetBall.massKg,
        )

        val remaining = layout.balls.filter { !it.isCueBall && it.id != targetBall.id }
        val startCuePos = surface.constrain(aim.ghostBallCenter, cueRadius)
        val simBalls = ArrayList<SimBall>(remaining.size + 2)
        simBalls += SimBall(
            number = 0,
            radius = cueRadius,
            initialPos = startCuePos,
            state = post.cue.copy(position = startCuePos),
            massKg = cueMassKg,
            id = layout.cueBall()?.id ?: 0,
        )
        simBalls += SimBall(
            number = targetBall.number,
            radius = targetBall.radiusMeters,
            initialPos = targetBall.position,
            state = post.objectBall.copy(position = targetBall.position),
            massKg = targetBall.massKg,
            id = targetBall.id,
        )
        for (ball in remaining) {
            simBalls += SimBall(
                number = ball.number,
                radius = ball.radiusMeters,
                initialPos = ball.position,
                state = BallState(ball.position),
                massKg = ball.massKg,
                id = ball.id,
            )
        }
        for (index in 1 until simBalls.size) dropIfInPocket(simBalls[index], surface)

        val cueEvents = ArrayList<CueBallPathEvent>()
        var cueScratchPocket: PocketId? = surface.pocketAt(startCuePos)?.id
        var truncated = false
        val recorder = if (recordMotion) MotionRecorder(simBalls) else null
        var endSeconds = 0.0
        var maxCushionImpactSpeed = 0.0
        if (cueScratchPocket == null) {
            val outcome = run(
                table = table,
                simBalls = simBalls,
                maxCueCushions = Int.MAX_VALUE,
                maxEvents = maxEvents,
                cueEvents = cueEvents,
                recorder = recorder,
            )
            cueScratchPocket = outcome.cueScratchPocket
            truncated = outcome.truncated
            endSeconds = outcome.endSeconds
            maxCushionImpactSpeed = outcome.maxCushionImpactSpeedMps
        }

        val surviving = simBalls.filter { it.number == 0 || it.active }
        separateRestingBalls(surviving, surface)
        recorder?.snapshot(endSeconds)

        val cueSim = simBalls[0]
        val targetSim = simBalls[1]
        val cueTrajectory = CueBallTrajectory(
            spin = preset,
            points = cueSim.vertices.toList(),
            initialDeflectionAngleRad = post.initialDeflectionAngleRad,
            hitsScratchPocket = cueScratchPocket,
            sampledPoints = cueSim.samples.toList(),
            rollingDeflectionAngleRad = post.rollingDeflectionAngleRad,
            cushionContacts = cueSim.railBounces,
            ballContacts = cueSim.ballCollisions,
            truncated = truncated,
        )
        val targetTrajectory = DisplacedBallPath(
            ballNumber = targetSim.number,
            points = targetSim.vertices.toList(),
            pocketedIn = targetSim.pocketedIn,
            sampledPoints = targetSim.samples.toList(),
            ballId = targetSim.id,
            ballContactIds = targetSim.contactIds.toList(),
        )

        val disturbed = simBalls.drop(2).mapNotNull { sb ->
            val displaced = sb.state.position.distanceTo(sb.initialPos) > MIN_DISPLACEMENT_RECORD_METERS
            if (!displaced && sb.pocketedIn == null) {
                null
            } else {
                DisplacedBallPath(
                    ballNumber = sb.number,
                    points = sb.vertices.toList(),
                    pocketedIn = sb.pocketedIn,
                    sampledPoints = sb.samples.toList(),
                    ballId = sb.id,
                    ballContactIds = sb.contactIds.toList(),
                )
            }
        }

        val evolvedBalls = surviving.map { sb ->
            val layoutPos = if (sb.number == 0 && !sb.active) {
                surface.clampToInsetRectangle(sb.state.position, sb.radius)
            } else {
                sb.state.position
            }
            Ball(
                number = sb.number,
                position = layoutPos,
                radiusMeters = sb.radius,
                massKg = sb.massKg,
                id = sb.id,
            )
        }

        return PostShotTableSimulation(
            cueBallTrajectory = cueTrajectory,
            disturbedBalls = disturbed,
            resultingLayout = TableLayout(table = table, balls = evolvedBalls),
            targetBallTrajectory = targetTrajectory,
            targetBallPotted = targetSim.pocketedIn != null,
            cueBallStoppedBeforeImpact = false,
            cueBallEvents = cueEvents.toList(),
            truncated = truncated,
            motion = recorder?.finish(endSeconds, BallMotion(table.cloth)),
            maxCushionImpactSpeedMps = maxCushionImpactSpeed,
        )
    }

    /**
     * Path of the cue ball alone from the moment it leaves the object ball in [cueState] (at the ghost-ball centre),
     * among [obstacleBalls] that it may strike and move, until it comes to rest, drops into a pocket, or reaches
     * a cushion after [maxCushions] cushion contacts (it is then stopped there).
     */
    internal fun traceCueBall(
        table: TableSpec,
        cueState: BallState,
        cueRadius: Double,
        spin: CueBallSpinPreset,
        initialDeflectionAngleRad: Double,
        rollingDeflectionAngleRad: Double,
        obstacleBalls: List<Ball> = emptyList(),
        maxCushions: Int = Int.MAX_VALUE,
        maxEvents: Int = defaultMaxEvents(obstacleBalls.size + 1),
        cueMassKg: Double = Ball.DEFAULT_POOL_BALL_MASS_KG,
    ): CueBallTrajectory = traceCueBallMeasured(
        table, cueState, cueRadius, spin, initialDeflectionAngleRad, rollingDeflectionAngleRad,
        obstacleBalls, maxCushions, maxEvents, cueMassKg,
    ).trajectory

    /** A cue-ball trace and the fastest any ball in it met a cushion ([PostShotTableSimulation.maxCushionImpactSpeedMps]). */
    internal class MeasuredCueTrace(val trajectory: CueBallTrajectory, val maxCushionImpactSpeedMps: Double)

    /** [traceCueBall], with the fastest cushion contact of the cue ball and of the [obstacleBalls] it sets moving. */
    internal fun traceCueBallMeasured(
        table: TableSpec,
        cueState: BallState,
        cueRadius: Double,
        spin: CueBallSpinPreset,
        initialDeflectionAngleRad: Double,
        rollingDeflectionAngleRad: Double,
        obstacleBalls: List<Ball> = emptyList(),
        maxCushions: Int = Int.MAX_VALUE,
        maxEvents: Int = defaultMaxEvents(obstacleBalls.size + 1),
        cueMassKg: Double = Ball.DEFAULT_POOL_BALL_MASS_KG,
    ): MeasuredCueTrace {
        val start = cueState.position
        val cue = SimBall(0, cueRadius, start, cueState, cueMassKg)
        val balls = ArrayList<SimBall>(obstacleBalls.size + 1)
        balls += cue
        for (ball in obstacleBalls) {
            val obstacle = SimBall(ball.number, ball.radiusMeters, ball.position, BallState(ball.position), ball.massKg, id = ball.id)
            dropIfInPocket(obstacle, table.playingSurface)
            balls += obstacle
        }
        var scratch = table.playingSurface.pocketAt(start)?.id
        var truncated = false
        var maxCushionImpactSpeed = 0.0
        if (scratch == null) {
            val outcome = run(
                table = table,
                simBalls = balls,
                maxCueCushions = maxCushions.coerceAtLeast(0),
                maxEvents = maxEvents,
                cueEvents = ArrayList(),
            )
            scratch = outcome.cueScratchPocket
            truncated = outcome.truncated
            maxCushionImpactSpeed = outcome.maxCushionImpactSpeedMps
        }
        if (cue.active) closePath(cue, cue.state.position)
        val trajectory = CueBallTrajectory(
            spin = spin,
            points = cue.vertices.toList(),
            initialDeflectionAngleRad = initialDeflectionAngleRad,
            hitsScratchPocket = scratch,
            sampledPoints = cue.samples.toList(),
            rollingDeflectionAngleRad = rollingDeflectionAngleRad,
            cushionContacts = cue.railBounces,
            ballContacts = cue.ballCollisions,
            truncated = truncated,
        )
        return MeasuredCueTrace(trajectory, maxCushionImpactSpeed)
    }

    /** How a single ball that has met a pocket's jaws ends up ([traceIntoPocket]). */
    internal enum class JawOutcome {
        /** Its centre passed that pocket's fall edge. */
        DROPS,

        /** It came to rest without dropping: on the pocket's shelf, a ball left hanging in the jaws. */
        STOPS,

        /** It came back out of the jaws for good, dropped into another pocket, or was still moving after the events allowed. */
        MISSES,
    }

    /** Events [traceIntoPocket] follows before it calls a ball that is still moving a miss. */
    internal const val MAX_JAW_EVENTS: Int = 24

    /**
     * Follows a single ball of [radius] leaving [state] on [table], with no other ball on the table, exactly as the
     * event loop of a full simulation would (the same phases, jaw facings, jaw tips, fall edges and cushion contacts),
     * until it drops or comes to rest, and says whether it drops into [pocket]. Meant for a ball that has just met one of
     * that pocket's jaws or the cushion beside them. A ball still moving after [maxEvents] events is a miss, and so is a
     * ball whose centre is more than a radius in front of [pocket]'s mouth line (clear of the jaw tips) and which moves
     * away from the pocket both now and once its slide is over: its velocity turns linearly from the one to the other
     * while it slides and stays put while it rolls, so only a cushion far from the pocket could send it back.
     */
    internal fun traceIntoPocket(
        table: TableSpec,
        state: BallState,
        radius: Double,
        pocket: PocketId,
        maxEvents: Int = MAX_JAW_EVENTS,
        motion: BallMotion = BallMotion(table.cloth),
    ): JawOutcome {
        val surface = table.playingSurface
        val facingCloth = PocketGeometry.facingContactCloth(table.cloth)
        surface.pocketAt(state.position)?.let { return if (it.id == pocket) JawOutcome.DROPS else JawOutcome.MISSES }
        val target = surface.mouths.firstOrNull { it.pocket.id == pocket }?.pocket
        var current = state
        repeat(maxEvents) {
            val phase = motion.phaseOf(current)
            if (phase == BallMotionPhase.STATIONARY) return JawOutcome.STOPS
            if (target != null) {
                val axis = target.axisIntoPocket
                val inFront = (current.position - target.mouthCenter).dot(axis) < -radius
                val leaving = current.velocity.dot(axis) < 0.0 &&
                    (phase == BallMotionPhase.ROLLING || (current.velocity * 5.0 + current.spinVelocity * 2.0).dot(axis) < 0.0)
                if (inFront && leaving) return JawOutcome.MISSES
            }
            val tPhase = motion.phaseDuration(current)
            val a = motion.acceleration(current)
            val rail = earliestRailHit(motion, current, a, tPhase, table, surface, radius)
            val mouth = earliestMouthEvent(motion, current, a, tPhase, rail?.time ?: tPhase, surface, radius, 0)
            val event: SimEvent = when {
                mouth != null && (rail == null || mouth.time <= rail.time) -> mouth
                rail != null -> rail
                else -> SimEvent.PhaseEnd(tPhase)
            }
            val dt = event.time
            val after = if (dt >= tPhase - 1e-12) motion.endOfPhase(current) else motion.stateAt(current, dt)
            current = after.copy(position = surface.constrain(after.position, radius))
            when (event) {
                is SimEvent.PocketDrop -> return if (event.pocket.id == pocket) JawOutcome.DROPS else JawOutcome.MISSES
                is SimEvent.WallHit -> current = if (event.pressed) {
                    CushionContact.pressedAgainst(current, event.normal)
                } else {
                    CushionContact.rebound(current, event.normal, facingCloth)
                }
                is SimEvent.RailHit -> {
                    if (event.inwardX != 0) current = cushionContact(current, Vec2(event.inwardX.toDouble(), 0.0), event.pressed, table)
                    if (event.inwardY != 0) current = cushionContact(current, Vec2(0.0, event.inwardY.toDouble()), event.pressed, table)
                }
                else -> Unit
            }
        }
        return JawOutcome.MISSES
    }

    /** [state] after it meets the cushion with inward normal [normal]: pressed against it, or rebounding off it. */
    private fun cushionContact(state: BallState, normal: Vec2, pressed: Boolean, table: TableSpec): BallState =
        if (pressed) CushionContact.pressedAgainst(state, normal) else CushionContact.rebound(state, normal, table.cloth)

    /** Events allowed for a shot with no balls; [defaultMaxEvents] adds [MAX_EVENTS_PER_BALL] per ball. */
    const val DEFAULT_MAX_EVENTS: Int = 64

    /** Events the default budget allows per ball on the table. */
    const val MAX_EVENTS_PER_BALL: Int = 16

    /**
     * Default event budget for a shot with [ballCount] balls on the table, cue ball included:
     * [DEFAULT_MAX_EVENTS] plus [MAX_EVENTS_PER_BALL] per ball.
     */
    fun defaultMaxEvents(ballCount: Int): Int = DEFAULT_MAX_EVENTS + MAX_EVENTS_PER_BALL * ballCount.coerceAtLeast(1)

    /** Takes [sb] off the table into the pocket whose fall edge its centre has already passed, if any. */
    private fun dropIfInPocket(sb: SimBall, surface: PlayingSurface) {
        val pocket = surface.pocketAt(sb.state.position) ?: return
        sb.active = false
        sb.pocketedIn = pocket.id
        sb.state = BallState(pocket.holeCenter)
        closePath(sb, pocket.holeCenter)
    }

    /**
     * Runs the event loop over [simBalls] (index 0 is the cue ball) and returns the pocket the cue ball drops into,
     * if any, and whether the budget of [maxEvents] ran out with balls still moving. In that case the balls are run
     * on without contacts between them, against the cushions and pockets, until they rest.
     */
    private fun run(
        table: TableSpec,
        simBalls: List<SimBall>,
        maxCueCushions: Int,
        maxEvents: Int,
        cueEvents: MutableList<CueBallPathEvent>,
        recorder: MotionRecorder? = null,
    ): RunOutcome {
        val motion = BallMotion(table.cloth)
        val surface = table.playingSurface
        val facingCloth = PocketGeometry.facingContactCloth(table.cloth)
        var clock = 0.0
        var cueScratchPocket: PocketId? = null
        val n = simBalls.size
        val phaseEnd = DoubleArray(n)
        val accel = arrayOfNulls<Vec2>(n)
        val moving = BooleanArray(n)
        val movingIndices = IntArray(n)
        val budget = maxEvents.coerceAtLeast(1)
        var eventsUsed = 0
        var ballContacts = true
        var finishEventsLeft = 0
        var maxCushionImpactSpeed = 0.0

        /**
         * Ball [index] meets cushions or facings with inward normals [normals], in that order, through [CushionContact]
         * with [contactCloth]. A touch with no measurable impulse only stops the drift into them; a cue ball that has
         * used its [maxCueCushions] stops at the contact.
         */
        fun strike(index: Int, normals: List<Vec2>, contactCloth: ClothParams) {
            val sb = simBalls[index]
            val arriving = sb.state
            var leaving = arriving
            if (normals.all { -arriving.velocity.dot(it) <= CushionContact.MIN_APPROACH_SPEED_MPS }) {
                for (normal in normals) leaving = CushionContact.rebound(leaving, normal, contactCloth)
                sb.state = leaving
                return
            }
            addVertex(sb, arriving.position)
            maxCushionImpactSpeed = max(maxCushionImpactSpeed, arriving.velocity.length())
            if (index == 0 && sb.railBounces >= maxCueCushions) {
                sb.state = BallState(arriving.position, sideSpinSurfaceSpeedMps = arriving.sideSpinSurfaceSpeedMps)
                return
            }
            for (normal in normals) leaving = CushionContact.rebound(leaving, normal, contactCloth)
            sb.state = leaving
            if (motion.phaseOf(sb.state) == BallMotionPhase.STATIONARY) return
            sb.railBounces++
            recorder?.event(clock, ShotMotionEventKind.CUSHION, sb)
            if (index == 0) {
                cueEvents += CueBallPathEvent(
                    kind = CueBallEventKind.CUSHION,
                    position = arriving.position,
                    speedInMps = arriving.velocity.length(),
                    speedOutMps = sb.state.velocity.length(),
                    sideSpinBefore = arriving.sideSpinAsTipOffset(),
                    sideSpinAfter = sb.state.sideSpinAsTipOffset(),
                    cushionIndex = sb.railBounces,
                    verticalSpinBefore = arriving.spinFactorAlongTravel(),
                    verticalSpinAfter = sb.state.spinFactorAlongTravel(),
                )
            }
        }

        while (true) {
            recorder?.snapshot(clock)
            var movingCount = 0
            for (idx in 0 until n) {
                val sb = simBalls[idx]
                val isMoving = sb.active && motion.phaseOf(sb.state) != BallMotionPhase.STATIONARY
                moving[idx] = isMoving
                if (isMoving) {
                    movingIndices[movingCount++] = idx
                    phaseEnd[idx] = motion.phaseDuration(sb.state)
                    accel[idx] = motion.acceleration(sb.state)
                } else {
                    phaseEnd[idx] = Double.POSITIVE_INFINITY
                    accel[idx] = Vec2.ZERO
                }
            }
            if (movingCount == 0) break
            if (ballContacts && eventsUsed >= budget) {
                ballContacts = false
                finishEventsLeft = FINISH_EVENTS_PER_BALL * movingCount
            }
            if (ballContacts) {
                eventsUsed++
            } else {
                if (finishEventsLeft <= 0) break
                finishEventsLeft--
            }

            var earliest: SimEvent? = null
            fun consider(candidate: SimEvent) {
                if (candidate.time.isFinite() && candidate.time >= 0.0) {
                    val cur = earliest
                    if (cur == null || candidate.time < cur.time) earliest = candidate
                }
            }

            // 1. Phase ends (a slide becoming a roll, a roll coming to rest).
            for (k in 0 until movingCount) consider(SimEvent.PhaseEnd(phaseEnd[movingIndices[k]]))

            // 2. Cushions, jaw facings, jaw tips and fall edges of each moving ball within its current phase. A cushion line
            // counts only where the nose is not cut away by a pocket mouth.
            for (k in 0 until movingCount) {
                val idx = movingIndices[k]
                val sb = simBalls[idx]
                val tPhase = phaseEnd[idx]
                val a = accel[idx] ?: Vec2.ZERO
                val rail = earliestRailHit(motion, sb.state, a, tPhase, table, surface, sb.radius)
                val mouth = earliestMouthEvent(motion, sb.state, a, tPhase, rail?.time ?: tPhase, surface, sb.radius, idx)
                if (mouth != null && (rail == null || mouth.time <= rail.time)) {
                    consider(mouth)
                } else if (rail != null) {
                    consider(rail.copy(ballIndex = idx))
                }
            }

            // 3. Ball-ball contacts before the earliest event found so far.
            for (k in 0 until (if (ballContacts) movingCount else 0)) {
                val i = movingIndices[k]
                val ballA = simBalls[i]
                for (j in 0 until n) {
                    if (j == i) continue
                    val ballB = simBalls[j]
                    if (!ballB.active) continue
                    if (moving[j] && j < i) continue
                    val horizon = earliest?.time ?: min(phaseEnd[i], phaseEnd[j])
                    if (!(horizon > 0.0)) continue
                    val t = BallMotion.contactTime(
                        positionA = ballA.state.position,
                        velocityA = ballA.state.velocity,
                        accelerationA = accel[i] ?: Vec2.ZERO,
                        positionB = ballB.state.position,
                        velocityB = ballB.state.velocity,
                        accelerationB = accel[j] ?: Vec2.ZERO,
                        contactDistance = ballA.radius + ballB.radius,
                        horizon = horizon,
                    ) ?: continue
                    consider(SimEvent.BallCollision(t, i, j))
                }
            }

            val event = earliest ?: break
            val dt = event.time
            if (!dt.isFinite()) break
            clock += dt

            // Balls at rest keep spinning down about the vertical axis.
            for (idx in 0 until n) {
                val sb = simBalls[idx]
                if (!moving[idx] && sb.active && sb.state.sideSpinSurfaceSpeedMps != 0.0) {
                    sb.state = sb.state.copy(sideSpinSurfaceSpeedMps = motion.sideSpinAt(sb.state, dt))
                }
            }

            // Advance every moving ball by dt along its closed-form path, recording the path as it goes.
            for (k in 0 until movingCount) {
                val idx = movingIndices[k]
                val sb = simBalls[idx]
                val before = sb.state
                val tPhase = phaseEnd[idx]
                val endsPhase = dt >= tPhase - 1e-12
                val span = if (endsPhase) tPhase else dt
                recordSamples(motion, sb, before, span)
                val after = if (endsPhase) motion.endOfPhase(before) else motion.stateAt(before, dt)
                sb.state = after.copy(position = surface.constrain(after.position, sb.radius))
                if (endsPhase) {
                    val wasSliding = motion.phaseOf(before) == BallMotionPhase.SLIDING
                    val nowStopped = motion.phaseOf(sb.state) == BallMotionPhase.STATIONARY
                    if (nowStopped) {
                        closePath(sb, sb.state.position)
                        recorder?.event(clock, ShotMotionEventKind.STOPPED, sb)
                    } else {
                        addSample(sb, sb.state.position)
                    }
                    if (wasSliding) recorder?.event(clock, ShotMotionEventKind.SLIDE_ENDS, sb)
                    if (idx == 0 && wasSliding) {
                        val speed = sb.state.velocity.length()
                        cueEvents += CueBallPathEvent(
                            kind = CueBallEventKind.SLIDE_ENDS,
                            position = sb.state.position,
                            speedInMps = speed,
                            speedOutMps = speed,
                            sideSpinBefore = sb.state.sideSpinAsTipOffset(),
                            sideSpinAfter = sb.state.sideSpinAsTipOffset(),
                            verticalSpinBefore = sb.state.spinFactorAlongTravel(),
                            verticalSpinAfter = sb.state.spinFactorAlongTravel(),
                        )
                    }
                }
            }

            when (event) {
                is SimEvent.PhaseEnd -> Unit

                is SimEvent.PocketDrop -> {
                    val sb = simBalls[event.ballIndex]
                    val arriving = sb.state
                    val pocket = event.pocket
                    addVertex(sb, arriving.position)
                    sb.active = false
                    sb.pocketedIn = pocket.id
                    sb.state = BallState(pocket.holeCenter)
                    closePath(sb, pocket.holeCenter)
                    recorder?.event(clock, ShotMotionEventKind.POCKET, sb)
                    if (event.ballIndex == 0) {
                        cueScratchPocket = pocket.id
                        cueEvents += CueBallPathEvent(
                            kind = CueBallEventKind.SCRATCH,
                            position = pocket.holeCenter,
                            speedInMps = arriving.velocity.length(),
                            speedOutMps = 0.0,
                        )
                    }
                }

                is SimEvent.WallHit -> {
                    val sb = simBalls[event.ballIndex]
                    if (event.pressed) {
                        sb.state = CushionContact.pressedAgainst(sb.state, event.normal)
                    } else {
                        strike(event.ballIndex, listOf(event.normal), facingCloth)
                    }
                }

                is SimEvent.RailHit -> {
                    val sb = simBalls[event.ballIndex]
                    val normals = buildList {
                        if (event.inwardX != 0) add(Vec2(event.inwardX.toDouble(), 0.0))
                        if (event.inwardY != 0) add(Vec2(0.0, event.inwardY.toDouble()))
                    }
                    if (event.pressed) {
                        var held = sb.state
                        for (normal in normals) held = CushionContact.pressedAgainst(held, normal)
                        sb.state = held
                    } else {
                        // Two cushions met at once (a ball in a corner) give two contacts, one after the other.
                        strike(event.ballIndex, normals, table.cloth)
                    }
                }

                is SimEvent.BallCollision -> {
                    val ballA = simBalls[event.indexA]
                    val ballB = simBalls[event.indexB]
                    val cueInvolved = event.indexA == 0 || event.indexB == 0
                    val cueBefore = simBalls[0].state
                    var delta = ballB.state.position - ballA.state.position
                    var dist = delta.length()
                    val normal = if (dist > 1e-9) delta / dist else (ballA.state.velocity - ballB.state.velocity).normalized()
                    val minSep = ballA.radius + ballB.radius + CONTACT_SEPARATION_METERS
                    if (dist < minSep) {
                        val push = (minSep - dist) * 0.5
                        ballA.state = ballA.state.copy(position = surface.constrain(ballA.state.position - normal * push, ballA.radius))
                        ballB.state = ballB.state.copy(position = surface.constrain(ballB.state.position + normal * push, ballB.radius))
                        delta = ballB.state.position - ballA.state.position
                        dist = delta.length()
                    }
                    addVertex(ballA, ballA.state.position)
                    addVertex(ballB, ballB.state.position)
                    val outcome = BallBallContact.resolve(
                        striking = ballA.state,
                        struck = ballB.state,
                        lineOfCentres = normal,
                        restitution = table.ballContact.restitution,
                        ballBallFrictionMu = table.ballContact.frictionMu,
                        strikingMassKg = ballA.massKg,
                        struckMassKg = ballB.massKg,
                    )
                    ballA.state = outcome.striking
                    ballB.state = outcome.struck
                    ballA.ballCollisions++
                    ballB.ballCollisions++
                    ballA.contactIds += ballB.id
                    ballB.contactIds += ballA.id
                    recorder?.event(clock, ShotMotionEventKind.CONTACT, ballA, ballB)
                    if (cueInvolved) {
                        val other = if (event.indexA == 0) ballB else ballA
                        val cueAfter = simBalls[0].state
                        cueEvents += CueBallPathEvent(
                            kind = CueBallEventKind.BALL_CONTACT,
                            position = cueAfter.position,
                            speedInMps = cueBefore.velocity.length(),
                            speedOutMps = cueAfter.velocity.length(),
                            otherBallNumber = other.number,
                            otherBallId = other.id,
                            sideSpinBefore = cueBefore.sideSpinAsTipOffset(),
                            sideSpinAfter = cueAfter.sideSpinAsTipOffset(),
                            verticalSpinBefore = cueBefore.spinFactorAlongTravel(),
                            verticalSpinAfter = cueAfter.spinFactorAlongTravel(),
                        )
                    }
                }
            }
        }

        // A ball still moving when even the run-on budget is spent stays where the last event left it.
        for (sb in simBalls) {
            if (sb.active) closePath(sb, sb.state.position)
        }
        return RunOutcome(cueScratchPocket, truncated = !ballContacts, endSeconds = clock, maxCushionImpactSpeedMps = maxCushionImpactSpeed)
    }

    /**
     * Adds samples of [state]'s path over the next [span] seconds of its current phase, enough that every chord is
     * within [BallMotion.PATH_SAMPLE_TOLERANCE_METERS] of the curve; the apex of a slide that reverses is always
     * sampled. The end point itself is added by the caller.
     */
    private fun recordSamples(motion: BallMotion, sb: SimBall, state: BallState, span: Double) {
        if (span <= 0.0 || motion.phaseOf(state) != BallMotionPhase.SLIDING) return
        val a = motion.acceleration(state)
        val aSq = a.lengthSquared()
        val apex = if (aSq > 1e-18) -state.velocity.dot(a) / aSq else -1.0
        val pieces = motion.chordPieces(state, span)
        var apexDone = !(apex > 0.0 && apex < span)
        for (k in 1 until pieces) {
            val t = span * k / pieces
            if (!apexDone && apex < t) {
                addSample(sb, motion.positionAt(state, apex))
                apexDone = true
            }
            addSample(sb, motion.positionAt(state, t))
        }
        if (!apexDone) addSample(sb, motion.positionAt(state, apex))
    }

    private fun addSample(sb: SimBall, p: Vec2) {
        val last = sb.samples.last()
        if (last.distanceTo(p) > PATH_POINT_DEDUP_METERS) sb.samples += p
    }

    /** Records a contact, a pocket drop or the rest point: a vertex of [SimBall.vertices] and a sample of the path. */
    private fun addVertex(sb: SimBall, p: Vec2) {
        addSample(sb, p)
        val last = sb.vertices.last()
        if (last.distanceTo(p) > PATH_POINT_DEDUP_METERS) sb.vertices += p
    }

    private fun closePath(sb: SimBall, p: Vec2) = addVertex(sb, p)

    /** Pushes apart resting balls that ended up overlapping and moves the ends of their paths with them. */
    private fun separateRestingBalls(surviving: List<SimBall>, surface: PlayingSurface) {
        val before = surviving.map { it.state.position }
        for (pass in 0 until 4) {
            var anyOverlap = false
            for (i in surviving.indices) {
                for (j in i + 1 until surviving.size) {
                    val a = surviving[i]
                    val b = surviving[j]
                    val minSep = a.radius + b.radius + 1e-4
                    val delta = b.state.position - a.state.position
                    val d = delta.length()
                    if (d < minSep) {
                        anyOverlap = true
                        val n = if (d > 1e-9) delta / d else Vec2.UNIT_X
                        val push = (minSep - d) * 0.5
                        a.state = a.state.copy(position = surface.constrain(a.state.position - n * push, a.radius))
                        b.state = b.state.copy(position = surface.constrain(b.state.position + n * push, b.radius))
                    }
                }
            }
            if (!anyOverlap) break
        }
        for ((index, sb) in surviving.withIndex()) {
            if (!sb.active) continue
            val old = before[index]
            if (sb.state.position.distanceTo(old) > 1e-6) {
                movePathEnd(sb.vertices, old, sb.state.position)
                movePathEnd(sb.samples, old, sb.state.position)
            }
        }
    }

    private fun movePathEnd(path: MutableList<Vec2>, old: Vec2, new: Vec2) {
        val lastIdx = path.lastIndex
        if (lastIdx >= 1 && path[lastIdx].distanceTo(old) <= 1e-4 && path[lastIdx].distanceTo(path[lastIdx - 1]) > 1e-3) {
            path[lastIdx] = new
        } else if (path.last().distanceTo(new) > PATH_POINT_DEDUP_METERS) {
            path += new
        }
    }

    /**
     * Earliest contact of [state] with a cushion line (`R` from the cushion nose) within `[0, tMax]` of its current
     * phase ([BallMotion.timeToContactBound]): at once for a ball on the line moving into it, otherwise where it
     * crosses the line moving outward. With no contact at once, a sliding ball resting on a line (no velocity across
     * it) whose slide pushes it into the cushion gives a pressed contact at once. A contact whose point on the nose lies
     * where a pocket mouth cuts the nose away ([PlayingSurface.noseCutAwayAt]) is no contact: the ball carries on into
     * the mouth, where the jaw tips, the facings and the fall edge take over ([earliestMouthEvent]). Each cushion line
     * is crossed outward at most once in a phase, so dropping such a crossing loses no later contact with that line.
     */
    private fun earliestRailHit(
        motion: BallMotion,
        state: BallState,
        a: Vec2,
        tMax: Double,
        table: TableSpec,
        surface: PlayingSurface,
        radius: Double,
    ): SimEvent.RailHit? {
        val minX = radius
        val maxX = (table.lengthMeters - radius).coerceAtLeast(radius)
        val minY = radius
        val maxY = (table.widthMeters - radius).coerceAtLeast(radius)
        val p = state.position
        val v = state.velocity
        val hasMouths = surface.mouths.isNotEmpty()

        /** Whether the cushion with inward normal ([inwardX], [inwardY]) has its nose where the ball touches it at [t]. */
        fun onNose(t: Double, inwardX: Int, inwardY: Int): Boolean {
            if (!hasMouths) return true
            val at = if (t == 0.0) p else pathPoint(state, a, t)
            val contact = when {
                inwardX > 0 -> Vec2(0.0, at.y)
                inwardX < 0 -> Vec2(table.lengthMeters, at.y)
                inwardY > 0 -> Vec2(at.x, 0.0)
                else -> Vec2(at.x, table.widthMeters)
            }
            return !surface.noseCutAwayAt(contact)
        }

        fun contact(p0: Double, v0: Double, a0: Double, bound: Double, direction: Int): Double =
            BallMotion.timeToContactBound(p0, v0, a0, bound, direction, tMax) ?: Double.POSITIVE_INFINITY
        var txHead = contact(p.x, v.x, a.x, minX, -1)
        var txFoot = contact(p.x, v.x, a.x, maxX, +1)
        var tyLeft = contact(p.y, v.y, a.y, minY, -1)
        var tyRight = contact(p.y, v.y, a.y, maxY, +1)
        var t: Double
        // Earliest crossing first; one whose contact point lies in a mouth is dropped and the next one tried.
        while (true) {
            t = minOf(minOf(txHead, txFoot), minOf(tyLeft, tyRight))
            if (!t.isFinite()) break
            when (t) {
                txHead -> if (onNose(t, 1, 0)) break else txHead = Double.POSITIVE_INFINITY
                txFoot -> if (onNose(t, -1, 0)) break else txFoot = Double.POSITIVE_INFINITY
                tyLeft -> if (onNose(t, 0, 1)) break else tyLeft = Double.POSITIVE_INFINITY
                else -> if (onNose(t, 0, -1)) break else tyRight = Double.POSITIVE_INFINITY
            }
        }
        // A second cushion met at the same moment counts only where its nose is there too.
        if (t.isFinite()) {
            fun keep(time: Double, inwardX: Int, inwardY: Int): Double =
                if (time == t || abs(time - t) > SIMULTANEOUS_CONTACT_SECONDS || onNose(time, inwardX, inwardY)) time else Double.POSITIVE_INFINITY
            txHead = keep(txHead, 1, 0)
            txFoot = keep(txFoot, -1, 0)
            tyLeft = keep(tyLeft, 0, 1)
            tyRight = keep(tyRight, 0, -1)
        }

        if (!(t <= 0.0) && motion.phaseOf(state) == BallMotionPhase.SLIDING) {
            fun pressed(p0: Double, v0: Double, a0: Double, bound: Double, direction: Int, inwardX: Int, inwardY: Int): Boolean =
                (bound - p0) * direction <= BallMotion.BOUND_CONTACT_TOLERANCE_METERS && v0 == 0.0 && a0 * direction > 0.0 &&
                    onNose(0.0, inwardX, inwardY)
            val inwardX = when {
                pressed(p.x, v.x, a.x, minX, -1, 1, 0) -> 1
                pressed(p.x, v.x, a.x, maxX, +1, -1, 0) -> -1
                else -> 0
            }
            val inwardY = when {
                pressed(p.y, v.y, a.y, minY, -1, 0, 1) -> 1
                pressed(p.y, v.y, a.y, maxY, +1, 0, -1) -> -1
                else -> 0
            }
            if (inwardX != 0 || inwardY != 0) return SimEvent.RailHit(0.0, -1, inwardX, inwardY, pressed = true)
        }
        if (!t.isFinite()) return null
        fun at(time: Double): Boolean = abs(time - t) <= SIMULTANEOUS_CONTACT_SECONDS
        return SimEvent.RailHit(
            time = t,
            ballIndex = -1,
            inwardX = if (at(txHead)) 1 else if (at(txFoot)) -1 else 0,
            inwardY = if (at(tyLeft)) 1 else if (at(tyRight)) -1 else 0,
        )
    }

    /** Centre of [state] after [t] seconds of its current phase, whose acceleration is [a] ([t] within the phase). */
    private fun pathPoint(state: BallState, a: Vec2, t: Double): Vec2 = Vec2(
        state.position.x + (state.velocity.x + 0.5 * a.x * t) * t,
        state.position.y + (state.velocity.y + 0.5 * a.y * t) * t,
    )

    /** Two cushion contacts closer together than this are taken as one contact with both cushions, seconds. */
    private const val SIMULTANEOUS_CONTACT_SECONDS: Double = 1e-9

    /**
     * A ball's speed into a facing or a jaw tip below which it counts as not moving into it, m/s. A contact leaves the
     * ball with no velocity into the wall, but along a facing that is not parallel to a table axis rounding leaves a
     * part of order `1e-17`; this keeps such a ball from being found striking the facing again at once.
     */
    private const val WALL_APPROACH_EPSILON_MPS: Double = 1e-9

    /** The same for the ball's acceleration into a facing, m/s^2: below it the cloth does not push the ball into it. */
    private const val WALL_PUSH_EPSILON_MPS2: Double = 1e-9

    /**
     * Earliest event of [state] at a pocket within `[0, horizon]` of its current phase (which lasts [tMax]): its centre
     * reaching a fall edge ([SimEvent.PocketDrop]), or the ball meeting a jaw facing or a jaw tip ([SimEvent.WallHit]).
     *
     * Broad phase: up to the horizon the centre stays inside the triangle of its path's Bezier control points (start,
     * start plus half the time at the starting velocity, end), so a pocket whose walls' box ([PlayingSurface.Mouth])
     * lies more than `R` from that triangle's box is skipped without further work.
     *
     * Each event is found exactly, as the cushions are:
     * - a facing as a cushion line along it, `R` inside it ([BallMotion.timeToContactBound] on the coordinate along its
     *   normal), counted only where the contact point lies on the facing;
     * - a jaw tip as a point the centre must keep `R` from, and the fall edge as a circle the centre enters
     *   ([BallMotion.contactTime] against a point at rest).
     *
     * The jaw tips, facings and noses together bound the mouth, so the first contact with any of them is the ball's first
     * contact with the jaws. On a tie the fall edge wins: a ball whose centre has passed the edge is potted, even if it
     * would still touch a facing.
     */
    private fun earliestMouthEvent(
        motion: BallMotion,
        state: BallState,
        a: Vec2,
        tMax: Double,
        horizon: Double,
        surface: PlayingSurface,
        radius: Double,
        ballIndex: Int,
    ): SimEvent? {
        if (surface.mouths.isEmpty() || !tMax.isFinite()) return null
        val p = state.position
        val v = state.velocity
        // Nothing after the horizon (the ball's first cushion contact, or the end of its phase) matters here.
        val span = min(horizon, tMax)
        val end = pathPoint(state, a, span)
        val control = p + v * (0.5 * span)
        val x0 = min(p.x, min(control.x, end.x))
        val x1 = max(p.x, max(control.x, end.x))
        val y0 = min(p.y, min(control.y, end.y))
        val y1 = max(p.y, max(control.y, end.y))
        var sliding: Boolean? = null
        var best: SimEvent? = null
        var bestTime = horizon
        for (mouth in surface.mouths) {
            if (!mouth.overlaps(x0, x1, y0, y1, radius)) continue
            val slides = sliding ?: (motion.phaseOf(state) == BallMotionPhase.SLIDING).also { sliding = it }
            val drop = fallEdgeTime(state, a, bestTime, mouth)
            if (drop != null && drop <= bestTime) {
                best = SimEvent.PocketDrop(drop, ballIndex, mouth.pocket)
                bestTime = drop
            }
            for (facing in mouth.facings) {
                // Times found are within the horizon passed in; an earlier pocket event keeps a tie.
                val hit = facingContact(state, a, bestTime, facing, radius, slides, ballIndex)
                if (hit != null && (best == null || hit.time < bestTime)) {
                    best = hit
                    bestTime = hit.time
                }
                val tip = tipContact(state, a, bestTime, facing.tip, radius, ballIndex)
                if (tip != null && (best == null || tip.time < bestTime)) {
                    best = tip
                    bestTime = tip.time
                }
            }
        }
        return best
    }

    /** First time within `[0, horizon]` at which the centre of [state] passes [mouth]'s fall edge, or `null`. */
    private fun fallEdgeTime(state: BallState, a: Vec2, horizon: Double, mouth: PlayingSurface.Mouth): Double? {
        if (mouth.isPast(state.position)) return 0.0
        var best = BallMotion.contactTime(
            positionA = state.position,
            velocityA = state.velocity,
            accelerationA = a,
            positionB = mouth.holeCenter,
            velocityB = Vec2.ZERO,
            accelerationB = Vec2.ZERO,
            contactDistance = mouth.holeRadius,
            horizon = horizon,
        )
        if (mouth.openBack) {
            val n = mouth.backNormal
            val t = BallMotion.timeToContactBound(
                p0 = (state.position - mouth.facingA.end).dot(n),
                v0 = state.velocity.dot(n),
                a = a.dot(n),
                bound = 0.0,
                direction = +1,
                tMax = best ?: horizon,
            )
            if (t != null && (best == null || t < best)) {
                val at = pathPoint(state, a, t)
                val between = (at - mouth.facingA.tip).dot(mouth.facingA.inwardNormal) >= 0.0 &&
                    (at - mouth.facingB.tip).dot(mouth.facingB.inwardNormal) >= 0.0
                if (between) best = t
            }
        }
        return best
    }

    /**
     * Contact of [state] with [facing] within `[0, horizon]`: where its centre comes to `R` from the facing's line moving
     * into it, with the contact point on the facing (between the tip and the fall edge); at once for a ball on that line
     * moving into it; or, for a sliding ball resting against the facing whose slide pushes it in, a pressed contact at
     * once (as on a cushion line, [CushionContact.pressedAgainst]).
     */
    private fun facingContact(
        state: BallState,
        a: Vec2,
        horizon: Double,
        facing: PocketGeometry.Facing,
        radius: Double,
        sliding: Boolean,
        ballIndex: Int,
    ): SimEvent.WallHit? {
        if (facing.lengthMeters <= 0.0) return null
        val n = facing.inwardNormal
        val rel = state.position - facing.tip
        // Coordinate toward the facing: the centre may not pass -R.
        val u0 = -rel.dot(n)
        val vu = (-state.velocity.dot(n)).let { if (abs(it) < WALL_APPROACH_EPSILON_MPS) 0.0 else it }
        val au = (-a.dot(n)).let { if (abs(it) < WALL_PUSH_EPSILON_MPS2) 0.0 else it }
        val bound = -radius
        val along = rel.dot(facing.direction)
        if (sliding && vu == 0.0 && au > 0.0 && abs(bound - u0) <= BallMotion.BOUND_CONTACT_TOLERANCE_METERS &&
            along >= 0.0 && along <= facing.lengthMeters
        ) {
            return SimEvent.WallHit(0.0, ballIndex, n, pressed = true)
        }
        if (!(horizon >= 0.0)) return null
        val t = BallMotion.timeToContactBound(u0, vu, au, bound, +1, horizon) ?: return null
        val s = if (t == 0.0) along else (pathPoint(state, a, t) - facing.tip).dot(facing.direction)
        return if (s >= 0.0 && s <= facing.lengthMeters) SimEvent.WallHit(t, ballIndex, n) else null
    }

    /**
     * Contact of [state] with the jaw tip at [tip] within `(0, horizon]`: where its centre comes to `R` from the tip, or
     * at once for a ball already touching it and moving into it. The normal is the line from the tip to the centre.
     */
    private fun tipContact(
        state: BallState,
        a: Vec2,
        horizon: Double,
        tip: Vec2,
        radius: Double,
        ballIndex: Int,
    ): SimEvent.WallHit? {
        val rel = state.position - tip
        val distanceSq = rel.lengthSquared()
        val reach = radius + BallMotion.BOUND_CONTACT_TOLERANCE_METERS
        if (distanceSq <= reach * reach) {
            val distance = sqrt(distanceSq)
            if (distance < 1e-12) return null
            val approach = -rel.dot(state.velocity) / distance
            return if (approach > WALL_APPROACH_EPSILON_MPS) SimEvent.WallHit(0.0, ballIndex, rel / distance) else null
        }
        if (!(horizon > 0.0)) return null
        val t = BallMotion.contactTime(
            positionA = state.position,
            velocityA = state.velocity,
            accelerationA = a,
            positionB = tip,
            velocityB = Vec2.ZERO,
            accelerationB = Vec2.ZERO,
            contactDistance = radius,
            horizon = horizon,
        ) ?: return null
        val normal = (pathPoint(state, a, t) - tip).normalized()
        return SimEvent.WallHit(t, ballIndex, normal)
    }
}
