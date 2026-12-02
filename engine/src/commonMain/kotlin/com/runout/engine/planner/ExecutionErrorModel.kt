package com.runout.engine.planner

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallMotionPhase
import com.runout.engine.physics.CueBallTrajectory
import com.runout.engine.physics.EntryWindow
import com.runout.engine.physics.GhostBallAim
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.rules.LegalShotRules
import com.runout.engine.rules.MissKind
import com.runout.engine.rules.RuleSet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Deterministic uncertainty evaluation for a candidate shot under a [PlayerProfile].
 *
 * [landingCloudScratched] says, point by point, whether the cue ball of that [landingCloud] point drops into a pocket
 * (empty when the cloud was not built). [targetBallPotted] is true when the nominal stroke reaches the target and pots
 * it in the intended pocket; a target that drops in another pocket does not count.
 *
 * **Misses.** [landingCloudMissKinds] says, point by point, what a point that does not pot the target in the intended
 * pocket is under the rules ([MissKind]: a legal miss or a foul), and is `null` at a point that pots it (empty when the
 * cloud was not built). [foulOnMissProbability] is the share of the cloud's misses that are fouls, each point weighted
 * by its weight in [ExecutionErrorModel.SIGMA_WEIGHTS] as for the scratch probability, from `0` to `1`; `null` when no
 * point of the cloud misses. [nominalMissKind] is the kind of the miss closest to the planned stroke: the nominal
 * stroke's own when it misses, otherwise that of the missing point with the largest weight (the first in the cloud's
 * order among equal weights, so a cue-line error before a speed error); `null` when no point misses.
 */
data class ShotUncertaintyResult(
    val makeProbability: Double,
    val scratchProbability: Double,
    val nominalTrajectory: CueBallTrajectory,
    val landingCloud: List<Vec2>,
    val meanLandingPosition: Vec2,
    val landingSpreadRadiusMeters: Double,
    val postShotSimulation: PostShotTableSimulation? = null,
    val nominalLandingPosition: Vec2 = meanLandingPosition,
    val targetBallPotted: Boolean = true,
    val landingCloudScratched: List<Boolean> = emptyList(),
    val landingCloudMissKinds: List<MissKind?> = emptyList(),
    val foulOnMissProbability: Double? = null,
    val nominalMissKind: MissKind? = null,
)

/**
 * A closed interval `[lo, hi]` of cue-line angles in radians, measured from the aim direction of a shot: the cue lines in
 * it send the object ball into the pocket (see [ExecutionErrorModel.directionalCueLineIntervals]).
 */
data class CueLineInterval(val lo: Double, val hi: Double)

/**
 * The player's execution error and what it does to a shot.
 *
 * **Make probability.** The player's aim error is the standard deviation of the angle between the cue line the player
 * meant and the one he played, normally distributed. It is [PlayerProfile.aimErrorStdRad] at the player's reference
 * stroke speed and grows linearly with the speed of the stroke ([PlayerProfile.cueLineSpreadAt], after Schmidt et al.
 * 1979), so a harder stroke is a less likely pot. Each cue line meets
 * the object ball at its own contact point, and the line of centres at contact is the direction the object ball leaves
 * in ([objectBallDirectionForCueLine]). To first order a cue-line error `delta` turns that direction by
 * `-delta * d / (2R cos(cut))` from its intended direction, `d` being the distance from the cue ball to the ghost ball
 * (measured from the played cue line instead, the turn is `d / (2R cos(cut)) + 1` times `delta`; written with the
 * distance `D` from the cue ball to the object ball, a straight shot gives `D / 2R - 1`). The ball drops when that
 * direction lies inside the pocket's entry window for its arrival speed ([PocketEntry.window]: the lines that take its
 * centre over the fall edge, straight in or off the jaws, by the simulation's own rule) and neither ball touches another
 * ball on the way. Each edge of the window, and of each shadow another ball casts on it, is mapped back exactly to the
 * cue-line angle that sends the ball along it, so the make probability is the normal probability mass of the cue-line
 * angles that remain ([directionalMakeProbability]); the window need not be centred on the aimed line. Speed error
 * changes whether the ball reaches the mouth and how fast it arrives there (and so its window); it is integrated with
 * a three-point Gauss-Hermite rule over the speed fraction.
 *
 * Side spin adds error: the player has to allow for squirt, swerve and spin-induced throw, and misjudges that
 * allowance by [SIDE_SPIN_JUDGEMENT_ERROR_FRACTION] of its size (one standard deviation), added in quadrature to the
 * aim error ([cueLineErrorStdRad]). The landing cloud is drawn from the same cue-line error, so it widens with speed too.
 *
 * **Landing cloud.** The cue ball's resting place, scratch chance and spread come from a deterministic 9-point
 * sigma-point stencil over (cue-line angle, speed fraction, side tip, vertical tip); each point is simulated with the
 * full table simulation from its own contact geometry.
 *
 * **Misses.** The same nine simulations say what each miss does under the rules ([LegalShotRules.missKind]): a point
 * that does not pot the target in the intended pocket is a legal miss when a ball is pocketed or reaches a cushion or a
 * jaw facing after the contact, and a foul otherwise, or when the cue ball drops or a ball meets a cushion over the
 * table's hard-shot limit. At a perturbed point the turned cue line is followed to its first ball
 * ([StrokeSampler.ballMetFirst]); when that is a ball the rules do not allow first, the point is a wrong-ball-first foul.
 * The planned line itself is clear, because an aim is only playable when it is. No simulation is added for this.
 */
object ExecutionErrorModel {
    private const val MAX_PERTURBED_CUT_RAD: Double = 1.45

    /** Weights aligned 1:1 with the 9-point sigma ensemble in [ShotUncertaintyResult.landingCloud]. */
    val SIGMA_WEIGHTS: List<Double> = listOf(0.28, 0.12, 0.12, 0.12, 0.12, 0.06, 0.06, 0.06, 0.06)

    /**
     * Standard deviation of the player's misjudgement of the side-spin allowance (squirt, swerve and spin throw) as a
     * fraction of that allowance. A modelling value: no measurement of it is known.
     */
    const val SIDE_SPIN_JUDGEMENT_ERROR_FRACTION: Double = 0.25

    /** Largest cut, in radians, at which a cue line still counts as hitting the object ball. */
    private const val GRAZING_CUT_RAD: Double = 89.5 * PI / 180.0

    /** Gauss-Hermite nodes (in standard deviations) and weights for the speed-error integral. */
    private val SPEED_NODES: DoubleArray = doubleArrayOf(0.0, sqrt(3.0), -sqrt(3.0))
    private val SPEED_WEIGHTS: DoubleArray = doubleArrayOf(2.0 / 3.0, 1.0 / 6.0, 1.0 / 6.0)

    private data class SigmaOffset(
        val dAimRad: Double,
        val dSpeedFrac: Double,
        val dSideRatio: Double,
        val dVertRatio: Double,
        val weight: Double,
    )

    /**
     * Half-angle, in radians, of the widest arc of directions from [objectBallPos] that carry the object ball into
     * [pocket] when it reaches the mouth line at [arrivalSpeedMps] ([PocketEntry.window]). It narrows with distance and
     * with a shallower approach to the mouth, and is (nearly) zero when no line goes in. A readout of the window's
     * width for display and tests; the make probability integrates the window itself ([directionalMakeProbability])
     * and does not use it.
     */
    fun pocketAcceptanceHalfAngleRadians(
        table: TableSpec,
        objectBallPos: Vec2,
        pocket: PocketSpec,
        objectBallRadiusMeters: Double,
        arrivalSpeedMps: Double,
    ): Double = PocketEntry.window(table, objectBallPos, pocket, objectBallRadiusMeters, arrivalSpeedMps)
        .halfAngleRadians.coerceAtLeast(MIN_HALF_ANGLE_RAD)

    /** Smallest half-angle reported for a closed window, rad. */
    private const val MIN_HALF_ANGLE_RAD: Double = 1e-6

    /**
     * Standard deviation of the speed the player actually plays, as a fraction of the intended speed. Tied to the aim
     * error (a steadier stroke is steadier in both): about 6 % for an advanced, 7 % for an intermediate and 10 % for a
     * beginner profile. Like the aim error, these are estimates, not measurements.
     */
    fun speedErrorFraction(profile: PlayerProfile): Double =
        (0.045 + 9.2 * profile.aimErrorStdRad).coerceIn(0.04, 0.18)

