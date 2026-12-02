package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableSpec
import kotlin.math.max
import kotlin.math.min

/**
 * The slate a ball's centre can reach on [table]: the cushion-nose rectangle and, at every pocket, the mouth up to its
 * fall edge, with every centre kept a ball radius `R` inside the cushions and the jaw facings (the slate shrunk by the
 * ball, its Minkowski inset).
 *
 * - The inset rectangle `[R, L - R] x [R, W - R]` is on the surface whatever the pockets: the facings lie behind the
 *   nose lines and the fall edges behind the inset corners.
 * - Each pocket adds its mouth: the slate between the mouth line, the two facings ([PocketGeometry.facing]) and the
 *   fall edge, and the strip of the nose rectangle in front of the mouth where the cushion nose is cut away. A centre
 *   there fits when it is at least `R` from both facings, both jaw tips and the cushion noses beside the pocket.
 * - A centre past the fall edge ([PocketGeometry.isPastFallEdge]) has dropped: [pocketAt].
 *
 * Each pocket's walls lie in a box (the tips and the ends of the facings); a ball whose centre stays more than `R`
 * outside it cannot touch them, so code that follows balls only looks at a pocket's walls when a path comes near it.
 */
class PlayingSurface(val table: TableSpec) {
    private val lengthMeters = table.lengthMeters
    private val widthMeters = table.widthMeters

    /** How far [isPathClear] follows a cushion nose from its jaw tip: past any line between two points on the table. */
    private val noseReachMeters = lengthMeters + widthMeters

    /** One pocket's walls and fall edge, with what the simulation needs of them worked out once. */
    internal class Mouth(val pocket: PocketSpec) {
        val facingA: PocketGeometry.Facing = PocketGeometry.facing(pocket, pocket.jawTipA)
        val facingB: PocketGeometry.Facing = PocketGeometry.facing(pocket, pocket.jawTipB)
        val facings: Array<PocketGeometry.Facing> = arrayOf(facingA, facingB)

        /** Directions along the cushion noses that end at tips A and B, pointing away from the pocket. */
        val noseA: Vec2 = PocketGeometry.noseAwayFromPocket(pocket, pocket.jawTipA)
        val noseB: Vec2 = PocketGeometry.noseAwayFromPocket(pocket, pocket.jawTipB)

        /** Unit normals of those noses, pointing onto the table. */
        val noseInwardA: Vec2 = inwardOf(noseA, pocket)
        val noseInwardB: Vec2 = inwardOf(noseB, pocket)

        /** Directions out of each tip halfway between its nose and its facing normal, for a centre exactly on a tip. */
        private val tipOutA: Vec2 = (noseInwardA + facingA.inwardNormal).normalized()
        private val tipOutB: Vec2 = (noseInwardB + facingB.inwardNormal).normalized()

        val holeCenter: Vec2 = pocket.holeCenter
        val holeRadius: Double = pocket.holeRadiusMeters
        private val holeRadiusSq: Double = holeRadius * holeRadius

        /** True when a facing never meets the fall edge, so the line joining the facings' ends closes the shelf. */
        val openBack: Boolean = !(facingA.reachesFallEdge && facingB.reachesFallEdge)

        /** Unit normal of the line joining the facings' ends, pointing into the pocket. */
        val backNormal: Vec2 = PocketGeometry.openBackNormal(pocket, facingA, facingB)

        private val mouthCenter: Vec2 = pocket.mouthCenter
        private val axis: Vec2 = pocket.axisIntoPocket
        private val tipToTip: Vec2 = pocket.jawTipB - pocket.jawTipA
        private val tipToTipLengthSq: Double = tipToTip.lengthSquared()

        val minX: Double = min(min(facingA.tip.x, facingB.tip.x), min(facingA.end.x, facingB.end.x))
        val maxX: Double = max(max(facingA.tip.x, facingB.tip.x), max(facingA.end.x, facingB.end.x))
        val minY: Double = min(min(facingA.tip.y, facingB.tip.y), min(facingA.end.y, facingB.end.y))
        val maxY: Double = max(max(facingA.tip.y, facingB.tip.y), max(facingA.end.y, facingB.end.y))

