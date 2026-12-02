package com.runout.app.ui

import com.runout.engine.profile.PracticeStages
import com.runout.engine.profile.RatingHold
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState
import com.runout.engine.profile.RunoutRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RatingAndStageWordingTest {
    private fun result(state: RatingState = RatingState.EARLY, hold: RatingHold? = null) = RatingResult(
        state = state, rating = 561.4, plusMinus = 93, range = null, fit = null, shotsUsed = 23, effectiveShots = 22.0,
        cutsUsed = 6, cutsCheck = null, hold = hold, progress = RunoutRating.progressFor(state, 32, 6),
        closestStartingProfile = null, changeSinceLastSession = null, newestShotEpochMs = null, stale = false,
        provisionalAgain = false, shotsSinceLongBreak = null, recalculated = false,
    )

    @Test
    fun theFigureHasOneDecimalAndTheChangeLineSaysUpDownOrNoChange() {
        assertEquals("561.4", RunoutRatingWording.figure(561.4))
        assertEquals("0.0", RunoutRatingWording.figure(0.0))
        assertEquals("+12.6 since your last session", RunoutRatingWording.changeLine(12.6))
        assertEquals("−4.1 since your last session", RunoutRatingWording.changeLine(-4.1))
        assertEquals("No change since your last session", RunoutRatingWording.changeLine(0.0))
        assertNull(RunoutRatingWording.changeLine(null))
    }

    @Test
    fun theStatesAreWordsAndTheHoldsReplaceTheStateText() {
        assertEquals("Early estimate", RunoutRatingWording.stateWord(RatingState.EARLY))
        assertTrue(RunoutRatingWording.stateText(result())!!.startsWith("Early estimate:"))
        assertEquals(
            "A few more shots: your shots so far vary more than usual.",
            RunoutRatingWording.stateText(result(RatingState.PROVISIONAL, RatingHold.RANGE_TOO_WIDE)),
        )
        assertEquals("32 of 50 shots · 6 of 15 cuts", RunoutRatingWording.progressLine(result()))
        assertNull(RunoutRatingWording.progressLine(result(RatingState.SETTLED)))
    }

    @Test
    fun noWordNamesAnotherRatingOrClaimsPrecision() {
        val all = listOf(
            RunoutRatingWording.CARD_OWN_MEASURE, RunoutRatingWording.PAGE_OWN_MEASURE, RunoutRatingWording.RECALCULATED_BANNER,
            RunoutRatingWording.LOCKED_TITLE, RunoutRatingWording.LOCKED_HELP,
        ) + RunoutRatingWording.HOW_LINES + RunoutRatingWording.whatItMeasures(12, false)
        val banned = listOf("official", "certified", "verified", "accurate", "precise", "handicap", "™", "fargo")
        all.forEach { text -> banned.forEach { assertFalse(text.lowercase().contains(it), "$it in $text") } }
        assertTrue(RunoutRatingWording.FOOTER.contains("can't be compared"))
        assertTrue(RunoutRatingWording.whatItMeasures(12, false).any { it.endsWith("12 of 40.") })
    }

    @Test
    fun theStageWordsFollowTheGuide() {
        val four = PracticeStages.progress(2390)
        assertEquals("Stage 4 of 12", PracticeStagesWording.stageOfOpen(4))
        assertEquals("2,390 of 2,800 XP · 410 to Stage 5", PracticeStagesWording.xpLine(four))
        assertEquals("Stage 5 reached: Regular", PracticeStagesWording.stageReached(PracticeStages.STAGES[4]))
        assertEquals("Shot recorded · Stage 5 reached", PracticeStagesWording.shotAndStage("Shot recorded", PracticeStages.STAGES[4]))
        assertEquals("New at Stage 4: your last-session recap", PracticeStagesWording.newLine(PracticeStages.STAGES[3]))
        assertNull(PracticeStagesWording.newLine(PracticeStages.STAGES[2]), "the cloth colours are not built yet")
        assertTrue(PracticeStagesWording.xpLine(PracticeStages.progress(21390)).startsWith("Top stage for now · 2,140 XP"))
        PracticeStages.STAGES.forEach { assertFalse(PracticeStagesWording.stageRow(it).lowercase().contains("level")) }
    }
}
