package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.ClothParams
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Ball-cushion contact: the one place that turns a ball's state on arrival at a cushion into its state as it leaves.
 *
 * The model of Mathavan, Jackson and Parkin (2010): the impact is followed through its compression and restitution,
 * with the normal impulse accumulated so far as the clock, and friction acts at the cushion and at the bed. The
 * cushion nose touches the ball at a point `I` that sits `h - R` above the ball's centre, `h` being the nose height
 * ([ClothParams.cushionNoseHeightRatio] of the ball diameter), so the contact normal is tilted down into the bed by
 * `theta` with `sin(theta) = (h - R) / R`. In a frame with `y` into the cushion, `x` along it and `z` up
 * (right-handed, so `x` is minus the tangent `t` used in [rebound]), per unit mass, with every spin written as a
 * surface speed `W = R * omega`:
 *
 * - the normal impulse `dP` acts along the contact normal, through the centre: `dv_y = -cos(theta) dP`; its downward
 *   part is taken by the bed, which keeps the ball from moving vertically;
 * - the contact point `I` slips at `s_x = v_x + W_y sin(theta) - W_z cos(theta)` along the cushion and at
 *   `s_y' = -v_y sin(theta) + W_x` up the cushion face (axis `y' = (0, -sin(theta), cos(theta))`); a friction impulse
 *   there of at most `mu_w dP` opposes the slip ([ClothParams.cushionFrictionFc] is `mu_w`);
 * - the bed pushes up with `dN = sin(theta) dP - cos(theta) J_y'`, so friction that lifts the ball at the cushion
 *   unloads it on the bed; the bed contact `C` slips at `c_x = v_x - W_y`, `c_y = v_y + W_x`, and a friction impulse
 *   of at most `mu_s dN` opposes that slip ([ClothParams.slidingFrictionMuS], the cloth's own sliding friction);
 * - a friction impulse `J` at `I` changes the spin by `dW_x = 5/2 J_y'`, `dW_y = 5/2 J_x sin(theta)` and
 *   `dW_z = -5/2 J_x cos(theta)`; one at `C` by `dW_x = 5/2 J_y` and `dW_y = -5/2 J_x` (a solid sphere,
 *   `I = 2/5 m R^2`).
 *
 * Compression ends when the ball's centre stops moving into the cushion (the contact point approaches along the
 * normal at `v_y cos(theta)`), and restitution ends when the normal impulse has given back `e^2` of the work it took
 * during compression, `e` being [ClothParams.cushionRestitutionEc] as an energetic coefficient of restitution (the
 * definition of Stronge that the paper uses). The paper integrates these equations numerically; here they are
 * integrated in equal steps of normal impulse, [IMPULSE_STEPS] of them for a frictionless impact (an impact with
 * friction takes a few more or fewer). In each step each contact takes either the impulse that stops its slip, or,
 * if that is more than its friction allows, the most its friction allows against the slip; so a contact that stops
 * slipping stays stopped while friction can hold it. The ends of compression and restitution are found exactly inside
 * their steps, so a frictionless contact sends the ball back at exactly `e` times its approach speed. The equations
 * scale with speed, so the rebound has no speed dependence; the paper finds its rigid-cushion assumption holds up to
 * about 2.5 m/s into the cushion.
 *
 * The ball leaves in whatever state the impact gives, usually sliding, so the cloth then bends its path
 * ([BallMotion]): that is where a following ball comes off long and a drawing ball short. Where the cushion's friction
 * would lift the ball off the bed (possible only when `mu_w > tan(theta)`), the bed carries no load for that part of
 * the impact and the vertical motion is not followed: the engine is planar.
 *
 * A ball never leaves a contact still moving into the cushion: the velocity into it is exactly zero or reversed, so
 * a ball that touches a cushion line is not found striking it again at once. A ball resting against a cushion whose
 * spin drives it into the cushion is handled by [pressedAgainst].
 */
