package com.runout.app.ui

import com.runout.app.profile.StatsSettled
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.physics.DisplacedBallPath
import com.runout.engine.math.Vec2
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.SeriesStep
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanBreakdownWordingTest {
    private val scenario = SampleLayouts.all.first()
    private val level = PlayerProfile.fromQuestionnaire(ExperienceLevel.INTERMEDIATE, ShaftType.STANDARD, 3, 3)
    private val step: PlannedShotStep =
        RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, level, horizon = 2).window!!.steps.first()

    private fun ctx(simple: Boolean, you: PlayerProfile? = null) = PlanBreakdownWording.Context(
        simple = simple,
        tableLengthMeters = 2.54,
        levelProfile = level,
        youProfile = you,
        levelStep = null,
        youStep = null,
        units = UnitSystem.METRIC,
    )

    private fun series(make: Double, position: Double?, spread: Double = 0.2) = SeriesStep(
        stepNumber = 1,
        targetBallNumber = 1,
        makeProbability = make,
        positionChance = position,
        scratchProbability = 0.0,
        landingSpreadRadiusMeters = spread,
        nominalNextMake = null,
        expectedNextMake = null,
    )

    private fun withCut(degrees: Double): PlannedShotStep {
        val aim = step.compensatedAim
        return step.copy(compensatedAim = aim.copy(geometricAim = aim.geometricAim.copy(cutAngleRadians = degrees * PI / 180.0)))
    }

    @Test
    fun theSubtitleSaysWhereTheShotsRunTo() {
        assertEquals("Shots 3–5 · from the shot on the table", PlanBreakdownWording.subtitle(3, 5, toEndOfRack = false))
        assertEquals("Shots 3–9 · to the end of the rack", PlanBreakdownWording.subtitle(3, 9, toEndOfRack = true))
        assertEquals("Shot 9 · to the end of the rack", PlanBreakdownWording.subtitle(9, 9, toEndOfRack = true))
    }

    @Test
    fun aRowTitleNamesTheBallThePocketAndWhetherItIsOnTheTableOrEdited() {
        val pocket = step.pocketId.displayName
        val base = "Shot ${step.stepNumber} · #${step.targetBall.number} → $pocket"
        assertEquals(base, PlanBreakdownWording.rowTitle(step, onTable = false, edited = false))
        assertEquals("$base · on the table", PlanBreakdownWording.rowTitle(step, onTable = true, edited = false))
        assertEquals("$base · on the table · edited", PlanBreakdownWording.rowTitle(step, onTable = true, edited = true))
        // The step bar names the shot the same way.
        assertEquals(base, stepBarTitle(step))
    }

    @Test
    fun theCutIsAWordInSimpleAndDegreesInPro() {
        val words = mapOf(5.0 to "Almost straight", 9.9 to "Almost straight", 10.01 to "Gentle cut", 29.9 to "Gentle cut", 30.01 to "Medium cut", 49.9 to "Medium cut", 50.01 to "Thin cut", 70.0 to "Thin cut")
        for ((degrees, word) in words) {
            assertEquals(word, PlanBreakdownWording.cutLine(withCut(degrees), simple = true).value, "$degrees degrees")
        }
        assertEquals("23°", PlanBreakdownWording.cutLine(withCut(23.2), simple = false).value)
        assertEquals("Cut", PlanBreakdownWording.cutLine(step, simple = true).name)
    }

    @Test
    fun theDistanceIsInTableLengthsForSimpleAndMetresForPro() {
        val aim = step.compensatedAim.geometricAim
        fun distance(cue: Double, pocket: Double): PlannedShotStep = step.copy(
            compensatedAim = step.compensatedAim.copy(
                geometricAim = aim.copy(cueToGhostDistanceMeters = cue, objectToPocketDistanceMeters = pocket),
            ),
        )
        assertEquals("Short", PlanBreakdownWording.distanceLine(distance(0.5, 0.5), true, 2.54, units = UnitSystem.METRIC).value)
        assertEquals("Medium", PlanBreakdownWording.distanceLine(distance(1.0, 1.0), true, 2.54, units = UnitSystem.METRIC).value)
        assertEquals("Long", PlanBreakdownWording.distanceLine(distance(1.5, 1.5), true, 2.54, units = UnitSystem.METRIC).value)
        assertEquals("Cue ball to ball 1.12 m · ball to pocket 0.64 m", PlanBreakdownWording.distanceLine(distance(1.12, 0.64), false, 2.54, units = UnitSystem.METRIC).value)
    }

    @Test
    fun theRoomForErrorIsTheSmallerMarginOverTheLevelsSpread() {
        val spread = level.cueLineSpreadAt(step.cueSpeedMps)
        fun room(low: Double, high: Double, simple: Boolean = true, you: PlayerProfile? = null) =
            PlanBreakdownWording.roomLine(step.copy(aimMarginLowRad = low, aimMarginHighRad = high), ctx(simple, you))
        assertEquals("Plenty of room", room(-2.5 * spread, 5 * spread)?.value)
        assertEquals("Some room", room(-1.5 * spread, 5 * spread)?.value)
        assertEquals("Very little room", room(-0.5 * spread, 5 * spread)?.value)
        assertEquals("Very little room", room(-5 * spread, 0.9 * spread)?.value)
        val pro = assertNotNull(room(-0.4 * PI / 180.0, 0.7 * PI / 180.0, simple = false, you = level)).value
        assertTrue(pro.startsWith("Aim window −0.4° to +0.7° · level spread "), pro)
        assertTrue(", yours " in pro, pro)
        assertNull(PlanBreakdownWording.roomLine(step.copy(aimMarginLowRad = null, aimMarginHighRad = null), ctx(true)))
    }

    @Test
    fun whatIsInTheWayShowsOnlyWhenBlockedInSimpleAndAlwaysInPro() {
        val clear = step.copy(windowShadowShare = 0.0, shadowingBallNumbers = emptyList())
        val blocked = step.copy(windowShadowShare = 0.3, shadowingBallNumbers = listOf(5))
        assertNull(PlanBreakdownWording.inTheWayLine(clear, simple = true))
        assertEquals("Partly blocked by #5", PlanBreakdownWording.inTheWayLine(blocked, simple = true)?.value)
        assertEquals("Clear", PlanBreakdownWording.inTheWayLine(clear, simple = false)?.value)
        assertEquals("#5 covers 30 % of the pocket", PlanBreakdownWording.inTheWayLine(blocked, simple = false)?.value)
    }

    @Test
    fun theShotBlockHasAtMostFourLinesInSimpleAndSixInPro() {
        val blocked = step.copy(
            windowShadowShare = 0.3, shadowingBallNumbers = listOf(5), aimMarginLowRad = -0.01, aimMarginHighRad = 0.01, pocketWindowRad = 0.04,
        )
        val simple = PlanBreakdownWording.shotLines(blocked, ctx(simple = true))
        assertEquals(listOf("Cut", "Distance", "Room for error", "In the way"), simple.map { it.name })
        val pro = PlanBreakdownWording.shotLines(blocked, ctx(simple = false, you = level))
        assertTrue(pro.size in 4..6, pro.toString())
        assertEquals(listOf("Cut", "Distance", "Room for error", "In the way"), pro.take(4).map { it.name })
        assertTrue(pro.any { it.name == "Pocket" && it.value == "Pocket window 2.3° at this speed" }, pro.toString())
    }

    @Test
    fun theNextShotIsATierWordInSimpleAndTwoChancesInPro() {
        val next = step.copy(nextBallNumber = 10, nominalNextMake = 0.91, expectedNextMake = 0.84)
        assertEquals("Leaves #10 an easy pot", PlanBreakdownWording.nextShotLine(next, simple = true).value)
        assertEquals("Leaves #10 a medium pot", PlanBreakdownWording.nextShotLine(next.copy(nominalNextMake = 0.5), simple = true).value)
        assertEquals("Leaves #10 a hard pot", PlanBreakdownWording.nextShotLine(next.copy(nominalNextMake = 0.2), simple = true).value)
        assertEquals("#10: 91 % from the planned spot · 84 % on average where it may stop", PlanBreakdownWording.nextShotLine(next, simple = false).value)
        assertEquals("Leaves no pot", PlanBreakdownWording.nextShotLine(next.copy(nextBallNumber = null), simple = true).value)
    }

    @Test
    fun theNextShotAgreesWithTheNextRowWhenThatRowPotsTheSameBall() {
        // The quick estimate says 75 %; the next row, with its refined stroke, says 88 %.
        val next = step.copy(nextBallNumber = 10, nominalNextMake = 0.75, expectedNextMake = 0.60)
        assertEquals(
            "#10: 88 % from the planned spot · 70 % on average where it may stop",
            PlanBreakdownWording.nextShotLine(next, simple = false, nextStepMake = 0.88).value,
        )
        // Simple's tier follows the row too: 60 % quick is medium, 70 % on the row is easy.
        assertEquals("Leaves #10 an easy pot", PlanBreakdownWording.nextShotLine(next.copy(nominalNextMake = 0.6), simple = true, nextStepMake = 0.7).value)
        // The average never reads above 100 %.
        assertEquals(
            "#10: 99 % from the planned spot · 100 % on average where it may stop",
            PlanBreakdownWording.nextShotLine(next.copy(nominalNextMake = 0.5, expectedNextMake = 0.6), simple = false, nextStepMake = 0.99).value,
        )
    }

    @Test
    fun theLandingIsThreeWordsInSimpleAndCentimetresWithYoursInPro() {
        fun landing(spread: Double): PlannedShotStep = step.copy(uncertainty = step.uncertainty.copy(landingSpreadRadiusMeters = spread))
        assertEquals("Stops close to the planned spot", PlanBreakdownWording.landingLine(landing(0.15), ctx(true)).value)
        assertEquals("Stops near the planned spot", PlanBreakdownWording.landingLine(landing(0.30), ctx(true)).value)
        assertEquals("Can stop well off the planned spot", PlanBreakdownWording.landingLine(landing(0.41), ctx(true)).value)
        val pro = PlanBreakdownWording.Context(false, 2.54, level, level, series(0.8, 0.7, spread = 0.36), series(0.7, 0.6, spread = 0.44), units = UnitSystem.METRIC)
        assertEquals("Within 36 cm of the planned spot (yours 44 cm)", PlanBreakdownWording.landingLine(landing(0.5), pro).value)
    }

    @Test
    fun aScratchIsWarnedFromTenPercentInSimple() {
        fun scratch(p: Double): PlannedShotStep = step.copy(uncertainty = step.uncertainty.copy(scratchProbability = p))
        assertNull(PlanBreakdownWording.scratchLine(scratch(0.09), simple = true))
        assertEquals("Watch the scratch", PlanBreakdownWording.scratchLine(scratch(0.10), simple = true)?.value)
        assertEquals("Scratch 4 %", PlanBreakdownWording.scratchLine(scratch(0.04), simple = false)?.value)
        assertNull(PlanBreakdownWording.scratchLine(scratch(0.0), simple = false))
    }

    @Test
    fun theBallsAShotMovesAreNamedAndProSaysHowFar() {
        val moved = step.copy(disturbedBalls = listOf(DisplacedBallPath(ballNumber = 5, points = listOf(Vec2(0.0, 0.0), Vec2(0.12, 0.0)))))
        assertEquals("Moves #5", PlanBreakdownWording.movesLine(moved, simple = true, units = UnitSystem.METRIC)?.value)
        assertEquals("Moves #5 about 12 cm", PlanBreakdownWording.movesLine(moved, simple = false, units = UnitSystem.METRIC)?.value)
        assertNull(PlanBreakdownWording.movesLine(step.copy(disturbedBalls = emptyList()), simple = true, units = UnitSystem.METRIC))
    }

    @Test
    fun theYouLineIsFiguresInProAndWordsAgainstTheLevelInSimple() {
        val base = series(0.87, 0.75)
        assertEquals("You: make 80 % · position 70 %", PlanBreakdownWording.youProLine(series(0.80, 0.70), null))
        assertEquals("You: make 80 % (early estimate)", PlanBreakdownWording.youProLine(series(0.80, null), StatsSettled.EARLY))

        fun words(make: Double, position: Double?) = PlanBreakdownWording.youSimpleLine(base, series(make, position), null)
        assertEquals("With your stats: about the same", words(0.86, 0.74))
        assertEquals("With your stats: a bit harder", words(0.80, 0.75))
        assertEquals("With your stats: a bit harder", words(0.78, 0.75))
        assertEquals("With your stats: harder", words(0.70, 0.75))
        assertEquals("With your stats: easier", words(0.91, 0.75))
        // The larger gap of the two decides.
        assertEquals("With your stats: harder", words(0.90, 0.50))
        assertEquals("With your stats: easier", words(0.85, 0.90))
        assertEquals("With your stats: harder (provisional)", PlanBreakdownWording.youSimpleLine(base, series(0.60, 0.75), StatsSettled.PROVISIONAL))
    }

    @Test
    fun theLevelChancesLineListsEveryLevelInOrder() {
        val pieces = PlanBreakdownWording.levelChancesPieces(
            mapOf(ExperienceLevel.ADVANCED to 0.81, ExperienceLevel.BEGINNER to 0.18, ExperienceLevel.INTERMEDIATE to 0.52),
        )
        assertEquals(
            listOf("New to Pool 18 %", "Casual / League 52 %", "Advanced / Competitive 81 %"),
            pieces.map { it.second },
        )
        assertEquals(ExperienceLevel.entries, pieces.map { it.first })
    }

    @Test
    fun withImperialSetTheProLinesAreInFeetAndInches() {
        val aim = step.compensatedAim.geometricAim
        fun distance(cue: Double, pocket: Double) = step.copy(
            compensatedAim = step.compensatedAim.copy(
                geometricAim = aim.copy(cueToGhostDistanceMeters = cue, objectToPocketDistanceMeters = pocket),
            ),
        )
        assertEquals(
            "Cue ball to ball 3.7 ft · ball to pocket 2.1 ft",
            PlanBreakdownWording.distanceLine(distance(1.12, 0.64), false, 2.54, units = UnitSystem.IMPERIAL).value,
        )
        val moved = step.copy(disturbedBalls = listOf(DisplacedBallPath(ballNumber = 5, points = listOf(Vec2(0.0, 0.0), Vec2(0.12, 0.0)))))
        assertEquals("Moves #5 about 4.7 in", PlanBreakdownWording.movesLine(moved, simple = false, units = UnitSystem.IMPERIAL)?.value)
        val pro = PlanBreakdownWording.Context(
            false, 2.54, level, level, series(0.8, 0.7, spread = 0.36), series(0.7, 0.6, spread = 0.44),
            units = UnitSystem.IMPERIAL,
        )
        val landing = step.copy(uncertainty = step.uncertainty.copy(landingSpreadRadiusMeters = 0.5))
        assertEquals("Within 14 in of the planned spot (yours 17 in)", PlanBreakdownWording.landingLine(landing, pro).value)
    }
}
