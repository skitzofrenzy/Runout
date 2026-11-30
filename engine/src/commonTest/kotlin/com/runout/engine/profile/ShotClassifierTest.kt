package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketKind
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import kotlin.math.PI
import kotlin.math.nextDown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShotClassifierTest {
    private val deg = PI / 180.0

    // ---- Band edges -----------------------------------------------------------------------------------------------

    @Test
    fun cutBandsChangeAtTheirEdges() {
        val edges = listOf(
            7.5 * deg to (CutBand.FULL to CutBand.THREE_QUARTER),
            22.5 * deg to (CutBand.THREE_QUARTER to CutBand.HALF),
            40.0 * deg to (CutBand.HALF to CutBand.QUARTER),
            60.0 * deg to (CutBand.QUARTER to CutBand.THIN),
        )
        for ((edge, sides) in edges) {
            assertEquals(sides.first, ShotClassifier.cutBand(edge.nextDown()), "just below $edge")
            assertEquals(sides.second, ShotClassifier.cutBand(edge), "at $edge")
            assertEquals(sides.first, ShotClassifier.cutBand(-edge.nextDown()), "cut to the other side, below")
            assertEquals(sides.second, ShotClassifier.cutBand(-edge), "cut to the other side, at")
        }
        assertEquals(CutBand.FULL, ShotClassifier.cutBand(0.0))
        assertEquals(CutBand.THIN, ShotClassifier.cutBand(80.0 * deg))
    }

    @Test
    fun distanceBandsChangeAtOneAndTwoMetres() {
        assertEquals(DistanceBand.SHORT, ShotClassifier.distanceBand(0.999))
        assertEquals(DistanceBand.MEDIUM, ShotClassifier.distanceBand(1.0))
        assertEquals(DistanceBand.MEDIUM, ShotClassifier.distanceBand(1.999))
        assertEquals(DistanceBand.LONG, ShotClassifier.distanceBand(2.0))
    }

    @Test
    fun quarterMarksFallInTheBandOfTheEdgeTheyPass() {
        fun band(units: Double) = ShotClassifier.speedBand(PlayerProfile.speedForUnits(units))
        assertEquals(SpeedBand.SOFT, band(2.75))
        assertEquals(SpeedBand.SOFT, band(3.0))
        assertEquals(SpeedBand.MEDIUM, band(3.25))
        assertEquals(SpeedBand.MEDIUM, band(5.75))
        assertEquals(SpeedBand.MEDIUM, band(6.0))
        assertEquals(SpeedBand.FIRM, band(6.25))
        assertEquals(SpeedBand.FIRM, band(7.75))
        assertEquals(SpeedBand.FIRM, band(8.0))
        assertEquals(SpeedBand.POWER, band(8.25))
        assertEquals(SpeedBand.POWER, band(9.75))
        // A speed stored in m/s by an older half-step record bands as it did: the half marks are quarter marks.
        for (half in 0..20) {
            val units = half * 0.5
            val expected = when {
                units <= 3.0 -> SpeedBand.SOFT
                units <= 6.0 -> SpeedBand.MEDIUM
                units <= 8.0 -> SpeedBand.FIRM
                else -> SpeedBand.POWER
            }
            assertEquals(expected, band(units), "half mark $units")
            assertEquals(units, PlayerProfile.unitsForSpeed(PlayerProfile.speedForUnits(units)), 1e-12)
        }
    }

    @Test
    fun speedBandsFollowThePlayersScale() {
        fun band(units: Double) = ShotClassifier.speedBand(PlayerProfile.speedForUnits(units))
        assertEquals(SpeedBand.SOFT, band(0.5))
        assertEquals(SpeedBand.SOFT, band(3.0))
        assertEquals(SpeedBand.MEDIUM, band(3.5))
        assertEquals(SpeedBand.MEDIUM, band(6.0))
        assertEquals(SpeedBand.FIRM, band(6.5))
        assertEquals(SpeedBand.FIRM, band(8.0))
        assertEquals(SpeedBand.POWER, band(8.5))
        assertEquals(SpeedBand.POWER, band(10.0))
        assertEquals(10.0, ShotClassifier.speedBandTopUnits(SpeedBand.POWER))
        assertEquals(3.0, ShotClassifier.speedBandTopUnits(SpeedBand.SOFT))
    }

    @Test
    fun spinClassesChangeAtAFifteenthOfTheBallRadius() {
        assertEquals(SpinClass.STUN, ShotClassifier.spinClass(0.149))
        assertEquals(SpinClass.STUN, ShotClassifier.spinClass(-0.149))
        assertEquals(SpinClass.FOLLOW, ShotClassifier.spinClass(0.15))
        assertEquals(SpinClass.DRAW, ShotClassifier.spinClass(-0.15))
        val plain = ShotClassifier.classify(RecordFixtures.plainRecord(tipSide = 0.149))
        val side = ShotClassifier.classify(RecordFixtures.plainRecord(tipSide = -0.15))
        assertTrue(!plain.sideSpin)
        assertTrue(side.sideSpin)
    }

    @Test
    fun sidePocketsAreTheTwoMiddleOnes() {
        val kinds = (0 until 6).map { ShotClassifier.pocketKind(it) }
        assertEquals(
            listOf(PocketKind.CORNER, PocketKind.CORNER, PocketKind.SIDE, PocketKind.SIDE, PocketKind.CORNER, PocketKind.CORNER),
            kinds,
        )
    }

    @Test
    fun alongTheRailMeansWithinOneAndAHalfBallRadiiOfANoseLine() {
        val r = TableSpec.POOL_BALL_RADIUS_METERS
        val length = 2.54
        val width = 1.27
        assertTrue(ShotClassifier.isAlongRail(1.0, 1.5 * r, length, width, r))
        assertTrue(!ShotClassifier.isAlongRail(1.0, 1.5 * r + 0.001, length, width, r))
        assertTrue(ShotClassifier.isAlongRail(length - 1.4 * r, 0.6, length, width, r))
        assertTrue(ShotClassifier.isAlongRail(1.0, width - r, length, width, r))
        assertTrue(!ShotClassifier.isAlongRail(1.27, 0.635, length, width, r))
        val onRail = ShotClassifier.classify(RecordFixtures.plainRecord(objectAt = Vec2(1.0, 0.04)))
        val mid = ShotClassifier.classify(RecordFixtures.plainRecord(objectAt = Vec2(1.0, 0.6)))
        assertTrue(onRail.alongRail)
        assertTrue(!mid.alongRail)
    }

    @Test
    fun snookerBallsUseTheirOwnRadiusForTheRailTest() {
        // 0.0405 m from the cushion: along the rail for a pool ball (1.5 R = 0.0429 m) but not for a snooker ball (0.0394 m).
        val at = Vec2(1.0, 0.0405)
        assertTrue(ShotClassifier.classify(RecordFixtures.plainRecord(objectAt = at)).alongRail)
        assertTrue(!ShotClassifier.classify(RecordFixtures.plainRecord(objectAt = at, preset = PocketPreset.SNOOKER)).alongRail)
    }

    // ---- Names ----------------------------------------------------------------------------------------------------

    @Test
    fun theTwoExamplesOfTheSpecificationHaveTheirNames() {
        assertEquals(
            "long thin cut",
            ShotClassifier.plainGroupName(ShotGroup(CutBand.QUARTER, DistanceBand.LONG)),
        )
        assertEquals(
            "long straight pot",
            ShotClassifier.plainGroupName(ShotGroup(CutBand.FULL, DistanceBand.LONG)),
        )
        assertEquals(
            "short straight pot",
            ShotClassifier.plainGroupName(ShotGroup(CutBand.FULL, DistanceBand.SHORT)),
        )
    }

    @Test
    fun everyGroupHasItsOwnName() {
        val names = CutBand.entries.flatMap { cut -> DistanceBand.entries.map { ShotClassifier.plainGroupName(ShotGroup(cut, it)) } }
        assertEquals(15, names.size)
        assertEquals(15, names.toSet().size)
    }

    @Test
    fun speedAndSpinAreNamedWhenTheyStandOut() {
        // 50 degree cut, 1.2 m + 1.0 m: a long thin cut. Units 7 is firm.
        val firm = RecordFixtures.plainRecord(
            cutDeg = 50.0, cueToObject = 1.2, objectToPocket = 1.0, speedMps = PlayerProfile.speedForUnits(7.0),
        )
        assertEquals("long thin cut, firm speed", ShotClassifier.plainName(ShotClassifier.classify(firm)))

        val medium = firm.copy(planned = firm.planned.copy(cueSpeedMps = PlayerProfile.speedForUnits(5.0)))
        assertEquals("long thin cut", ShotClassifier.plainName(ShotClassifier.classify(medium)))

        val soft = firm.copy(planned = firm.planned.copy(cueSpeedMps = PlayerProfile.speedForUnits(2.0)))
        assertEquals("long thin cut, soft speed", ShotClassifier.plainName(ShotClassifier.classify(soft)))

        val power = firm.copy(planned = firm.planned.copy(cueSpeedMps = PlayerProfile.speedForUnits(9.0)))
        assertEquals("long thin cut, power stroke", ShotClassifier.plainName(ShotClassifier.classify(power)))

        val draw = medium.copy(planned = medium.planned.copy(tipVertical = -0.3, tipSide = 0.2, pocketIndex = 2))
        assertEquals(
            "long thin cut, with draw and side spin, into the side pocket",
            ShotClassifier.plainName(ShotClassifier.classify(draw)),
        )

        val follow = RecordFixtures.plainRecord(tipVertical = 0.3, objectAt = Vec2(1.0, 0.04))
        assertEquals("short straight pot, with follow, along the rail", ShotClassifier.plainName(ShotClassifier.classify(follow)))
    }

    @Test
    fun aRecordIsClassifiedFromItsPlannedNumbers() {
        val record = RecordFixtures.plainRecord(
            cutDeg = -45.0, cueToObject = 0.4, objectToPocket = 0.5, speedMps = PlayerProfile.speedForUnits(8.5),
            tipVertical = 0.2, pocketIndex = 3,
        )
        val type = ShotClassifier.classify(record)
        assertEquals(CutBand.QUARTER, type.cut)
        assertEquals(DistanceBand.SHORT, type.distance)
        assertEquals(SpeedBand.POWER, type.speed)
        assertEquals(SpinClass.FOLLOW, type.spin)
        assertEquals(PocketKind.SIDE, type.pocket)
        assertEquals(ShotGroup(CutBand.QUARTER, DistanceBand.SHORT), type.group)
    }
}
