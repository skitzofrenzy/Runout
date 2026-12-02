package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PocketKind
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the geometry of a real pocket ([PocketSpec]: two jaw tips, the mouth between them, the facings, the shelf and
 * the fall edge) says about a ball heading for it. Pure functions, SI units.
 *
 * - **The pocket itself.** Each jaw tip starts a facing ([facing]), a straight wall that runs back at the facing angle
 *   until it meets the fall edge, an arc of radius [PocketSpec.holeRadiusMeters] around [PocketSpec.holeCenter] whose
 *   nearest point lies on the pocket's axis at the shelf depth behind the mouth. The slate between the mouth, the
 *   facings and the arc is the shelf, part of the playing surface ([PlayingSurface]). A ball drops when its centre
 *   passes the fall edge ([isPastFallEdge]), at any speed.
 * - **Straight entry.** [entryWindow] gives the lines from a ball that reach the fall edge without touching a facing
 *   or a jaw tip, and [aimPoint] where to send the ball. The whole set of directions that pot a ball, with the
 *   rebounds off the jaws and the speed it arrives at, is [PocketEntry.window].
 */
object PocketGeometry {
    /**
     * Width of the cloth-covered cushion behind a facing, 2 in: the WPA allows 1 7/8 to 2 in and Alciatore's pocket
     * proof (technical proof B.15) uses 2 in. It sets the facing's full length, `c / sin(alpha)` ([facingLength]).
     */
    const val CUSHION_WIDTH_METERS: Double = 0.0508

    /**
     * Restitution of a ball meeting a facing, as a multiple of the table's cushion restitution
     * ([ClothParams.cushionRestitutionEc]). No source measures facings. Their rubber is thinner and somewhat harder
     * than a cushion's, which argues for a restitution at or a little above the cushion's by an amount nothing yet
     * sizes, so this starts equal to it: `1.0`, an estimate. Friction is the cushion's, since the same cloth covers
     * both ([facingContactCloth]).
     */
    const val FACING_RESTITUTION_RATIO: Double = 1.0

    /** The cloth and cushion parameters a facing contact uses on a table with [cloth]: see [FACING_RESTITUTION_RATIO]. */
    fun facingContactCloth(cloth: ClothParams): ClothParams =
        if (FACING_RESTITUTION_RATIO == 1.0) {
            cloth
        } else {
            cloth.copy(
                cushionRestitutionEc = (cloth.cushionRestitutionEc * FACING_RESTITUTION_RATIO)
                    .coerceIn(ClothParams.MIN_CUSHION_RESTITUTION_EC, ClothParams.MAX_CUSHION_RESTITUTION_EC),
            )
        }

    /** Arrival speed assumed by callers that have no speed of their own (position maps, pocket counts), m/s. */
    const val NOMINAL_ARRIVAL_SPEED_MPS: Double = 1.5

    /**
     * The straight lines from a ball of radius [ballRadius] at [ballCenter] into [pocket]: the directions in which its
     * centre reaches the fall edge before the ball touches a facing or a jaw tip. Measured from the direction to the
     * centre of the fall edge ([PocketSpec.holeCenter]), they are the directions that meet the fall-edge circle between
     * the lines to the two jaw tips ([PocketEntry.mouthSpan]), less the directions that come within `R` of either tip
     * and those that cross either facing's wall (the line `R` in front of the facing) outside the fall edge. Closed
     * when no line clears the jaws, and for a ball whose centre has passed the fall edge. Pure geometry: whether the
     * ball still has the speed to get there, and the lines that go in off a facing, are in [PocketEntry.window].
     */
    fun entryWindow(ballCenter: Vec2, pocket: PocketSpec, ballRadius: Double): EntryWindow {
        val toHole = pocket.holeCenter - ballCenter
        val holeDistance = toHole.length()
        val base = if (holeDistance > 1e-12) toHole / holeDistance else pocket.axisIntoPocket
        val holeRadius = pocket.holeRadiusMeters
        if (holeDistance <= holeRadius) return EntryWindow(base, emptyList())
        val reach = asin(holeRadius / holeDistance)
        // Only lines between the jaw tips enter the mouth; the others meet a cushion first.
        val span = PocketEntry.mouthSpan(ballCenter, pocket).arcs.firstOrNull() ?: return EntryWindow(base, emptyList())
        var arcs = listOf(EntryWindow.Arc(maxOf(-reach, span.lo), minOf(reach, span.hi)))
        if (arcs[0].hi <= arcs[0].lo) return EntryWindow(base, emptyList())
        for (tip in arrayOf(pocket.jawTipA, pocket.jawTipB)) {
            val toTip = tip - ballCenter
            val tipDistance = toTip.length()
            val angle = base.angleTo(toTip)
            val half = if (tipDistance <= ballRadius) 0.5 * PI else asin(ballRadius / tipDistance)
            arcs = EntryWindow.subtract(arcs, angle - half, angle + half)

            // The facing's wall: the part of the line R in front of it that lies outside the fall edge.
            val facing = facing(pocket, tip)
            if (facing.lengthMeters <= 0.0) continue
            val n = facing.inwardNormal
            val wallStart = facing.tip + n * ballRadius
            if ((ballCenter - wallStart).dot(n) <= 0.0) continue
            val wallLength = wallOutsideFallEdge(wallStart, facing.direction, facing.lengthMeters, pocket)
            if (wallLength <= 0.0) continue
            val a = base.angleTo(wallStart - ballCenter)
            val b = base.angleTo(wallStart + facing.direction * wallLength - ballCenter)
            arcs = EntryWindow.subtract(arcs, minOf(a, b), maxOf(a, b))
        }
        return EntryWindow(base, arcs)
    }

