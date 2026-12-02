package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.ClothParams
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Motion phase of a ball on the cloth, see `docs/research/physics.md` § Ball motion states.
 */
enum class BallMotionPhase {
    /** The contact point slips on the cloth; friction `muS * g` acts against the slip. */
    SLIDING,

    /** No slip: the ball slows at `muR * g` along a straight line. */
    ROLLING,

    /** Not moving across the cloth; any spin about the vertical axis keeps decaying ([BallMotion.sideSpinAt]). */
    STATIONARY,
}

/**
 * Full motion state of one ball on the bed of the table, SI units.
 *
 * - [position], [velocity]: of the ball's centre, in table coordinates.
 * - [spinVelocity] `w`: the spin about the two horizontal axes written as the surface velocity it gives the ball's
 *   bottom point relative to the centre, reversed: `w = R * (omegaY, -omegaX)`. The point touching the cloth then
 *   moves at the slip velocity `u = v - w`, so a ball rolls without slipping exactly when `w = v`; a stun ball has
 *   `w = 0`, a drawing ball has `w` pointing backwards. For a ball moving along `d` with spin factor
 *   `k = R * omega / v` (see [SpinPhysics.PreImpactCueState]) `w = k * v * d`.
 * - [sideSpinSurfaceSpeedMps]: `R * omegaZ`, the spin about the vertical axis, signed as on [ThrowAngles] (positive
 *   rotation of the table frame is positive). It decays on the cloth at `5/2 * muSp * g` whatever the ball is doing
 *   ([BallMotion.sideSpinAt]), is changed by cushion and ball-ball contacts, and does not bend the path of a ball on
 *   a level table.
 */
data class BallState(
    val position: Vec2,
    val velocity: Vec2 = Vec2.ZERO,
    val spinVelocity: Vec2 = Vec2.ZERO,
    val sideSpinSurfaceSpeedMps: Double = 0.0,
) {
    /** Velocity of the point touching the cloth: `u = v - w`. */
    val slipVelocity: Vec2 get() = velocity - spinVelocity

    /** Angular velocity about the table's x axis for a ball of radius [radiusMeters], rad/s. */
    fun omegaX(radiusMeters: Double): Double = -spinVelocity.y / radiusMeters

    /** Angular velocity about the table's y axis for a ball of radius [radiusMeters], rad/s. */
    fun omegaY(radiusMeters: Double): Double = spinVelocity.x / radiusMeters

    /** Angular velocity about the vertical axis for a ball of radius [radiusMeters], rad/s. */
    fun omegaZ(radiusMeters: Double): Double = sideSpinSurfaceSpeedMps / radiusMeters

    /**
     * Vertical spin factor along the direction of travel, `k = (w . v) / |v|^2`: `+1` natural roll, `0` stun,
     * negative backspin; `0.0` for a ball at rest.
     */
    fun spinFactorAlongTravel(): Double {
        val speedSq = velocity.lengthSquared()
        return if (speedSq <= 1e-18) 0.0 else spinVelocity.dot(velocity) / speedSq
    }

    /**
     * The spin about the vertical axis as the english a player would name: the side offset of a level tip (fraction of
     * the ball radius, negative left, as [TipOffset.sideRatio]) that gives a ball moving at this ball's speed this much
     * side spin, `-(R * omegaZ) / (5/2 * |v|)` ([SpinPhysics.sideSpinSurfaceSpeedAtImpactMps] inverted). It can pass
     * the miscue limit on a slow ball that still spins. `0.0` for a ball at rest.
     */
    fun sideSpinAsTipOffset(): Double {
        val speed = velocity.length()
        return if (speed <= 1e-6) 0.0 else -sideSpinSurfaceSpeedMps / (2.5 * speed)
    }

    /**
     * Kinetic energy per unit mass, J/kg, of a solid ball: `(v^2 + 2/5 * (|w|^2 + (R * omegaZ)^2)) / 2`.
     */
    fun kineticEnergyPerKg(): Double =
        0.5 * (velocity.lengthSquared() + 0.4 * (spinVelocity.lengthSquared() + sideSpinSurfaceSpeedMps * sideSpinSurfaceSpeedMps))

    companion object {
        /** A ball rolling without slip at [velocity]. */
        fun rolling(position: Vec2, velocity: Vec2, sideSpinSurfaceSpeedMps: Double = 0.0): BallState =
            BallState(position, velocity, velocity, sideSpinSurfaceSpeedMps)
    }
}

