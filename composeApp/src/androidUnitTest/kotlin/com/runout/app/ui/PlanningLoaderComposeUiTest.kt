package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.planning.PlanCommand
import com.runout.app.planning.RollingPlanSession
import com.runout.app.planning.applyPlanCommand
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertNotNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the Plan screen says while the planner works on a table that has just changed: the loader, and never a message
 * that is only true when the planner has finished ("No open legal pots found…"). The planner is held by the test, so
 * the wait lasts as long as the assertions need.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlanningLoaderComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val holdPlanning = AtomicBoolean(false)
    private val releasePlanning = AtomicBoolean(false)

    /** A session whose restarts wait for [releasePlanning] while [holdPlanning] is set. */
    private fun heldSession() = RollingPlanSession(
        runCommand = { state, command, shouldStop ->
            if (holdPlanning.get() && command is PlanCommand.Restart) {
                while (!releasePlanning.get() && !shouldStop()) Thread.sleep(5)
            }
            applyPlanCommand(state, command, shouldStop)
        },
    )

    @After
    fun letGo() {
        releasePlanning.set(true)
    }

    private fun prefsFor(mode: AppDisplayMode) = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = NextButtonMode.PREVIEW,
        displayMode = mode,
    )

    private val table = SampleLayouts.resizeTableLayout(
        SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }.layout,
        TableSizePreset.NINE_FOOT.toTableSpec(),
    ).table

    private fun layoutOnStart(): TableLayout = SampleLayouts.resizeTableLayout(
        SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }.layout,
        table,
    )

    private fun waitForPlan() {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun textCount(text: String, substring: Boolean = false): Int =
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().size

    /** The messages a screen shows when the planner has finished and found nothing to play, in either mode. */
    private fun assertNoEmptyMessage() {
        assertEquals("Simple empty message", 0, textCount("No open legal pots found", substring = true))
        assertEquals("Pro empty message", 0, textCount("No direct legal pots", substring = true))
    }

    /** Starts a plan on [mode], holds the planner, and drags the cue ball so that a new plan has to be worked out. */
    private fun movedBallWhilePlannerIsHeld(mode: AppDisplayMode) {
        composeRule.setContent {
            AppContent(
                setupStore = LoaderSetupStore(prefsFor(mode)),
                runoutStorage = RunoutStorage.inMemory(),
                planSessionFactory = ::heldSession,
            )
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        waitForPlan()

        holdPlanning.set(true)
        val cueBall = assertNotNull(layoutOnStart().cueBall()).position
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
        val size = canvas.fetchSemanticsNode().size
        val start = computeTableCanvasGeometry(size.width.toFloat(), size.height.toFloat(), table).toCanvasOffset(cueBall)
        canvas.performTouchInput {
            down(start)
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            up()
        }
    }

    private fun checkTheLoaderReplacesTheEmptyMessage(mode: AppDisplayMode) {
        movedBallWhilePlannerIsHeld(mode)

        // Every frame from the release to the loader (the show delay) and then a while with the loader: no empty message
        // and none of the old amber lines either.
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            assertNoEmptyMessage()
            textCount(LoadingPhrases.PLANNING) > 0
        }
        assertNoEmptyMessage()
        assertEquals("old amber hint", 0, textCount("Updating runout plan…"))
        assertEquals("old bar line", 0, textCount("Calculating runout lines…"))
        // The shot card carries the loader: one phrase, in the card as well as in the hint row.
        assertTrue("the loader is in more than the hint row", textCount(LoadingPhrases.PLANNING) >= 2)

        releasePlanning.set(true)
        waitForPlan()
        composeRule.waitUntil(timeoutMillis = 60_000L) { textCount(LoadingPhrases.PLANNING) == 0 }
        assertNoEmptyMessage()
    }

    @Test
    fun theSimpleCardShowsPlanningNotAnEmptyMessageWhileAMovedBallIsReplanned() {
        checkTheLoaderReplacesTheEmptyMessage(AppDisplayMode.SIMPLE)
    }

    @Test
    fun theProCardShowsPlanningNotAnEmptyMessageWhileAMovedBallIsReplanned() {
        checkTheLoaderReplacesTheEmptyMessage(AppDisplayMode.PRO)
    }

    @Test
    fun theLoaderIsNotAnAmberWarning() {
        movedBallWhilePlannerIsHeld(AppDisplayMode.SIMPLE)
        composeRule.waitUntil(timeoutMillis = 60_000L) { textCount(LoadingPhrases.PLANNING) > 0 }

        // A wait is not a warning: the loader's words are the secondary text colour, which the semantics cannot show, so
        // the check is that the old amber wording is gone and the phrase table's one phrase is what is on screen.
        assertEquals(0, textCount("Updating", substring = true))
        assertEquals(0, textCount("Calculating", substring = true))
        val nodes = composeRule.onAllNodes(hasText(LoadingPhrases.PLANNING)).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        assertEquals(
            "one phrase for the whole wait",
            setOf(LoadingPhrases.PLANNING),
            nodes.flatMap { it.config[SemanticsProperties.Text] }.map { it.text }.toSet(),
        )
    }
}

private class LoaderSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
