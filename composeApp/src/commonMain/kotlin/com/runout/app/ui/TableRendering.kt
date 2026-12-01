package com.runout.app.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.runout.engine.math.Vec2
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/*
 * Shared table drawing. The playing surface is the rectangle 0..length x 0..width measured at the cushion noses,
 * with each pocket's mouth added: the cloth runs on between the jaw tips and the facings to the fall edge, the arc of
 * the hole's circle that the shelf ends on ([clothOutline]). Cushions are straight strips behind the nose line that
 * stop at each pocket's jaw tips; the end of a strip follows the pocket facing, which leans back toward the hole, and
 * is cut where the facing meets the fall edge. The holes sit behind the fall edge, in the rail band. A hole is the
 * only dark shape: it lies off the cloth, and a thin darker line marks the fall edge where the cloth ends.
 */

/** How far a cushion extends behind its nose line, in metres. */
internal const val CUSHION_DEPTH_METERS: Double = 0.05

/** Wood left between the edge of a hole and the outer edge of the rail, in metres. */
internal const val RAIL_WOOD_LIP_METERS: Double = 0.012

/** Smallest rail band, in metres, drawn around the nose rectangle even when no hole needs more. */
internal const val MIN_RAIL_BAND_METERS: Double = 0.095

/** A cushion strip in table metres: the nose from [noseStart] to [noseEnd] and the back edge behind it. */
internal data class CushionSegment(
    val noseStart: Vec2,
    val noseEnd: Vec2,
    val backEnd: Vec2,
    val backStart: Vec2,
) {
    val polygon: List<Vec2> get() = listOf(noseStart, noseEnd, backEnd, backStart)
}

/** Unit vector pointing out of the playing rectangle, away from the rail that [tip] lies on. */
private fun railOutward(table: TableSpec, tip: Vec2): Vec2 {
    val eps = 1e-6
    return when {
        abs(tip.y) < eps -> Vec2(0.0, -1.0)
        abs(tip.y - table.widthMeters) < eps -> Vec2(0.0, 1.0)
        abs(tip.x) < eps -> Vec2(-1.0, 0.0)
        else -> Vec2(1.0, 0.0)
    }
}

/** Unit direction of the facing that leaves [tip], pointing from the tip back toward the hole. */
private fun facingDirection(pocket: PocketSpec, tip: Vec2): Vec2 {
    val normal = PocketGeometry.facingNormal(pocket, tip)
    val along = Vec2(-normal.y, normal.x)
    return if (along.dot(pocket.axisIntoPocket) >= 0.0) along else -along
}

/** The point where the facing from [tip] reaches [depth] behind the nose line. */
internal fun facingBackPoint(
    table: TableSpec,
    pocket: PocketSpec,
    tip: Vec2,
    depth: Double = CUSHION_DEPTH_METERS,
): Vec2 {
    val outward = railOutward(table, tip)
    val facing = facingDirection(pocket, tip)
    val lean = facing.dot(outward)
    return if (lean > 0.05) tip + facing * (depth / lean) else tip + outward * depth
}

/** The six cushion strips (two per long rail, one per short rail), or none if the table lacks a pocket. */
internal fun cushionSegments(table: TableSpec, depth: Double = CUSHION_DEPTH_METERS): List<CushionSegment> {
    val byId = table.pockets.associateBy { it.id }
    if (PocketId.entries.any { it !in byId }) return emptyList()
    fun pocket(id: PocketId): PocketSpec = byId.getValue(id)

    fun segment(from: PocketSpec, fromTip: Vec2, to: PocketSpec, toTip: Vec2) = CushionSegment(
        noseStart = fromTip,
        noseEnd = toTip,
        backEnd = facingBackPoint(table, to, toTip, depth),
        backStart = facingBackPoint(table, from, fromTip, depth),
    )

    val hl = pocket(PocketId.HEAD_LEFT)
    val hr = pocket(PocketId.HEAD_RIGHT)
    val sl = pocket(PocketId.SIDE_LEFT)
    val sr = pocket(PocketId.SIDE_RIGHT)
    val fl = pocket(PocketId.FOOT_LEFT)
    val fr = pocket(PocketId.FOOT_RIGHT)
    return listOf(
        segment(hl, hl.jawTipA, sl, sl.jawTipA),
        segment(sl, sl.jawTipB, fl, fl.jawTipA),
        segment(hr, hr.jawTipA, sr, sr.jawTipA),
        segment(sr, sr.jawTipB, fr, fr.jawTipA),
        segment(hl, hl.jawTipB, hr, hr.jawTipB),
        segment(fl, fl.jawTipB, fr, fr.jawTipB),
    )
}