/**
 * Closed-form motion of a ball on cloth with sliding friction [slidingFrictionMuS] and rolling resistance
 * [rollingResistanceMuR], and the event-time helpers an event-based simulation needs.
 *
 * **Sliding.** With slip `u = v - w`, friction `muS * g` acts along `-u_hat`. Its torque turns `w` the other way at
 * `5/2` of that rate (solid sphere, `I = 2/5 m R^2`), so the slip shrinks along a fixed direction at `7/2 * muS * g`
 * and `u_hat` stays constant for the whole slide:
 *
 * - `v(t) = v0 - muS * g * t * u_hat`, `w(t) = w0 + 5/2 * muS * g * t * u_hat`,
 * - the path is a parabola, `x(t) = x0 + v0 * t - 1/2 * muS * g * t^2 * u_hat`,
 * - the slide ends at `t = 2 * |u0| / (7 * muS * g)` with `v_f = w_f = (5 * v0 + 2 * w0) / 7`.
 *
 * **Rolling.** `w = v`, the speed falls at `muR * g` along a straight line until the ball stops after
 * `|v| / (muR * g)`.
 *
 * **Spin about the vertical axis.** Spinning friction [spinningFrictionMuSp] brakes it at a constant
 * `5 * muSp * g / (2 R)`, so its surface speed `R * omegaZ` falls linearly at `5/2 * muSp * g` to zero, independent
 * of the ball's travel.
 *
 * Within one phase every ball moves with a constant acceleration ([acceleration]), so positions are quadratic in
 * time: a cushion line is reached at the root of a quadratic ([timeToReachCoordinate]) and two balls touch at the
 * first root of a quartic ([contactTime]).
 */