        /** Whether the box `[x0, x1] x [y0, y1]` comes within [margin] of this pocket's walls' box. */
        fun overlaps(x0: Double, x1: Double, y0: Double, y1: Double, margin: Double): Boolean =
            x1 >= minX - margin && x0 <= maxX + margin && y1 >= minY - margin && y0 <= maxY + margin

        /** Whether [p] lies within [margin] of this pocket's walls' box. */
        fun near(p: Vec2, margin: Double): Boolean = overlaps(p.x, p.x, p.y, p.y, margin)

        /**
         * Whether [contactPoint], a point on a cushion-nose line, lies where this pocket cuts the nose away: between
         * the jaw tips and on the pocket's side of the mouth line ([PocketGeometry.isInMouth]).
         */
        fun cutsNoseAt(contactPoint: Vec2): Boolean {
            val dx = contactPoint.x - pocket.jawTipA.x
            val dy = contactPoint.y - pocket.jawTipA.y
            val t = (dx * tipToTip.x + dy * tipToTip.y) / tipToTipLengthSq
            if (t < -1e-9 || t > 1.0 + 1e-9) return false
            return (contactPoint.x - mouthCenter.x) * axis.x + (contactPoint.y - mouthCenter.y) * axis.y >= -1e-9
        }

        /** Whether a centre at [p] has dropped into this pocket: past the fall edge, or past an open back. */
        fun isPast(p: Vec2): Boolean {
            if (p.distanceSquaredTo(holeCenter) <= holeRadiusSq) return true
            if (!openBack) return false
            return (p - facingA.tip).dot(facingA.inwardNormal) >= 0.0 &&
                (p - facingB.tip).dot(facingB.inwardNormal) >= 0.0 &&
                (p - facingA.end).dot(backNormal) > 0.0
        }

        /**
         * Whether a ball of radius [radius] centred at [p] fits here: its centre lies on the nose rectangle
         * ([length] x [width]) or in the opening between the facings, and the ball overlaps neither facing, neither
         * tip, nor the cushion noses beside the pocket (by more than [FIT_TOLERANCE_METERS]).
         */
        fun fits(p: Vec2, radius: Double, length: Double, width: Double): Boolean {
            val onNoseRectangle = p.x >= 0.0 && p.x <= length && p.y >= 0.0 && p.y <= width
            if (!onNoseRectangle && !inOpening(p)) return false
            val limit = radius - FIT_TOLERANCE_METERS
            val limitSq = limit * limit
            return segmentDistanceSq(p, facingA.tip, facingA.direction, facingA.lengthMeters) >= limitSq &&
                segmentDistanceSq(p, facingB.tip, facingB.direction, facingB.lengthMeters) >= limitSq &&
                segmentDistanceSq(p, facingA.tip, noseA, Double.POSITIVE_INFINITY) >= limitSq &&
                segmentDistanceSq(p, facingB.tip, noseB, Double.POSITIVE_INFINITY) >= limitSq
        }

        /**
         * Whether a ball of [radius] whose centre runs the straight line from [from] to [to] keeps clear of this
         * pocket's walls and fall edge: the swept centre stays at least `R` (less [FIT_TOLERANCE_METERS]) from both
         * facings, both tips and the cushion noses beside the pocket (each followed for [noseReach] from its tip), and
         * out of the fall-edge circle. Crossing a wall is a distance of zero.
         */
        fun pathClear(from: Vec2, to: Vec2, radius: Double, noseReach: Double): Boolean {
            val limit = radius - FIT_TOLERANCE_METERS
            val limitSq = limit * limit
            for (facing in facings) {
                if (segmentsDistanceSq(from, to, facing.tip, facing.end) < limitSq) return false
            }
            if (segmentsDistanceSq(from, to, facingA.tip, facingA.tip + noseA * noseReach) < limitSq) return false
            if (segmentsDistanceSq(from, to, facingB.tip, facingB.tip + noseB * noseReach) < limitSq) return false
            return pointSegmentDistanceSq(holeCenter, from, to) > holeRadiusSq
        }

