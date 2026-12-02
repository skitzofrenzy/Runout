package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Duplicate numbers in the photo review: choosing a number another ball has keeps both (no swap), **Swap instead** does
 * it on purpose, the conflict card's **Fix** goes to the later ball, going on asks **Keep duplicate numbers?** once, a
 * second cue ball blocks, and Step 3 judges the chosen game.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h891dp-xxhdpi")
class PhotoDuplicatesComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val sample = SampleCapturedPhotos.allPresets().first()

    @Before
    fun freshSession() {
        PhotoReviewSession.reset()
        TableBoxGuideSession.hasDraggedCorner = false
    }

    @After
    fun forgetSession() {
        PhotoReviewSession.reset()
    }

    private fun openTheFirstSample() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(LocalPhotoReviewSearch provides PixelPhotoReviewSearch) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        PhotoCaptureAndConfirmScreen(
                            ballSet = BallSetProfile.standardPool(),
                            lastPlayedGameType = GameType.NINE_BALL,
                            onConfirmScannedLayout = { _, _, _, _ -> },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText("No table nearby? Try a built-in sample photo").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(sample.title).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Your table (", substring = true)).fetchSemanticsNodes().isNotEmpty() &&
                foundBalls().isNotEmpty()
        }
    }

    /** The found balls on the photo: test tag and number (`0` for the cue ball). */
    private fun foundBalls(): List<Pair<String, Int>> = composeRule.onAllNodes(
        SemanticsMatcher("a found ball") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(PHOTO_BALL_TAG_PREFIX) == true
        },
    ).fetchSemanticsNodes().map { node ->
        val tag = node.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
        val description = node.config.getOrNull(SemanticsProperties.ContentDescription)?.first().orEmpty()
        tag to (description.substringBefore(",").filter { it.isDigit() }.toIntOrNull() ?: 0)
    }

    private fun countNumbered(number: Int) = foundBalls().count { it.second == number }

    private fun selectBall(tag: String) {
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        composeRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag(PHOTO_BALL_PANEL_TAG).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun chooseInPanel(label: String) {
        composeRule.onNode(hasText(label) and hasAnyAncestor(hasTestTag(PHOTO_BALL_PANEL_TAG))).performScrollTo().performClick()
    }

    private fun conflictCardShown() = composeRule.onAllNodesWithTag(PHOTO_CONFLICT_CARD_TAG).fetchSemanticsNodes().isNotEmpty()

    /** Two object balls whose numbers are not the 8, 9 or 10 (the game balls). */
    private fun twoPlainBalls(): Pair<Pair<String, Int>, Pair<String, Int>> {
        val plain = foundBalls().filter { it.second !in setOf(0, 8, 9, 10) }.distinctBy { it.second }
        assertTrue("the sample has two plain object balls: ${foundBalls()}", plain.size >= 2)
        return plain[0] to plain[1]
    }

    /** Gives ball [a] the number of ball [b]; returns the shared number and the number [a] had. */
    private fun makeDuplicate(): Pair<Int, Int> {
        val (a, b) = twoPlainBalls()
        selectBall(a.first)
        chooseInPanel(b.second.toString())
        composeRule.waitUntil(timeoutMillis = 10_000L) { conflictCardShown() && countNumbered(b.second) == 2 }
        return b.second to a.second
    }

    @Test
    fun choosingANumberAnotherBallHasKeepsBothAndOffersSwapInstead() {
        openTheFirstSample()
        assertTrue(!conflictCardShown())
        val (shared, old) = makeDuplicate()

        assertEquals("the other ball kept its number", 2, countNumbered(shared))
        assertEquals(0, countNumbered(old))
        composeRule.onNodeWithText("2 balls are numbered $shared").performScrollTo().assertExists()
        // The panel and the open list row both offer it.
        composeRule.onAllNodesWithText(swapInsteadLabel(old)).onFirst().performScrollTo().assertExists()
    }

    @Test
    fun swapInsteadGivesTheOtherBallTheOldNumberAndUndoTakesItBack() {
        openTheFirstSample()
        val (shared, old) = makeDuplicate()

        composeRule.onAllNodesWithText(swapInsteadLabel(old)).onFirst().performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) { !conflictCardShown() }
        assertEquals(1, countNumbered(shared))
        assertEquals(1, countNumbered(old))
        assertTrue(composeRule.onAllNodesWithText(swapInsteadLabel(old)).fetchSemanticsNodes().isEmpty())

        // Undo puts back the duplicate, a second Undo the original numbers.
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) { conflictCardShown() && countNumbered(shared) == 2 }
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) { !conflictCardShown() && countNumbered(old) == 1 }
    }

    @Test
    fun fixOnTheConflictCardSelectsTheLaterBallOfThatNumber() {
        openTheFirstSample()
        val (shared, _) = makeDuplicate()
        composeRule.onNode(hasText("Done") and hasAnyAncestor(hasTestTag(PHOTO_BALL_PANEL_TAG))).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag(PHOTO_BALL_PANEL_TAG).fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNode(hasText(PhotoDuplicateWords.FIX) and hasAnyAncestor(hasTestTag(PHOTO_CONFLICT_CARD_TAG)))
            .performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodes(hasText("Ball #$shared · 2") and hasAnyAncestor(hasTestTag(PHOTO_BALL_PANEL_TAG)))
                .fetchSemanticsNodes().isNotEmpty()
        }
        // The list row of that ball is open too: its title and the grid's hint.
        assertTrue(composeRule.onAllNodesWithText("Ball #$shared · 2", substring = true).fetchSemanticsNodes().size >= 2)
        assertTrue(composeRule.onAllNodesWithText(PhotoDuplicateWords.GRID_HINT).fetchSemanticsNodes().size >= 2)
    }

    @Test
    fun goingOnWithDuplicatesAsksOnceAndFixNumbersStaysOnTheStep() {
        openTheFirstSample()
        val (shared, _) = makeDuplicate()

        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(PhotoDuplicateWords.DIALOG_TITLE).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("2 balls are numbered $shared. If your table", substring = true).assertExists()
        composeRule.onNodeWithText(PhotoDuplicateWords.FIX_NUMBERS).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(PhotoDuplicateWords.DIALOG_TITLE).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).assertExists()

        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(PhotoDuplicateWords.KEEP_AND_CONTINUE).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(PhotoDuplicateWords.KEEP_AND_CONTINUE).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Suggested Game Type & Confirmation").fetchSemanticsNodes().isNotEmpty()
        }

        // Back with nothing changed: the same duplicates were kept, so Next goes straight on.
        composeRule.onNodeWithText("Back to Corners & Balls").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(NEXT_CONFIRM_GAME_TEXT).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Suggested Game Type & Confirmation").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeRule.onAllNodesWithText(PhotoDuplicateWords.DIALOG_TITLE).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun stepThreeBlocksNineBallWithADuplicateAndPlansEightBall() {
        openTheFirstSample()
        val (shared, _) = makeDuplicate()
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(PhotoDuplicateWords.KEEP_AND_CONTINUE).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(PhotoDuplicateWords.KEEP_AND_CONTINUE).performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Suggested Game Type & Confirmation").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodesWithText("9-Ball").onFirst().performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag(PHOTO_STEP_THREE_DUPLICATE_TAG).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Two ${shared}s on the table").performScrollTo().assertExists()
        composeRule.onNodeWithText("9-Ball needs each number once", substring = true).assertExists()
        composeRule.onNodeWithText("Confirm & Start Planning").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Back to Corners & Balls").assertIsEnabled()

        // 8-Ball plans the same table: each ball counts in its own group.
        composeRule.onAllNodesWithText("8-Ball").onFirst().performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag(PHOTO_STEP_THREE_DUPLICATE_TAG).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun aSecondCueBallShowsTheBlockingLineAndDisablesNext() {
        openTheFirstSample()
        val ball = twoPlainBalls().first
        assertEquals("the sample has one cue ball", 1, countNumbered(0))
        selectBall(ball.first)
        chooseInPanel("Cue")
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag(PHOTO_DUPLICATE_BLOCK_TAG).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("⚠ ${PhotoDuplicateWords.cueBallsLine(2)}").performScrollTo().assertExists()
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).assertIsNotEnabled()
        composeRule.onNodeWithText("2 cue balls: planning needs exactly one").performScrollTo().assertExists()

        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithTag(PHOTO_DUPLICATE_BLOCK_TAG).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().assertIsEnabled()
    }
}