class BallMotion(
    slidingFrictionMuS: Double,
    rollingResistanceMuR: Double,
    val gravity: Double = MotionPhysics.GRAVITY_M_S2,
    spinningFrictionMuSp: Double = ClothParams.spinningFrictionForSliding(slidingFrictionMuS),
) {
    constructor(cloth: ClothParams) : this(
        cloth.slidingFrictionMuS,
        cloth.rollingResistanceMuR,
        MotionPhysics.GRAVITY_M_S2,
        cloth.spinningFrictionMuSp,
    )

    /** Magnitude of the sliding deceleration `muS * g`, m/s^2. */
    val slidingDeceleration: Double = slidingFrictionMuS.coerceAtLeast(1e-4) * gravity

    /** Magnitude of the rolling deceleration `muR * g`, m/s^2. */
    val rollingDeceleration: Double = rollingResistanceMuR.coerceAtLeast(1e-4) * gravity

    /** Rate at which the side-spin surface speed `R * omegaZ` falls, `5/2 * muSp * g`, m/s^2. */
    val spinningDeceleration: Double = 2.5 * spinningFrictionMuSp.coerceAtLeast(0.0) * gravity

    /** Side-spin surface speed `R * omegaZ` after [t] seconds: linear decay to zero, never past it. */
    fun sideSpinAt(state: BallState, t: Double): Double {
        val s = state.sideSpinSurfaceSpeedMps
        val left = abs(s) - spinningDeceleration * t.coerceAtLeast(0.0)
        return if (left <= 0.0) 0.0 else if (s > 0.0) left else -left
    }

    /** Time until the spin about the vertical axis has worn off. */
    fun timeToSpinDown(state: BallState): Double =
        if (spinningDeceleration <= 0.0) Double.POSITIVE_INFINITY else abs(state.sideSpinSurfaceSpeedMps) / spinningDeceleration

    fun phaseOf(state: BallState): BallMotionPhase = when {
        state.slipVelocity.length() > SLIP_EPSILON_MPS -> BallMotionPhase.SLIDING
        state.velocity.length() > SPEED_EPSILON_MPS -> BallMotionPhase.ROLLING
        else -> BallMotionPhase.STATIONARY
    }

    /** Constant acceleration of the ball's centre during its current phase. */
    fun acceleration(state: BallState): Vec2 = when (phaseOf(state)) {
        BallMotionPhase.SLIDING -> state.slipVelocity.normalized() * -slidingDeceleration
        BallMotionPhase.ROLLING -> state.velocity.normalized() * -rollingDeceleration
        BallMotionPhase.STATIONARY -> Vec2.ZERO
    }

    /**
     * Time until the current phase ends: the end of the slide `2|u| / (7 muS g)`, the stop of a rolling ball
     * `|v| / (muR g)`, or infinity at rest.
     */
    fun phaseDuration(state: BallState): Double = when (phaseOf(state)) {
        BallMotionPhase.SLIDING -> 2.0 * state.slipVelocity.length() / (7.0 * slidingDeceleration)
        BallMotionPhase.ROLLING -> state.velocity.length() / rollingDeceleration
        BallMotionPhase.STATIONARY -> Double.POSITIVE_INFINITY
    }

    /** Time until the ball stops slipping, `2|u0| / (7 muS g)`; `0.0` if it is not sliding. */
    fun timeToRoll(state: BallState): Double =
        if (phaseOf(state) == BallMotionPhase.SLIDING) phaseDuration(state) else 0.0

    /** Time until the ball comes to rest, slide and roll together; `0.0` at rest. */
    fun timeToStop(state: BallState): Double = when (phaseOf(state)) {
        BallMotionPhase.SLIDING -> {
            val tSlide = phaseDuration(state)
            tSlide + endOfPhase(state).velocity.length() / rollingDeceleration
        }
        BallMotionPhase.ROLLING -> phaseDuration(state)
        BallMotionPhase.STATIONARY -> 0.0
    }

    /** Centre position after [t] seconds of the current phase (`t` is clamped to the phase). */
    fun positionAt(state: BallState, t: Double): Vec2 {
        val tt = t.coerceIn(0.0, phaseDuration(state).coerceAtLeast(0.0))
        val a = acceleration(state)
        return state.position + state.velocity * tt + a * (0.5 * tt * tt)
    }

    /** Centre velocity after [t] seconds of the current phase (`t` is clamped to the phase). */
    fun velocityAt(state: BallState, t: Double): Vec2 {
        val tt = t.coerceIn(0.0, phaseDuration(state).coerceAtLeast(0.0))
        return state.velocity + acceleration(state) * tt
    }

    /** Spin surface velocity `w` after [t] seconds of the current phase (`t` is clamped to the phase). */
    fun spinAt(state: BallState, t: Double): Vec2 = when (phaseOf(state)) {
        BallMotionPhase.SLIDING -> {
            val tt = t.coerceIn(0.0, phaseDuration(state))
            state.spinVelocity + state.slipVelocity.normalized() * (2.5 * slidingDeceleration * tt)
        }
        BallMotionPhase.ROLLING -> velocityAt(state, t)
        BallMotionPhase.STATIONARY -> state.spinVelocity
    }

    /**
     * State after [t] seconds, which must not pass the end of the current phase; at the end of the phase use
     * [endOfPhase], which snaps the ball exactly into the next phase.
     */
    fun stateAt(state: BallState, t: Double): BallState {
        if (t >= phaseDuration(state)) return endOfPhase(state)
        return BallState(
            position = positionAt(state, t),
            velocity = velocityAt(state, t),
            spinVelocity = spinAt(state, t),
            sideSpinSurfaceSpeedMps = sideSpinAt(state, t),
        )
    }

    /**
     * State at the end of the current phase: a sliding ball becomes a rolling ball at `(5 * v0 + 2 * w0) / 7`
     * (or comes to rest if that is zero), a rolling ball comes to rest.
     */
    fun endOfPhase(state: BallState): BallState = when (phaseOf(state)) {
        BallMotionPhase.SLIDING -> {
            val vf = (state.velocity * 5.0 + state.spinVelocity * 2.0) / 7.0
            val tEnd = phaseDuration(state)
            val end = positionAt(state, tEnd)
            val side = sideSpinAt(state, tEnd)
            if (vf.length() <= SPEED_EPSILON_MPS) {
                BallState(end, Vec2.ZERO, Vec2.ZERO, side)
            } else {
                BallState.rolling(end, vf, side)
            }
        }
        BallMotionPhase.ROLLING -> BallState(
            position = positionAt(state, phaseDuration(state)),
            sideSpinSurfaceSpeedMps = sideSpinAt(state, phaseDuration(state)),
        )
        BallMotionPhase.STATIONARY -> state.copy(velocity = Vec2.ZERO, spinVelocity = Vec2.ZERO)
    }

    /** State after [t] seconds on open cloth, through as many phase changes as happen. */
    fun advance(state: BallState, t: Double): BallState {
        var s = state
        var remaining = t.coerceAtLeast(0.0)
        repeat(3) {
            if (phaseOf(s) == BallMotionPhase.STATIONARY) return s.copy(sideSpinSurfaceSpeedMps = sideSpinAt(s, remaining))
            val d = phaseDuration(s)
            if (remaining < d) return stateAt(s, remaining)
            remaining -= d
            s = endOfPhase(s)
        }
        return s
    }

    /**
     * Number of equal time pieces that keep every chord of the path over the next [duration] seconds of the current
     * phase within [toleranceMeters] of the true path: a parabola deviates from its chord by at most
     * `|a| * h^2 / 8` over a piece of length `h`. A straight path (rolling, or a slide whose slip is parallel to
     * its velocity) needs one piece.
     */
    fun chordPieces(state: BallState, duration: Double, toleranceMeters: Double = PATH_SAMPLE_TOLERANCE_METERS): Int {
        if (duration <= 0.0 || phaseOf(state) != BallMotionPhase.SLIDING) return 1
        val a = acceleration(state)
        val v = state.velocity
        val bend = abs(v.cross(a))
        if (bend <= 1e-9 * (v.length() * a.length()).coerceAtLeast(1e-12)) return 1
        val n = ceil(duration * sqrt(a.length() / (8.0 * toleranceMeters))).toInt()
        return n.coerceIn(1, MAX_CHORD_PIECES)
    }

    /**
     * Time within the current phase at which a ball moving straight has covered [distanceMeters], or `null` if it
     * does not get that far before the phase ends. Only meaningful for straight motion (rolling, or sliding with the
     * slip along the velocity).
     */
    fun timeToTravelStraight(state: BallState, distanceMeters: Double): Double? {
        if (distanceMeters <= 0.0) return 0.0
        val speed = state.velocity.length()
        if (speed <= SPEED_EPSILON_MPS) return null
        val decel = -acceleration(state).dot(state.velocity / speed)
        val tEnd = phaseDuration(state)
        val t = if (abs(decel) < 1e-12) {
            distanceMeters / speed
        } else {
            val disc = speed * speed - 2.0 * decel * distanceMeters
            if (disc < 0.0) return null
            (speed - sqrt(disc)) / decel
        }
        return if (t in 0.0..tEnd) t else null
    }

    companion object {
        /** Slip speed below which a ball counts as rolling, m/s. */
        const val SLIP_EPSILON_MPS: Double = 1e-4

        /** Speed below which a ball counts as at rest, m/s. */
        const val SPEED_EPSILON_MPS: Double = 1e-4

        /** Largest deviation of a path chord from the true curve when paths are sampled, metres. */
        const val PATH_SAMPLE_TOLERANCE_METERS: Double = 0.001

        private const val MAX_CHORD_PIECES: Int = 64

        /**
         * Distance within which a ball's centre counts as being on a bound it can strike (a cushion line, a pocket's
         * mouth line), metres. Balls come to rest exactly on a cushion line (frozen balls, contacts that push a ball
         * against a cushion), and rounding can leave one a fraction of a micron off it either way; within this
         * distance the ball is treated as touching.
         */
        const val BOUND_CONTACT_TOLERANCE_METERS: Double = 1e-7

        /**
         * Smallest time in `(tMin, tMax]` at which a coordinate `p(t) = p0 + v0 t + a t^2 / 2` reaches [bound]
         * while moving towards it from the inside (`direction` `+1`: increasing through the bound, `-1`:
         * decreasing), or `null`. A coordinate that starts on the bound is not found here; see
         * [timeToContactBound].
         */
        fun timeToReachCoordinate(
            p0: Double,
            v0: Double,
            a: Double,
            bound: Double,
            direction: Int,
            tMax: Double,
            tMin: Double = 1e-9,
        ): Double? {
            val c = p0 - bound
            val roots = quadraticRoots(0.5 * a, v0, c)
            var best: Double? = null
            for (t in roots) {
                if (t <= tMin || t > tMax) continue
                val slope = v0 + a * t
                if (slope * direction <= 0.0) continue
                if (best == null || t < best) best = t
            }
            return best
        }

        /**
         * Time in `[0, tMax]` at which a coordinate `p(t) = p0 + v0 t + a t^2 / 2` that must stay on the inside of
         * [bound] (`direction` as in [timeToReachCoordinate]) first meets it moving outward, or `null`.
         *
         * A coordinate already within [tolerance] of the bound, or past it, meets it at once (`0.0`) when it is moving
         * outward (`v0 * direction > 0`); one on the bound that is not moving outward has no contact now, and its
         * next one, if any, is the first later root. Otherwise this is the first root in `(0, tMax]`. A contact found
         * here must remove the outward velocity, or it is found again at once.
         */
        fun timeToContactBound(
            p0: Double,
            v0: Double,
            a: Double,
            bound: Double,
            direction: Int,
            tMax: Double,
            tolerance: Double = BOUND_CONTACT_TOLERANCE_METERS,
        ): Double? {
            val gap = (bound - p0) * direction
            if (gap <= tolerance && v0 * direction > 0.0) return 0.0
            return timeToReachCoordinate(p0, v0, a, bound, direction, tMax, tMin = 0.0)
        }

        /** Real roots of `a t^2 + b t + c = 0`, in no particular order. */
        internal fun quadraticRoots(a: Double, b: Double, c: Double): DoubleArray {
            if (abs(a) < 1e-14) {
                return if (abs(b) < 1e-14) DoubleArray(0) else doubleArrayOf(-c / b)
            }
            val disc = b * b - 4.0 * a * c
            if (disc < 0.0) return DoubleArray(0)
            val sq = sqrt(disc)
            // Numerically stable pair.
            val q = -0.5 * (b + if (b >= 0.0) sq else -sq)
            return if (abs(q) < 1e-300) doubleArrayOf(0.0) else doubleArrayOf(q / a, c / q)
        }

        /**
         * First time in `(0, horizon]` at which two balls moving with constant accelerations come within
         * [contactDistance] of each other while approaching, or `null`.
         *
         * The separation `d(t) = (pB - pA) + (vB - vA) t + (aB - aA) t^2 / 2` is a quadratic Bezier curve over any
         * time interval, so it lies inside the triangle of its three control points. The search discards an
         * interval when that triangle stays farther than [contactDistance] from the origin and otherwise halves it,
         * earlier half first, until the interval is shorter than a nanosecond or its chord is below `1e-7 m`. That
         * finds the first root of the quartic `|d(t)|^2 = D^2`, including grazing contacts, without a polynomial
         * solver; the contact time is accurate to the stopping size. A pair that starts closer than
         * [contactDistance] collides at once (`0.0`) when it is approaching and is ignored when it is separating.
         */
        fun contactTime(
            positionA: Vec2,
            velocityA: Vec2,
            accelerationA: Vec2,
            positionB: Vec2,
            velocityB: Vec2,
            accelerationB: Vec2,
            contactDistance: Double,
            horizon: Double,
        ): Double? {
            if (!(horizon > 0.0) || contactDistance <= 0.0) return null
            val p = positionB - positionA
            val v = velocityB - velocityA
            val c = (accelerationB - accelerationA) * 0.5
            val d2 = contactDistance * contactDistance
            if (p.lengthSquared() <= d2) {
                return if (p.dot(v) < 0.0) 0.0 else null
            }
            val tEnd = if (horizon.isFinite()) horizon else return null
            return earliestEntry(p, v, c, d2, 0.0, tEnd, 0)
        }

        private fun earliestEntry(p: Vec2, v: Vec2, c: Vec2, d2: Double, t0: Double, t1: Double, depth: Int): Double? {
            val h = t1 - t0
            val p0 = p + v * t0 + c * (t0 * t0)
            val v0 = v + c * (2.0 * t0)
            val p2 = p + v * t1 + c * (t1 * t1)
            val p1 = p0 + v0 * (0.5 * h)
            if (triangleDistanceSquaredToOrigin(p0, p1, p2) > d2) return null
            if (p0.lengthSquared() <= d2) return t0
            val tiny = h < 1e-9 || (p1 - p0).lengthSquared() + (p2 - p1).lengthSquared() < 1e-14
            if (tiny || depth >= MAX_CONTACT_SEARCH_DEPTH) {
                return if (p2.lengthSquared() <= d2) t1 else null
            }
            val mid = 0.5 * (t0 + t1)
            return earliestEntry(p, v, c, d2, t0, mid, depth + 1) ?: earliestEntry(p, v, c, d2, mid, t1, depth + 1)
        }

        private const val MAX_CONTACT_SEARCH_DEPTH: Int = 60

        private fun triangleDistanceSquaredToOrigin(a: Vec2, b: Vec2, c: Vec2): Double {
            val area = (b - a).cross(c - a)
            if (abs(area) > 1e-18) {
                val s1 = (b - a).cross(-a)
                val s2 = (c - b).cross(-b)
                val s3 = (a - c).cross(-c)
                val inside = if (area > 0.0) s1 >= 0.0 && s2 >= 0.0 && s3 >= 0.0 else s1 <= 0.0 && s2 <= 0.0 && s3 <= 0.0
                if (inside) return 0.0
            }
            return min(segmentDistanceSquaredToOrigin(a, b), min(segmentDistanceSquaredToOrigin(b, c), segmentDistanceSquaredToOrigin(a, c)))
        }

        private fun segmentDistanceSquaredToOrigin(a: Vec2, b: Vec2): Double {
            val ab = b - a
            val lenSq = ab.lengthSquared()
            val t = if (lenSq < 1e-24) 0.0 else (-a.dot(ab) / lenSq).coerceIn(0.0, 1.0)
            return (a + ab * t).lengthSquared()
        }
    }
}