object CushionContact {
    /**
     * State of a ball leaving a cushion whose inward unit normal (pointing from the cushion into the table) is
     * [inwardNormal], having arrived in [state]. A ball not moving into the cushion is returned unchanged. A ball
     * arriving at no more than [MIN_APPROACH_SPEED_MPS] keeps everything but its velocity into the cushion, which
     * the cushion stops. When the ball would leave with less than 2 mm/s away from the cushion, that last bit is
     * dropped and it runs along the cushion instead of bouncing on it again and again.
     */
    fun rebound(state: BallState, inwardNormal: Vec2, cloth: ClothParams): BallState {
        val n = (-inwardNormal).normalized()
        val t = perpendicular(n)
        val vn = state.velocity.dot(n)
        if (vn <= 0.0) return state
        val vt = state.velocity.dot(t)
        if (vn <= MIN_APPROACH_SPEED_MPS) return state.copy(velocity = t * vt)
        // R * (omega_x, omega_y) from the surface-velocity form w = R * (omega_y, -omega_x).
        val horizontalSpin = perpendicular(state.spinVelocity)

        val sinT = contactTiltSin(cloth)
        val cosT = sqrt(1.0 - sinT * sinT)
        val e = cloth.cushionRestitutionEc.coerceIn(0.0, 1.0)
        val muW = cloth.cushionFrictionFc.coerceAtLeast(0.0)
        val muS = cloth.slidingFrictionMuS.coerceAtLeast(0.0)

        // The frame of the model: y into the cushion (n), x along it with (x, y, z) right-handed, so x = -t.
        var vx = -vt
        var vy = vn
        var wx = -horizontalSpin.dot(t)
        var wy = horizontalSpin.dot(n)
        var wz = state.sideSpinSurfaceSpeedMps
        // The slip at the cushion contact changes by 7/2 of an impulse along the cushion and by 5/2 + sin^2(theta) of
        // one up its face (the bed takes the vertical part of that impulse); the slip at the bed by 7/2 either way.
        val faceCompliance = SPIN_PER_IMPULSE + sinT * sinT

        val dP = (1.0 + e) * vn / (cosT * IMPULSE_STEPS)
        // Work of the normal impulse over a step is dP * cos(theta) times the mean of v_y at its two ends.
        val halfWorkPerSpeed = 0.5 * dP * cosT
        var work = 0.0
        var compressionWork = -1.0
        var targetWork = 0.0
        var steps = 0
        while (true) {
            val vx0 = vx
            val vy0 = vy
            val wx0 = wx
            val wy0 = wy
            val wz0 = wz

            // The normal impulse, through the centre.
            vy -= cosT * dP

            // Friction at the cushion contact.
            val sx = vx + wy * sinT - wz * cosT
            val sy = -vy * sinT + wx
            var jx = -sx / STICK_COMPLIANCE
            var jy = -sy / faceCompliance
            val cushionLimit = muW * dP
            if (hypot(jx, jy) > cushionLimit) {
                val slip = hypot(sx, sy)
                jx = -cushionLimit * sx / slip
                jy = -cushionLimit * sy / slip
            }
            vx += jx
            wy += SPIN_PER_IMPULSE * jx * sinT
            wz -= SPIN_PER_IMPULSE * jx * cosT
            vy -= jy * sinT
            wx += SPIN_PER_IMPULSE * jy

            // Friction at the bed, under the load the cushion leaves on it.
            val bedLoad = (sinT * dP - cosT * jy).coerceAtLeast(0.0)
            val cx = vx - wy
            val cy = vy + wx
            var ix = -cx / STICK_COMPLIANCE
            var iy = -cy / STICK_COMPLIANCE
            val bedLimit = muS * bedLoad
            if (hypot(ix, iy) > bedLimit) {
                val slip = hypot(cx, cy)
                ix = -bedLimit * cx / slip
                iy = -bedLimit * cy / slip
            }
            vx += ix
            wy -= SPIN_PER_IMPULSE * ix
            vy += iy
            wx += SPIN_PER_IMPULSE * iy

            val stepWork = halfWorkPerSpeed * (vy0 + vy)
            if (compressionWork < 0.0 && vy <= 0.0) {
                // The centre stops moving into the cushion inside this step.
                val f = vy0 / (vy0 - vy)
                compressionWork = work + halfWorkPerSpeed * vy0 * f
                targetWork = (1.0 - e * e) * compressionWork
            }
            work += stepWork
            steps++
            val restored = compressionWork >= 0.0 && work <= targetWork
            if (restored || steps >= MAX_IMPULSE_STEPS) {
                val f = if (restored) {
                    restitutionEndFraction(work - stepWork - targetWork, halfWorkPerSpeed, vy0, vy)
                } else {
                    1.0
                }
                vx = vx0 + (vx - vx0) * f
                vy = vy0 + (vy - vy0) * f
                wx = wx0 + (wx - wx0) * f
                wy = wy0 + (wy - wy0) * f
                wz = wz0 + (wz - wz0) * f
                break
            }
        }

        var vnOut = vy
        if (-vnOut < MIN_LEAVING_SPEED_MPS) vnOut = 0.0
        val velocity = n * vnOut + t * (-vx)
        val spin = -perpendicular(n * wy + t * (-wx))
        return BallState(state.position, velocity, spin, wz)
    }

