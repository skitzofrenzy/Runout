package com.runout.engine.physics

import com.runout.engine.math.Vec2
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Directions from a ball's centre, as sorted, disjoint [arcs] of signed angles (radians, counter-clockwise positive)
 * measured from the unit direction [base]: the directions in which the ball can be sent into a pocket.
 */
class EntryWindow internal constructor(val base: Vec2, val arcs: List<Arc>) {
    /** A closed arc of angles from [base], radians. */
    data class Arc(val lo: Double, val hi: Double) {
        val width: Double get() = hi - lo
    }

    /** Whether any direction goes in. */
    val isOpen: Boolean get() = arcs.isNotEmpty()

    /** Total width of the arcs, radians. */
    val widthRadians: Double get() = arcs.sumOf { it.width }

    /** The widest arc, or `null` when the window is closed. */
    val widestArc: Arc? get() = arcs.maxByOrNull { it.width }

    /** Half the width of the widest arc, radians; `0.0` when the window is closed. */
    val halfAngleRadians: Double get() = (widestArc?.width ?: 0.0) * 0.5

    /** The direction in the middle of the widest arc, or [base] when the window is closed. */
    val bisector: Vec2 get() = widestArc?.let { direction(0.5 * (it.lo + it.hi)) } ?: base

    /** The unit direction at [angle] radians from [base]. */
    fun direction(angle: Double): Vec2 = base.rotate(angle)

    /** Angle of [direction] from [base], radians in `[-PI, PI]`. */
    fun angleOf(direction: Vec2): Double = base.angleTo(direction)

    /** Whether [direction] lies in one of the arcs. */
    fun contains(direction: Vec2): Boolean {
        val angle = angleOf(direction)
        return arcs.any { angle >= it.lo && angle <= it.hi }
    }

    internal companion object {
        /** [arcs] with the open interval ([lo], [hi]) removed. */
        fun subtract(arcs: List<Arc>, lo: Double, hi: Double): List<Arc> {
            if (hi <= lo) return arcs
            val out = ArrayList<Arc>(arcs.size + 1)
            for (arc in arcs) {
                if (hi <= arc.lo || lo >= arc.hi) {
                    out += arc
                    continue
                }
                if (lo > arc.lo) out += Arc(arc.lo, lo)
                if (hi < arc.hi) out += Arc(hi, arc.hi)
            }
            return out
        }
    }
}

/**
 * The directions that pot a ball, worked out with the same rule as the table simulation ([TableCollisionSimulator]):
 * a ball drops when its centre passes a pocket's fall edge, it meets the jaw facings and jaw tips as walls, and it can
 * come to rest on the shelf before the edge.
 *
 * - [PocketGeometry.entryWindow] is the straight part: the lines from the ball that reach the fall edge without
 *   touching a facing or a tip. It is pure geometry.
 * - [window] adds the speed and the jaws. A line that meets a facing or a tip first still pots if the rebound sends the
 *   ball on over the edge (directly or after more contacts); one on which the ball runs out of speed on the shelf does
 *   not (it is left hanging in the jaws). Each such line is followed with the simulation's own contact model
 *   ([TableCollisionSimulator.traceIntoPocket]), so the window agrees with what the simulation does to a ball sent
 *   along it. A line that meets a cushion before the jaws is not counted, though the simulation can still drop a ball
 *   that comes off the cushion right beside a jaw.
 * - [mouthSpan] holds every direction [window] can contain at any speed: those between the lines to the two jaw tips.
 *   A line outside it meets the cushion or the outside of a tip first.
 *
 * The ball is taken to arrive rolling, with no side spin, at [window]'s arrival speed: its speed where its centre
 * crosses the mouth line (the line between the jaw tips). A ball that is still sliding when it reaches the jaws (one
 * struck firmly from close by) meets them a little differently.
 */
object PocketEntry {
    /**
     * Arrival speeds, m/s, at which [Cache] works the windows out; a speed between two of them is shared between their
     * windows ([knotsFor]). Each is twice the one before, from 0.1 m/s (a ball that only just carries over a corner's
     * shelf) to 3.2 m/s (above it the jaws do much the same at any speed).
     */
    val ARRIVAL_SPEED_KNOTS_MPS: DoubleArray = doubleArrayOf(0.1, 0.2, 0.4, 0.8, 1.6, 3.2)