/**
 * Collision of two balls at the moment they touch, of equal mass unless the masses are given.
 *
 * Along the line of centres `n` a normal impulse `J_n = (1 + e) * mu_m * v_n` acts, `mu_m = m_A m_B / (m_A + m_B)` the
 * reduced mass and `v_n` the approach speed. Written per unit of `2 * mu_m` (the mass of either ball when the two are
 * equal) it is `j_n = (1 + e)/2 * v_n`, and the struck ball gains `2 m_A / (m_A + m_B) * j_n` along `n` while the
 * striking ball loses `2 m_B / (m_A + m_B) * j_n`: for equal masses the struck ball takes `(1 + e)/2` of the approach
 * speed and the striking ball keeps `(1 - e)/2` of it. At the contact point, where the balls meet at their equators,
 * the striking ball's surface slides past the struck ball's at
 *
 * - `u_t = (v_A - v_B) . t - R * (omegaZ_A + omegaZ_B)` along the tangent `t = n` turned by -90 degrees, and
 * - `u_v = (w_A + w_B) . n` downward, `w` the horizontal-axis spin as a surface velocity ([BallState.spinVelocity]):
 *   the follow or draw of either ball about the horizontal axis across the line of centres.
 *
 * Friction there gives the struck ball the impulse `J = 2 * mu_m * j` and the striking ball the opposite one, `j =
 * (j_t, j_v)` being [SpinPhysics.ballBallFrictionImpulse] in the same units: along the sliding, at most `mu * j_n` and
 * no more than stops the sliding. Each unit of `J` changes ball `i`'s velocity by `1 / m_i` and its spin surface speed
 * by `5/2 / m_i` (`I = 2/5 m R^2`, whatever the radius), so the sliding falls by `7/2 * J / mu_m = 7 j`: the sliding
 * stops at `j = |u| / 7` for any pair of masses. With the factors `f_A = 2 m_B / (m_A + m_B)` and
 * `f_B = 2 m_A / (m_A + m_B)` (both exactly `1` for equal masses):
 *
 * - velocities: the struck ball gains `f_B * (j_n * n + j_t * t)`, the striking ball loses `f_A` times the same, so
 *   momentum is conserved; the sideways part moves the object ball off the line of centres by the throw
 *   `atan(j_t / j_n)`, which does not depend on the masses;
 * - spin about the vertical axis: `Delta(R * omegaZ) = 5/2 * f * j_t` on each ball (its own `f`), which hands some
 *   english to the object ball (Alciatore 2005, technical proof A.14);
 * - spin about the horizontal axis across the line of centres: `Delta w = -5/2 * f * j_v * n` on each ball, so a
 *   following cue ball loses follow, a drawing one loses draw, and the object ball picks up the change the other way
 *   round: a little backspin off a following cue ball, a little topspin off a drawing one (Alciatore 2006, technical
 *   proof A.24). Straight on between equal balls, a cue ball arriving at `v` with spin factor `k` keeps
 *   `k * v - 5/2 * min(mu * j_n, |k| v / 7)` of its spin `k * v`.
 *
 * The vertical part of the impulse presses one ball into the cloth and lifts the other by a fraction of a millimetre
 * (`j_v` is a few cm/s at most); the engine is planar and drops that vertical motion, which only removes energy. The
 * sliding direction is taken as fixed through the impact, as for two balls free in space; the cloth holding the
 * pressed ball down would make the vertical sliding stop at `|u_v| / 6` rather than `/ 7` where the sliding stops
 * during the impact, which this contact does not follow. Friction at the cloth under the pressed ball during the
 * impact is left out too; an impulse at the bottom of a ball leaves the speed it rolls at once its slide is over,
 * `(5 v + 2 w) / 7`, unchanged.
 *
 * Kinetic energy never rises: the friction impulse only reduces the sliding it opposes, and the dropped vertical
 * motion is a loss. For two moving balls the same law applies with the relative velocity and both balls' spins, the
 * same contact seen by a moving observer.
 */