    /**
     * Standard deviation, in radians, of the cue line for a stroke with [tip] at [cueSpeedMps] along [aim]: the
     * player's spread at that speed ([PlayerProfile.cueLineSpreadAt]) and, with side spin,
     * [SIDE_SPIN_JUDGEMENT_ERROR_FRACTION] of the allowance he has to make for it ([sideSpinJudgementRad]), added in
     * quadrature ([combineCueLineError]).
     */
    fun cueLineErrorStdRad(
        profile: PlayerProfile,
        aim: AimGeometry,
        cueSpeedMps: Double,
        tip: TipOffset,
        table: TableSpec,
    ): Double = combineCueLineError(
        base = profile.cueLineSpreadAt(cueSpeedMps),
        judgement = sideSpinJudgementRad(profile.shaftType, aim, cueSpeedMps, tip, table),
    )

    /**
     * Standard deviation, in radians, of the player's misjudgement of the side-spin allowance of a stroke:
     * [SIDE_SPIN_JUDGEMENT_ERROR_FRACTION] of the allowance (squirt and swerve, which turn the cue ball's path, and the
     * spin part of the throw, which turns the object ball's and is converted to the cue-line angle that has the same
     * effect). It depends on the stroke and the shaft, not on the player's aim error, and is `0` without side spin.
     */
    fun sideSpinJudgementRad(
        shaftType: ShaftType,
        aim: AimGeometry,
        cueSpeedMps: Double,
        tip: TipOffset,
        table: TableSpec,
    ): Double {
        if (abs(tip.clampedSideRatio) < 1e-9) return 0.0
        val squirt = SpinPhysics.computeSquirtAngleRadians(tip, shaftType)
        val swerve = SpinPhysics.computeSwerveAngleRadians(tip, cueSpeedMps, aim.cueToGhostDistanceMeters)
        val pre = SpinPhysics.computePreImpactCueState(cueSpeedMps, tip, aim.cueToGhostDistanceMeters, table)
        val sideSpin = SpinPhysics.sideSpinSurfaceSpeedAtImpactMps(tip, cueSpeedMps, aim.cueToGhostDistanceMeters, table)
        val spinThrow = SpinPhysics.computeThrowAnglesRadians(
            aim.cutAngleRadians, pre.impactSpeedMps, pre.impactSpinFactorK, sideSpin, table.ballContact.frictionMu,
        ).spinRadians
        val contact = aim.objectBallPos.distanceTo(aim.ghostBallCenter)
        val throwAsCueLine = abs(spinThrow) * contact * cos(aim.cutAngleRadians) /
            aim.cueToGhostDistanceMeters.coerceAtLeast(contact)
        val allowance = abs(squirt) + abs(swerve) + throwAsCueLine
        return SIDE_SPIN_JUDGEMENT_ERROR_FRACTION * allowance
    }

    /** The cue-line error from the player's spread [base] and the side-spin [judgement], added in quadrature. */
    fun combineCueLineError(base: Double, judgement: Double): Double =
        if (judgement == 0.0) base else sqrt(base * base + judgement * judgement)

    /** Smallest cue-line error used, so that a zero-error profile still gives finite numbers, rad. */
    private const val MIN_AIM_ERROR_STD_RAD: Double = PlayerProfile.MIN_CUE_LINE_SPREAD_RAD

    /**
     * Direction the object ball at [objectBallPos] leaves in when the cue ball, starting at [cueBallPos], travels along
     * [cueLine] and meets it with centres [contactDistance] apart, or `null` if that line misses the object ball (a cut
     * beyond [GRAZING_CUT_RAD]). Also returns the cue ball's centre at contact.
     */
    internal fun objectBallDirectionForCueLine(
        cueBallPos: Vec2,
        objectBallPos: Vec2,
        cueLine: Vec2,
        contactDistance: Double,
    ): Pair<Vec2, Vec2>? {
        val u = cueLine.normalized()
        val toObject = objectBallPos - cueBallPos
        val along = toObject.dot(u)
        val lateralSq = toObject.lengthSquared() - along * along
        val maxLateral = contactDistance * kotlin.math.sin(GRAZING_CUT_RAD)
        if (along <= 0.0 || lateralSq > maxLateral * maxLateral) return null
        val t = along - sqrt((contactDistance * contactDistance - lateralSq).coerceAtLeast(0.0))
        val contactCentre = cueBallPos + u * t
        return (objectBallPos - contactCentre).normalized() to contactCentre
    }

    /**
     * Cue-line angle, relative to [aim]'s aim direction, that sends the object ball along [direction]; when no cue line
     * does (the cut would pass [GRAZING_CUT_RAD]) the angle of the grazing line on that side, beyond which the cue ball
     * misses the object ball.
     */
    private fun cueLineOffsetFor(aim: AimGeometry, direction: Vec2, contactDistance: Double): Double {
        val ghost = aim.objectBallPos - direction * contactDistance
        val toGhost = ghost - aim.cueBallPos
        val cut = toGhost.normalized().angleTo(direction)
        if (abs(cut) <= GRAZING_CUT_RAD && toGhost.dot(aim.objectBallPos - aim.cueBallPos) > 0.0) {
            return aim.aimDirection.angleTo(toGhost.normalized())
        }
        // The cut falls as the cue line turns counter-clockwise: a cut toward +90° lies at the clockwise graze.
        val toObject = aim.objectBallPos - aim.cueBallPos
        val centre = aim.aimDirection.angleTo(toObject.normalized())
        val half = asin((contactDistance * kotlin.math.sin(GRAZING_CUT_RAD) / toObject.length()).coerceIn(0.0, 1.0))
        return if (cut > 0.0) centre - half else centre + half
    }

    /**
     * Probability that the object ball of [aim] drops into [pocket] when the cue line is off by a normal error with
     * standard deviation [cueLineErrorStdRad]: the probability mass of the cue-line angles whose object-ball direction
     * lies inside [window] (the pocket's [PocketEntry.window] from the object ball) and whose two paths are clear of
     * [otherBalls].
     *
     * 1. **Object ball.** The window is one or more arcs of directions from the object ball. A ball of radius `rO` at
     *    distance `L` from the object ball's centre removes the directions along which the object ball would touch it
     *    before its centre reaches the pocket's fall edge ([PocketEntry.distanceToFallEdge]; for a line that goes in
     *    off a jaw, the distance to its closest approach to the centre of the fall edge): the cone of half-angle
     *    `asin((R + rO) / L)` around the direction to it, cut back where the contact distance
     *    (`along - sqrt((R + rO)^2 - lateral^2)`) is no shorter than that distance. What is left is a union of arcs.
     * 2. **Mapping.** The edges of each arc are mapped exactly through the ghost-ball geometry to the cue-line angles
     *    that send the object ball along them (an edge beyond a grazing hit maps to the graze). The map is monotonic,
     *    so each arc becomes an interval of cue-line angles.
     * 3. **Cue ball.** The same construction from the cue ball removes the cue-line angles along which the cue ball
     *    touches another ball before it reaches the object ball (the bound is the distance along that line to the
     *    contact with the object ball).
     * 4. The result is the normal probability mass of the intervals that remain.
     *
     * The edges of a cone that is only partly cut back are found by sampling it at [SHADOW_SAMPLES] points and bisecting
     * each change. Not covered: the cue ball after contact (it can still kiss a ball and change nothing here), balls
     * that move during the shot, and the cushions. [otherBalls] may contain the cue ball and the object ball; a cue ball
     * ([Ball.isCueBall]) and balls centred on [AimGeometry.cueBallPos] or [AimGeometry.objectBallPos] are ignored. With
     * no other ball near either path the result is the mass of the window's arcs. `0` when the window is closed.
     *
     * Steps 1 to 3 do not depend on the cue-line error: they are [directionalCueLineIntervals], which a caller that tries
     * many errors on one shot computes once; step 4 is [cueLineIntervalMass].
     */
    fun directionalMakeProbability(
        aim: AimGeometry,
        pocket: PocketSpec,
        objectBallRadiusMeters: Double,
        cueBallRadiusMeters: Double,
        window: EntryWindow,
        cueLineErrorStdRad: Double,
        otherBalls: List<Ball> = emptyList(),
    ): Double = cueLineIntervalMass(
        directionalCueLineIntervals(
            aim, pocket, objectBallRadiusMeters, cueBallRadiusMeters, window, otherBalls,
        ),
        cueLineErrorStdRad,
    )