    /**
     * Index in [ARRIVAL_SPEED_KNOTS_MPS] of the soft arrival speed, 0.4 m/s, at which [canPot] looks for a line off the
     * jaws: the windows are about at their widest there, since a soft ball carries its roll over the edge after a
     * facing where a firm one comes back out.
     */
    const val SOFT_KNOT: Int = 2

    /** Lines sampled across the mouth before the edges between going in and not are bisected. */
    private const val WINDOW_SAMPLES: Int = 12

    /**
     * Bisection steps for each edge of [window]: the mouth span divided by [WINDOW_SAMPLES] and 2^7, under 0.005
     * degrees for a ball a metre from a pocket.
     */
    private const val EDGE_BISECTIONS: Int = 7

    /**
     * The directions in which a ball of [ballRadius] at [ballCenter] on [table] can be sent into [pocket] when it
     * reaches the mouth line at [arrivalSpeedMps]: every line through [mouthSpan] is decided by [pots]. The span is
     * sampled at [WINDOW_SAMPLES] lines (and on both sides of each edge of [PocketGeometry.entryWindow]) and each
     * change between going in and not is bisected, so an arc narrower than the gap between two samples can be missed.
     */
    fun window(
        table: TableSpec,
        ballCenter: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        arrivalSpeedMps: Double,
    ): EntryWindow {
        val span = mouthSpan(ballCenter, pocket)
        val spanArc = span.arcs.firstOrNull() ?: return span
        val base = span.base
        val jaws = Jaws(table, pocket)
        val goesIn = { angle: Double -> jaws.pots(ballCenter, base.rotate(angle), ballRadius, arrivalSpeedMps) }
        val samples = sampleAngles(ballCenter, pocket, ballRadius, spanArc)

        val arcs = ArrayList<EntryWindow.Arc>()
        var previous = samples[0]
        var previousIn = goesIn(previous)
        var runStart = if (previousIn) previous else Double.NaN
        for (k in 1 until samples.size) {
            val angle = samples[k]
            if (angle <= previous) continue
            val isIn = goesIn(angle)
            if (isIn != previousIn) {
                var lo = previous
                var hi = angle
                repeat(EDGE_BISECTIONS) {
                    val mid = 0.5 * (lo + hi)
                    if (goesIn(mid) == previousIn) lo = mid else hi = mid
                }
                val edge = 0.5 * (lo + hi)
                if (isIn) runStart = edge else arcs += EntryWindow.Arc(runStart, edge)
            }
            previous = angle
            previousIn = isIn
        }
        if (previousIn) arcs += EntryWindow.Arc(runStart, previous)
        return EntryWindow(base, arcs)
    }

    /**
     * The lines [window] starts from, as angles from the [mouthSpan]'s base: [WINDOW_SAMPLES] steps across [spanArc]
     * and both sides of each edge of the straight [PocketGeometry.entryWindow], sorted.
     */
    private fun sampleAngles(
        ballCenter: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        spanArc: EntryWindow.Arc,
    ): List<Double> {
        val samples = ArrayList<Double>(WINDOW_SAMPLES + 9)
        for (i in 0..WINDOW_SAMPLES) samples += spanArc.lo + spanArc.width * i / WINDOW_SAMPLES
        val straight = PocketGeometry.entryWindow(ballCenter, pocket, ballRadius)
        val nudge = spanArc.width * 1e-6
        for (arc in straight.arcs) {
            val edges = doubleArrayOf(arc.lo - nudge, arc.lo + nudge, 0.5 * (arc.lo + arc.hi), arc.hi - nudge, arc.hi + nudge)
            for (edge in edges) {
                if (edge > spanArc.lo && edge < spanArc.hi) samples += edge
            }
        }
        samples.sort()
        return samples
    }

    /**
     * Whether [window] at [arrivalSpeedMps] is open, found without working the window out: true at the first of its
     * sample lines that goes in. It answers as [window] would, since [window] is open exactly when one of those lines
     * is.
     */
    fun isOpen(
        table: TableSpec,
        ballCenter: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        arrivalSpeedMps: Double,
    ): Boolean {
        val span = mouthSpan(ballCenter, pocket)
        val spanArc = span.arcs.firstOrNull() ?: return false
        val jaws = Jaws(table, pocket)
        return sampleAngles(ballCenter, pocket, ballRadius, spanArc).any {
            jaws.pots(ballCenter, span.base.rotate(it), ballRadius, arrivalSpeedMps)
        }
    }