object BallBallContact {
    /** Result of [resolve]: the two balls' states just after the contact and the throw that was applied. */
    data class Outcome(
        val striking: BallState,
        val struck: BallState,
        val throwRadians: Double,
    )

    /**
     * Applies the contact between [striking] and [struck] along the unit line of centres [lineOfCentres]
     * (pointing from the striking ball to the struck ball). Nothing changes when the balls are not approaching
     * along that line. [strikingMassKg] and [struckMassKg] are the two balls' masses; only their ratio matters,
     * and equal masses (the default) give the equal-mass contact exactly.
     */
    fun resolve(
        striking: BallState,
        struck: BallState,
        lineOfCentres: Vec2,
        restitution: Double = MotionPhysics.BALL_BALL_RESTITUTION,
        ballBallFrictionMu: Double = SpinPhysics.DEFAULT_BALL_BALL_FRICTION_MU,
        strikingMassKg: Double = Ball.DEFAULT_POOL_BALL_MASS_KG,
        struckMassKg: Double = Ball.DEFAULT_POOL_BALL_MASS_KG,
    ): Outcome {
        val n = lineOfCentres.normalized()
        val vn = (striking.velocity - struck.velocity).dot(n)
        if (vn <= 0.0) return Outcome(striking, struck, 0.0)
        require(strikingMassKg > 0.0 && struckMassKg > 0.0) { "Ball masses must be positive." }
        val jn = 0.5 * (1.0 + restitution.coerceIn(0.0, 1.0)) * vn
        val friction = frictionImpulse(striking, struck, n, jn, ballBallFrictionMu)
        val impulse = n * jn + tangentOf(n) * friction.lateral
        // Share of the impulse (per unit of twice the reduced mass) that each ball takes per unit of its own mass:
        // 2 m_other / (m_A + m_B), exactly 1.0 for equal masses.
        val totalMass = strikingMassKg + struckMassKg
        val strikingShare = 2.0 * struckMassKg / totalMass
        val struckShare = 2.0 * strikingMassKg / totalMass
        // Both balls take the same angular impulse: R * omegaZ changes by (R^2 / I) * J = 5/2 * J / m, and the
        // horizontal-axis spin by 5/2 * J_v / m against the line of centres.
        val sideSpinChange = 2.5 * friction.lateral
        val spinChange = n * (-2.5 * friction.vertical)
        return Outcome(
            striking = striking.copy(
                velocity = striking.velocity - impulse * strikingShare,
                spinVelocity = striking.spinVelocity + spinChange * strikingShare,
                sideSpinSurfaceSpeedMps = striking.sideSpinSurfaceSpeedMps + sideSpinChange * strikingShare,
            ),
            struck = struck.copy(
                velocity = struck.velocity + impulse * struckShare,
                spinVelocity = struck.spinVelocity + spinChange * struckShare,
                sideSpinSurfaceSpeedMps = struck.sideSpinSurfaceSpeedMps + sideSpinChange * struckShare,
            ),
            throwRadians = atan2(friction.lateral, jn),
        )
    }