    /**
     * Length of the wall from [start] along unit [direction] (at most [length]) before it enters [pocket]'s fall-edge
     * circle; `0.0` when it starts inside it.
     */
    private fun wallOutsideFallEdge(start: Vec2, direction: Vec2, length: Double, pocket: PocketSpec): Double {
        val rel = pocket.holeCenter - start
        val r = pocket.holeRadiusMeters
        val c = rel.lengthSquared() - r * r
        if (c <= 0.0) return 0.0
        val b = rel.dot(direction)
        val disc = b * b - c
        if (b <= 0.0 || disc < 0.0) return length
        return minOf(length, b - sqrt(disc))
    }

    /**
     * Where to send a ball at [ballCenter] into [pocket]: the point where the middle of its aim window
     * ([PocketEntry.aimWindow]: the lines that pass both jaw tips by a ball radius, or for a ball close to a rail, on
     * [table] or with [windows], the lines that go in off the jaws) crosses the mouth line. Failing those, the middle
     * of the mouth as seen from the ball ([PocketEntry.mouthSpan]), and [PocketSpec.mouthCenter] when even that is
     * closed. A ball already on the shelf, past the mouth line, is aimed at the fall edge along the middle of its
     * window, which for it is every direction toward the centre of the edge ([PocketEntry.mouthSpan]).
     */
    fun aimPoint(
        ballCenter: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        table: TableSpec? = null,
        windows: PocketEntry.Cache? = null,
    ): Vec2 = aimPointThrough(ballCenter, pocket, PocketEntry.aimWindow(ballCenter, pocket, ballRadius, table, windows))

    /**
     * The point where the middle of [window] (from [ballCenter]) crosses [pocket]'s mouth line, or for a ball on the
     * shelf its fall edge; see [aimPoint].
     */
    internal fun aimPointThrough(ballCenter: Vec2, pocket: PocketSpec, window: EntryWindow): Vec2 {
        val through = if (window.isOpen) window else PocketEntry.mouthSpan(ballCenter, pocket)
        if (!through.isOpen) return pocket.mouthCenter
        rayLineIntersection(ballCenter, through.bisector, pocket.jawTipA, pocket.jawTipB)?.let { return it }
        // A ball already past the mouth line, on the shelf, has no mouth line ahead: it is sent straight at the fall
        // edge, where the middle of its window (toward the centre of the edge) crosses it.
        val toEdge = PocketEntry.distanceToFallEdge(ballCenter, through.bisector, pocket)
        return if (toEdge != null) ballCenter + through.bisector * toEdge else pocket.mouthCenter
    }

    /**
     * Whether a ball centred at [point] is already in [pocket]: its centre has passed the fall edge ([isPastFallEdge]).
     * A ball resting on the shelf, between the mouth and the fall edge, is on the table. [ballRadius] does not enter,
     * since the rule looks at the centre alone; it is kept so that existing callers read the same.
     */
    @Suppress("UNUSED_PARAMETER")
    fun containsRestingBall(point: Vec2, pocket: PocketSpec, ballRadius: Double): Boolean =
        isPastFallEdge(point, pocket) || isPastOpenBack(point, pocket)