    /**
     * Whether a ball of [ballRadius] at [ballCenter] counts as a pot into [pocket] at all: a straight line takes its
     * centre over the fall edge without touching a jaw ([PocketGeometry.entryWindow] is open), or, on [table] (or the
     * table of [windows], which keeps the answer), a line goes in off the jaws at the soft arrival speed of [SOFT_KNOT]
     * (as a ball rolled along a rail into a corner does). With neither only the straight lines count.
     */
    fun canPot(
        ballCenter: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        table: TableSpec? = null,
        windows: Cache? = null,
    ): Boolean {
        if (PocketGeometry.entryWindow(ballCenter, pocket, ballRadius).isOpen) return true
        if (windows != null) return windows.isOpenAt(ballCenter, pocket, ballRadius, SOFT_KNOT)
        return table != null && isOpen(table, ballCenter, pocket, ballRadius, ARRIVAL_SPEED_KNOTS_MPS[SOFT_KNOT])
    }

    /**
     * The window a ball is aimed through, whose middle is the aim ([PocketGeometry.aimPoint]): the lines that pass both
     * jaw tips by a ball radius ([tipClearanceWindow]), whose middle stays within about a millimetre of the middle of
     * the full [window] at medium pace (the facings send back in about as many lines on one side as on the other). When
     * no line clears both tips (a ball close to a rail), on [table] (or the table of [windows], which keeps it) the
     * window at the soft arrival speed of [SOFT_KNOT], the lines that go in off the jaws.
     */
    fun aimWindow(
        ballCenter: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        table: TableSpec? = null,
        windows: Cache? = null,
    ): EntryWindow {
        val clearance = tipClearanceWindow(ballCenter, pocket, ballRadius)
        if (clearance.isOpen) return clearance
        return when {
            windows != null -> windows.at(ballCenter, pocket, ballRadius, SOFT_KNOT)
            table != null -> window(table, ballCenter, pocket, ballRadius, ARRIVAL_SPEED_KNOTS_MPS[SOFT_KNOT])
            else -> clearance
        }
    }

    /**
     * The directions from [ballCenter] that pass both of [pocket]'s jaw tips by [ballRadius] (the inner tangents to
     * circles of that radius around them), measured like [mouthSpan]; closed when the tips leave no such line.
     */
    fun tipClearanceWindow(ballCenter: Vec2, pocket: PocketSpec, ballRadius: Double): EntryWindow {
        val span = mouthSpan(ballCenter, pocket)
        val arc = span.arcs.firstOrNull() ?: return span
        if ((ballCenter - pocket.mouthCenter).dot(pocket.axisIntoPocket) >= 0.0) return span
        val a = span.angleOf(pocket.jawTipA - ballCenter)
        val b = span.angleOf(pocket.jawTipB - ballCenter)
        fun inset(tip: Vec2): Double {
            val d = tip.distanceTo(ballCenter)
            return if (d <= ballRadius) 0.5 * PI else kotlin.math.asin(ballRadius / d)
        }
        val lo = arc.lo + if (a < b) inset(pocket.jawTipA) else inset(pocket.jawTipB)
        val hi = arc.hi - if (a < b) inset(pocket.jawTipB) else inset(pocket.jawTipA)
        return EntryWindow(span.base, if (hi > lo) listOf(EntryWindow.Arc(lo, hi)) else emptyList())
    }

    /**
     * The directions from [ballCenter] between the lines to [pocket]'s two jaw tips, measured from the direction to the
     * centre of the fall edge: every direction [window] can hold at any speed. For a ball already past the mouth line
     * (on the shelf) every direction with a component toward the centre of the fall edge. Closed for a ball whose
     * centre has passed the fall edge.
     */
    fun mouthSpan(ballCenter: Vec2, pocket: PocketSpec): EntryWindow {
        val toHole = pocket.holeCenter - ballCenter
        val distance = toHole.length()
        val base = if (distance > 1e-12) toHole / distance else pocket.axisIntoPocket
        if (distance <= pocket.holeRadiusMeters) return EntryWindow(base, emptyList())
        if ((ballCenter - pocket.mouthCenter).dot(pocket.axisIntoPocket) >= 0.0) {
            return EntryWindow(base, listOf(EntryWindow.Arc(-0.5 * PI, 0.5 * PI)))
        }
        val a = base.angleTo(pocket.jawTipA - ballCenter)
        val b = base.angleTo(pocket.jawTipB - ballCenter)
        return EntryWindow(base, listOf(EntryWindow.Arc(minOf(a, b), maxOf(a, b))))
    }