    /**
     * Throw, in radians, of a contact along [lineOfCentres], signed as on [ThrowAngles] (relative to the striking
     * ball's velocity in the struck ball's frame): `atan(j_t / j_n)` of the contact [resolve] applies.
     */
    fun throwAngle(
        striking: BallState,
        struck: BallState,
        lineOfCentres: Vec2,
        ballBallFrictionMu: Double = SpinPhysics.DEFAULT_BALL_BALL_FRICTION_MU,
        restitution: Double = MotionPhysics.BALL_BALL_RESTITUTION,
    ): Double {
        if (ballBallFrictionMu <= 0.0) return 0.0
        val n = lineOfCentres.normalized()
        val vn = (striking.velocity - struck.velocity).dot(n)
        if (vn <= 1e-9) return 0.0
        val jn = 0.5 * (1.0 + restitution.coerceIn(0.0, 1.0)) * vn
        return atan2(frictionImpulse(striking, struck, n, jn, ballBallFrictionMu).lateral, jn)
    }

    /** Tangent of the contact: the unit line of centres [n] turned by -90 degrees, the direction of a positive throw. */
    private fun tangentOf(n: Vec2): Vec2 = n.rotate(-PI / 2.0)

    /** [SpinPhysics.ballBallFrictionImpulse] for the sliding at the contact of [striking] and [struck] along [n]. */
    private fun frictionImpulse(
        striking: BallState,
        struck: BallState,
        n: Vec2,
        normalImpulse: Double,
        ballBallFrictionMu: Double,
    ): SpinPhysics.BallBallFrictionImpulse = SpinPhysics.ballBallFrictionImpulse(
        lateralSlideMps = (striking.velocity - struck.velocity).dot(tangentOf(n)) -
            (striking.sideSpinSurfaceSpeedMps + struck.sideSpinSurfaceSpeedMps),
        verticalSlideMps = (striking.spinVelocity + struck.spinVelocity).dot(n),
        normalImpulse = normalImpulse,
        ballBallFrictionMu = ballBallFrictionMu,
    )