    /**
     * The cue-line angles, as sorted disjoint intervals relative to [aim]'s aim direction, that pot the object ball of
     * [aim] into [pocket] through [window] with both paths clear of [otherBalls]: steps 1 to 3 of
     * [directionalMakeProbability]. They do not depend on the player's error; empty when the window is closed or
     * every angle is blocked. The probability of a pot under a normal cue-line error is [cueLineIntervalMass] of them.
     */
    fun directionalCueLineIntervals(
        aim: AimGeometry,
        pocket: PocketSpec,
        objectBallRadiusMeters: Double,
        cueBallRadiusMeters: Double,
        window: EntryWindow,
        otherBalls: List<Ball> = emptyList(),
    ): List<CueLineInterval> {
        if (aim.cueToGhostDistanceMeters <= 1e-6 || !window.isOpen) return emptyList()
        val contact = cueBallRadiusMeters + objectBallRadiusMeters
        val obstacles = obstaclesOf(aim, pocket, otherBalls)
        // 1. Object-ball directions, as angles from the window's base direction.
        val arcs = clearArcs(aim, pocket, objectBallRadiusMeters, window, obstacles)
        if (arcs.isEmpty()) return emptyList()

        // 2. Cue-line angles, relative to the aim line.
        var lines = arcs.mapNotNull { arc ->
            val a = cueLineOffsetFor(aim, window.direction(arc.lo), contact)
            val b = cueLineOffsetFor(aim, window.direction(arc.hi), contact)
            if (a == b) null else Span(minOf(a, b), maxOf(a, b))
        }.sortedBy { it.lo }
        if (obstacles.isEmpty()) return lines.map { CueLineInterval(it.lo, it.hi) }

        // 3. The cue ball's own path to the object ball.
        val cueOrigin = aim.cueBallPos
        val toObject = aim.objectBallPos - cueOrigin
        val cueDirection = { d: Double -> aim.aimDirection.rotate(d) }
        val toObjectContact = { u: Vec2 ->
            objectBallDirectionForCueLine(cueOrigin, aim.objectBallPos, u, contact)?.second?.distanceTo(cueOrigin)
                ?: Double.POSITIVE_INFINITY
        }
        for (ball in obstacles) {
            if (lines.isEmpty()) return emptyList()
            val reach = cueBallRadiusMeters + ball.radiusMeters
            val toBall = ball.position - cueOrigin
            if (toBall.length() - reach >= toObject.length()) continue
            val shadow = shadowOf(
                toObstacle = toBall,
                reach = reach,
                centre = aim.aimDirection.angleTo(toBall),
                domain = lines,
                direction = cueDirection,
                limit = toObjectContact,
                limitLowerBound = toObject.length() - contact,
                limitUpperBound = toObject.length(),
            )
            lines = subtract(lines, shadow)
        }

        return lines.map { CueLineInterval(it.lo, it.hi) }
    }

    /**
     * The balls of [otherBalls] that can be in the way of [aim]'s two paths into [pocket]: not a cue ball, not the
     * balls of the aim themselves, and not a ball whose centre is past the fall edge (it has dropped; one resting on the
     * shelf is in the way).
     */
    private fun obstaclesOf(aim: AimGeometry, pocket: PocketSpec, otherBalls: List<Ball>): List<Ball> =
        otherBalls.filter {
            !it.isCueBall &&
                it.position.distanceSquaredTo(aim.objectBallPos) > SAME_BALL_DISTANCE_SQ &&
                it.position.distanceSquaredTo(aim.cueBallPos) > SAME_BALL_DISTANCE_SQ &&
                !PocketGeometry.isPastFallEdge(it.position, pocket)
        }

    /**
     * Step 1 of [directionalCueLineIntervals]: the arcs of the open [window] that are left once the shadows of
     * [obstacles] are taken out, as angles from the window's base direction; empty once every direction is shadowed.
     * [onShadow] hears of each ball whose shadow takes some direction out, with the width it takes out.
     */
    private fun clearArcs(
        aim: AimGeometry,
        pocket: PocketSpec,
        objectBallRadiusMeters: Double,
        window: EntryWindow,
        obstacles: List<Ball>,
        onShadow: (ball: Ball, width: Double) -> Unit = { _, _ -> },
    ): List<Span> {
        var arcs = window.arcs.map { Span(it.lo, it.hi) }
        if (obstacles.isEmpty() || arcs.isEmpty()) return arcs
        val origin = aim.objectBallPos
        val toHole = pocket.holeCenter - origin
        val holeDistance = toHole.length()
        val toFallEdge = { u: Vec2 ->
            PocketEntry.distanceToFallEdge(origin, u, pocket) ?: toHole.dot(u).coerceAtLeast(0.0)
        }
        val widest = arcs.maxOf { maxOf(abs(it.lo), abs(it.hi)) }
        val nearest = minOf(holeDistance - pocket.holeRadiusMeters, holeDistance * cos(widest)).coerceAtLeast(0.0)
        for (ball in obstacles) {
            val reach = objectBallRadiusMeters + ball.radiusMeters
            val toBall = ball.position - origin
            if (toBall.length() - reach >= holeDistance) continue
            val shadow = shadowOf(
                toObstacle = toBall,
                reach = reach,
                centre = window.angleOf(toBall),
                domain = arcs,
                direction = window::direction,
                limit = toFallEdge,
                limitLowerBound = nearest,
                limitUpperBound = holeDistance,
            )
            val next = subtract(arcs, shadow)
            val removed = arcs.sumOf { it.hi - it.lo } - next.sumOf { it.hi - it.lo }
            if (removed > 0.0) onShadow(ball, removed)
            arcs = next
            if (arcs.isEmpty()) return emptyList()
        }
        return arcs
    }

    /**
     * The window of a pot at its planned stroke, for display: the edges of the pocketing interval around the aim line,
     * the entry window's width and how much of it other balls cover. See [potWindowFigures].
     *
     * [aimMarginLowRad] and [aimMarginHighRad] are the signed cue-line angles (radians, from the aim line, counter-clockwise
     * positive) at which the object ball stops dropping, so `aimMarginLowRad <= 0 <= aimMarginHighRad`; both `null` when
     * the aim line itself does not pot the ball. [pocketWindowRad] is the total width of the entry window seen from the
     * object ball; [windowShadowShare] the share of it, from `0` to `1`, that the shadows of other balls take out, and
     * [shadowingBallNumbers] the balls that cast them, in the order of the other balls given.
     */
    data class PotWindowFigures(
        val aimMarginLowRad: Double?,
        val aimMarginHighRad: Double?,
        val pocketWindowRad: Double,
        val windowShadowShare: Double,
        val shadowingBallNumbers: List<Int>,
    )

    /**
     * [PotWindowFigures] of [aim] into [pocket] for the stroke at [cueSpeedMps] with [tip], read at the planned speed
     * without any execution error: the object ball's arrival speed at the mouth line ([potArrivalSpeedMps]) picks the
     * entry window ([PocketEntry.window] at the nearer of the window speeds around it, [PocketEntry.knotsFor]), and
     * the pocketing intervals are those of [directionalCueLineIntervals] through it with [otherBalls] in the way. `null`
     * when the stroke does not bring the object ball to the mouth line, or the aim is not playable. No simulation is run.
     */
    fun potWindowFigures(
        table: TableSpec,
        targetBall: Ball,
        cueBallRadiusMeters: Double,
        pocket: PocketSpec,
        aim: AimGeometry,
        cueSpeedMps: Double,
        tip: TipOffset,
        otherBalls: List<Ball> = emptyList(),
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(table),
    ): PotWindowFigures? {
        if (!aim.isShotPlayable) return null
        val arrival = potArrivalSpeedMps(table, aim, cueSpeedMps, tip, mouthDistanceMeters(aim, pocket)) ?: return null
        val (lower, upper, upperShare) = PocketEntry.knotsFor(arrival)
        val knot = if (lower < 0 || upperShare >= 0.5) upper else lower
        val radius = targetBall.radiusMeters
        val window = windows.at(aim.objectBallPos, pocket, radius, knot)
        val width = window.widthRadians
        val shadowing = ArrayList<Int>()
        var shadowed = 0.0
        if (window.isOpen) {
            clearArcs(aim, pocket, radius, window, obstaclesOf(aim, pocket, otherBalls)) { ball, removed ->
                shadowing += ball.number
                shadowed += removed
            }
        }
        val intervals = directionalCueLineIntervals(aim, pocket, radius, cueBallRadiusMeters, window, otherBalls)
        val around = intervals.firstOrNull { it.lo <= 0.0 && 0.0 <= it.hi }
        return PotWindowFigures(
            aimMarginLowRad = around?.lo,
            aimMarginHighRad = around?.hi,
            pocketWindowRad = width,
            windowShadowShare = if (width > 1e-12) (shadowed / width).coerceIn(0.0, 1.0) else 0.0,
            shadowingBallNumbers = shadowing,
        )
    }