    /**
     * Whether a ball of [ballRadius] sent from [ballCenter] along [direction], reaching [pocket]'s mouth line rolling
     * at [arrivalSpeedMps] with no other ball in the way, drops into [pocket] on [table]. The straight run is solved in
     * closed form: the ball pots if its centre reaches the fall edge before it touches a facing or a jaw tip and before
     * it stops. When it meets a facing or a tip first, the contact ([CushionContact.rebound], as in the simulation) and
     * everything after it are followed with [TableCollisionSimulator.traceIntoPocket]. A ball that stops on the shelf
     * does not pot.
     */
    fun pots(
        table: TableSpec,
        ballCenter: Vec2,
        direction: Vec2,
        pocket: PocketSpec,
        ballRadius: Double,
        arrivalSpeedMps: Double,
    ): Boolean = Jaws(table, pocket).pots(ballCenter, direction, ballRadius, arrivalSpeedMps)

    /** [pocket]'s jaws on [table], worked out once for the many lines of a [window]. */
    private class Jaws(val table: TableSpec, val pocket: PocketSpec) {
        val motion = BallMotion(table.cloth)
        val facingCloth = PocketGeometry.facingContactCloth(table.cloth)
        val mouth = PlayingSurface.Mouth(pocket)
        val facings = mouth.facings
        val noses = arrayOf(mouth.noseA, mouth.noseB)
        val noseNormals = arrayOf(mouth.noseInwardA, mouth.noseInwardB)

        fun pots(ballCenter: Vec2, direction: Vec2, ballRadius: Double, arrivalSpeedMps: Double): Boolean {
            val u = direction.normalized()
            val r = ballRadius
            val deceleration = motion.rollingDeceleration
            val toMouth = distanceToMouthLine(ballCenter, u, pocket)
            val start = ballCenter
            val startSpeedSq = arrivalSpeedMps * arrivalSpeedMps + 2.0 * deceleration * (toMouth ?: 0.0)
            if (startSpeedSq <= 0.0) return false
            val reach = startSpeedSq / (2.0 * deceleration)

            val fall = rayCircleEntry(start, u, pocket.holeCenter, pocket.holeRadiusMeters)
            var wall = Double.POSITIVE_INFINITY
            var normal = Vec2.ZERO
            var cloth = facingCloth
            // The cushion beside each tip: a line that clips it comes off the cushion first, as in the simulation.
            for (i in 0..1) {
                val t = noseCrossing(start, u, facings[i].tip, noses[i], noseNormals[i], r)
                if (t != null && t < wall && !table.playingSurface.noseCutAwayAt(start + u * t - noseNormals[i] * r)) {
                    wall = t
                    normal = noseNormals[i]
                    cloth = table.cloth
                }
            }
            for (facing in facings) {
                val t = rayCircleEntry(start, u, facing.tip, r)
                if (t != null && t < wall) {
                    wall = t
                    normal = (start + u * t - facing.tip).normalized()
                    cloth = facingCloth
                }
                val ft = facingCrossing(start, u, facing, r)
                if (ft != null && ft < wall) {
                    wall = ft
                    normal = facing.inwardNormal
                    cloth = facingCloth
                }
            }
            if (fall != null && fall <= wall) return fall <= reach
            if (wall > reach) return false
            val speed = sqrt((startSpeedSq - 2.0 * deceleration * wall).coerceAtLeast(0.0))
            val arriving = BallState.rolling(start + u * wall, u * speed)
            val leaving = CushionContact.rebound(arriving, normal, cloth)
            return TableCollisionSimulator.traceIntoPocket(table, leaving, r, pocket.id, motion = motion) ==
                TableCollisionSimulator.JawOutcome.DROPS
        }
    }

