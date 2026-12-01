package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Where a ball can be put down on the playing surface: [com.runout.engine.physics.PlayingSurface.nearestOnSurface] keeps
 * a centre on the slate, shelf included, and pulls one past a fall edge back to the edge. The positions come from the
 * analytic fall-edge point of each pocket ([PocketGeometry.fallEdgePoint]).
 */
class PlayingSurfaceTest {
    private val tables = PocketPreset.entries.map { TableSpec.nineFootPool(pocketPreset = it) } + TableSpec.fullSizeSnooker()

    private fun mm(meters: Double) = meters * 1000.0

    @Test
    fun aCentreOnTheClothOrOnAShelfStaysWhereItIs() {
        for (table in tables) {
            val surface = table.playingSurface
            val r = table.ballRadiusMeters
            val middle = Vec2(table.lengthMeters * 0.5, table.widthMeters * 0.5)
            assertEquals(middle, surface.nearestOnSurface(middle, r))
            for (pocket in table.pockets) {
                // A centre 1 mm short of the fall edge, on the pocket's axis: on the shelf.
                val onShelf = PocketGeometry.fallEdgePoint(pocket) - pocket.axisIntoPocket * 0.001
                assertTrue(surface.contains(onShelf, r), "${table.pocketPreset} ${pocket.id}: the shelf is on the surface")
                assertEquals(onShelf, surface.nearestOnSurface(onShelf, r), "${table.pocketPreset} ${pocket.id}")
            }
        }
    }

    @Test
    fun aCentreInTheHoleIsPulledBackToTheFallEdge() {
        for (table in tables) {
            val surface = table.playingSurface
            val r = table.ballRadiusMeters
            for (pocket in table.pockets) {
                val edge = PocketGeometry.fallEdgePoint(pocket)
                // On the axis, 1 mm, 10 mm and 30 mm past the edge, at the middle of the hole and beyond it.
                for (past in listOf(0.001, 0.010, 0.030, pocket.holeRadiusMeters, 1.5 * pocket.holeRadiusMeters)) {
                    val dropped = edge + pocket.axisIntoPocket * past
                    assertNotNull(surface.pocketAt(dropped), "${pocket.id} $past: past the fall edge")

                    val placed = surface.nearestOnSurface(dropped, r)

                    assertNull(surface.pocketAt(placed), "${table.pocketPreset} ${pocket.id} $past: not in the pocket")
                    assertTrue(surface.contains(placed, r), "${table.pocketPreset} ${pocket.id} $past: on the surface")
                    assertEquals(0.0, mm(placed.distanceTo(edge)), 0.01, "${table.pocketPreset} ${pocket.id} $past: at the edge")
                }
            }
        }
    }

    @Test
    fun aCentreOffTheAxisPastTheFallEdgeComesBackToTheNearestLegalSpot() {
        var checked = 0
        for (table in tables) {
            val surface = table.playingSurface
            val r = table.ballRadiusMeters
            for (pocket in table.pockets) {
                val across = Vec2(-pocket.axisIntoPocket.y, pocket.axisIntoPocket.x)
                val edge = PocketGeometry.fallEdgePoint(pocket)
                for (side in listOf(-1.0, 1.0)) {
                    val dropped = edge + pocket.axisIntoPocket * 0.004 + across * (side * 0.015)
                    if (surface.pocketAt(dropped) == null) continue
                    checked++

                    val placed = surface.nearestOnSurface(dropped, r)

                    assertNull(surface.pocketAt(placed), "${table.pocketPreset} ${pocket.id}: not in the pocket")
                    assertTrue(surface.contains(placed, r), "${table.pocketPreset} ${pocket.id}: on the surface")
                    assertTrue(
                        placed.distanceTo(dropped) < 0.030,
                        "${table.pocketPreset} ${pocket.id}: moved ${mm(placed.distanceTo(dropped))} mm, not far",
                    )
                }
            }
        }
        assertTrue(checked > 0, "some off-axis centres are past a fall edge")
    }

    @Test
    fun aCentreBeyondTheCushionsGoesToTheNearestSpotOnTheSlate() {
        for (table in tables) {
            val surface = table.playingSurface
            val r = table.ballRadiusMeters
            val outside = Vec2(table.lengthMeters * 0.5, table.widthMeters + 0.5)
            assertEquals(Vec2(table.lengthMeters * 0.5, table.widthMeters - r), surface.nearestOnSurface(outside, r))
            // Far beyond a corner, the spot is on the slate and never in the hole.
            val placed = surface.nearestOnSurface(Vec2(-1.0, -1.0), r)
            assertTrue(surface.contains(placed, r))
            assertNull(surface.pocketAt(placed))
        }
    }
}