    /**
     * Fraction of the last step of an impact at which the work done so far falls to its target. [excess] is the work
     * at the start of the step less the target; over the step `v_y` runs linearly from [vy0] to [vy1] and the work
     * changes by `2 * halfWorkPerSpeed * (vy0 * f + (vy1 - vy0) * f^2 / 2)` at fraction `f`.
     */
    private fun restitutionEndFraction(excess: Double, halfWorkPerSpeed: Double, vy0: Double, vy1: Double): Double {
        // Solve a f^2 + b f + c = 0. The ball's speed into the cushion only falls (a < 0). In a step wholly inside
        // restitution (b < 0) c >= 0 and the roots have opposite signs: the non-negative one is written so that it
        // does not cancel. In the step where compression ends too (b >= 0) the work first rises to its peak and then
        // falls, and the end is the larger root.
        val a = halfWorkPerSpeed * (vy1 - vy0)
        val b = 2.0 * halfWorkPerSpeed * vy0
        val c = excess
        val root = sqrt((b * b - 4.0 * a * c).coerceAtLeast(0.0))
        val f = when {
            b < 0.0 -> 2.0 * c / (root - b)
            a < 0.0 -> (b + root) / (-2.0 * a)
            else -> 1.0
        }
        return f.coerceIn(0.0, 1.0)
    }

    /**
     * State of a ball that rests against a cushion (inward unit normal [inwardNormal]) with no velocity into or away
     * from it while the cloth's friction pushes it into the cushion: its spin rolls it toward the cushion, so the slip
     * of its contact with the bed has a part pointing away from the cushion.
     *
     * The cushion's reaction passes through the ball's centre, so it cancels the push without turning the ball, and
     * friction at the bed and the cushion wears down the spin that drives the ball into the cushion. That spin is
     * taken off here at once, as an impulse at the contact: the ball keeps its velocity and the rest of its spin, and
     * its slip then lies along the cushion, so the cloth no longer pushes it into the cushion and it slides along it in
     * closed form. The time the cushion would take to wear that spin down (about `2 |u_n| / (5 * muS * g)` for a
     * normal slip `u_n`, a few hundredths of a second for ordinary shots) is not modelled; during it the ball would
     * lose a little less speed along the cushion than it does here. No energy is created.
     *
     * A ball that is not pressed into the cushion is returned unchanged. For a cushion along a table axis the
     * components are set exactly, so the ball is not found pressed again.
     */
    fun pressedAgainst(state: BallState, inwardNormal: Vec2): BallState {
        val nIn = inwardNormal.normalized()
        if (state.velocity.dot(nIn) < 0.0) return state
        val slipIn = state.slipVelocity.dot(nIn)
        if (slipIn <= 0.0) return state
        val velocity = state.velocity - nIn * state.velocity.dot(nIn)
        val spin = state.spinVelocity - nIn * state.spinVelocity.dot(nIn)
        return state.copy(velocity = velocity, spinVelocity = spin)
    }

    /** Sin of the contact normal's tilt below the horizontal for [cloth]'s nose height: `2 * ratio - 1`. */
    fun contactTiltSin(cloth: ClothParams): Double = 2.0 * cloth.cushionNoseHeightRatio.coerceIn(
        ClothParams.MIN_CUSHION_NOSE_HEIGHT_RATIO,
        ClothParams.MAX_CUSHION_NOSE_HEIGHT_RATIO,
    ) - 1.0

    /** [v] turned a quarter turn in the positive sense, exactly (no rounding from a rotation). */
    private fun perpendicular(v: Vec2): Vec2 = Vec2(-v.y, v.x)

    /** Change of a solid sphere's contact slip per unit of tangential impulse at its surface: `1 + 5/2 = 7/2`. */
    private const val STICK_COMPLIANCE: Double = 3.5

    /** Change of spin surface speed per unit of tangential impulse at the surface: `R^2 m / I = 5/2`. */
    private const val SPIN_PER_IMPULSE: Double = 2.5

    /**
     * Steps of normal impulse a frictionless impact would take. Against the same integration in 4000 steps, 20 steps
     * put the departure direction within about 0.2° and the speed within 4 mm/s for the default cloth, over approach
     * angles 0-85°, spin factors -1 to 1.3 and english up to half a tip.
     */
    const val IMPULSE_STEPS: Int = 20

    /**
     * Safety bound on the steps of one impact. The ball's normal speed always falls by at least half of
     * `cos(theta) dP` per step within the parameter ranges of [ClothParams], so an impact ends well inside it.
     */
    private const val MAX_IMPULSE_STEPS: Int = 8 * IMPULSE_STEPS

    /**
     * Approach speed at or below which a contact only stops the ball's motion into the cushion, m/s. Such a contact
     * carries no measurable impulse.
     */
    const val MIN_APPROACH_SPEED_MPS: Double = 1e-4

    /** Below this speed away from the cushion the ball is left rolling along it rather than bouncing again. */
    private const val MIN_LEAVING_SPEED_MPS: Double = 2e-3
}