    /**
     * Distance from [from] along unit [direction] to the line through [pocket]'s jaw tips, or `null` when the ray does
     * not meet it ahead.
     */
    fun distanceToMouthLine(from: Vec2, direction: Vec2, pocket: PocketSpec): Double? {
        val s = pocket.jawTipB - pocket.jawTipA
        val denom = direction.cross(s)
        if (abs(denom) < 1e-18) return null
        val t = (pocket.jawTipA - from).cross(s) / denom
        return t.takeIf { it >= 0.0 }
    }

    /**
     * Distance from [from] along unit [direction] at which a centre enters [pocket]'s fall edge (`0.0` if it is already
     * past it), or `null` when the line misses it.
     */
    fun distanceToFallEdge(from: Vec2, direction: Vec2, pocket: PocketSpec): Double? =
        rayCircleEntry(from, direction, pocket.holeCenter, pocket.holeRadiusMeters)

    /** First distance along unit [u] from [p] at which the ray enters the circle ([c], [radius]); `0.0` inside it. */
    private fun rayCircleEntry(p: Vec2, u: Vec2, c: Vec2, radius: Double): Double? {
        val rel = c - p
        val b = rel.dot(u)
        val cc = rel.lengthSquared() - radius * radius
        if (cc <= 0.0) return 0.0
        if (b <= 0.0) return null
        val disc = b * b - cc
        if (disc < 0.0) return null
        return b - sqrt(disc)
    }

    /**
     * Distance along unit [u] from [p] at which a centre moving into [facing] comes to [radius] from it with the
     * contact point on the facing, or `null`.
     */
    private fun facingCrossing(p: Vec2, u: Vec2, facing: PocketGeometry.Facing, radius: Double): Double? {
        if (facing.lengthMeters <= 0.0) return null
        val n = facing.inwardNormal
        val approach = u.dot(n)
        if (approach >= 0.0) return null
        val gap = (p - facing.tip).dot(n) - radius
        if (gap < -radius) return null
        val t = if (gap <= 0.0) 0.0 else gap / -approach
        val along = (p + u * t - facing.tip).dot(facing.direction)
        return t.takeIf { along >= 0.0 && along <= facing.lengthMeters }
    }

    /**
     * Distance along unit [u] from [p] at which a centre moving onto the cushion nose that runs from [tip] along unit
     * [nose] (away from the pocket) comes to [radius] from it, beyond the tip, or `null`. [inward] is the nose's normal
     * onto the table.
     */
    private fun noseCrossing(p: Vec2, u: Vec2, tip: Vec2, nose: Vec2, inward: Vec2, radius: Double): Double? {
        val approach = u.dot(inward)
        if (approach >= 0.0) return null
        val gap = (p - tip).dot(inward) - radius
        if (gap < 0.0) return null
        val t = gap / -approach
        return t.takeIf { (p + u * t - tip).dot(nose) >= 0.0 }
    }

    /**
     * The two [ARRIVAL_SPEED_KNOTS_MPS] around [arrivalSpeedMps] and the share of the upper one, linear in the
     * logarithm of the speed: `(lower, upper, share)`. Below the first knot the lower index is `-1` (no window: a ball
     * that only just crawls to the mouth line) and the share falls linearly to zero speed; above the last both are the
     * last knot.
     */
    fun knotsFor(arrivalSpeedMps: Double): Triple<Int, Int, Double> {
        val knots = ARRIVAL_SPEED_KNOTS_MPS
        val last = knots.size - 1
        if (arrivalSpeedMps >= knots[last]) return Triple(last, last, 1.0)
        if (arrivalSpeedMps <= knots[0]) return Triple(-1, 0, (arrivalSpeedMps / knots[0]).coerceIn(0.0, 1.0))
        var k = 0
        while (knots[k + 1] < arrivalSpeedMps) k++
        val share = ln(arrivalSpeedMps / knots[k]) / ln(knots[k + 1] / knots[k])
        return Triple(k, k + 1, share.coerceIn(0.0, 1.0))
    }
    /** What a window is kept under: the ball's centre, the pocket (by its id on the table), the radius and the knot. */
    internal data class WindowKey(val x: Double, val y: Double, val pocket: Int, val radius: Double, val knot: Int)

