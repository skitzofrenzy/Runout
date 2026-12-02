package com.runout.engine.model

import com.runout.engine.math.Vec2

/**
 * One of the four cushions of a table, named by the table coordinate convention: the [HEAD] cushion is at `x = 0`, the
 * [FOOT] cushion at `x = lengthMeters`, the [LEFT] long cushion at `y = 0` and the [RIGHT] long one at
 * `y = widthMeters`. [label] is the plain-language name used in sentences ("the head cushion").
 */
enum class CushionId(val label: String) {
    HEAD("head"),
    FOOT("foot"),
    LEFT("left long"),
    RIGHT("right long"),
    ;

    companion object {
        /** Contacts this close to equally far from two cushion lines are a corner and count for both, in metres. */
        private const val CORNER_TOLERANCE_METERS: Double = 5e-4

        /**
         * The cushion a ball of a centre at [position] meets: the one whose nose line the centre is nearest to. A ball
         * in a corner meets two cushions at once, and then both are returned, the head or foot cushion first as the
         * simulation orders them. A contact with a pocket jaw is a contact with the cushion at whose end the jaw lies.
         */
        fun touchedAt(position: Vec2, table: TableSpec): List<CushionId> {
            val gaps = doubleArrayOf(
                position.x,
                table.lengthMeters - position.x,
                position.y,
                table.widthMeters - position.y,
            )
            val nearest = gaps.min()
            return entries.filter { gaps[it.ordinal] <= nearest + CORNER_TOLERANCE_METERS }
        }
    }
}