/** How far the hole of [pocket] reaches beyond the nose rectangle of [table], in metres (never negative). */
internal fun holeReachBeyondNoseMeters(table: TableSpec, pocket: PocketSpec): Double {
    val c = pocket.holeCenter
    val r = pocket.holeRadiusMeters
    return maxOf(
        0.0,
        r - c.x,
        c.x + r - table.lengthMeters,
        r - c.y,
        c.y + r - table.widthMeters,
    )
}

/**
 * Rail band, in metres, that holds every hole of [table] with a little wood to spare and the cushions behind their
 * noses; never less than [MIN_RAIL_BAND_METERS].
 */
internal fun requiredRailBandMeters(table: TableSpec): Double {
    val holes = table.pockets.maxOfOrNull { holeReachBeyondNoseMeters(table, it) } ?: 0.0
    return max(MIN_RAIL_BAND_METERS, max(holes + RAIL_WOOD_LIP_METERS, CUSHION_DEPTH_METERS * 1.4))
}

/** Colours used by [drawTableBody] and [drawTableCushions]. */
internal class TableDrawPalette(
    val woodOuter: Color,
    val woodInner: Color,
    val cloth: Color,
    val cushion: Color,
    val hole: Color,
    val holeRim: Color,
) {
    /** The thin line along each fall edge, where the cloth ends and the hole begins. */
    val fallEdge: Color = fallEdgeShadeOf(cloth)
}

/** A slightly darker shade of [cloth], used for the cushions. */
internal fun cushionShadeOf(cloth: Color): Color = lerp(cloth, Color.Black, 0.28f)

/** A darker shade of [cloth] for the fall-edge line: enough to read as an edge, not as a dark shape on the cloth. */
internal fun fallEdgeShadeOf(cloth: Color): Color = lerp(cloth, Color.Black, 0.45f)

/** Number of straight segments that approximate a fall-edge arc. */
internal const val FALL_EDGE_ARC_STEPS: Int = 16

/**
 * Points along the fall edge of [pocket], on its table side, from the end of facing [from] to the end of facing [to]
 * (both endpoints included). When a facing never meets the fall edge (only a custom pocket), the two ends alone.
 */
internal fun fallEdgeArc(pocket: PocketSpec, from: PocketGeometry.Facing, to: PocketGeometry.Facing): List<Vec2> {
    if (!from.reachesFallEdge || !to.reachesFallEdge) return listOf(from.end, to.end)
    val center = pocket.holeCenter
    val radius = pocket.holeRadiusMeters
    // Angles are measured from the nearest point of the edge (straight back from the mouth), so the arc that passes
    // through it is the short way round between the two ends.
    val nearest = atan2(-pocket.axisIntoPocket.y, -pocket.axisIntoPocket.x)
    fun relative(p: Vec2): Double {
        var d = atan2(p.y - center.y, p.x - center.x) - nearest
        while (d > PI) d -= 2.0 * PI
        while (d <= -PI) d += 2.0 * PI
        return d
    }
    val a = relative(from.end)
    val b = relative(to.end)
    return (0..FALL_EDGE_ARC_STEPS).map { i ->
        when (i) {
            0 -> from.end
            FALL_EDGE_ARC_STEPS -> to.end
            else -> {
                val angle = nearest + a + (b - a) * i / FALL_EDGE_ARC_STEPS
                Vec2(center.x + radius * cos(angle), center.y + radius * sin(angle))
            }
        }
    }
}

/**
 * The slate in the mouth of [pocket] as a polygon: from jaw tip A along its facing, the fall edge, and back along the
 * other facing to jaw tip B. The mouth line closes it.
 */