    /**
     * Windows ([window]) already worked out on [table], by ball position, pocket, ball radius and arrival-speed knot.
     * A window depends on nothing else, so a planner that asks about the same ball many times keeps one cache for the
     * table it plans on.
     *
     * A cache made with the constructor keeps its windows to itself, for as long as it is kept: use it when a result
     * must not depend on what was worked out before (a test of the windows themselves). One made with [shared] also
     * finds and leaves its windows in a store kept for its table across caches ([SharedEntryWindows]), so a plan made
     * again after an edit, a ranking or a map of the same table does not work the same windows out again. Either way
     * every answer is exactly the value [window] or [isOpen] gives: a stored window is one of those values, unchanged,
     * kept under everything it depends on. The store is safe for several threads at once; a cache's own windows are
     * not, so give each search its own cache.
     */
    class Cache private constructor(val table: TableSpec, private val store: TableEntryWindows?) {
        /** A cache whose windows are its own. */
        constructor(table: TableSpec) : this(table, null)

        private val windows = HashMap<WindowKey, EntryWindow>()
        private val openness = HashMap<WindowKey, Boolean>()

        /**
         * [table]'s pockets by [PocketId] ordinal. The store is used only for these: a window is kept under its pocket's
         * id, and the simulation finds the pocket on the table by that id, so a pocket that is not the table's own (one
         * moved by a caller) is worked out afresh rather than looked up.
         */
        private val tablePockets: Array<PocketSpec?> = arrayOfNulls<PocketSpec>(PocketId.entries.size).also { byId ->
            if (store != null) for (p in table.pockets) byId[p.id.ordinal] = p
        }

        /** The store, when there is one and [pocket] is [table]'s own pocket of its id. */
        private fun storeFor(pocket: PocketSpec): TableEntryWindows? {
            val shared = store ?: return null
            val own = tablePockets[pocket.id.ordinal] ?: return null
            return if (own === pocket || own == pocket) shared else null
        }

        /**
         * Whether the window at [knot] is open ([isOpen]), from the window itself when this cache has already worked it
         * out. The store is asked only for the answer [isOpen] gave, not for a window, so the answer to every call is
         * the one a cache of its own would give.
         */
        fun isOpenAt(ballCenter: Vec2, pocket: PocketSpec, ballRadius: Double, knot: Int): Boolean {
            val key = WindowKey(ballCenter.x, ballCenter.y, pocket.id.ordinal, ballRadius, knot)
            windows[key]?.let { return it.isOpen }
            return openness.getOrPut(key) {
                val shared = storeFor(pocket)
                shared?.openness?.get(key)
                    ?: isOpen(table, ballCenter, pocket, ballRadius, ARRIVAL_SPEED_KNOTS_MPS[knot]).also {
                        shared?.openness?.putIfAbsent(key, it)
                    }
            }
        }

        /** [window] of a ball of [ballRadius] at [ballCenter] into [pocket] at the speed of knot [knot]. */
        fun at(ballCenter: Vec2, pocket: PocketSpec, ballRadius: Double, knot: Int): EntryWindow {
            val key = WindowKey(ballCenter.x, ballCenter.y, pocket.id.ordinal, ballRadius, knot)
            return windows.getOrPut(key) {
                val shared = storeFor(pocket)
                shared?.windows?.get(key)
                    ?: window(table, ballCenter, pocket, ballRadius, ARRIVAL_SPEED_KNOTS_MPS[knot]).let { fresh ->
                        shared?.windows?.putIfAbsent(key, fresh) ?: fresh
                    }
            }
        }

        /** [window] at the knot nearest [arrivalSpeedMps] (in the logarithm of the speed). */
        fun near(ballCenter: Vec2, pocket: PocketSpec, ballRadius: Double, arrivalSpeedMps: Double): EntryWindow {
            val (lower, upper, share) = knotsFor(arrivalSpeedMps)
            val knot = if (lower < 0 || share >= 0.5) upper else lower
            return at(ballCenter, pocket, ballRadius, knot)
        }

        companion object {
            /**
             * A cache for [table] that shares its windows with every other cache made here for an equal table, now and
             * later: the planners, rankings and maps of the app use these.
             */
            fun shared(table: TableSpec): Cache = Cache(table, SharedEntryWindows.forTable(table))
        }
    }
}