    /**
     * The probability that a normal cue-line error with standard deviation [cueLineErrorStdRad] (at least
     * [MIN_AIM_ERROR_STD_RAD]) falls in [intervals] (sorted, disjoint): step 4 of [directionalMakeProbability].
     */
    fun cueLineIntervalMass(intervals: List<CueLineInterval>, cueLineErrorStdRad: Double): Double {
        val sigma = cueLineErrorStdRad.coerceAtLeast(MIN_AIM_ERROR_STD_RAD)
        var total = 0.0
        for (interval in intervals) total += normalCdf(interval.hi / sigma) - normalCdf(interval.lo / sigma)
        return total.coerceIn(0.0, 1.0)
    }

    /** Squared distance below which a ball in the other-balls list is taken to be the cue ball or the object ball, m². */
    private const val SAME_BALL_DISTANCE_SQ: Double = 1e-12

    /** Points at which a cone that is only partly cut back by the distance limit is sampled. */
    private const val SHADOW_SAMPLES: Int = 24

    /** Bisection steps for an edge of a partly cut-back cone (the cone is at most pi wide, so 2^-40 of it). */
    private const val SHADOW_BISECTIONS: Int = 40

    /** A closed interval of angles, radians. */
    private class Span(val lo: Double, val hi: Double)

    /**
     * The angles in [domain] (sorted, disjoint spans of a parameter `t`; [direction] turns `t` into a unit vector, `t`
     * being the signed angle from a base direction) along which a ball starting at the origin touches a ball at
     * [toObstacle] (centres [reach] apart at contact) before travelling [limit] of that direction. [centre] is the
     * parameter of the direction to the obstacle. [limitLowerBound] and [limitUpperBound] bound [limit] over the
     * domain: a cone whose nearest contact is beyond the upper bound casts no shadow, one whose farthest contact is
     * inside the lower bound is shadowed whole.
     */
    private fun shadowOf(
        toObstacle: Vec2,
        reach: Double,
        centre: Double,
        domain: List<Span>,
        direction: (Double) -> Vec2,
        limit: (Vec2) -> Double,
        limitLowerBound: Double,
        limitUpperBound: Double,
    ): List<Span> {
        val distance = toObstacle.length()
        if (distance < 1e-12) return emptyList()
        val nearestContact = distance - reach
        if (nearestContact >= limitUpperBound) return emptyList()
        // A ball closer than the contact distance shadows every direction with a forward component toward it.
        val half = if (distance <= reach) PI / 2.0 else asin(reach / distance)
        val farthestContact = if (distance <= reach) 0.0 else sqrt(distance * distance - reach * reach)
        val wholeCone = farthestContact < limitLowerBound
        fun blocked(t: Double): Boolean {
            val u = direction(t)
            val along = toObstacle.dot(u)
            if (along <= 0.0) return false
            val lateralSq = toObstacle.lengthSquared() - along * along
            if (lateralSq >= reach * reach) return false
            return along - sqrt(reach * reach - lateralSq) < limit(u)
        }
        val result = ArrayList<Span>()
        // The cone may wrap past +-pi relative to the base direction.
        for (shift in doubleArrayOf(0.0, 2.0 * PI, -2.0 * PI)) {
            val coneLo = centre + shift - half
            val coneHi = centre + shift + half
            for (span in domain) {
                val lo = maxOf(coneLo, span.lo)
                val hi = minOf(coneHi, span.hi)
                if (hi <= lo) continue
                if (wholeCone) {
                    result += Span(lo, hi)
                    continue
                }
                var runStart = if (blocked(lo)) lo else Double.NaN
                var previous = lo
                var previousBlocked = !runStart.isNaN()
                for (i in 1..SHADOW_SAMPLES) {
                    val t = lo + (hi - lo) * i / SHADOW_SAMPLES
                    val isBlocked = blocked(t)
                    if (isBlocked != previousBlocked) {
                        val edge = bisectEdge(previous, t, previousBlocked, ::blocked)
                        if (isBlocked) runStart = edge else result += Span(runStart, edge)
                    }
                    previous = t
                    previousBlocked = isBlocked
                }
                if (previousBlocked) result += Span(runStart, hi)
            }
        }
        return result
    }

    /** The point between [a] (where [blocked] is [blockedAtA]) and [b] (where it is not) at which it changes. */
    private fun bisectEdge(a: Double, b: Double, blockedAtA: Boolean, blocked: (Double) -> Boolean): Double {
        var lo = a
        var hi = b
        repeat(SHADOW_BISECTIONS) {
            val mid = 0.5 * (lo + hi)
            if (blocked(mid) == blockedAtA) lo = mid else hi = mid
        }
        return 0.5 * (lo + hi)
    }

    /** [spans] (sorted, disjoint) with every interval of [cuts] removed. */
    private fun subtract(spans: List<Span>, cuts: List<Span>): List<Span> {
        if (cuts.isEmpty()) return spans
        var current = spans
        for (cut in cuts) {
            val next = ArrayList<Span>(current.size + 1)
            for (span in current) {
                if (cut.hi <= span.lo || cut.lo >= span.hi) {
                    next += span
                    continue
                }
                if (cut.lo > span.lo) next += Span(span.lo, cut.lo)
                if (cut.hi < span.hi) next += Span(cut.hi, span.hi)
            }
            current = next
        }
        return current
    }

    /**
     * An upper bound on [makeProbability] of [aim] into [pocket] for any stroke and tip of a player at any speed whose
     * cue-line spread ([PlayerProfile.cueLineSpreadAt]) is at least [minCueLineSpreadRad]: callers pass the spread of the
     * slowest stroke the search may try, not the spread at the reference speed, which a softer stroke undercuts.
     * [makeProbability] is a weighted mean of [directionalMakeProbability] values, each the normal mass of cue-line
     * angles inside one or more intervals nested in the span of the pocket's [PocketEntry.mouthSpan] (every entry
     * window at any arrival speed lies inside it). The normal mass of an interval of width `w` is largest when it is
     * centred, `2 Phi(w / 2 sigma) - 1`, and falls as `sigma` grows; the cue-line error is never below the spread of
     * its speed (side spin only adds to it), and that never falls as the speed rises. So that value, for the mouth
     * span and the smallest spread, bounds the make probability whatever the aim's centre (a throw-compensated aim
     * included) and whatever the other balls. [BOUND_SLACK] is added so that the bound also holds for the computed
     * values, whose [normalCdf] terms each carry an error of up to 1.5e-7.
     */
    fun makeProbabilityUpperBound(
        aim: AimGeometry,
        pocket: PocketSpec,
        objectBallRadiusMeters: Double,
        cueBallRadiusMeters: Double,
        minCueLineSpreadRad: Double,
    ): Double {
        val span = PocketEntry.mouthSpan(aim.objectBallPos, pocket)
        val arc = span.arcs.firstOrNull() ?: return 0.0
        val contact = cueBallRadiusMeters + objectBallRadiusMeters
        val hi = cueLineOffsetFor(aim, span.direction(arc.hi), contact)
        val lo = cueLineOffsetFor(aim, span.direction(arc.lo), contact)
        val sigma = minCueLineSpreadRad.coerceAtLeast(MIN_AIM_ERROR_STD_RAD)
        return (2.0 * normalCdf(0.5 * abs(hi - lo) / sigma) - 1.0 + BOUND_SLACK).coerceIn(0.0, 1.0)
    }

