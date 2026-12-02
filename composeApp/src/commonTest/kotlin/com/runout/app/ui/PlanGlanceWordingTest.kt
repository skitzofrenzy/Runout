package com.runout.app.ui

import com.runout.app.profile.StatsSettled
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.planner.PlanGlance
import com.runout.engine.planner.RunoutOdds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlanGlanceWordingTest {
    private fun glance(
        makes: List<Double> = listOf(0.9, 0.8),
        positions: List<Double?> = listOf(0.7, null),
        runout: Double? = 0.61,
        covers: Boolean? = true,
        you: PlanGlance.Series? = null,
        chances: Map<ExperienceLevel, Double>? = null,
    ) = PlanGlance.of(makes, positions, runout, covers, you, chances)

    @Test
    fun everyPercentHasASpaceBeforeTheSign() {
        assertEquals("87 %", PlanGlanceWording.percent(0.87))
        assertEquals("0 %", PlanGlanceWording.percent(-0.2))
        assertEquals("100 %", PlanGlanceWording.percent(1.3))
        assertEquals("Make 87 % Easy", PlanBreakdownWording.makeText(0.87))
        assertEquals("Position 34 % Hard", PlanBreakdownWording.positionText(0.34))
        assertEquals("Last ball", PlanBreakdownWording.positionText(null))
    }

    @Test
    fun theRunoutFigureIsRoughInSimpleAndWholeInPro() {
        assertEquals("about 60 %", PlanGlanceWording.runoutFigure(0.61, simple = true))
        assertEquals("under 5 %", PlanGlanceWording.runoutFigure(0.01, simple = true))
        assertEquals("61 %", PlanGlanceWording.runoutFigure(0.61, simple = false))
    }

    @Test
    fun theLabelsFollowWhatTheShotsCountedCover() {
        assertEquals("Run-out chance", PlanGlanceWording.runoutLabel(5, coversWholeRack = true))
        assertEquals("Run-out chance", PlanGlanceWording.runoutLabel(5, coversWholeRack = null))
        assertEquals("Next 3 shots", PlanGlanceWording.runoutLabel(3, coversWholeRack = false))
        assertEquals("This shot", PlanGlanceWording.runoutLabel(1, coversWholeRack = false))

        assertEquals("Likely to run out", PlanGlanceWording.levelLabel(5, coversWholeRack = true))
        assertEquals("Likely to clear these 3", PlanGlanceWording.levelLabel(3, coversWholeRack = false))
        assertEquals("Likely to make this shot", PlanGlanceWording.levelLabel(1, coversWholeRack = false))
    }

    @Test
    fun theLevelValueNamesTheLowestLevelAtFiftyPercentOrMoreWithoutSingleOutThePlayer() {
        assertEquals("Every level", PlanGlanceWording.levelValue(ExperienceLevel.BEGINNER))
        assertEquals("Casual / League and up", PlanGlanceWording.levelValue(ExperienceLevel.INTERMEDIATE))
        assertEquals("Advanced / Competitive", PlanGlanceWording.levelValue(ExperienceLevel.ADVANCED))
        assertEquals("Hard at every level", PlanGlanceWording.levelValue(null))

        // The edge: exactly half counts, a hair under does not.
        val atEdge = mapOf(ExperienceLevel.BEGINNER to 0.2, ExperienceLevel.INTERMEDIATE to 0.50, ExperienceLevel.ADVANCED to 0.8)
        assertEquals(ExperienceLevel.INTERMEDIATE, RunoutOdds.likelyLevel(atEdge))
        val under = atEdge + (ExperienceLevel.INTERMEDIATE to 0.499)
        assertEquals(ExperienceLevel.ADVANCED, RunoutOdds.likelyLevel(under))
        assertTrue(PlanGlanceWording.isLikely(0.50))
        assertFalse(PlanGlanceWording.isLikely(0.499))
        for (level in ExperienceLevel.entries) {
            val text = PlanGlanceWording.levelValue(level)
            assertFalse("too hard" in text || "should" in text || "you" in text.lowercase(), text)
        }
    }

    @Test
    fun theYouLineWordsALikelihoodAndProAddsTheFigure() {
        assertEquals("With your stats: likely", PlanGlanceWording.youLine(0.54, simple = true))
        assertEquals("With your stats: under half the time", PlanGlanceWording.youLine(0.31, simple = true))
        assertEquals("With your stats: likely (54 %)", PlanGlanceWording.youLine(0.54, simple = false))
        assertEquals("With your stats: under half the time (31 %)", PlanGlanceWording.youLine(0.31, simple = false))
    }

    @Test
    fun theLegendAndCaptionsSayHowSettledTheFiguresAre() {
        assertEquals("You · early estimate", PlanGlanceWording.legendYou(StatsSettled.EARLY))
        assertEquals("You · provisional", PlanGlanceWording.legendYou(StatsSettled.PROVISIONAL))
        assertEquals("You", PlanGlanceWording.legendYou(StatsSettled.SETTLED))
        assertEquals("you 78 % · early", PlanGlanceWording.youCaption(0.78, StatsSettled.EARLY))
        assertEquals("you 78 %", PlanGlanceWording.youCaption(0.78, StatsSettled.PROVISIONAL))
        assertEquals("you 78 %", PlanGlanceWording.youCaption(0.78, StatsSettled.SETTLED))
    }

    @Test
    fun theLockedCardReadsBothFiguresTheRunoutChanceAndTheLevel() {
        val chances = mapOf(ExperienceLevel.BEGINNER to 0.2, ExperienceLevel.INTERMEDIATE to 0.61, ExperienceLevel.ADVANCED to 0.8)
        val text = PlanGlanceWording.cardDescription(
            glance(makes = listOf(0.85), positions = listOf(0.70), runout = 0.61, chances = chances),
            ExperienceLevel.INTERMEDIATE,
            simple = true,
            showRunoutChance = true,
            settled = null,
        )
        assertEquals(
            "Plan at a glance. Make, 85 percent on average at Casual / League level, easy. Position, 70 percent on " +
                "average, easy. Run-out chance about 60 percent. Likely to run out: Casual / League and up. " +
                "Double-tap for the plan breakdown.",
            text,
        )
    }

    @Test
    fun theUnlockedCardReadsTheLevelFirstAndThenTheYouFigureWithItsNote() {
        val you = PlanGlance.Series.of(listOf(0.78), listOf(0.64), 0.54)
        val chances = mapOf(ExperienceLevel.BEGINNER to 0.2, ExperienceLevel.INTERMEDIATE to 0.61, ExperienceLevel.ADVANCED to 0.8)
        val glance = glance(makes = listOf(0.85), positions = listOf(0.70), runout = 0.61, you = you, chances = chances)
        val pro = PlanGlanceWording.cardDescription(glance, ExperienceLevel.INTERMEDIATE, simple = false, showRunoutChance = true, settled = StatsSettled.EARLY)
        assertTrue("Make, 85 percent on average at Casual / League level, easy; with your stats, early estimate, 78 percent." in pro, pro)
        assertTrue("Position, 70 percent on average, easy; with your stats, early estimate, 64 percent." in pro, pro)
        assertTrue("Run-out chance 61 percent; with your stats, likely, 54 percent." in pro, pro)

        val simple = PlanGlanceWording.cardDescription(glance, ExperienceLevel.INTERMEDIATE, simple = true, showRunoutChance = true, settled = StatsSettled.SETTLED)
        assertTrue("Make, 85 percent on average at Casual / League level, easy; with your stats, 78 percent." in simple, simple)
        assertTrue("Run-out chance about 60 percent; with your stats, likely." in simple, simple)
    }

    @Test
    fun theLastBallAloneReadsLastBallAndTheRunoutPartGoesWithItsSwitch() {
        val glance = glance(makes = listOf(0.9), positions = listOf(null), runout = 0.9, covers = true)
        assertTrue(glance.lastBallOnly)
        val text = PlanGlanceWording.cardDescription(glance, ExperienceLevel.BEGINNER, simple = true, showRunoutChance = false, settled = null)
        assertTrue("Position, last ball." in text, text)
        assertFalse("Run-out chance" in text, text)
    }

    @Test
    fun theUnlockLineAndItsReading() {
        assertEquals("Unlock your stats: 12 of 20 shots", PlanGlanceWording.unlockLine("12 of 20 shots"))
        assertEquals("Unlock your stats, 12 of 20 shots. Double-tap to see how.", PlanGlanceWording.unlockDescription("12 of 20 shots"))
    }

    @Test
    fun theLevelNamesAreThoseOfTheWelcomeTour() {
        assertEquals("New to Pool", PlanGlanceWording.levelName(ExperienceLevel.BEGINNER))
        assertEquals("Casual / League", PlanGlanceWording.levelName(ExperienceLevel.INTERMEDIATE))
        assertEquals("Advanced / Competitive", PlanGlanceWording.levelName(ExperienceLevel.ADVANCED))
    }
}