internal fun pocketShelf(pocket: PocketSpec): List<Vec2> {
    val a = PocketGeometry.facing(pocket, pocket.jawTipA)
    val b = PocketGeometry.facing(pocket, pocket.jawTipB)
    return listOf(pocket.jawTipA) + fallEdgeArc(pocket, a, b) + pocket.jawTipB
}

/** Position of [p], a point on the nose rectangle's edge, along its perimeter from the origin in `x`-then-`y` order. */
private fun perimeterPosition(table: TableSpec, p: Vec2): Double {
    val eps = 1e-6
    val l = table.lengthMeters
    val w = table.widthMeters
    return when {
        abs(p.y) < eps -> p.x
        abs(p.x - l) < eps -> l + p.y
        abs(p.y - w) < eps -> l + w + (l - p.x)
        else -> 2.0 * l + w + (w - p.y)
    }
}

/** One pocket's cut into the nose rectangle's outline: the points from tip [start] to tip [end], and where they lie. */
private class OutlineCut(val start: Double, val end: Double, val points: List<Vec2>) {
    /** Whether [position] on the perimeter lies strictly inside the stretch this cut replaces. */
    fun covers(position: Double): Boolean =
        if (start <= end) position > start && position < end else position > start || position < end
}

/**
 * The cloth of [table] as one polygon: the nose rectangle with each pocket's mouth cut into it, so that between the
 * jaw tips the outline leaves the rectangle, follows a facing to the fall edge, runs along the fall edge and returns
 * along the other facing. A corner pocket also takes the corner of the rectangle.
 */
internal fun clothOutline(table: TableSpec): List<Vec2> {
    val l = table.lengthMeters
    val w = table.widthMeters
    val cuts = table.pockets.map { pocket ->
        val facingA = PocketGeometry.facing(pocket, pocket.jawTipA)
        val facingB = PocketGeometry.facing(pocket, pocket.jawTipB)
        val positionA = perimeterPosition(table, pocket.jawTipA)
        val positionB = perimeterPosition(table, pocket.jawTipB)
        // The perimeter starts at a corner, so a pocket at that corner has its tips at opposite ends of it.
        val wraps = abs(positionA - positionB) > (l + w)
        if (if (wraps) positionA > positionB else positionA < positionB) {
            OutlineCut(
                positionA,
                positionB,
                listOf(pocket.jawTipA) + fallEdgeArc(pocket, facingA, facingB) + pocket.jawTipB,
            )
        } else {
            OutlineCut(
                positionB,
                positionA,
                listOf(pocket.jawTipB) + fallEdgeArc(pocket, facingB, facingA) + pocket.jawTipA,
            )
        }
    }
    val corners = listOf(
        0.0 to Vec2(0.0, 0.0),
        l to Vec2(l, 0.0),
        l + w to Vec2(l, w),
        2.0 * l + w to Vec2(0.0, w),
    ).filter { (position, _) -> cuts.none { it.covers(position) } }
    val ordered = cuts.map { it.start to it.points } + corners.map { (position, corner) -> position to listOf(corner) }
    return ordered.sortedBy { it.first }.flatMap { it.second }
}

internal fun TableCanvasGeometry.polygonPath(points: List<Vec2>): Path = Path().apply {
    points.forEachIndexed { i, p ->
        val o = toCanvasOffset(p)
        if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
    }
    close()
}

/** The holes of [table] as one path in canvas pixels, for cutting them out of what is drawn over the rail. */
private fun TableCanvasGeometry.holesPath(table: TableSpec): Path = Path().apply {
    for (pocket in table.pockets) {
        val (center, radius) = holeCircle(pocket)
        addOval(Rect(center, radius))
    }
}

/**
 * Draws the wooden rail, the cloth with each mouth running on to its fall edge, and the six holes behind those edges,
 * each with a thin darker line along its fall edge. Cushions go on top with [drawTableCushions], after anything that
 * is drawn on the cloth.
 */