    /**
     * Whether a ball centred at [point] has dropped into [pocket]: its centre lies within [PocketSpec.holeRadiusMeters]
     * of [PocketSpec.holeCenter], past the fall edge. There is no speed test. Once its centre is over the edge a ball
     * has no slate under its centre of mass, and gravity's torque about the edge only turns it farther out, so speed
     * decides how it goes over (pivoting or flying), not whether. A ball that has passed the edge is potted even if it
     * would still touch a facing before it falls clear: the same simplification as Alciatore's pocket proofs, which end
     * every pocketed path at the rim. See `docs/research/physics.md` (The drop rule).
     */
    fun isPastFallEdge(point: Vec2, pocket: PocketSpec): Boolean {
        val r = pocket.holeRadiusMeters
        return point.distanceSquaredTo(pocket.holeCenter) <= r * r
    }

    /**
     * Whether [point] lies behind the back of [pocket]'s shelf in a pocket whose facings do not reach the fall edge
     * (only a custom pocket whose facings do not close in can be like that): between the facings and past the line
     * joining their ends. Always false when both facings end on the fall edge, as they do for every preset cut.
     */
    internal fun isPastOpenBack(point: Vec2, pocket: PocketSpec): Boolean {
        val a = facing(pocket, pocket.jawTipA)
        val b = facing(pocket, pocket.jawTipB)
        if (a.reachesFallEdge && b.reachesFallEdge) return false
        if ((point - a.tip).dot(a.inwardNormal) < 0.0 || (point - b.tip).dot(b.inwardNormal) < 0.0) return false
        return (point - a.end).dot(openBackNormal(pocket, a, b)) > 0.0
    }

    /** Unit normal of the line joining the ends of facings [a] and [b] of [pocket], pointing into the pocket. */
    internal fun openBackNormal(pocket: PocketSpec, a: Facing, b: Facing): Vec2 {
        val chord = b.end - a.end
        val back = Vec2(-chord.y, chord.x).normalized()
        return if (back.dot(pocket.axisIntoPocket) < 0.0) -back else back
    }

    /**
     * One jaw facing of a pocket: the wall from the jaw [tip] along [direction] to [end], where it meets the fall edge,
     * [lengthMeters] long. [inwardNormal] points from the facing into the mouth. [reachesFallEdge] is false only when
     * the facing never meets the fall-edge arc (a custom pocket whose facings do not close in); it then runs the full
     * [facingLength].
     */
    data class Facing(
        val tip: Vec2,
        val end: Vec2,
        val direction: Vec2,
        val inwardNormal: Vec2,
        val lengthMeters: Double,
        val reachesFallEdge: Boolean = true,
    )

    /**
     * The facing that starts at [tip], one of [pocket]'s jaw tips. It leaves the tip at [PocketSpec.facingAngleRad]
     * from the cushion nose, measured through the cushion, and ends where it first meets the fall-edge arc. For every
     * preset cut that is short of the back of the cushion ([facingLength]): about 65 mm along an 82.5 mm facing for a
     * Tournament corner, for example.
     */
    fun facing(pocket: PocketSpec, tip: Vec2): Facing {
        val noseAway = noseAwayFromPocket(pocket, tip)
        var outward = Vec2(-noseAway.y, noseAway.x)
        if (outward.dot(pocket.axisIntoPocket) < 0.0) outward = -outward
        val f = pocket.facingAngleRad
        val direction = noseAway * cos(f) + outward * sin(f)
        val normal = facingNormal(pocket, tip)
        // First point of the ray tip + s * direction on the fall-edge circle: s^2 + 2 b s + c = 0.
        val w = tip - pocket.holeCenter
        val r = pocket.holeRadiusMeters
        val c = w.lengthSquared() - r * r
        if (c <= 0.0) return Facing(tip, tip, direction, normal, 0.0)
        val b = w.dot(direction)
        val disc = b * b - c
        val s = if (disc >= 0.0) -b - sqrt(disc) else -1.0
        if (s < 0.0) {
            val full = facingLength(pocket)
            return Facing(tip, tip + direction * full, direction, normal, full, reachesFallEdge = false)
        }
        return Facing(tip, tip + direction * s, direction, normal, s)
    }

