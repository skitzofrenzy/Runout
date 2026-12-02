package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.*
import kotlin.math.*

/**
 * Discrete animation stages across a single pool or snooker shot timeline.
 */
enum class ShotAnimationPhase {
    CUE_ADDRESS_AND_STRIKE,
    CUE_BALL_APPROACH,
    CONTACT_AND_THROW,
    POST_IMPACT_ROLL,
    BALLS_AT_REST,
}

/**
 * Sampled kinematic snapshot of the table, balls, cue stick, and path trails at [progressFraction].
 *
 * [balls] holds the balls still on the table; [pocketedBallNumbers] those that have dropped into a pocket. Speeds are
 * the balls' speeds over the cloth at that moment.
 */
data class ShotTimelineFrame(
    val progressFraction: Double,
    val timestampSeconds: Double,
    val totalDurationSeconds: Double,
    val phase: ShotAnimationPhase,
    val balls: List<Ball>,
    val pocketedBallNumbers: Set<Int>,
    val cueBallPositionMeters: Vec2,
    val targetBallPositionMeters: Vec2?,
    val cueBallSpeedMps: Double,
    val targetBallSpeedMps: Double,
    val cueStickVisible: Boolean,
    val cueStickTipMeters: Vec2,
    val cueStickButtMeters: Vec2,
    val traveledCuePathPoints: List<Vec2>,
    val traveledObjectPathPoints: List<Vec2>,
)

/**
 * Timeline of a single shot from cue address through ball rest, in real time.
 *
 * The cue stick's stroke takes [strikeDurationSeconds]. The cue ball then leaves the tip and runs to the object
 * ball for [approachDurationSeconds], sliding and then rolling under [BallMotion], the time the simulation
 * ([SpinPhysics.computePreImpactCueState] describes the same law) assumes for its speed and spin on arrival. From
 * the contact on, every ball's position at a time comes from the simulation of the shot ([ShotMotion]): its
 * closed-form stretches between events, so the speeds, the change from slide to roll, the losses at cushions and a
 * miss are what the simulator computed. Nothing is eased or clamped; [totalDurationSeconds] is when the last ball
 * stops.
 *
 * Progress `0.0..1.0` is linear in time. A shot whose cue ball stops short of the object ball ends there
 * ([reachesObjectBall] is false). All distances are in SI metres, durations in seconds, and angles in radians.
 */