        private fun inOpening(p: Vec2): Boolean =
            (p - facingA.tip).dot(facingA.inwardNormal) >= 0.0 &&
                (p - facingB.tip).dot(facingB.inwardNormal) >= 0.0 &&
                (p - mouthCenter).dot(axis) >= 0.0 &&
                (p - facingA.end).dot(backNormal) <= 0.0

        /**
         * [p] moved off every wall of this pocket it overlaps: out to `R` along the wall's inward normal (so a centre
         * behind a facing or a nose comes back in front of it) and radially off a tip.
         */
        fun pushInside(p: Vec2, radius: Double): Vec2 {
            var q = p
            repeat(PUSH_PASSES) {
                q = pushOffWall(q, radius, facingA.tip, noseA, noseInwardA, Double.POSITIVE_INFINITY)
                q = pushOffWall(q, radius, facingB.tip, noseB, noseInwardB, Double.POSITIVE_INFINITY)
                q = pushOffWall(q, radius, facingA.tip, facingA.direction, facingA.inwardNormal, facingA.lengthMeters)
                q = pushOffWall(q, radius, facingB.tip, facingB.direction, facingB.inwardNormal, facingB.lengthMeters)
                q = pushOffTip(q, radius, facingA.tip, noseA, facingA.direction, tipOutA)
                q = pushOffTip(q, radius, facingB.tip, noseB, facingB.direction, tipOutB)
            }
            return q
        }

        private companion object {
            const val PUSH_PASSES: Int = 3

            fun inwardOf(nose: Vec2, pocket: PocketSpec): Vec2 {
                val n = Vec2(-nose.y, nose.x)
                return if (n.dot(pocket.axisIntoPocket) > 0.0) -n else n
            }

            /** Squared distance from [p] to the segment from [start] along unit [direction] for [length]. */
            fun segmentDistanceSq(p: Vec2, start: Vec2, direction: Vec2, length: Double): Double {
                val rel = p - start
                val s = rel.dot(direction).coerceIn(0.0, length)
                val dx = rel.x - direction.x * s
                val dy = rel.y - direction.y * s
                return dx * dx + dy * dy
            }

            /** Squared distance from [p] to the segment [a]-[b]. */
            fun pointSegmentDistanceSq(p: Vec2, a: Vec2, b: Vec2): Double {
                val ab = b - a
                val lengthSq = ab.lengthSquared()
                val s = if (lengthSq < 1e-18) 0.0 else ((p - a).dot(ab) / lengthSq).coerceIn(0.0, 1.0)
                return p.distanceSquaredTo(a + ab * s)
            }

            /** Squared distance between the segments [p1]-[p2] and [q1]-[q2]: zero when they cross or touch. */
            fun segmentsDistanceSq(p1: Vec2, p2: Vec2, q1: Vec2, q2: Vec2): Double {
                val p = p2 - p1
                val q = q2 - q1
                val d1 = p.cross(q1 - p1)
                val d2 = p.cross(q2 - p1)
                val d3 = q.cross(p1 - q1)
                val d4 = q.cross(p2 - q1)
                if (d1 * d2 < 0.0 && d3 * d4 < 0.0) return 0.0
                return min(
                    min(pointSegmentDistanceSq(p1, q1, q2), pointSegmentDistanceSq(p2, q1, q2)),
                    min(pointSegmentDistanceSq(q1, p1, p2), pointSegmentDistanceSq(q2, p1, p2)),
                )
            }

            fun pushOffWall(p: Vec2, radius: Double, start: Vec2, direction: Vec2, normal: Vec2, length: Double): Vec2 {
                val rel = p - start
                val s = rel.dot(direction)
                if (s < 0.0 || s > length) return p
                val g = rel.dot(normal)
                return if (g >= radius) p else p + normal * (radius - g)
            }

            fun pushOffTip(p: Vec2, radius: Double, tip: Vec2, nose: Vec2, facing: Vec2, out: Vec2): Vec2 {
                val rel = p - tip
                if (rel.dot(nose) >= 0.0 || rel.dot(facing) >= 0.0) return p
                val d = rel.length()
                if (d >= radius) return p
                return tip + (if (d > 1e-12) rel / d else out) * radius
            }
        }
    }

