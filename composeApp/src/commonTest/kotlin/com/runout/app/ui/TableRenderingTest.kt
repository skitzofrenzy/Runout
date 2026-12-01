package com.runout.app.ui

import com.runout.engine.math.Vec2
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TableRenderingTest {
    private fun tables(): List<TableSpec> = listOf(
        TableSpec.sevenFootPool(),
        TableSpec.eightFootPool(),
        TableSpec.nineFootPool(),
        TableSpec.fullSizeSnooker(),
    )

    private fun everyPreset(table: TableSpec): List<TableSpec> {
        val presets = if (table.ballRadiusMeters < 0.0275) {
            listOf(PocketPreset.SNOOKER)
        } else {
            listOf(PocketPreset.TOURNAMENT, PocketPreset.PRO_CUT, PocketPreset.BAR_BOX)
        }
        return presets.map { preset ->
            table.copy(
                pockets = TableSpec.defaultPockets(table.lengthMeters, table.widthMeters, table.ballRadiusMeters, preset),
            )
        }
    }

    @Test
    fun railBandHoldsEveryHoleWithWoodToSpare() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                val band = requiredRailBandMeters(table)
                for (pocket in table.pockets) {
                    val reach = holeReachBeyondNoseMeters(table, pocket)
                    assertTrue(
                        reach + RAIL_WOOD_LIP_METERS <= band + 1e-9,
                        "${table.name} ${pocket.id}: hole reaches $reach m past the nose, band is $band m",
                    )
                }
                assertTrue(band >= CUSHION_DEPTH_METERS)
            }
        }
    }

    @Test
    fun sixCushionSegmentsEndAtJawTipsAndStayOutsideThePlayingSurface() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                val segments = cushionSegments(table)
                assertEquals(6, segments.size, table.name)
                val tips = table.pockets.flatMap { listOf(it.jawTipA, it.jawTipB) }
                for (segment in segments) {
                    assertTrue(tips.any { it.distanceTo(segment.noseStart) < 1e-9 }, "start is a jaw tip")
                    assertTrue(tips.any { it.distanceTo(segment.noseEnd) < 1e-9 }, "end is a jaw tip")
                    for (back in listOf(segment.backStart, segment.backEnd)) {
                        val outsideX = back.x <= 1e-9 || back.x >= table.lengthMeters - 1e-9
                        val outsideY = back.y <= 1e-9 || back.y >= table.widthMeters - 1e-9
                        assertTrue(outsideX || outsideY, "${table.name}: back edge point $back is on the cloth")
                    }
                }
            }
        }
    }

    @Test
    fun facingsLeanTowardTheHoleNotAwayFromIt() {
        val table = TableSpec.nineFootPool()
        for (pocket in table.pockets) {
            for (tip in listOf(pocket.jawTipA, pocket.jawTipB)) {
                val back = facingBackPoint(table, pocket, tip)
                val normal = PocketGeometry.facingNormal(pocket, tip)
                // The facing runs along the cushion end, so it is perpendicular to the engine's facing normal.
                assertEquals(0.0, (back - tip).normalized().dot(normal), 1e-9)
                // Going back along the facing brings the point nearer the hole than the tip is.
                assertTrue(back.distanceTo(pocket.holeCenter) < tip.distanceTo(pocket.holeCenter))
            }
        }
    }

    @Test
    fun pocketTapPointLiesBetweenMouthAndHole() {
        for (pocket in TableSpec.nineFootPool().pockets) {
            val tap = pocketTapPoint(pocket)
            val expected = (pocket.mouthCenter + pocket.holeCenter) * 0.5
            assertEquals(0.0, tap.distanceTo(expected), 1e-12)
        }
    }

    @Test
    fun railBandKeepsTheTableOnScreenAndTheSameShapeOnEverySize() {
        for (table in tables()) {
            val aspect = (table.lengthMeters / table.widthMeters).toFloat()
            val height = 300f
            val geom = computeTableCanvasGeometry(height * aspect, height, table)
            assertTrue(geom.playLeft - geom.railPaddingPx >= -0.01f, "${table.name}: rail starts left of the canvas")
            assertTrue(geom.playTop - geom.railPaddingPx >= -0.01f, "${table.name}: rail starts above the canvas")
            assertTrue(geom.playTop + geom.playHeight + geom.railPaddingPx <= height + 0.01f)
            val band = geom.railPaddingPx / geom.pxPerMeter
            assertTrue(band + 1e-4 >= requiredRailBandMeters(table), "${table.name}: band $band m")
            assertEquals(table.lengthMeters / table.widthMeters, (geom.playWidth / geom.playHeight).toDouble(), 1e-3)
        }
    }

    private fun contains(polygon: List<Vec2>, p: Vec2): Boolean {
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }

    @Test
    fun clothRunsIntoEachMouthUpToTheFallEdge() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                val outline = clothOutline(table)
                for (pocket in table.pockets) {
                    val label = "${table.name} ${pocket.id}"
                    val axis = pocket.axisIntoPocket
                    assertTrue(contains(outline, pocket.mouthCenter), "$label: mouth line is cloth")
                    val justShort = PocketGeometry.fallEdgePoint(pocket) - axis * 0.001
                    val justPast = PocketGeometry.fallEdgePoint(pocket) + axis * 0.001
                    assertTrue(contains(outline, justShort), "$label: cloth reaches the fall edge")
                    assertFalse(contains(outline, justPast), "$label: nothing past the fall edge")
                    for (tip in listOf(pocket.jawTipA, pocket.jawTipB)) {
                        assertTrue(outline.any { it.distanceTo(tip) < 1e-9 }, "$label: outline passes the jaw tip")
                    }
                }
                // The rest of the nose rectangle is still slate, and nothing lies outside it.
                assertTrue(contains(outline, Vec2(table.lengthMeters * 0.5, table.widthMeters * 0.25)))
                assertTrue(contains(outline, Vec2(0.3, 0.3)))
                assertFalse(contains(outline, Vec2(-0.01, table.widthMeters * 0.5)))
            }
        }
    }

    @Test
    fun clothOutlineLeavesTheCornerBehindEachCornerMouth() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                val outline = clothOutline(table)
                val corners = listOf(
                    Vec2(0.0, 0.0),
                    Vec2(table.lengthMeters, 0.0),
                    Vec2(table.lengthMeters, table.widthMeters),
                    Vec2(0.0, table.widthMeters),
                )
                for (corner in corners) {
                    assertTrue(outline.none { it.distanceTo(corner) < 1e-9 }, "${table.name}: corner $corner is cut away")
                }
            }
        }
    }

    @Test
    fun fallEdgeArcLiesOnTheEdgeBetweenTheFacingEnds() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                for (pocket in table.pockets) {
                    val label = "${table.name} ${pocket.id}"
                    val a = PocketGeometry.facing(pocket, pocket.jawTipA)
                    val b = PocketGeometry.facing(pocket, pocket.jawTipB)
                    val arc = fallEdgeArc(pocket, a, b)
                    assertEquals(0.0, arc.first().distanceTo(a.end), 1e-12, label)
                    assertEquals(0.0, arc.last().distanceTo(b.end), 1e-12, label)
                    for (p in arc) {
                        assertEquals(pocket.holeRadiusMeters, p.distanceTo(pocket.holeCenter), 1e-9, label)
                    }
                    // The arc passes the nearest point of the edge, on the pocket's axis.
                    val nearest = PocketGeometry.fallEdgePoint(pocket)
                    assertTrue(arc.minOf { it.distanceTo(nearest) } < 0.2 * pocket.holeRadiusMeters, label)
                }
            }
        }
    }

    @Test
    fun holeLiesPastTheFallEdgeAndOffTheCloth() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                val outline = clothOutline(table)
                for (pocket in table.pockets) {
                    val label = "${table.name} ${pocket.id}"
                    assertTrue(PocketGeometry.isPastFallEdge(pocket.holeCenter, pocket), "$label: centre is past the edge")
                    for (p in outline) {
                        assertTrue(
                            p.distanceTo(pocket.holeCenter) >= pocket.holeRadiusMeters - 1e-9,
                            "$label: cloth outline point $p is inside the hole",
                        )
                    }
                    assertFalse(contains(outline, pocket.holeCenter), "$label: hole centre is not cloth")
                }
            }
        }
    }

    @Test
    fun cushionStripsEndOnTheEngineFacings() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                val segments = cushionSegments(table)
                val outline = clothOutline(table)
                for (pocket in table.pockets) {
                    for (tip in listOf(pocket.jawTipA, pocket.jawTipB)) {
                        val facing = PocketGeometry.facing(pocket, tip)
                        val segment = segments.first {
                            it.noseStart.distanceTo(tip) < 1e-9 || it.noseEnd.distanceTo(tip) < 1e-9
                        }
                        val back = if (segment.noseStart.distanceTo(tip) < 1e-9) segment.backStart else segment.backEnd
                        val label = "${table.name} ${pocket.id}"
                        // The strip's end runs along the facing, past the facing's end on the fall edge, which the
                        // holes are cut out of.
                        assertEquals(0.0, (back - tip).normalized().distanceTo(facing.direction), 1e-9, label)
                        assertTrue((back - tip).length() >= facing.lengthMeters - 1e-9, "$label: strip covers the facing")
                        assertEquals(pocket.holeRadiusMeters, facing.end.distanceTo(pocket.holeCenter), 1e-9, label)
                        // On the cloth side of the strip, the outline follows the facing from the tip to its end.
                        val at = outline.indexOfFirst { it.distanceTo(tip) < 1e-9 }
                        val neighbours = listOfNotNull(outline.getOrNull(at - 1), outline.getOrNull(at + 1))
                        assertTrue(neighbours.any { it.distanceTo(facing.end) < 1e-9 }, "$label: outline follows the facing")
                    }
                }
            }
        }
    }

    @Test
    fun pocketShelfIsTheMouthBetweenTheTipsAndTheFallEdge() {
        for (base in tables()) {
            for (table in everyPreset(base)) {
                for (pocket in table.pockets) {
                    val shelf = pocketShelf(pocket)
                    assertEquals(0.0, shelf.first().distanceTo(pocket.jawTipA), 1e-12)
                    assertEquals(0.0, shelf.last().distanceTo(pocket.jawTipB), 1e-12)
                    // Just in front of the middle of a facing is slate in the mouth; the hole is not.
                    val facing = PocketGeometry.facing(pocket, pocket.jawTipA)
                    val besideFacing = (pocket.jawTipA + facing.end) * 0.5 + facing.inwardNormal * 0.001
                    assertTrue(contains(shelf, besideFacing), "${table.name} ${pocket.id}")
                    assertFalse(contains(shelf, pocket.holeCenter))
                }
            }
        }
    }

    @Test
    fun fallEdgeLineIsDarkerThanTheClothButNotBlack() {
        val cloth = androidx.compose.ui.graphics.Color(0xFF137547)
        val line = fallEdgeShadeOf(cloth)
        assertTrue(line.green < cloth.green && line.red <= cloth.red && line.blue <= cloth.blue)
        assertTrue(line.green > 0.1f)
    }

    @Test
    fun cushionShadeIsDarkerThanTheCloth() {
        val cloth = androidx.compose.ui.graphics.Color(0xFF137547)
        val shade = cushionShadeOf(cloth)
        assertTrue(shade.green < cloth.green && shade.red <= cloth.red && shade.blue <= cloth.blue)
    }
}