    /**
     * A tighter upper bound than [makeProbabilityUpperBound] (same arguments and the same reasoning), from the entry
     * windows themselves rather than the mouth span: the largest, over the window speeds
     * ([PocketEntry.ARRIVAL_SPEED_KNOTS_MPS]), of `2 Phi(w / 2 sigma) - 1` with `w` the total width of the cue-line
     * angles that send the object ball into that window. A stroke's make probability is a weighted mean of the masses
     * of such angle sets (with weights summing to at most one), and a set of total width `w` holds at most the mass of
     * a centred interval of width `w`. It costs every window of the ball ([windows] keeps them for the strokes after).
     */
    fun makeProbabilityUpperBound(
        aim: AimGeometry,
        pocket: PocketSpec,
        objectBallRadiusMeters: Double,
        cueBallRadiusMeters: Double,
        minCueLineSpreadRad: Double,
        windows: PocketEntry.Cache,
    ): Double {
        if (aim.cueToGhostDistanceMeters <= 1e-6) return 0.0
        val contact = cueBallRadiusMeters + objectBallRadiusMeters
        var widest = 0.0
        for (knot in PocketEntry.ARRIVAL_SPEED_KNOTS_MPS.indices) {
            val window = windows.at(aim.objectBallPos, pocket, objectBallRadiusMeters, knot)
            var width = 0.0
            for (arc in window.arcs) {
                val hi = cueLineOffsetFor(aim, window.direction(arc.hi), contact)
                width += abs(hi - cueLineOffsetFor(aim, window.direction(arc.lo), contact))
            }
            widest = max(widest, width)
        }
        val sigma = minCueLineSpreadRad.coerceAtLeast(MIN_AIM_ERROR_STD_RAD)
        return (2.0 * normalCdf(0.5 * widest / sigma) - 1.0 + BOUND_SLACK).coerceIn(0.0, 1.0)
    }

    /** Added to [makeProbabilityUpperBound]: far above the rounding of a sum of a few [normalCdf] differences. */
    private const val BOUND_SLACK: Double = 1e-5

    /** Standard normal cumulative distribution (Abramowitz and Stegun 7.1.26 for erf, absolute error below 1.5e-7). */
    internal fun normalCdf(x: Double): Double {
        val z = abs(x) / sqrt(2.0)
        val t = 1.0 / (1.0 + 0.3275911 * z)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
        val erf = 1.0 - poly * exp(-z * z)
        return if (x >= 0.0) 0.5 * (1.0 + erf) else 0.5 * (1.0 - erf)
    }

    /**
     * Make probability of [aim] into [pocket] for a stroke at [cueSpeedMps] with [tip]: [directionalMakeProbability]
     * at the cue-line error of [cueLineErrorStdRad], averaged over the player's speed error (three-point Gauss-Hermite
     * rule) with each speed's reach (the object ball must get to the mouth line) and the entry window of the speed it
     * arrives at (in which a ball that dies on the shelf is a miss). [otherBalls] are the balls on the table, passed on
     * to [directionalMakeProbability] so that a ball beside either path narrows the window. [windows] keeps the entry
     * windows worked out, for a caller that asks about the same ball again.
     *
     * It is [makeProbabilityOfNodes] of [makeSpeedNodes] at the cue-line error of [cueLineErrorStdRad]; a caller that
     * tries many cue-line errors on one stroke builds the nodes once.
     */
    fun makeProbability(
        table: TableSpec,
        targetBall: Ball,
        cueBallRadiusMeters: Double,
        pocket: PocketSpec,
        aim: AimGeometry,
        cueSpeedMps: Double,
        tip: TipOffset,
        playerProfile: PlayerProfile,
        otherBalls: List<Ball> = emptyList(),
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(table),
    ): Double {
        if (!aim.isShotPlayable) return 0.0
        val nodes = makeSpeedNodes(
            table = table,
            targetBall = targetBall,
            cueBallRadiusMeters = cueBallRadiusMeters,
            pocket = pocket,
            aim = aim,
            cueSpeedMps = cueSpeedMps,
            tip = tip,
            speedErrorFraction = speedErrorFraction(playerProfile),
            otherBalls = otherBalls,
            windows = windows,
        )
        return makeProbabilityOfNodes(nodes, cueLineErrorStdRad(playerProfile, aim, cueSpeedMps, tip, table))
    }

    /**
     * One part of a speed of the speed-error integral of [makeProbability]: the [weight] it carries, the stroke speed
     * [speedMps] of its Gauss-Hermite node, the [arrivalSpeedMps] at which the object ball reaches the mouth line, the
     * arrival speed [windowSpeedMps] whose entry window ([PocketEntry.window]) it uses, and the cue-line angle
     * [intervals] that pot the ball through that window. A node's arrival speed falls between two of the speeds at
     * which windows are worked out ([PocketEntry.ARRIVAL_SPEED_KNOTS_MPS]) and is split between them in proportion
     * ([PocketEntry.knotsFor]), so its weight is shared by up to two parts.
     */
    class MakeSpeedNode(
        val weight: Double,
        val speedMps: Double,
        val arrivalSpeedMps: Double,
        val windowSpeedMps: Double,
        val intervals: List<CueLineInterval>,
    )

    /** Number of nodes of the speed-error integral. */
    const val SPEED_NODE_COUNT: Int = 3

    /** Weight of node [index] (`0 until` [SPEED_NODE_COUNT]) of the speed-error integral. */
    fun speedNodeWeight(index: Int): Double = SPEED_WEIGHTS[index]

    /**
     * Speed of node [index] of the speed-error integral for a stroke at [cueSpeedMps] whose speed has the standard
     * deviation [speedErrorFraction] of it: `v (1 + z sigma)` at the node's `z`, at least `0.05` m/s.
     */
    fun speedNodeSpeedMps(cueSpeedMps: Double, index: Int, speedErrorFraction: Double): Double =
        (cueSpeedMps * (1.0 + SPEED_NODES[index] * speedErrorFraction)).coerceAtLeast(0.05)

    /**
     * Distance, in metres, the object ball of [aim] rolls along its aimed line before its centre crosses [pocket]'s
     * mouth line (the line between the jaw tips), where its arrival speed is taken; `0.0` for a ball already past it.
     */
    fun mouthDistanceMeters(aim: AimGeometry, pocket: PocketSpec): Double =
        PocketEntry.distanceToMouthLine(aim.objectBallPos, aim.objectBallDirection, pocket) ?: 0.0

    /**
     * Speed, in m/s, at which the object ball of [aim] reaches the pocket's mouth line ([mouthDistanceMeters] from it)
     * after a stroke at [speedMps] with [tip], or `null` when the cue ball stops short of the object ball, meets it
     * too softly (`0.03` m/s or less) or the object ball would stop before the line. The object ball leaves the contact
     * as it does in the simulation ([SpinPhysics.computePostImpactCueState]: the share of the impulse, the throw and the
     * spin the friction hands it) and slides, then rolls, by [BallMotion].
     */
    fun potArrivalSpeedMps(
        table: TableSpec,
        aim: AimGeometry,
        speedMps: Double,
        tip: TipOffset,
        mouthDistanceMeters: Double,
    ): Double? {
        val pre = SpinPhysics.computePreImpactCueState(speedMps, tip, aim.cueToGhostDistanceMeters, table)
        if (pre.state == SpinPhysics.ImpactSpinState.STOPPED_SHORT || pre.impactSpeedMps <= 0.03) return null
        var state = SpinPhysics.computePostImpactCueState(aim, speedMps, tip, table).objectBall
        val motion = BallMotion(table.cloth)
        var remaining = mouthDistanceMeters.coerceAtLeast(0.0)
        repeat(3) {
            if (motion.phaseOf(state) == BallMotionPhase.STATIONARY) return null
            val t = motion.timeToTravelStraight(state, remaining)
            if (t != null) return motion.velocityAt(state, t).length()
            val end = motion.endOfPhase(state)
            remaining -= end.position.distanceTo(state.position)
            state = end
        }
        return null
    }