    /**
     * Line of centres at which a ball arriving with [striking]'s motion throws a ball at rest exactly along
     * [thrownDirection]: `n = thrownDirection.rotate(theta)` where `theta` solves `theta = throw(n(theta))`. This is
     * the contact a player makes who aims at the throw-compensated ghost ball.
     *
     * The equation is solved for the angle `theta`: one fixed-point step, then secant steps on
     * `h(theta) = throw(n(theta)) - theta`, each held to at most a few fixed-point steps' length, until
     * `|h| <= 1e-12` rad or [iterations] evaluations of the throw. The plain fixed-point map can contract slowly
     * (thin cuts with side spin at low speed), which the secant steps do not mind.
     */
    fun lineOfCentresForThrownDirection(
        striking: BallState,
        thrownDirection: Vec2,
        ballBallFrictionMu: Double = SpinPhysics.DEFAULT_BALL_BALL_FRICTION_MU,
        iterations: Int = MAX_THROW_SOLVE_ITERATIONS,
        restitution: Double = MotionPhysics.BALL_BALL_RESTITUTION,
    ): Vec2 {
        val target = thrownDirection.normalized()
        if (ballBallFrictionMu <= 0.0) return target
        val atRest = BallState(position = striking.position + target)
        fun residual(theta: Double): Double =
            throwAngle(striking, atRest, target.rotate(theta), ballBallFrictionMu, restitution) - theta

        var previous = 0.0
        var previousResidual = residual(previous)
        if (abs(previousResidual) <= THROW_SOLVE_TOLERANCE_RAD) return target
        var current = previousResidual
        var currentResidual = residual(current)
        var evaluations = 2
        while (abs(currentResidual) > THROW_SOLVE_TOLERANCE_RAD && evaluations < max(2, iterations)) {
            val fixedPointStep = currentResidual
            val slope = currentResidual - previousResidual
            var step = if (slope != 0.0) -currentResidual * (current - previous) / slope else fixedPointStep
            if (!step.isFinite() || abs(step) > MAX_SECANT_TO_FIXED_POINT_STEP * abs(fixedPointStep)) step = fixedPointStep
            previous = current
            previousResidual = currentResidual
            current += step
            currentResidual = residual(current)
            evaluations++
        }
        return target.rotate(current)
    }

    /** Most evaluations of the throw that [lineOfCentresForThrownDirection] makes. */
    const val MAX_THROW_SOLVE_ITERATIONS: Int = 12

    /** Residual, in radians, at which [lineOfCentresForThrownDirection] stops. */
    private const val THROW_SOLVE_TOLERANCE_RAD: Double = 1e-12

    /** Longest secant step, in units of the fixed-point step at the same point. */
    private const val MAX_SECANT_TO_FIXED_POINT_STEP: Double = 4.0
}