    /** Angle between a facing of [pocket] and the pocket's axis: `alpha - 135°` for a corner, `alpha - 90°` for a side. */
    fun facingAngleToAxisRad(pocket: PocketSpec): Double = pocket.facingAngleRad - when (pocket.kind) {
        PocketKind.CORNER -> 0.75 * PI
        PocketKind.SIDE -> 0.5 * PI
    }

    /**
     * Full length of a facing of [pocket], from the tip to the back of a cushion [cushionWidthMeters] wide:
     * `c / sin(alpha)` (Alciatore, technical proof B.15).
     */
    fun facingLength(pocket: PocketSpec, cushionWidthMeters: Double = CUSHION_WIDTH_METERS): Double =
        cushionWidthMeters / sin(pocket.facingAngleRad)

    /**
     * Width between [pocket]'s facings at the back of a cushion [cushionWidthMeters] wide, `m - 2 l sin(theta)` with
     * `l` the [facingLength] and `theta` the [facingAngleToAxisRad] (Alciatore, technical proof B.15). Every preset's
     * is wider than its ball, so a ball cannot wedge between the facings.
     */
    fun throatWidth(pocket: PocketSpec, cushionWidthMeters: Double = CUSHION_WIDTH_METERS): Double =
        pocket.mouthWidthMeters - 2.0 * facingLength(pocket, cushionWidthMeters) * sin(facingAngleToAxisRad(pocket))

    /** The nearest point of [pocket]'s fall edge to the table: on its axis, [PocketSpec.shelfDepthMeters] behind the mouth. */
    fun fallEdgePoint(pocket: PocketSpec): Vec2 = pocket.mouthCenter + pocket.axisIntoPocket * pocket.shelfDepthMeters

    /**
     * Unit direction along the cushion nose that ends at [tip], one of [pocket]'s jaw tips, pointing away from the
     * pocket.
     */
    internal fun noseAwayFromPocket(pocket: PocketSpec, tip: Vec2): Vec2 = when (pocket.kind) {
        PocketKind.SIDE -> (tip - pocket.mouthCenter).normalized()
        PocketKind.CORNER -> {
            val corner = pocket.mouthCenter + pocket.axisIntoPocket * (pocket.mouthWidthMeters * 0.5)
            (tip - corner).normalized()
        }
    }

    /**
     * Whether [contactPoint], a point on the cushion-nose rectangle, lies in the mouth of [pocket], where there is no
     * cushion: between the jaw tips and on the pocket side of the mouth line.
     */
    fun isInMouth(contactPoint: Vec2, pocket: PocketSpec): Boolean {
        val ab = pocket.jawTipB - pocket.jawTipA
        val t = (contactPoint - pocket.jawTipA).dot(ab) / ab.lengthSquared()
        if (t < -1e-9 || t > 1.0 + 1e-9) return false
        return (contactPoint - pocket.mouthCenter).dot(pocket.axisIntoPocket) >= -1e-9
    }

    /**
     * Unit normal of the facing that starts at [tip] (one of [pocket]'s jaw tips), pointing out of the cushion into
     * the mouth. The facing leaves the tip at [PocketSpec.facingAngleRad] from the cushion nose, measured through the
     * cushion.
     */
    fun facingNormal(pocket: PocketSpec, tip: Vec2): Vec2 {
        val noseAway = noseAwayFromPocket(pocket, tip)
        var outward = Vec2(-noseAway.y, noseAway.x)
        if (outward.dot(pocket.axisIntoPocket) < 0.0) outward = -outward
        val f = pocket.facingAngleRad
        val facing = noseAway * cos(f) + outward * sin(f)
        var normal = Vec2(-facing.y, facing.x)
        if (normal.dot(pocket.mouthCenter - tip) < 0.0) normal = -normal
        return normal
    }

    /** Point where the ray from [origin] along [direction] meets the infinite line through [a] and [b], or `null`. */
    private fun rayLineIntersection(origin: Vec2, direction: Vec2, a: Vec2, b: Vec2): Vec2? {
        val s = b - a
        val denom = direction.cross(s)
        if (abs(denom) < 1e-18) return null
        val t = (a - origin).cross(s) / denom
        return if (t < 0.0) null else origin + direction * t
    }
}