    /**
     * The nodes of the speed-error integral of [makeProbability] for [aim] into [pocket] at [cueSpeedMps] with [tip]
     * when the player's speed has the standard deviation [speedErrorFraction] of the intended speed
     * ([speedErrorFraction] of a profile): for each of the three speeds that reaches the mouth line, its share at each of
     * the two window speeds around its arrival speed ([MakeSpeedNode]); a speed that does not reach the mouth line is
     * left out and adds nothing, and so is one too slow to cross the shelf (it would hang in the jaws). The cue-line
     * angle intervals of a node do not depend on the cue-line error, so the
     * probability under any error is [makeProbabilityOfNodes]. Empty when [aim] is not playable. [windows] keeps the
     * entry windows worked out.
     */
    fun makeSpeedNodes(
        table: TableSpec,
        targetBall: Ball,
        cueBallRadiusMeters: Double,
        pocket: PocketSpec,
        aim: AimGeometry,
        cueSpeedMps: Double,
        tip: TipOffset,
        speedErrorFraction: Double,
        otherBalls: List<Ball> = emptyList(),
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(table),
    ): List<MakeSpeedNode> {
        if (!aim.isShotPlayable) return emptyList()
        val toMouth = mouthDistanceMeters(aim, pocket)
        val radius = targetBall.radiusMeters
        val intervalsByKnot = HashMap<Int, List<CueLineInterval>>()
        val shelfDeceleration = table.cloth.rollingResistanceMuR.coerceAtLeast(1e-4) * MotionPhysics.GRAVITY_M_S2
        val nodes = ArrayList<MakeSpeedNode>(2 * SPEED_NODE_COUNT)
        for (i in 0 until SPEED_NODE_COUNT) {
            val speed = speedNodeSpeedMps(cueSpeedMps, i, speedErrorFraction)
            val arrival = potArrivalSpeedMps(table, aim, speed, tip, toMouth) ?: continue
            // Every line from the mouth line to the fall edge is at least the shelf deep: a ball that cannot roll that
            // far dies on the shelf whatever its line, and a jaw contact only costs it more speed.
            if (arrival * arrival <= 2.0 * shelfDeceleration * pocket.shelfDepthMeters) continue
            val (lower, upper, upperShare) = PocketEntry.knotsFor(arrival)
            for ((knot, share) in arrayOf(lower to 1.0 - upperShare, upper to upperShare)) {
                if (knot < 0 || share <= 0.0) continue
                val intervals = intervalsByKnot.getOrPut(knot) {
                    val window = windows.at(aim.objectBallPos, pocket, radius, knot)
                    directionalCueLineIntervals(aim, pocket, radius, cueBallRadiusMeters, window, otherBalls)
                }
                nodes += MakeSpeedNode(
                    weight = SPEED_WEIGHTS[i] * share,
                    speedMps = speed,
                    arrivalSpeedMps = arrival,
                    windowSpeedMps = PocketEntry.ARRIVAL_SPEED_KNOTS_MPS[knot],
                    intervals = intervals,
                )
            }
        }
        return nodes
    }

    /**
     * The make probability of a stroke whose [makeSpeedNodes] are [nodes] under the cue-line error
     * [cueLineErrorStdRad]: the sum, over the nodes, of the weight times [cueLineIntervalMass], in `0..1`.
     */
    fun makeProbabilityOfNodes(nodes: List<MakeSpeedNode>, cueLineErrorStdRad: Double): Double {
        var total = 0.0
        for (node in nodes) total += node.weight * cueLineIntervalMass(node.intervals, cueLineErrorStdRad)
        return total.coerceIn(0.0, 1.0)
    }

    /**
     * Evaluates make probability ([makeProbability], with the other balls of [layout] narrowing the window), scratch
     * probability, the cue-ball landing cloud and what the cloud's misses are under the rules for [aim] executed at
     * [cueSpeedMps] with [tip] under [playerProfile]'s errors. [ShotUncertaintyResult.targetBallPotted] is true only when
     * the nominal stroke reaches the target and pots it in [pocket]. [legalFirstBallNumbers] and [ruleSet] are as for
     * [evaluateShotUncertaintyIf].
     */
    fun evaluateShotUncertainty(
        layout: TableLayout,
        targetBall: Ball,
        pocket: PocketSpec,
        aim: GhostBallAim,
        cueSpeedMps: Double,
        tip: TipOffset,
        playerProfile: PlayerProfile = PlayerProfile(),
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(layout.table),
        legalFirstBallNumbers: Set<Int>? = null,
        ruleSet: RuleSet = RuleSet.WPA,
    ): ShotUncertaintyResult = evaluateShotUncertaintyIf(
        layout, targetBall, pocket, aim, cueSpeedMps, tip, playerProfile,
        keepNominal = { true },
        maxScratchProbability = Double.POSITIVE_INFINITY,
        windows = windows,
        legalFirstBallNumbers = legalFirstBallNumbers,
        ruleSet = ruleSet,
    ) ?: error("Unreachable: no filter rejects the shot")