    internal val mouths: List<Mouth> = table.pockets.map { Mouth(it) }

    /**
     * Whether a ball of [radius] centred at [point] sits on this surface: it overlaps no cushion or facing (allowing
     * [FIT_TOLERANCE_METERS]) and its centre has not passed a fall edge. A ball on a pocket's shelf is on the surface.
     */
    fun contains(point: Vec2, radius: Double = table.ballRadiusMeters): Boolean = fits(point, radius) && pocketAt(point) == null

    /**
     * Whether a ball of [radius] centred at [point] overlaps no cushion or facing, without looking at the fall edges:
     * true for a centre in the inset rectangle, or near a pocket where [Mouth.fits] holds.
     */
    fun fits(point: Vec2, radius: Double = table.ballRadiusMeters): Boolean {
        if (point.x >= radius && point.x <= lengthMeters - radius && point.y >= radius && point.y <= widthMeters - radius) {
            return true
        }
        for (mouth in mouths) {
            if (mouth.near(point, radius) && mouth.fits(point, radius, lengthMeters, widthMeters)) return true
        }
        return false
    }

    /**
     * Whether a ball of [radius] can roll the straight line from [from] to [to] without touching a jaw facing, a jaw
     * tip or the cushion noses beside a pocket, and without entering a fall-edge circle. It tells whether a cue ball's
     * line to a ghost ball in a pocket mouth is open: a ghost on a shelf can lie behind a facing from where the cue
     * ball is.
     *
     * The line is looked at only where it comes near a pocket's walls (their box, widened by [radius]), since the inset
     * rectangle is convex and a line between two of its points touches no cushion. A line that starts where a ball does
     * not [fit] (a centre that overlaps a wall, or is off the table) is not judged and counts as clear: the start is
     * not a place a ball can rest, so the walls it overlaps say nothing about the way out. A line that crosses the open back of a custom pocket whose facings stop short of its fall
     * edge is not caught.
     */
    fun isPathClear(from: Vec2, to: Vec2, radius: Double = table.ballRadiusMeters): Boolean {
        if (!fits(from, radius)) return true
        val x0 = min(from.x, to.x)
        val x1 = max(from.x, to.x)
        val y0 = min(from.y, to.y)
        val y1 = max(from.y, to.y)
        for (mouth in mouths) {
            if (!mouth.overlaps(x0, x1, y0, y1, radius)) continue
            if (!mouth.pathClear(from, to, radius, noseReachMeters)) return false
        }
        return true
    }

    /** The pocket a centre at [point] has dropped into ([PocketGeometry.containsRestingBall]), or `null`. */
    fun pocketAt(point: Vec2): PocketSpec? {
        for (mouth in mouths) if (mouth.isPast(point)) return mouth.pocket
        return null
    }

    /**
     * A centre for a ball of [radius] at or near [point] that [fits]: [point] itself when it fits, else the nearer of
     * [point] clamped to the inset rectangle and [point] pushed off the walls of a pocket it is near. It does not move
     * a centre out of a pocket it has dropped into. The simulation uses it to hold balls on the slate against rounding.
     */
    fun constrain(point: Vec2, radius: Double = table.ballRadiusMeters): Vec2 {
        if (fits(point, radius)) return point
        var best = clampToInsetRectangle(point, radius)
        var bestDistanceSq = best.distanceSquaredTo(point)
        for (mouth in mouths) {
            if (!mouth.near(point, 2.0 * radius)) continue
            val pushed = mouth.pushInside(point, radius)
            val distanceSq = pushed.distanceSquaredTo(point)
            if (distanceSq < bestDistanceSq && mouth.fits(pushed, radius, lengthMeters, widthMeters)) {
                best = pushed
                bestDistanceSq = distanceSq
            }
        }
        return best
    }