class ShotAnimationTimeline internal constructor(
    val initialLayout: TableLayout,
    val targetBall: Ball,
    val pocket: PocketSpec,
    val compensatedAim: SpinCompensatedAim,
    val simulation: PostShotTableSimulation,
    val cueSpeedMps: Double,
    val tip: TipOffset,
    val strikeDurationSeconds: Double,
    private val cueLaunchState: BallState,
    private val approachMotion: BallMotion,
    val approachDurationSeconds: Double,
) {
    /** The cue ball's path from the contact on, as simulated. */
    val cueBallTrajectory: CueBallTrajectory get() = simulation.cueBallTrajectory

    private val shotMotion: ShotMotion? = simulation.motion

    /** Seconds from the contact until the last ball stops; `0.0` when the cue ball stops short. */
    val postImpactDurationSeconds: Double = shotMotion?.durationSeconds ?: 0.0

    /** Time of the cue ball's contact with the object ball (the end of its run), seconds from the start. */
    val impactTimeSeconds: Double = strikeDurationSeconds + approachDurationSeconds

    val totalDurationSeconds: Double = impactTimeSeconds + postImpactDurationSeconds

    /** Whether the cue ball gets to the object ball; false when it stops short of it. */
    val reachesObjectBall: Boolean get() = shotMotion != null

    /** True when the simulation ran out of events and ran the later part without contacts between balls. */
    val truncated: Boolean get() = simulation.truncated

    /** Pocket the simulation drops the object ball into (not necessarily the one aimed at), or `null`. */
    val targetPocketedIn: PocketId? get() = simulation.targetBallTrajectory?.pocketedIn

    /** True when the simulation drops the object ball into the pocket aimed at. */
    val targetPottedInAimedPocket: Boolean get() = targetPocketedIn == pocket.id

    /** True when the simulation drops the cue ball into a pocket. */
    val cueBallScratches: Boolean get() = simulation.cueBallTrajectory.hitsScratchPocket != null

    /** Progress fraction `0.0..1.0` of the cue ball's contact with the object ball. */
    val impactProgressFraction: Double =
        (impactTimeSeconds / totalDurationSeconds.coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)

    /**
     * Times, in seconds from the start and in order, at which something happens: the cue ball leaves the tip, meets the
     * object ball, every later event of the simulation (a ball slides to a roll, meets a ball or a cushion, drops into
     * a pocket, stops; events less than 0.03 s apart count once) and the end. A player skips from one to the next.
     */
    val eventTimesSeconds: List<Double> = buildList {
        add(strikeDurationSeconds)
        if (reachesObjectBall) add(impactTimeSeconds)
        for (event in shotMotion?.events.orEmpty()) {
            val time = impactTimeSeconds + event.timeSeconds
            if (time - last() >= MIN_EVENT_SPACING_SECONDS && time < totalDurationSeconds) add(time)
        }
        if (totalDurationSeconds - last() >= MIN_EVENT_SPACING_SECONDS || size == 1) add(totalDurationSeconds)
    }

    /** First event time later than [timeSeconds], or `null` at or after the last. */
    fun nextEventTimeAfter(timeSeconds: Double): Double? =
        eventTimesSeconds.firstOrNull { it > timeSeconds + 1e-6 }

    /** Time in seconds of progress [progressFraction] (`0.0..1.0`; progress is linear in time). */
    fun timeAtProgress(progressFraction: Double): Double = progressFraction.coerceIn(0.0, 1.0) * totalDurationSeconds

    /** Progress fraction of [timeSeconds]. */
    fun progressAtTime(timeSeconds: Double): Double =
        (timeSeconds / totalDurationSeconds.coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)

    private val initialCuePos: Vec2 =
        initialLayout.cueBall()?.position ?: compensatedAim.geometricAim.cueBallPos

    private val cueBallRadius: Double =
        initialLayout.cueBall()?.radiusMeters ?: initialLayout.table.ballRadiusMeters

    private val aimDir: Vec2 = run {
        val delta = compensatedAim.compensatedGhostBallCenter - initialCuePos
        if (delta.lengthSquared() > 1e-12) delta.normalized() else compensatedAim.geometricAim.aimDirection
    }

    /**
     * Samples the shot animation state at normalized progress [progressFraction] (clamped to `0.0..1.0`), see
     * [sampleAtTime].
     */
    fun sampleAtProgress(progressFraction: Double): ShotTimelineFrame {
        val p = progressFraction.coerceIn(0.0, 1.0)
        return sampleAtTime(p * totalDurationSeconds)
    }

    /**
     * Samples the shot at [timeSeconds] after the start of the cue stroke (clamped to `0.0..totalDurationSeconds`).
     */
    fun sampleAtTime(timeSeconds: Double): ShotTimelineFrame {
        val t = timeSeconds.coerceIn(0.0, totalDurationSeconds)
        val p = progressAtTime(t)
        val defaultTip = initialCuePos - aimDir * cueBallRadius
        val defaultButt = defaultTip - aimDir * CUE_STICK_LENGTH_METERS

        if (t <= strikeDurationSeconds) {
            val uStrike = (t / strikeDurationSeconds.coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
            val pullbackMeters = computeCuePullbackMeters(uStrike, cueBallRadius)
            val tipPos = initialCuePos - aimDir * pullbackMeters
            val buttPos = tipPos - aimDir * CUE_STICK_LENGTH_METERS

            return ShotTimelineFrame(
                progressFraction = p,
                timestampSeconds = t,
                totalDurationSeconds = totalDurationSeconds,
                phase = ShotAnimationPhase.CUE_ADDRESS_AND_STRIKE,
                balls = initialLayout.balls,
                pocketedBallNumbers = emptySet(),
                cueBallPositionMeters = initialCuePos,
                targetBallPositionMeters = targetBall.position,
                cueBallSpeedMps = 0.0,
                targetBallSpeedMps = 0.0,
                cueStickVisible = true,
                cueStickTipMeters = tipPos,
                cueStickButtMeters = buttPos,
                traveledCuePathPoints = listOf(initialCuePos),
                traveledObjectPathPoints = listOf(targetBall.position),
            )
        }

        val motion = shotMotion
        if (motion == null || t <= impactTimeSeconds) {
            val run = approachMotion.advance(cueLaunchState, t - strikeDurationSeconds)
            val atRest = motion == null && t >= totalDurationSeconds - 1e-9
            val updatedBalls = initialLayout.balls.map { ball ->
                if (ball.isCueBall) ball.copy(position = run.position) else ball
            }
            return ShotTimelineFrame(
                progressFraction = p,
                timestampSeconds = t,
                totalDurationSeconds = totalDurationSeconds,
                phase = if (atRest) ShotAnimationPhase.BALLS_AT_REST else ShotAnimationPhase.CUE_BALL_APPROACH,
                balls = updatedBalls,
                pocketedBallNumbers = emptySet(),
                cueBallPositionMeters = run.position,
                targetBallPositionMeters = targetBall.position,
                cueBallSpeedMps = run.velocity.length(),
                targetBallSpeedMps = 0.0,
                cueStickVisible = false,
                cueStickTipMeters = defaultTip,
                cueStickButtMeters = defaultButt,
                traveledCuePathPoints = listOf(initialCuePos, run.position),
                traveledObjectPathPoints = listOf(targetBall.position),
            )
        }

        // The last instant is the simulation's own last instant, whatever rounding the subtraction gives.
        val tPost = if (t >= totalDurationSeconds) motion.durationSeconds else t - impactTimeSeconds
        val phase = when {
            tPost <= CONTACT_THROW_WINDOW_SECONDS -> ShotAnimationPhase.CONTACT_AND_THROW
            t >= totalDurationSeconds - 1e-9 -> ShotAnimationPhase.BALLS_AT_REST
            else -> ShotAnimationPhase.POST_IMPACT_ROLL
        }
        val states = motion.statesAt(tPost).associateBy { it.ballId }
        val pocketed = states.values.filter { !it.onTable }.map { it.ballNumber }.toSet()
        val cue = states[initialLayout.cueBall()?.id ?: 0]
        val target = states[targetBall.id]

        val updatedBalls = initialLayout.balls.mapNotNull { ball ->
            val state = states[ball.id]
            when {
                state == null -> ball
                !state.onTable -> null
                else -> ball.copy(position = state.state.position)
            }
        }

        fun trail(ballId: Int, start: Vec2, state: BallStateAtTime?): List<Vec2> = buildList {
            add(start)
            for (point in motion.pathUntil(ballId, tPost)) if (last().distanceTo(point) > 1e-9) add(point)
            if (state != null && !state.onTable && last().distanceTo(state.state.position) > 1e-9) add(state.state.position)
        }

        return ShotTimelineFrame(
            progressFraction = p,
            timestampSeconds = t,
            totalDurationSeconds = totalDurationSeconds,
            phase = phase,
            balls = updatedBalls,
            pocketedBallNumbers = pocketed,
            cueBallPositionMeters = cue?.state?.position ?: initialCuePos,
            targetBallPositionMeters = if (target == null) targetBall.position else if (target.onTable) target.state.position else null,
            cueBallSpeedMps = if (cue != null && cue.onTable) cue.state.velocity.length() else 0.0,
            targetBallSpeedMps = if (target != null && target.onTable) target.state.velocity.length() else 0.0,
            cueStickVisible = false,
            cueStickTipMeters = defaultTip,
            cueStickButtMeters = defaultButt,
            traveledCuePathPoints = trail(initialLayout.cueBall()?.id ?: 0, initialCuePos, cue),
            traveledObjectPathPoints = trail(targetBall.id, targetBall.position, target),
        )
    }

    /**
     * Samples [frameCount] evenly spaced frames across `0.0..1.0`.
     */
    fun sampleKeyframes(frameCount: Int = 21): List<ShotTimelineFrame> {
        if (frameCount <= 1) {
            return listOf(sampleAtProgress(0.0))
        }
        val denom = (frameCount - 1).toDouble()
        return List(frameCount) { index ->
            sampleAtProgress(index.toDouble() / denom)
        }
    }

    private companion object {
        private const val CUE_STICK_LENGTH_METERS: Double = 1.45
        private const val MAX_CUE_PULLBACK_METERS: Double = 0.18
        private const val CONTACT_THROW_WINDOW_SECONDS: Double = 0.04
        private const val MIN_EVENT_SPACING_SECONDS: Double = 0.03

        private fun computeCuePullbackMeters(uStrike: Double, cueRadius: Double): Double {
            val contactDist = cueRadius.coerceIn(0.01, MAX_CUE_PULLBACK_METERS)
            val addressDist = (contactDist + 0.035).coerceAtMost(MAX_CUE_PULLBACK_METERS)
            val peakFraction = 0.60
            return if (uStrike <= peakFraction) {
                val b = (uStrike / peakFraction).coerceIn(0.0, 1.0)
                val smoothB = 0.5 - 0.5 * cos(PI * b)
                addressDist + (MAX_CUE_PULLBACK_METERS - addressDist) * smoothB
            } else {
                val f = ((uStrike - peakFraction) / (1.0 - peakFraction)).coerceIn(0.0, 1.0)
                val accelF = f * f
                MAX_CUE_PULLBACK_METERS + (contactDist - MAX_CUE_PULLBACK_METERS) * accelF
            }
        }
    }
}

/**
 * Perspective-projected 3D table point in normalized view-plane coordinates.
 */
data class Projected3DPoint(
    val normalizedX: Double,
    val normalizedY: Double,
    val depthMeters: Double,
    val apparentRadiusNormalized: Double,
)

/**
 * Orbit camera specification centered on the table playing surface center in SI units.
 */
data class Camera3DOrbitSpec(
    val yawRadians: Double = -0.65,
    val pitchRadians: Double = 0.72,
    val distanceMeters: Double = 2.85,
    val fovVerticalRadians: Double = 0.85,
) {
    companion object {
        /**
         * Positions the camera behind the cue ball looking down [aimDirection].
         */
        fun behindCueView(aimDirection: Vec2 = Vec2(1.0, 0.0)): Camera3DOrbitSpec {
            val yaw = if (aimDirection.lengthSquared() > 1e-12) {
                atan2(aimDirection.y, aimDirection.x)
            } else {
                0.0
            }
            return Camera3DOrbitSpec(
                yawRadians = yaw,
                pitchRadians = 0.48,
                distanceMeters = 2.65,
            )
        }

        fun cornerIsometricView(): Camera3DOrbitSpec = Camera3DOrbitSpec(
            yawRadians = -0.65,
            pitchRadians = 0.68,
            distanceMeters = 2.85,
        )

        fun sideBroadcastView(): Camera3DOrbitSpec = Camera3DOrbitSpec(
            yawRadians = -1.5707963267948966,
            pitchRadians = 0.62,
            distanceMeters = 2.70,
        )

        fun overheadTopDownView(): Camera3DOrbitSpec = Camera3DOrbitSpec(
            yawRadians = -1.5707963267948966,
            pitchRadians = 1.48,
            distanceMeters = 3.10,
        )
    }
}

/**
 * Builds deterministic shot-animation timelines and projects 3D table coordinates for visualization.
 */
object ShotTimelineAnimator {
    private const val DEFAULT_STRIKE_DURATION_SECONDS: Double = 0.22

    /**
     * Builds a complete [ShotAnimationTimeline] for aiming at [targetBallNumber] to pot it in [pocketId], or returns
     * `null` if required balls/pockets are missing or the cut is impossible.
     *
     * The shot is simulated once, with every ball of [layout], from the cue ball's arrival at the compensated ghost
     * ball ([SpinPhysics.solveCompensatedAim]) to rest ([TableCollisionSimulator.simulatePostImpact]), and the timeline
     * replays that simulation. Whether the ball drops is therefore the simulation's answer: see
     * [ShotAnimationTimeline.targetPottedInAimedPocket].
     */
    fun buildTimeline(
        layout: TableLayout,
        targetBallNumber: Int,
        pocketId: PocketId,
        cueSpeedMps: Double = 2.0,
        tip: TipOffset = TipOffset(),
        shaftType: ShaftType = ShaftType.STANDARD,
    ): ShotAnimationTimeline? {
        if (!cueSpeedMps.isFinite()) return null
        val cueBall = layout.cueBall() ?: return null
        val targetBall = layout.ballByNumber(targetBallNumber) ?: return null
        if (targetBall.isCueBall) return null
        val pocket = layout.table.pockets.firstOrNull { it.id == pocketId } ?: return null

        val safeSpeed = cueSpeedMps.coerceIn(0.3, 12.0)
        val geom = GhostBallAiming.computeAimGeometry(
            cueBall = cueBall,
            objectBall = targetBall,
            pocket = pocket,
            otherBalls = layout.balls,
            table = layout.table,
        )
        val comp = SpinPhysics.solveCompensatedAim(
            geometricAim = geom,
            cueBallRadiusMeters = cueBall.radiusMeters,
            objectBallRadiusMeters = targetBall.radiusMeters,
            cueSpeedMps = safeSpeed,
            tip = tip,
            shaftType = shaftType,
            table = layout.table,
        ) ?: return null

        // The shooter aims at the compensated ghost ball: the cue ball arrives there along the line from where it stands,
        // and the contact there sends the object ball along the pot line.
        val toGhost = comp.compensatedGhostBallCenter - cueBall.position
        val ghostDistance = toGhost.length()
        val aim = if (ghostDistance > 1e-9) {
            geom.copy(
                ghostBallCenter = comp.compensatedGhostBallCenter,
                aimDirection = toGhost / ghostDistance,
                cueToGhostDistanceMeters = ghostDistance,
            )
        } else {
            geom
        }
        val simulation = TableCollisionSimulator.simulatePostImpact(
            layout = layout,
            targetBall = targetBall,
            aim = aim,
            cueSpeedMps = safeSpeed,
            tip = tip,
            recordMotion = true,
        )
        if (simulation.motion == null && !simulation.cueBallStoppedBeforeImpact) return null

        val approachMotion = BallMotion(layout.table.cloth)
        val launchSpeed = safeSpeed
        val cueLaunchState = BallState(
            position = cueBall.position,
            velocity = aim.aimDirection * launchSpeed,
            spinVelocity = aim.aimDirection * (SpinPhysics.initialSpinFactorForTip(tip) * launchSpeed),
        )
        val approachDurationSeconds = if (simulation.cueBallStoppedBeforeImpact) {
            approachMotion.timeToStop(cueLaunchState)
        } else {
            timeToCover(approachMotion, cueLaunchState, ghostDistance) ?: approachMotion.timeToStop(cueLaunchState)
        }

        return ShotAnimationTimeline(
            initialLayout = layout,
            targetBall = targetBall,
            pocket = pocket,
            compensatedAim = comp,
            simulation = simulation,
            cueSpeedMps = safeSpeed,
            tip = tip,
            strikeDurationSeconds = DEFAULT_STRIKE_DURATION_SECONDS,
            cueLaunchState = cueLaunchState,
            approachMotion = approachMotion,
            approachDurationSeconds = approachDurationSeconds,
        )
    }

    /**
     * Time a ball launched in [state] along a straight line takes to cover [distanceMeters] on open cloth, through its
     * slide and roll; `null` if it stops first. A ball whose slip is along its velocity (the cue ball struck on its
     * vertical axis) moves straight in both.
     */
    private fun timeToCover(motion: BallMotion, state: BallState, distanceMeters: Double): Double? {
        if (distanceMeters <= 1e-9) return 0.0
        var current = state
        var remaining = distanceMeters
        var elapsed = 0.0
        repeat(3) {
            motion.timeToTravelStraight(current, remaining)?.let { return elapsed + it }
            val phase = motion.phaseDuration(current)
            if (!phase.isFinite()) return null
            remaining -= motion.positionAt(current, phase).distanceTo(current.position)
            elapsed += phase
            current = motion.endOfPhase(current)
        }
        return null
    }

    /**
     * Projects a 3D table-space point `(xMeters, yMeters, zMeters)` into normalized perspective view coordinates.
     *
     * Table center lies at `(table.lengthMeters * 0.5, table.widthMeters * 0.5, 0.0)`, with `+z` pointing
     * upward from the cloth bed (mapped to smaller [Projected3DPoint.normalizedY] values on screen).
     */
    fun projectTablePoint3D(
        xMeters: Double,
        yMeters: Double,
        zMeters: Double,
        table: TableSpec,
        camera: Camera3DOrbitSpec = Camera3DOrbitSpec(),
        sphereRadiusMeters: Double = table.ballRadiusMeters,
    ): Projected3DPoint {
        val cx = table.lengthMeters * 0.5
        val cy = table.widthMeters * 0.5
        val dx = xMeters - cx
        val dy = yMeters - cy
        val dz = zMeters

        val pitch = camera.pitchRadians.coerceIn(0.12, 1.53)
        val yaw = camera.yawRadians
        val dist = camera.distanceMeters.coerceAtLeast(0.25)

        val cosP = cos(pitch)
        val sinP = sin(pitch)
        val cosY = cos(yaw)
        val sinY = sin(yaw)

        val camX = -dist * cosP * cosY
        val camY = -dist * cosP * sinY
        val camZ = dist * sinP

        val relX = dx - camX
        val relY = dy - camY
        val relZ = dz - camZ

        val forwardX = cosP * cosY
        val forwardY = cosP * sinY
        val forwardZ = -sinP

        val rightX = -sinY
        val rightY = cosY

        val upX = sinP * cosY
        val upY = sinP * sinY
        val upZ = cosP

        val depth = (relX * forwardX + relY * forwardY + relZ * forwardZ).coerceAtLeast(0.15)
        val focal = 1.0 / tan(camera.fovVerticalRadians.coerceIn(0.3, 1.4) * 0.5)

        val normalizedX = (relX * rightX + relY * rightY) * focal / depth
        val normalizedY = -(relX * upX + relY * upY + relZ * upZ) * focal / depth
        val apparentRadiusNormalized = (sphereRadiusMeters.coerceAtLeast(0.0) * focal / depth).coerceAtLeast(0.002)

        return Projected3DPoint(
            normalizedX = normalizedX,
            normalizedY = normalizedY,
            depthMeters = depth,
            apparentRadiusNormalized = apparentRadiusNormalized,
        )
    }
}