    /**
     * [evaluateShotUncertainty], stopping early with `null` when the nominal simulation fails [keepNominal] (checked
     * before the eight perturbed simulations are run) or once the scratch weight of the landing cloud reaches
     * [maxScratchProbability]. Every result it returns is the one [evaluateShotUncertainty] would return.
     *
     * [legalFirstBallNumbers] are the balls the rules allow the cue ball to meet first; a perturbed point whose cue line
     * meets another ball before the target is then a wrong-ball-first miss. `null` leaves the first contact unjudged. The
     * misses are read under [ruleSet].
     *
     * [nominalSimulation], when given, is the nominal stroke's simulation already run on [layout] (it does not depend on
     * the player), and is used instead of running it again.
     */
    internal fun evaluateShotUncertaintyIf(
        layout: TableLayout,
        targetBall: Ball,
        pocket: PocketSpec,
        aim: GhostBallAim,
        cueSpeedMps: Double,
        tip: TipOffset,
        playerProfile: PlayerProfile,
        keepNominal: (PostShotTableSimulation) -> Boolean,
        maxScratchProbability: Double,
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(layout.table),
        legalFirstBallNumbers: Set<Int>? = null,
        ruleSet: RuleSet = RuleSet.WPA,
        nominalSimulation: PostShotTableSimulation? = null,
    ): ShotUncertaintyResult? {
        val table = layout.table
        val cueBallRadius = layout.cueBall()?.radiusMeters ?: table.ballRadiusMeters
        val sigmaAim = cueLineErrorStdRad(playerProfile, aim, cueSpeedMps, tip, table)
        val sigmaSpeedFrac = speedErrorFraction(playerProfile)

        val stencil = listOf(
            SigmaOffset(0.0, 0.0, 0.0, 0.0, SIGMA_WEIGHTS[0]),
            SigmaOffset(1.35 * sigmaAim, 0.0, 0.0, 0.0, SIGMA_WEIGHTS[1]),
            SigmaOffset(-1.35 * sigmaAim, 0.0, 0.0, 0.0, SIGMA_WEIGHTS[2]),
            SigmaOffset(0.0, 1.35 * sigmaSpeedFrac, 0.0, 0.0, SIGMA_WEIGHTS[3]),
            SigmaOffset(0.0, -1.35 * sigmaSpeedFrac, 0.0, 0.0, SIGMA_WEIGHTS[4]),
            SigmaOffset(0.85 * sigmaAim, 0.85 * sigmaSpeedFrac, 0.05, 0.0, SIGMA_WEIGHTS[5]),
            SigmaOffset(-0.85 * sigmaAim, -0.85 * sigmaSpeedFrac, -0.05, 0.0, SIGMA_WEIGHTS[6]),
            SigmaOffset(-0.85 * sigmaAim, 0.85 * sigmaSpeedFrac, 0.0, 0.05, SIGMA_WEIGHTS[7]),
            SigmaOffset(0.85 * sigmaAim, -0.85 * sigmaSpeedFrac, 0.0, -0.05, SIGMA_WEIGHTS[8]),
        )

        val contactDist = cueBallRadius + targetBall.radiusMeters
        val nominalSquirt = SpinPhysics.computeSquirtAngleRadians(tip, playerProfile.shaftType)
        val nominal = nominalSimulation ?: TableCollisionSimulator.simulatePostImpact(
            layout = layout,
            targetBall = targetBall,
            aim = aim,
            cueSpeedMps = cueSpeedMps,
            tip = tip,
        )
        if (!keepNominal(nominal)) return null

        val landingCloud = ArrayList<Vec2>(stencil.size)
        val scratchedAtPoint = ArrayList<Boolean>(stencil.size)
        val missKinds = ArrayList<MissKind?>(stencil.size)
        val cueBall = layout.cueBall()
        var nominalTrajectory: CueBallTrajectory? = null
        var nominalStop = aim.ghostBallCenter
        var weightedScratchProb = 0.0
        var meanX = 0.0
        var meanY = 0.0
        var nonScratchWeightSum = 0.0
        var nonScratchX = 0.0
        var nonScratchY = 0.0
        val maxStopX = (table.lengthMeters - cueBallRadius).coerceAtLeast(cueBallRadius)
        val maxStopY = (table.widthMeters - cueBallRadius).coerceAtLeast(cueBallRadius)

        for ((index, point) in stencil.withIndex()) {
            val perturbedSpeed = (cueSpeedMps * (1.0 + point.dSpeedFrac)).coerceAtLeast(0.30)
            val perturbedTip = TipOffset(
                sideRatio = tip.sideRatio + point.dSideRatio,
                verticalRatio = tip.verticalRatio + point.dVertRatio,
                elevationRadians = tip.elevationRadians,
            )
            val perturbedAim = if (index == 0) {
                aim
            } else {
                // A different side tip squirts the cue ball by a different amount: that, too, turns the cue line.
                val squirtChange = SpinPhysics.computeSquirtAngleRadians(perturbedTip, playerProfile.shaftType) - nominalSquirt
                perturbedAimFor(aim, point.dAimRad + squirtChange, contactDist)
            }

            val simulation = when {
                index == 0 -> nominal
                else -> TableCollisionSimulator.simulatePostImpact(
                    layout = layout,
                    targetBall = targetBall,
                    aim = perturbedAim,
                    cueSpeedMps = perturbedSpeed,
                    tip = perturbedTip,
                )
            }
            val trajectory = simulation.cueBallTrajectory
            if (index == 0) {
                nominalTrajectory = trajectory
            }
            missKinds += if (pottedAsIntended(simulation, pocket)) {
                null
            } else {
                val firstBall = if (index == 0 || legalFirstBallNumbers == null || cueBall == null) {
                    null
                } else {
                    StrokeSampler.ballMetFirst(
                        layout, cueBall, perturbedAim.aimDirection, targetBall.id, perturbedAim.cueToGhostDistanceMeters,
                    )?.ball
                }
                val firstLegal = firstBall == null || legalFirstBallNumbers?.contains(firstBall.number) != false
                LegalShotRules.missKind(simulation, table, firstLegal, ruleSet)
            }

            val rawStop = if (index == 0) {
                nominal.resultingLayout.cueBall()?.position
                    ?: trajectory.points.lastOrNull()
                    ?: perturbedAim.ghostBallCenter
            } else {
                trajectory.points.lastOrNull() ?: perturbedAim.ghostBallCenter
            }
            val stopPos = Vec2(
                x = rawStop.x.coerceIn(cueBallRadius, maxStopX),
                y = rawStop.y.coerceIn(cueBallRadius, maxStopY),
            )
            if (index == 0) {
                nominalStop = stopPos
            }
            landingCloud += stopPos
            meanX += point.weight * stopPos.x
            meanY += point.weight * stopPos.y

            val didScratch = trajectory.hitsScratchPocket != null
            scratchedAtPoint += didScratch
            if (didScratch) {
                weightedScratchProb += point.weight
                if (weightedScratchProb >= maxScratchProbability) return null
            } else {
                nonScratchWeightSum += point.weight
                nonScratchX += point.weight * stopPos.x
                nonScratchY += point.weight * stopPos.y
            }
        }

        val useNonScratchOnly = nonScratchWeightSum > 1e-6
        val resolvedMeanX = if (useNonScratchOnly) nonScratchX / nonScratchWeightSum else meanX
        val resolvedMeanY = if (useNonScratchOnly) nonScratchY / nonScratchWeightSum else meanY
        val meanLanding = Vec2(
            x = resolvedMeanX.coerceIn(cueBallRadius, maxStopX),
            y = resolvedMeanY.coerceIn(cueBallRadius, maxStopY),
        )
        var meanSqDist = 0.0
        var spreadWeightSum = 0.0
        for (i in stencil.indices) {
            if (useNonScratchOnly && scratchedAtPoint[i]) continue
            val w = stencil[i].weight
            meanSqDist += w * landingCloud[i].distanceSquaredTo(meanLanding)
            spreadWeightSum += w
        }
        val rmsSq = if (spreadWeightSum > 1e-6) meanSqDist / spreadWeightSum else meanSqDist
        val spreadRadius = max(1.96 * sqrt(rmsSq), meanLanding.distanceTo(nominalStop))

        val targetPottedNominally = pottedAsIntended(nominal, pocket)
        var missWeight = 0.0
        var foulWeight = 0.0
        for ((i, kind) in missKinds.withIndex()) {
            if (kind == null) continue
            missWeight += stencil[i].weight
            if (kind.isFoul) foulWeight += stencil[i].weight
        }

        val makeProbability = strokeMakeProbability(
            layout = layout,
            targetBall = targetBall,
            pocket = pocket,
            aim = aim,
            cueSpeedMps = cueSpeedMps,
            tip = tip,
            playerProfile = playerProfile,
            nominal = nominal,
            windows = windows,
        )

        val resolvedNominal = nominalTrajectory ?: SpinPhysics.traceCueBallPathWithSpin(
            aim = aim,
            cueSpeedMps = cueSpeedMps,
            tip = tip,
            table = table,
            ballRadiusMeters = cueBallRadius,
        )

        return ShotUncertaintyResult(
            makeProbability = makeProbability,
            scratchProbability = weightedScratchProb.coerceIn(0.0, 1.0),
            nominalTrajectory = resolvedNominal,
            landingCloud = landingCloud,
            meanLandingPosition = meanLanding,
            landingSpreadRadiusMeters = spreadRadius,
            postShotSimulation = nominal,
            nominalLandingPosition = nominalStop,
            targetBallPotted = targetPottedNominally,
            landingCloudScratched = scratchedAtPoint,
            landingCloudMissKinds = missKinds,
            foulOnMissProbability = if (missWeight > 0.0) (foulWeight / missWeight).coerceIn(0.0, 1.0) else null,
            // The weights fall along the cloud's order, so its first miss is the nominal one or the heaviest.
            nominalMissKind = missKinds.firstOrNull { it != null },
        )
    }

    /**
     * Whether [simulation] has the cue ball reach the target and the target drop in [pocket] (not in another pocket).
     */
    internal fun pottedAsIntended(simulation: PostShotTableSimulation, pocket: PocketSpec): Boolean =
        simulation.targetBallPotted &&
            !simulation.cueBallStoppedBeforeImpact &&
            (simulation.targetBallTrajectory?.pocketedIn ?: pocket.id) == pocket.id

    /**
     * Whether the object ball of [simulation] touched another ball after the cue ball sent it off (a kiss): another
     * object ball, or the cue ball again. Its line then is not the straight one [makeProbability] assumes.
     */
    fun isKissed(simulation: PostShotTableSimulation): Boolean =
        simulation.targetBallTrajectory?.ballContactIds?.isNotEmpty() == true

    /**
     * Whether [objectBall], sent along [aim]'s object-ball line, would touch one of [balls] (other than itself and the
     * cue ball, which moves away) before its centre reaches [pocket]'s fall edge, or the aim point when that line misses
     * the edge: the cheap test, before any simulation, for a stroke that may be a kiss. Any overlap counts, unlike
     * [AimGeometry.isObjectToPocketClear], which allows [GhostBallAiming.DEFAULT_CLEARANCE_MARGIN_METERS] and stops
     * at the aim point.
     */
    fun objectPathMeetsBall(aim: AimGeometry, pocket: PocketSpec, objectBall: Ball, balls: List<Ball>): Boolean {
        val reach = PocketEntry.distanceToFallEdge(aim.objectBallPos, aim.objectBallDirection, pocket)
            ?: aim.objectToPocketDistanceMeters
        val end = aim.objectBallPos + aim.objectBallDirection * reach
        val others = balls.filter { !it.isCueBall && it.id != objectBall.id }
        if (others.isEmpty()) return false
        return !GhostBallAiming.isSegmentClear(aim.objectBallPos, end, objectBall.radiusMeters, others, 0.0)
    }

