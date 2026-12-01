package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.profile.AimFitState
import com.runout.app.profile.HomeTrainingPlan
import com.runout.app.profile.PlayerStatsUiState
import com.runout.app.profile.StatsTable
import com.runout.app.profile.SyntheticShotRecords
import com.runout.app.profile.TrainingPlanRow
import com.runout.app.profile.practiseSourceFor
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.InMemoryShotHistoryRepository
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.profile.AimErrorFit
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.PlayerStatsAggregator
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.TrainingAdvisor
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlayerStatsComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val drills = TutorialsAndDrillsCatalog.allDrills().map { it.toTrainingDrill() }

    /** The state the screen gets for [records], worked out with the engine the way the state holder does. */
    private fun stateFor(records: List<ShotAttemptRecord>, tables: List<StatsTable> = emptyList()): PlayerStatsUiState {
        val stats = PlayerStatsAggregator.aggregate(records)
        val lastMiss = records.filter { it.made == false }.maxByOrNull { it.recordedAtEpochMs }
        val advice = TrainingAdvisor.advise(stats, null, lastMiss, drills, onThisTable = false)
        val titles = drills.associate { it.id to it.title }
        return PlayerStatsUiState(
            loaded = true,
            recordCount = records.size,
            tables = tables,
            stats = stats,
            counted = stats.overall.attempts,
            advice = advice,
            plan = advice.items.map { TrainingPlanRow(it.drillId, titles.getValue(it.drillId), it.reason) },
            lastMiss = lastMiss,
            aim = AimFitState.NeedsMore(stats.overall.attempts),
        )
    }

    private fun setScreen(
        state: PlayerStatsUiState,
        mode: AppDisplayMode,
        onPractise: (DrillGuideSource.Layout) -> Unit = {},
        onStart: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(900.dp)) {
                    PlayerStatsScreen(
                        state = state,
                        displayMode = mode,
                        onSelectTable = {},
                        onPractiseShot = onPractise,
                        onStartDrill = onStart,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    @Test
    fun practisingTheLastMissOpensTheDrillGuideSourceWithThatShotsLayoutAndAim() {
        val records = SyntheticShotRecords.thirty()
        val state = stateFor(records)
        var opened: DrillGuideSource.Layout? = null
        setScreen(state, AppDisplayMode.SIMPLE, onPractise = { opened = it })

        composeRule.onNodeWithText("Last miss").assertIsDisplayed()
        composeRule.onNodeWithText("Practise this shot").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        val source = assertNotNull(opened)
        val miss = assertNotNull(state.lastMiss)
        assertEquals("shot-27", miss.id)
        assertEquals(practiseSourceFor(miss), source)
        assertEquals(miss.layoutBefore.balls.size, source.layout.balls.size)
        for (spot in miss.layoutBefore.balls) {
            assertEquals(spot.x, source.layout.ballByNumber(spot.number)?.position?.x)
            assertEquals(spot.y, source.layout.ballByNumber(spot.number)?.position?.y)
        }
        assertEquals(miss.planned.targetBall, source.aim?.targetBallNumber)
    }

    @Test
    fun simpleShowsThreeMainNumbersAndTheTouchTargetsFitA384dpScreen() {
        val tables = listOf(StatsTable("table-a", "Club table"), StatsTable("table-b", "Home table"))
        val state = stateFor(SyntheticShotRecords.missedStraightPots(24), tables)
        assertTrue("the plan has at least one drill", state.plan.isNotEmpty())
        setScreen(state, AppDisplayMode.SIMPLE)

        composeRule.onAllNodesWithTag(PLAYER_STATS_PRIMARY_NUMBER_TAG).assertCountEquals(3)
        composeRule.onNodeWithText("Shots made").assertIsDisplayed()
        composeRule.onNodeWithText("Cue ball where planned").assertIsDisplayed()
        composeRule.onNodeWithText("Your speed").assertIsDisplayed()

        // Interactive controls are at least 48 dp high.
        for (label in listOf("All tables", "Club table", "Home table")) {
            composeRule.onNodeWithText(label).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText("Practise this shot").performScrollTo().assertHeightIsAtLeast(48.dp)
        val startButtons = composeRule.onAllNodesWithText("Start")
        val count = startButtons.fetchSemanticsNodes().size
        assertEquals(state.plan.size, count, "one Start per drill of the plan")
        for (index in 0 until count) {
            startButtons[index].performScrollTo().assertHeightIsAtLeast(48.dp)
        }

        // Pro-only blocks stay away from Simple.
        assertTrue(composeRule.onAllNodesWithText("Shot types").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Speed bands").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Your aim error").fetchSemanticsNodes().isEmpty())
    }

    /** [SyntheticShotRecords.thirty] with the first [count] records recorded as [foul]; some of them are made shots. */
    private fun withFouls(count: Int, foul: FoulKind): List<ShotAttemptRecord> =
        SyntheticShotRecords.thirty().mapIndexed { index, record ->
            if (index < count) record.copy(outcome = record.outcome.copy(foul = foul)) else record
        }

    private fun assertFoulsLineShown(mode: AppDisplayMode) {
        val state = stateFor(withFouls(4, FoulKind.NO_CUSHION))
        setScreen(state, mode)

        composeRule.onNodeWithText("Fouls: 4 of ${state.counted} shots, most often no cushion").assertIsDisplayed()
        composeRule.onAllNodesWithTag(PLAYER_STATS_PRIMARY_NUMBER_TAG).assertCountEquals(3)
        composeRule.onAllNodesWithTag(PLAYER_STATS_FOULS_LINE_TAG).assertCountEquals(1)
    }

    @Test
    fun theFoulsLineSitsUnderTheNumbersInSimpleWhichKeepsThreeTiles() = assertFoulsLineShown(AppDisplayMode.SIMPLE)

    @Test
    fun theFoulsLineSitsUnderTheNumbersInPro() = assertFoulsLineShown(AppDisplayMode.PRO)

    @Test
    fun noFoulsLineIsShownBeforeAFoulHasBeenRecorded() {
        setScreen(stateFor(SyntheticShotRecords.thirty()), AppDisplayMode.SIMPLE)

        composeRule.onAllNodesWithTag(PLAYER_STATS_FOULS_LINE_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithText("Fouls:", substring = true).assertCountEquals(0)
    }

    @Test
    fun startingADrillOfThePlanReportsItsId() {
        val state = stateFor(SyntheticShotRecords.missedStraightPots(24))
        val started = mutableListOf<String>()
        setScreen(state, AppDisplayMode.SIMPLE, onStart = { started += it })

        composeRule.onAllNodesWithText("Start").onFirst().performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(state.plan.first().drillId), started)
        composeRule.onNodeWithText(state.plan.first().drillTitle).assertIsDisplayed()
    }

    @Test
    fun theEmptyStateTellsThePlayerHowToRecordShots() {
        setScreen(PlayerStatsUiState(loaded = true), AppDisplayMode.SIMPLE)

        composeRule.onNodeWithText(PLAYER_STATS_EMPTY_TEXT).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag(PLAYER_STATS_PRIMARY_NUMBER_TAG).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Practise this shot").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun proAddsTheShotTypeTableSpeedBandsAndTheAimErrorWithItsIntervalOrWhatItNeeds() {
        val records = SyntheticShotRecords.thirty()
        val base = stateFor(records)
        setScreen(base, AppDisplayMode.PRO)

        composeRule.onNodeWithText("Shot types").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Expected").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Speed bands").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Your aim error").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Needs 20 shots (you have 30).").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun proShowsTheAimErrorInDegreesWithItsInterval() {
        val fit = AimErrorFit(0.0025, 0.5, 0.0017, 0.0036, lowAtGridEdge = false, highAtGridEdge = false, recordCount = 30, madeCount = 20)
        setScreen(stateFor(SyntheticShotRecords.thirty()).copy(aim = AimFitState.Ready(fit)), AppDisplayMode.PRO)

        composeRule.onNodeWithText("0.14° (0.10° to 0.21°)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theHomeScreenOffersTheTrainingPlanInPlaceOfTheSecondCardWhenThereIsOne() {
        var opened = 0
        val plan = androidx.compose.runtime.mutableStateOf<HomeTrainingPlan?>(null)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(900.dp)) {
                    HomeLandingScreen(
                        playerProfile = PlayerProfile(experienceLevel = ExperienceLevel.INTERMEDIATE),
                        ballSet = BallSetProfile.standardPool(),
                        currentLayout = TableLayout(com.runout.engine.model.TableSpec.nineFootPool(), emptyList()),
                        rulesState = GameRulesState(gameType = GameType.NINE_BALL),
                        hasActiveSession = false,
                        onContinueLastTable = {},
                        onRequestResetSession = {},
                        onOpenPhotoScan = {},
                        onOpenNewTableSheet = {},
                        onOpenSavedTables = {},
                        onOpenLearnWalkthroughs = {},
                        onOpenLearnDrills = {},
                        onOpenRules = {},
                        trainingPlan = plan.value,
                        onOpenPlayerStats = { opened += 1 },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Rules & UK/League Variations").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Your training plan").fetchSemanticsNodes().isEmpty())

        plan.value = HomeTrainingPlan("drill-stop-shot", "Stop-Shot Precision", "Straight pots: 0 made from 24, about 22 expected.")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Your training plan").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, opened)
        composeRule.onNodeWithText("Stop-Shot Precision: ", substring = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Rules & UK/League Variations").fetchSemanticsNodes().isEmpty())
    }

    // ---- Through the whole app ----------------------------------------------------------------------------------

    private fun prefs() = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = NextButtonMode.PREVIEW,
    )

    private fun storageWith(records: List<ShotAttemptRecord>): RunoutStorage {
        val base = RunoutStorage.inMemory()
        return base.copy(shotHistory = InMemoryShotHistoryRepository(records.map(ShotAttemptPayloads::toStored)))
    }

    private fun launchApp(storage: RunoutStorage) {
        composeRule.setContent { AppContent(setupStore = StatsSetupStore(prefs()), runoutStorage = storage) }
        composeRule.waitForIdle()
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openMyStatsFromTheMenu() {
        composeRule.onNodeWithContentDescription("Open menu").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("My Stats & Training").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun theMenuOpensMyStatsAndPractiseThisShotOpensTheDrillGuideAndBackReturns() {
        launchApp(storageWith(SyntheticShotRecords.thirty()))
        openMyStatsFromTheMenu()

        waitForText("Last miss")
        composeRule.onNodeWithText("Shots made").assertIsDisplayed()
        composeRule.onNodeWithText("Practise this shot").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Step 1 of 3 • Choose a Photo").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Step 1 of 3 • Choose a Photo").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun startingADrillFromThePlanOpensItInTheDrillsTabMarkedForYou() {
        launchApp(storageWith(SyntheticShotRecords.missedStraightPots(24)))
        openMyStatsFromTheMenu()

        waitForText("Training plan")
        waitForText("Start")
        composeRule.onAllNodesWithText("Start").onFirst().performScrollTo().performClick()
        composeRule.waitForIdle()

        waitForText("Suggested for you")
        composeRule.onNodeWithText("Scored Drills (11)", substring = false).assertIsDisplayed()
    }

    @Test
    fun homeShowsYourTrainingPlanOnceTwentyShotsAreRecordedAndOpensTheScreen() {
        launchApp(storageWith(SyntheticShotRecords.missedStraightPots(20)))

        waitForText("Your training plan")
        composeRule.onNodeWithText("Your training plan").performScrollTo().performClick()
        composeRule.waitForIdle()
        waitForText("Last miss")
    }
}

/** Setup preferences held in memory; the terms are already accepted. */
private class StatsSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
