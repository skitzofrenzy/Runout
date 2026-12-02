package com.runout.app.ui

import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.planner.AdvanceRefusal
import com.runout.engine.planner.AdvanceRefusalKind
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.ShotUncertaintyResult
import com.runout.engine.rules.MissKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When the miss line shows, what it says, and the words of the card for an edited shot that does not play as set. */
class MissLineWordingTest {
    private val base: ShotUncertaintyResult = run {
        val scenario = SampleLayouts.all.first()
        val plan = RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, PlayerProfile(), horizon = 1)
        assertNotNull(plan.focusStep).uncertainty
    }

    private fun shot(make: Double, share: Double?, kind: MissKind? = null) =
        base.copy(makeProbability = make, foulOnMissProbability = share, nominalMissKind = kind)

    private fun pro(share: Double?, kind: MissKind? = null, edited: Boolean = false) =
        MissLineWording.line(shot(make = 0.5, share = share, kind = kind), edited = edited, simple = false)

    private fun simple(make: Double, share: Double?, edited: Boolean) =
        MissLineWording.line(shot(make = make, share = share), edited = edited, simple = true)

    // ---- Simple ------------------------------------------------------------------------------------------------

    @Test
    fun simpleShowsAFoulMissOfAnUneditedShotOnlyWhenTheMissChanceIsAtLeastTenPercent() {
        assertEquals("If it misses: foul, ball in hand", simple(make = 0.60, share = 0.80, edited = false)?.text)
        assertEquals("If it misses: foul, ball in hand", simple(make = 0.90, share = 0.80, edited = false)?.text)
        assertNull(simple(make = 0.91, share = 0.80, edited = false), "a miss chance of 9 %")
        assertNull(simple(make = 0.999, share = 1.0, edited = false))
    }

    @Test
    fun simpleHidesALegalMissOfAnUneditedShotWhateverTheMakeChance() {
        assertNull(simple(make = 0.30, share = 0.0, edited = false))
        assertNull(simple(make = 0.30, share = 0.49, edited = false))
    }

    @Test
    fun simpleAlwaysShowsAnEditedShotLegalOrFoulAndWithoutANumber() {
        val legal = assertNotNull(simple(make = 0.99, share = 0.2, edited = true))
        assertEquals("If it misses: legal", legal.text)
        assertFalse(legal.isFoul)
        val foul = assertNotNull(simple(make = 0.99, share = 0.5, edited = true))
        assertEquals("If it misses: foul, ball in hand", foul.text)
        assertTrue(foul.isFoul)
        assertEquals(0, "[0-9]".toRegex().findAll(legal.text + foul.text).count())
    }

    @Test
    fun aShotWithNoSimulatedMissHasNoLineInEitherMode() {
        assertNull(simple(make = 0.20, share = null, edited = true))
        assertNull(pro(share = null))
    }

    // ---- Pro ---------------------------------------------------------------------------------------------------

    @Test
    fun proNamesTheFoulShareAndTheNominalMissAsTheReason() {
        assertEquals("If it misses: foul 62 % · no cushion", pro(0.62, MissKind.NO_CUSHION)?.text)
        assertEquals("If it misses: foul 62 % · scratch", pro(0.62, MissKind.SCRATCH)?.text)
        assertEquals("If it misses: foul 62 % · ball off the table", pro(0.62, MissKind.BALL_OFF_TABLE)?.text)
        assertEquals("If it misses: foul 62 % · wrong ball first", pro(0.62, MissKind.WRONG_BALL_FIRST)?.text)
        assertEquals("If it misses: foul 62 %", pro(0.62, MissKind.LEGAL)?.text, "a legal nominal miss gives no reason")
        assertEquals("If it misses: foul 62 %", pro(0.62, null)?.text)
    }

    @Test
    fun proSaysFoulFromHalfAndLegalBelowIt() {
        assertTrue(assertNotNull(pro(0.50)).isFoul)
        assertEquals("If it misses: foul 50 %", pro(0.50)?.text)
        assertFalse(assertNotNull(pro(0.499)).isFoul)
        assertEquals("If it misses: legal (foul 50 %)", pro(0.499)?.text)
    }

    @Test
    fun proLegalLineCarriesTheFoulShareTheUnderOnePercentCaseAndTheZeroCase() {
        assertEquals("If it misses: legal (foul 12 %)", pro(0.12, MissKind.LEGAL)?.text)
        assertEquals("If it misses: legal (foul under 1 %)", pro(0.004)?.text)
        assertEquals("If it misses: legal (foul 1 %)", pro(0.006)?.text)
        assertEquals("If it misses: legal", pro(0.0, MissKind.LEGAL)?.text)
    }

    @Test
    fun proLineIsShownForAnUneditedShotWhateverTheMakeChance() {
        assertNotNull(MissLineWording.line(shot(0.99, 0.0), edited = false, simple = false))
        assertNotNull(MissLineWording.line(shot(0.99, 0.9), edited = false, simple = false))
    }

    @Test
    fun theSpokenLineReadsThePercentageAndTheReason() {
        assertEquals("If it misses: foul, 62 percent, no cushion", pro(0.62, MissKind.NO_CUSHION)?.spoken)
        assertEquals("If it misses: foul, 62 percent", pro(0.62, MissKind.LEGAL)?.spoken)
        assertEquals("If it misses: legal, foul 12 percent", pro(0.12)?.spoken)
        assertEquals("If it misses: legal, foul under 1 percent", pro(0.004)?.spoken)
        assertEquals("If it misses: foul, ball in hand", simple(0.5, 0.9, edited = false)?.spoken)
    }

    @Test
    fun theTermIsOneSentenceAndNamesTheWrongBallFirstFoul() {
        assertEquals("Foul on a miss", FOUL_ON_MISS_TERM)
        assertEquals(1, FOUL_ON_MISS_EXPLANATION.count { it == '.' })
        assertTrue("wrong ball is hit first" in FOUL_ON_MISS_EXPLANATION)
    }

    // ---- The card for an edit that does not play as set ----------------------------------------------------------

    private fun refusal(kind: AdvanceRefusalKind, ball: Int = 5) = AdvanceRefusal(kind, ballNumber = ball)

    @Test
    fun anEditedFoulNamesTheFoulInTheCardTitleAndBody() {
        val short = notPlayableAsSetWording(refusal(AdvanceRefusalKind.CUE_BALL_STOPS_SHORT))
        assertEquals("Foul as set: the cue ball stops short", short.title)
        assertEquals(
            "At this speed the cue ball stops before it reaches ball #5, so your opponent would get ball in hand. " +
                "Try more speed, or tap Reset step to go back to the planned shot.",
            short.body,
        )
        val none = notPlayableAsSetWording(refusal(AdvanceRefusalKind.MISS_NO_CUSHION))
        assertEquals("Foul as set: no ball reaches a cushion", none.title)
        assertEquals(
            "After the cue ball hits ball #5, nothing reaches a cushion, so your opponent would get ball in hand. " +
                "Try more speed, or tap Reset step to go back to the planned shot.",
            none.body,
        )
        val scratch = notPlayableAsSetWording(refusal(AdvanceRefusalKind.SCRATCH))
        assertEquals("Foul as set: the cue ball goes in", scratch.title)
        assertEquals(
            "The cue ball drops in a pocket on this shot, so your opponent would get ball in hand. Change the spin " +
                "or speed, or tap Reset step to go back to the planned shot.",
            scratch.body,
        )
    }

    @Test
    fun anEditedLegalMissKeepsTheGeneralTitleAndSaysTheMissIsLegal() {
        val legal = notPlayableAsSetWording(refusal(AdvanceRefusalKind.MISS_LEGAL))
        assertEquals("This shot doesn't work as set", legal.title)
        assertEquals(
            "It misses ball #5, but a ball reaches a cushion, so the miss is legal. Change the spin, speed or " +
                "pocket, or tap Reset step to go back to the planned shot.",
            legal.body,
        )
    }

    @Test
    fun everyOtherCaseKeepsTheGeneralCardUnchanged() {
        val general = NotPlayableAsSetWording(
            title = "This shot doesn't work as set",
            body = "Change the spin, speed or pocket, or tap Reset step to go back to the planned shot.",
        )
        assertEquals(general, notPlayableAsSetWording(null))
        val others = listOf(
            AdvanceRefusalKind.OVER_HARD_SHOT_LIMIT,
            AdvanceRefusalKind.WRONG_POCKET,
            AdvanceRefusalKind.DROPS_EIGHT_BALL,
            AdvanceRefusalKind.DROPS_OPPONENT_BALL,
            AdvanceRefusalKind.NOT_AS_PLANNED,
            AdvanceRefusalKind.NO_RESULTING_TABLE,
        )
        for (kind in others) {
            assertEquals(general, notPlayableAsSetWording(AdvanceRefusal(kind, 5, pocketId = PocketId.SIDE_LEFT)), "$kind")
        }
    }
}
