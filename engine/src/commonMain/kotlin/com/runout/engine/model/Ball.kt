package com.runout.engine.model

import com.runout.engine.math.Vec2

/**
 * Role of a ball in pool/snooker layouts.
 */
enum class BallRole {
    CUE,
    SOLID,
    EIGHT_BALL,
    STRIPE,
    OTHER,
}

/**
 * A ball on the playing surface in SI units (metres, kilograms).
 *
 * Pool numbering convention:
 * - `0`: Cue ball
 * - `1..7`: Solids
 * - `8`: Eight-ball
 * - `9..15`: Stripes
 *
 * [number] is the number printed on the ball: it decides the colour, the group, the rotation order and the game ball.
 * [id] tells the ball apart from every other ball of the same layout and is never shown. It defaults to [number], so a
 * table where every number appears once is the same as before ids existed; a second ball of a number (a spare from
 * another set on a public table) gets an id from [FIRST_DUPLICATE_ID] up. Code that tracks "this ball" (the simulation,
 * aiming obstacles, removing a potted ball, moving a ball) uses [id]; game rules and labels use [number].
 */
data class Ball(
    val number: Int,
    val position: Vec2,
    val radiusMeters: Double = DEFAULT_POOL_BALL_RADIUS_METERS,
    val massKg: Double = DEFAULT_POOL_BALL_MASS_KG,
    val id: Int = number,
) {
    val isCueBall: Boolean
        get() = number == 0

    val isSolid: Boolean
        get() = number in 1..7

    val isEightBall: Boolean
        get() = number == 8

    val isStripe: Boolean
        get() = number in 9..15

    val role: BallRole
        get() = when {
            isCueBall -> BallRole.CUE
            isSolid -> BallRole.SOLID
            isEightBall -> BallRole.EIGHT_BALL
            isStripe -> BallRole.STRIPE
            else -> BallRole.OTHER
        }

    companion object {
        const val DEFAULT_POOL_BALL_RADIUS_METERS: Double = TableSpec.POOL_BALL_RADIUS_METERS
        const val DEFAULT_SNOOKER_BALL_RADIUS_METERS: Double = TableSpec.SNOOKER_BALL_RADIUS_METERS
        const val DEFAULT_POOL_BALL_MASS_KG: Double = 0.165

        /** First [id] given to a second (or later) ball of a printed number; ids below it equal the number. */
        const val FIRST_DUPLICATE_ID: Int = 100
    }
}
