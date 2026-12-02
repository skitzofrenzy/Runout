package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.runout.app.profile.MilestoneRow
import com.runout.app.profile.MonthRecap
import com.runout.app.profile.PracticeProgressUi
import com.runout.app.profile.SessionRecap
import com.runout.app.profile.SourceRow
import com.runout.app.storage.RatingSnapshot
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.profile.AimErrorFit
import com.runout.engine.profile.Milestone
import com.runout.engine.profile.PracticeStages
import com.runout.engine.profile.RatingHold
import com.runout.engine.profile.RatingRange
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState
import com.runout.engine.profile.RunoutRating
import com.runout.engine.profile.XpSource
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PracticeStagesComposeUiTest {
    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun ui(xp: Int, today: Int = 180, full: Boolean = false, day: Long = 200L) = PracticeProgressUi(
        loaded = true, totalXp = xp, progress = PracticeStages.progress(xp), todayXp = today, todayFull = full,
        weekXp = 1020, weekActiveDays = 4,
        sources = XpSource.entries.map { SourceRow(it, if (it == XpSource.RECORD_SHOT) 22 else 0, false, 412, 4120) },
        milestones = Milestone.entries.map { MilestoneRow(it, it == Milestone.FIRST_SHOT) },
        stageReachedDay = mapOf(1 to 100L, 2 to 120L, 3 to 150L, 4 to 190L), activeDays = setOf(day, day - 1),
        todayDay = day, lastSession = SessionRecap(32, 3, 1, day - 1), thisMonth = MonthRecap(14, 412, 9, 6),
        lastMonth = MonthRecap(10, 300, 5, 4),
    )

    private fun rating(
        state: RatingState = RatingState.EARLY,
        rating: Double? = 561.4,
        shots: Int = 23,
        hold: RatingHold? = null,
        change: Double? = 12.6,
        recalculated: Boolean = false,
    ) = RatingResult(
        state = state, rating = rating, plusMinus = rating?.let { 93 },
        range = rating?.let { RatingRange(468.0, 654.0, false, false) }, fit = null, shotsUsed = shots, effectiveShots = 22.0,
        cutsUsed = 6, cutsCheck = null, hold = hold, progress = RunoutRating.progressFor(state, shots, 6),
        closestStartingProfile = ExperienceLevel.INTERMEDIATE, changeSinceLastSession = change,
        newestShotEpochMs = 1_000_000L, stale = false, provisionalAgain = false, shotsSinceLongBreak = null,
        recalculated = recalculated,
    )

    private fun setCard(widthDp: Int, fontScale: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    Box(Modifier.width(widthDp.dp)) { content() }
                }
            }
        }
    }

    private fun count(tag: String) = composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun theStageCardShowsTheStageTheXpAndTodayAndOpensTheSheetTargets() {
        var opened = 0
        var earn = 0
        setCard(384) { PracticeStageCard(ui(2390), pro = false, onOpen = { opened++ }, onHowToEarn = { earn++ }) }
        composeRule.onNodeWithText("Stage 4 of 12").assertIsDisplayed()
        composeRule.onNodeWithText("Back Again").assertIsDisplayed()
        composeRule.onNodeWithText("2,390 of 2,800 XP · 410 to Stage 5").assertIsDisplayed()
        composeRule.onNodeWithText("Today +180 XP").assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasText("This week", substring = true)).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag(PRACTICE_STAGE_HOW_TO_EARN_TAG).performClick()
        assertEquals(1, earn)
        assertEquals(0, opened)
        composeRule.onNodeWithTag(PRACTICE_STAGE_CARD_TAG).performClick()
        assertEquals(1, opened)
    }

    @Test
    fun proAddsTheWeekLineAndAFullDayHasItsOwnWords() {
        setCard(384) { PracticeStageCard(ui(2390, full = true), pro = true, onOpen = {}, onHowToEarn = {}) }
        composeRule.onNodeWithText("This week 1,020 XP · 4 active days").assertIsDisplayed()
        composeRule.onNodeWithText(PracticeStagesWording.TODAY_FULL).assertIsDisplayed()
    }

    @Test
    fun theTopStageSaysXpIsKeptForStagesToCome() {
        setCard(384) { PracticeStageCard(ui(21_390), pro = false, onOpen = {}, onHowToEarn = {}) }
        composeRule.onNodeWithText("Top stage for now · 2,140 XP toward stages to come").assertIsDisplayed()
        composeRule.onNodeWithText(PracticeStagesWording.TOP_NOTE).assertIsDisplayed()
    }

    @Test
    fun theStageCardKeepsEverythingOnScreenAt320DpAndFontScaleTwo() {
        setCard(320, fontScale = 2f) { PracticeStageCard(ui(2390), pro = true, onOpen = {}, onHowToEarn = {}) }
        composeRule.onNodeWithText("Back Again").assertIsDisplayed()
        composeRule.onNodeWithTag(PRACTICE_STAGE_HOW_TO_EARN_TAG).assertExists()
        composeRule.onNodeWithText("2,390 of 2,800 XP · 410 to Stage 5").assertExists()
    }

    @Test
    fun theSheetListsTheSourcesWithTodaysCount() {
        setCard(384) { PracticeStagesContent(ui(2390), pro = false, target = StagesSheetTarget.HOW_TO_EARN, onDone = {}) }
        composeRule.onNodeWithText("Record a shot · 10 XP").assertIsDisplayed()
        composeRule.onNodeWithText("Made or missed, the same · Today 22 of 50").assertIsDisplayed()
    }

    @Test
    fun theSheetAtTheStageListShowsYouAreHereAndWhatTheStageBrings() {
        setCard(384) { PracticeStagesContent(ui(2390), pro = true, target = StagesSheetTarget.STAGES, onDone = {}) }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText("You are here")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Stage 4 · Back Again").assertExists()
        composeRule.onNodeWithText("1,650 XP · New: Last-session recap").assertExists()
    }

    @Test
    fun theRecapAndMonthShowFromTheirStagesAndNotBefore() {
        setCard(384) { PracticeStagesContent(ui(100), pro = false, target = StagesSheetTarget.HOW_TO_EARN, onDone = {}) }
        assertEquals(0, count(PRACTICE_RECAP_TAG))
        assertEquals(0, count(PRACTICE_MONTH_TAG))
    }

    // ---- The rating card and page ------------------------------------------------------------------------------

    private fun page(
        r: RatingResult?,
        history: List<RatingSnapshot> = emptyList(),
        mode: AppDisplayMode = AppDisplayMode.SIMPLE,
        w: Int = 384,
        scale: Float = 1f,
    ) = setCard(w, scale) {
        RunoutRatingScreen(
            state = RatingPageState(true, r, history, skippedShots = 3, placedMadeShots = 12, playedOn = false, nowEpochMs = 2_000_000L),
            displayMode = mode, onShown = {}, onTurnOnPlayed = {},
            modifier = Modifier.fillMaxWidth(),
        )
    }

    @Test
    fun theRatingCardIsLockedUnderTwentyShots() {
        setCard(384) { RunoutRatingCard(rating(RatingState.LOCKED, null, 12), 12, pro = false, nowEpochMs = 0L, onOpen = {}) }
        composeRule.onNodeWithText("Unlocks with your stats at 20 shots: 12 of 20").assertIsDisplayed()
    }

    @Test
    fun theRatingCardShowsTheFigureTheStateAndTheOwnMeasureLine() {
        setCard(384) { RunoutRatingCard(rating(), 23, pro = true, nowEpochMs = 0L, onOpen = {}) }
        composeRule.onNodeWithText("561.4").assertIsDisplayed()
        composeRule.onNodeWithText("± 93").assertIsDisplayed()
        composeRule.onNodeWithText("Early estimate").assertIsDisplayed()
        composeRule.onNodeWithText(RunoutRatingWording.CARD_OWN_MEASURE).assertIsDisplayed()
        composeRule.onNodeWithText("From 23 shots · 6 cuts of half-ball or thinner").assertIsDisplayed()
    }

    @Test
    fun aSettledRatingHasNoPlusMinusOnTheCard() {
        setCard(384) { RunoutRatingCard(rating(RatingState.SETTLED, shots = 120), 120, pro = false, nowEpochMs = 0L, onOpen = {}) }
        assertTrue(composeRule.onAllNodes(hasText("±", substring = true)).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Settled").assertIsDisplayed()
    }

    @Test
    fun theLockedPageShowsProgressTurnOnPlayedAndKeepsTheFooterButNotTheScale() {
        page(rating(RatingState.LOCKED, null, 12))
        composeRule.onNodeWithTag(RATING_LOCKED_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("12 of 20 shots · about 2 full racks with Played").assertExists()
        composeRule.onNodeWithTag(RATING_TURN_ON_PLAYED_TAG).assertExists()
        composeRule.onNodeWithTag(RATING_FOOTER_TAG).assertExists()
        assertEquals(0, composeRule.onAllNodes(hasText(RunoutRatingWording.HOW_SURE)).fetchSemanticsNodes().size)
        assertEquals(0, count(RATING_SCALE_BAR_TAG))
    }

    @Test
    fun theEarlyPageShowsTheHeroTheRangeAndTheProgressTowardProvisional() {
        page(rating())
        composeRule.onNodeWithTag(RATING_HERO_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(RATING_PLUS_MINUS_TAG, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("+12.6 since your last session").assertExists()
        composeRule.onNodeWithText("Likely range 468 to 654").assertExists()
        composeRule.onNodeWithTag(RATING_PROGRESS_TAG, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(RunoutRatingWording.HISTORY_STARTS_LATER).assertExists()
    }

    @Test
    fun theProvisionalPageHasTheStateTextAndPlusMinus() {
        page(rating(RatingState.PROVISIONAL, shots = 60))
        composeRule.onNodeWithTag(RATING_STATE_TEXT_TAG, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(RATING_PLUS_MINUS_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aSettledPageHasNoPlusMinusInTheHeroAndTheRangeStaysInHowSure() {
        page(rating(RatingState.SETTLED, shots = 120))
        composeRule.onNodeWithTag(RATING_PILL_TAG, useUnmergedTree = true).assertExists()
        assertEquals(0, count(RATING_PLUS_MINUS_TAG))
        composeRule.onNodeWithTag(RATING_RANGE_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun theRecalculationBannerShowsAndCloses() {
        page(rating(recalculated = true, change = null))
        composeRule.waitUntil(5_000) { count(RATING_BANNER_TAG) > 0 }
        composeRule.onNodeWithTag(RATING_BANNER_CLOSE_TAG).performClick()
        composeRule.waitForIdle()
        assertEquals(0, count(RATING_BANNER_TAG))
        assertEquals(0, count(RATING_CHANGE_TAG), "the change line is hidden for the session")
    }

    private fun history() = (0 until 6).map {
        RatingSnapshot(86_400_000L * (100 + it), 500.0 + it * 10, 80 - it * 5, 20 + it * 5, if (it >= 4) 2 else 1)
    }

    @Test
    fun theChartDrawsFromTheSnapshotsAndTheListSwapsIn() {
        page(rating(), history())
        composeRule.onNodeWithTag(RATING_CHART_TAG).assertExists()
        composeRule.onNodeWithTag(RATING_HISTORY_TOGGLE_TAG).performClick()
        composeRule.onNodeWithTag(RATING_HISTORY_LIST_TAG).assertExists()
        composeRule.onNodeWithText(RunoutRatingWording.historyRow(history().last(), pro = false)).assertExists()
    }

    @Test
    fun proListLinesCarryPlusMinusAndProAddsTheStartingProfilesAndTheFittedSpread() {
        assertTrue(RunoutRatingWording.historyRow(history().last(), pro = true).contains("± 55"))
        assertTrue(!RunoutRatingWording.historyRow(history().last(), pro = false).contains("±"))
        page(rating().copy(fit = AimErrorFit(0.0018, 0.5, 0.0015, 0.0022, false, false, 23, 15)), mode = AppDisplayMode.PRO)
        composeRule.onNodeWithText("New to Pool start").assertExists()
        composeRule.onNodeWithText(RunoutRatingWording.HOW_WORKED_OUT).performClick()
        composeRule.onNodeWithText("Skipped without recording: 3 shots").assertExists()
    }

    @Test
    fun simpleHasNoStartingProfileTicks() {
        page(rating())
        assertEquals(0, composeRule.onAllNodes(hasText("New to Pool start")).fetchSemanticsNodes().size)
    }

    @Test
    fun theHeroKeepsTheFigureOnOneLineAt320DpAndFontScaleTwo() {
        page(rating(), w = 320, scale = 2f)
        composeRule.onNodeWithTag(RATING_FIGURE_TAG, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(RATING_PILL_TAG, useUnmergedTree = true).assertExists()
    }
}