internal fun DrawScope.drawTableBody(table: TableSpec, geom: TableCanvasGeometry, palette: TableDrawPalette) {
    val pad = geom.railPaddingPx
    val outerLeft = geom.playLeft - pad
    val outerTop = geom.playTop - pad
    val outerWidth = geom.playWidth + 2f * pad
    val outerHeight = geom.playHeight + 2f * pad
    drawRoundRect(
        color = palette.woodOuter,
        topLeft = Offset(outerLeft, outerTop),
        size = Size(outerWidth, outerHeight),
        cornerRadius = CornerRadius(pad * 0.7f, pad * 0.7f),
    )
    val inset = pad * 0.12f
    drawRoundRect(
        color = palette.woodInner,
        topLeft = Offset(outerLeft + inset, outerTop + inset),
        size = Size(outerWidth - 2f * inset, outerHeight - 2f * inset),
        cornerRadius = CornerRadius(pad * 0.6f, pad * 0.6f),
    )
    drawPath(geom.polygonPath(clothOutline(table)), palette.cloth)
    val rimWidth = max(1.2f, geom.pxPerMeter * 0.004f)
    val edgeWidth = max(1f, geom.pxPerMeter * 0.003f)
    for (pocket in table.pockets) {
        val (hole, radius) = geom.holeCircle(pocket)
        drawCircle(color = palette.hole, radius = radius, center = hole)
        drawCircle(
            color = palette.holeRim,
            radius = radius - rimWidth * 0.5f,
            center = hole,
            style = Stroke(width = rimWidth),
        )
        val edge = fallEdgeArc(
            pocket,
            PocketGeometry.facing(pocket, pocket.jawTipA),
            PocketGeometry.facing(pocket, pocket.jawTipB),
        )
        drawPath(
            path = Path().apply {
                edge.forEachIndexed { i, p ->
                    val o = geom.toCanvasOffset(p)
                    if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
                }
            },
            color = palette.fallEdge,
            style = Stroke(width = edgeWidth, cap = StrokeCap.Round),
        )
    }
}

/**
 * Draws the six cushion strips over the rail band, each with a lighter line along its nose. A strip ends where its
 * facing meets the fall edge: the holes are cut out of it.
 */
internal fun DrawScope.drawTableCushions(table: TableSpec, geom: TableCanvasGeometry, palette: TableDrawPalette) {
    val noseWidth = max(1f, geom.pxPerMeter * 0.004f)
    clipPath(geom.holesPath(table), clipOp = ClipOp.Difference) {
        for (segment in cushionSegments(table)) {
            drawPath(geom.polygonPath(segment.polygon), palette.cushion)
            drawLine(
                color = Color(0x40000000),
                start = geom.toCanvasOffset(segment.noseStart),
                end = geom.toCanvasOffset(segment.noseEnd),
                strokeWidth = noseWidth,
                cap = StrokeCap.Butt,
            )
        }
    }
}

/** Distance, in pixels, from the nose line to the middle of the wood beside a cushion, where rail diamonds sit. */
internal fun TableCanvasGeometry.diamondOffsetPx(): Float =
    (CUSHION_DEPTH_METERS.toFloat() * pxPerMeter + railPaddingPx) * 0.5f

/** Points to draw on the screen for a stroke across a pocket's mouth, from jaw tip to jaw tip. */
internal fun TableCanvasGeometry.mouthSegment(pocket: PocketSpec): Pair<Offset, Offset> =
    toCanvasOffset(pocket.jawTipA) to toCanvasOffset(pocket.jawTipB)

/** Centre and radius, in pixels, of the circle that outlines the hole of [pocket]. */
internal fun TableCanvasGeometry.holeCircle(pocket: PocketSpec): Pair<Offset, Float> =
    toCanvasOffset(pocket.holeCenter) to (pocket.holeRadiusMeters * pxPerMeter).toFloat()

/** The point that selects [pocket] by tap: halfway between the middle of its mouth and the middle of its hole. */
internal fun pocketTapPoint(pocket: PocketSpec): Vec2 = (pocket.mouthCenter + pocket.holeCenter) * 0.5

/** Radius, in dp, within which a tap selects a pocket (a 48 dp target). */
internal const val POCKET_TAP_RADIUS_DP: Float = 24f
