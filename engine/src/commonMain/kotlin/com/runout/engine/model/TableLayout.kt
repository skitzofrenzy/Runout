package com.runout.engine.model

import com.runout.engine.math.Vec2

/**
 * Snapshot of a table and the active balls on its playing surface.
 */
data class TableLayout(
    val table: TableSpec,
    val balls: List<Ball>,
) {
    fun cueBall(): Ball? = balls.firstOrNull { it.isCueBall }

    fun objectBalls(): List<Ball> = balls.filter { !it.isCueBall }

    /**
     * The first ball printed [n]. With two balls of one number this is one of them (by list order), so code that means
     * one particular ball uses [ballById].
     */
    fun ballByNumber(n: Int): Ball? = balls.firstOrNull { it.number == n }

    /** The ball whose [Ball.id] is [id], or `null`. */
    fun ballById(id: Int): Ball? = balls.firstOrNull { it.id == id }

    /** Every ball printed [n]: one on a normal table, two or more where a number repeats. */
    fun ballsNumbered(n: Int): List<Ball> = balls.filter { it.number == n }

    /** True when no two balls share an [Ball.id]; every layout handed to the planners must be. */
    fun hasDistinctIds(): Boolean = balls.map { it.id }.toSet().size == balls.size

    /** Printed numbers held by two or more balls, ascending (empty on a normal table). */
    fun repeatedNumbers(): List<Int> =
        balls.groupingBy { it.number }.eachCount().filterValues { it > 1 }.keys.sorted()

    /** A copy without the ball whose id is [id] (unchanged when there is none). */
    fun withoutBall(id: Int): TableLayout = copy(balls = balls.filter { it.id != id })

    /**
     * Returns true if any pair of balls overlap on the table surface.
     */
    fun hasOverlappingBalls(toleranceMeters: Double = 1e-6): Boolean {
        for (i in balls.indices) {
            for (j in i + 1 until balls.size) {
                val a = balls[i]
                val b = balls[j]
                val minCenterDist = a.radiusMeters + b.radiusMeters - toleranceMeters
                if (a.position.distanceTo(b.position) < minCenterDist) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Returns a copy of this layout with the ball whose [Ball.id] is [id] moved to [newPosition]. Ids equal numbers
     * unless a number repeats, so passing a number still works on a normal table; only that one ball moves.
     */
    fun withBallPosition(id: Int, newPosition: Vec2): TableLayout = copy(
        balls = balls.map { ball ->
            if (ball.id == id) ball.copy(position = newPosition) else ball
        },
    )
}