    /**
     * The centre nearest to [point] where a ball of [radius] can be put down and stay on the table: [point] itself
     * when the surface [contains] it, else the nearest of the candidates that it does. A centre between the cushions
     * or the facings is pushed out of them ([constrain]); one past a fall edge, which a ball put there would drop
     * from, is pulled back out of the hole to the edge. Use it to place a ball by hand or from a photo, where
     * [constrain] would leave a centre that has dropped where it is.
     */
    fun nearestOnSurface(point: Vec2, radius: Double = table.ballRadiusMeters): Vec2 {
        if (contains(point, radius)) return point
        val held = constrain(point, radius)
        var best = clampToInsetRectangle(point, radius)
        var bestDistanceSq = best.distanceSquaredTo(point)
        for (candidate in listOf(held, pullOutOfHole(point, radius), pullOutOfHole(held, radius))) {
            val distanceSq = candidate.distanceSquaredTo(point)
            if (distanceSq < bestDistanceSq && contains(candidate, radius)) {
                best = candidate
                bestDistanceSq = distanceSq
            }
        }
        return best
    }

    /**
     * [point] moved straight out of the hole it is past to just outside the fall edge, on the side toward the table
     * (a centre beyond the middle of the hole comes out on the table side of it, not the far one), then off the walls
     * beside the edge; repeated, since that can carry it back past the edge. [point] itself when it is past no fall
     * edge.
     */
    private fun pullOutOfHole(point: Vec2, radius: Double): Vec2 {
        var p = point
        repeat(PULL_BACK_PASSES) {
            val mouth = mouths.firstOrNull { it.isPast(p) } ?: return p
            val axis = mouth.pocket.axisIntoPocket
            var fromHole = p - mouth.holeCenter
            val along = fromHole.dot(axis)
            if (along > 0.0) fromHole -= axis * (2.0 * along)
            val length = fromHole.length()
            val outward = if (length > 1e-12) fromHole / length else -axis
            p = constrain(mouth.holeCenter + outward * (mouth.holeRadius + FIT_TOLERANCE_METERS), radius)
        }
        return p
    }

    /** [point] clamped to the inset rectangle `[R, L - R] x [R, W - R]` (to its middle on a table narrower than a ball). */
    fun clampToInsetRectangle(point: Vec2, radius: Double = table.ballRadiusMeters): Vec2 {
        val minX = radius.coerceAtMost(lengthMeters * 0.5)
        val maxX = (lengthMeters - radius).coerceAtLeast(minX)
        val minY = radius.coerceAtMost(widthMeters * 0.5)
        val maxY = (widthMeters - radius).coerceAtLeast(minY)
        return Vec2(point.x.coerceIn(minX, maxX), point.y.coerceIn(minY, maxY))
    }

    /**
     * Whether [contactPoint], a point on a cushion-nose line, lies in a pocket mouth where the nose is cut away, so a
     * ball touching the line there meets no cushion.
     */
    internal fun noseCutAwayAt(contactPoint: Vec2): Boolean {
        for (mouth in mouths) if (mouth.cutsNoseAt(contactPoint)) return true
        return false
    }

    companion object {
        /**
         * Overlap with a wall that [fits] still accepts, metres: event times found by bisection can leave a centre a
         * fraction of a micron past a wall.
         */
        const val FIT_TOLERANCE_METERS: Double = 1e-6

        /** How often [nearestOnSurface] alternates between leaving a fall edge and moving off the walls beside it. */
        private const val PULL_BACK_PASSES: Int = 3
    }
}