    /**
     * Make probability of the stroke at [cueSpeedMps] with [tip] along [aim] whose nominal simulation is [nominal]:
     * [simulatedMakeProbability] when the object ball meets another ball in it ([isKissed]), else the closed form
     * [makeProbability] with the other balls of [layout] narrowing the window.
     */
    internal fun strokeMakeProbability(
        layout: TableLayout,
        targetBall: Ball,
        pocket: PocketSpec,
        aim: GhostBallAim,
        cueSpeedMps: Double,
        tip: TipOffset,
        playerProfile: PlayerProfile,
        nominal: PostShotTableSimulation?,
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(layout.table),
    ): Double = if (nominal != null && isKissed(nominal)) {
        simulatedMakeProbability(layout, targetBall, pocket, aim, cueSpeedMps, tip, playerProfile, nominal)
    } else {
        makeProbability(
            table = layout.table,
            targetBall = targetBall,
            cueBallRadiusMeters = layout.cueBall()?.radiusMeters ?: layout.table.ballRadiusMeters,
            pocket = pocket,
            aim = aim,
            cueSpeedMps = cueSpeedMps,
            tip = tip,
            playerProfile = playerProfile,
            otherBalls = layout.balls,
            windows = windows,
        )
    }

    /** Half-width, in standard deviations of the cue-line error, of the cue lines [simulatedMakeProbability] scans. */
    private const val KISS_SCAN_HALF_WIDTH_SIGMA: Double = 3.0

    /** Spacing, in standard deviations of the cue-line error, of the cue lines [simulatedMakeProbability] scans. */
    private const val KISS_SCAN_STEP_SIGMA: Double = 0.5

    /** Halvings that locate each change between a pot and a miss in [simulatedMakeProbability]. */
    private const val KISS_EDGE_BISECTIONS: Int = 5

    /**
     * Make probability of a stroke whose object ball meets another ball on its way to [pocket] (a kiss, [isKissed]),
     * from the table simulation instead of the closed form, which follows the object ball along a straight line: the
     * same three-point Gauss-Hermite rule over the speed error as [makeProbability], and at each speed the normal mass,
     * under the cue-line error of [cueLineErrorStdRad], of the cue lines whose simulated object ball drops in [pocket]
     * ([pottedAsIntended]; a line that misses the object ball is a miss). The lines are scanned every
     * [KISS_SCAN_STEP_SIGMA] standard deviations over ±[KISS_SCAN_HALF_WIDTH_SIGMA], and each change from a pot to a
     * miss between two of them is located by [KISS_EDGE_BISECTIONS] halvings (to 1/64 of a standard deviation). A run
     * of pots that reaches the end of the scan is taken to go on beyond it, and a set of pots narrower than the scan
     * step that falls between two scanned lines is not seen. [nominal], the simulation of the stroke itself (no error,
     * the middle speed), is reused. A call costs about 70 table simulations.
     */
    internal fun simulatedMakeProbability(
        layout: TableLayout,
        targetBall: Ball,
        pocket: PocketSpec,
        aim: GhostBallAim,
        cueSpeedMps: Double,
        tip: TipOffset,
        playerProfile: PlayerProfile,
        nominal: PostShotTableSimulation? = null,
    ): Double {
        val table = layout.table
        val cueRadius = layout.cueBall()?.radiusMeters ?: table.ballRadiusMeters
        val contactDist = cueRadius + targetBall.radiusMeters
        val sigma = cueLineErrorStdRad(playerProfile, aim, cueSpeedMps, tip, table).coerceAtLeast(MIN_AIM_ERROR_STD_RAD)
        val speedError = speedErrorFraction(playerProfile)
        var total = 0.0
        for (node in 0 until SPEED_NODE_COUNT) {
            val speed = speedNodeSpeedMps(cueSpeedMps, node, speedError)
            val middle = SPEED_NODES[node] == 0.0
            total += SPEED_WEIGHTS[node] * potMass { offsetSigma ->
                if (offsetSigma == 0.0 && middle && nominal != null) {
                    pottedAsIntended(nominal, pocket)
                } else {
                    val turned = if (offsetSigma == 0.0) aim else aimForCueLineOffset(aim, offsetSigma * sigma, contactDist)
                    turned != null && pottedAsIntended(
                        TableCollisionSimulator.simulatePostImpact(layout, targetBall, turned, speed, tip),
                        pocket,
                    )
                }
            }
        }
        return total.coerceIn(0.0, 1.0)
    }

    /**
     * Standard normal mass of the offsets (in standard deviations) at which [pots] is true, scanned and bisected as
     * [simulatedMakeProbability] describes.
     */
    private fun potMass(pots: (Double) -> Boolean): Double {
        val count = (2.0 * KISS_SCAN_HALF_WIDTH_SIGMA / KISS_SCAN_STEP_SIGMA).toInt() + 1
        val offsets = DoubleArray(count) { -KISS_SCAN_HALF_WIDTH_SIGMA + KISS_SCAN_STEP_SIGMA * it }
        val hits = BooleanArray(count) { pots(offsets[it]) }
        var mass = 0.0
        var runStart = if (hits[0]) Double.NEGATIVE_INFINITY else Double.NaN
        for (k in 1 until count) {
            if (hits[k] == hits[k - 1]) continue
            var lo = offsets[k - 1]
            var hi = offsets[k]
            repeat(KISS_EDGE_BISECTIONS) {
                val mid = 0.5 * (lo + hi)
                if (pots(mid) == hits[k - 1]) lo = mid else hi = mid
            }
            val edge = 0.5 * (lo + hi)
            if (hits[k]) {
                runStart = edge
            } else {
                mass += normalCdf(edge) - cdfFrom(runStart)
            }
        }
        if (hits[count - 1]) mass += 1.0 - cdfFrom(runStart)
        return mass.coerceIn(0.0, 1.0)
    }

    private fun cdfFrom(x: Double): Double = if (x == Double.NEGATIVE_INFINITY) 0.0 else normalCdf(x)

    /**
     * [aim] with the cue line turned by [cueLineOffsetRad]: the cue ball meets the object ball where that line first
     * comes within a contact distance of it, and the object ball leaves along the line of centres there; `null` when
     * the turned line misses the object ball.
     */
    private fun aimForCueLineOffset(aim: GhostBallAim, cueLineOffsetRad: Double, contactDist: Double): GhostBallAim? {
        val line = aim.aimDirection.rotate(cueLineOffsetRad)
        val (objectDir, ghost) = objectBallDirectionForCueLine(aim.cueBallPos, aim.objectBallPos, line, contactDist)
            ?: return null
        return aimThrough(aim, objectDir, ghost)
    }

    /**
     * [aim] with the cue line turned by [cueLineOffsetRad]: the cue ball meets the object ball where that line first
     * comes within a contact distance of it, and the object ball leaves along the line of centres there. A line that
     * would miss is held at the grazing cut.
     */
    private fun perturbedAimFor(aim: GhostBallAim, cueLineOffsetRad: Double, contactDist: Double): GhostBallAim {
        val line = aim.aimDirection.rotate(cueLineOffsetRad)
        val hit = objectBallDirectionForCueLine(aim.cueBallPos, aim.objectBallPos, line, contactDist)
        val (objectDir, ghost) = hit ?: run {
            // Missed: keep the grazing contact on the side the line turned to.
            val toObject = (aim.objectBallPos - aim.cueBallPos)
            val half = asin((contactDist * kotlin.math.sin(GRAZING_CUT_RAD) / toObject.length()).coerceIn(0.0, 1.0))
            val centre = aim.aimDirection.angleTo(toObject.normalized())
            val clamped = if (cueLineOffsetRad > centre) centre + half * 0.999 else centre - half * 0.999
            objectBallDirectionForCueLine(aim.cueBallPos, aim.objectBallPos, aim.aimDirection.rotate(clamped), contactDist)
                ?: (aim.objectBallDirection to aim.ghostBallCenter)
        }
        return aimThrough(aim, objectDir, ghost)
    }

    /** [aim] with the cue ball meeting the object ball at [ghost] and the object ball leaving along [objectDir]. */
    private fun aimThrough(aim: GhostBallAim, objectDir: Vec2, ghost: Vec2): GhostBallAim {
        val toGhost = ghost - aim.cueBallPos
        val aimDir = toGhost.normalized()
        return aim.copy(
            ghostBallCenter = ghost,
            aimDirection = aimDir,
            objectBallDirection = objectDir,
            cutAngleRadians = aimDir.angleTo(objectDir).coerceIn(-MAX_PERTURBED_CUT_RAD, MAX_PERTURBED_CUT_RAD),
            cueToGhostDistanceMeters = toGhost.length(),
        )
    }
}
