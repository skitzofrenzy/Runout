package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The photo scan when it updates the table after a shot: the screen, its steps and what it hands back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h891dp-xxhdpi")
class PhotoUpdateComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val sample = SampleCapturedPhotos.allPresets().first()

    /** The table the sample photo shows, as the expected table of an update: every ball where the photo has it. */
    private fun expectedFromSample(extra: List<Ball> = emptyList()): TableLayout = TableLayout(
        table = sample.tableSpec,
        balls = sample.groundTruthBallPositionsMeters.map { (number, at) -> Ball(number, at) } + extra,
    )

    private fun showUpdateScan(
        expected: TableLayout,
        onUpdated: (TableLayout, Set<Int>) -> Unit,
        onCorners: (ScanCorners) -> Unit = {},
        mode: PhotoScanMode = PhotoScanMode.UPDATE,
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    PhotoCaptureAndConfirmScreen(
                        ballSet = BallSetProfile.standardPool(),
                        lastPlayedGameType = GameType.NINE_BALL,
                        onConfirmScannedLayout = { _, _, _, _ -> },
                        mode = mode,
                        expectedLayout = expected,
                        onUpdatedLayout = onUpdated,
                        onScanCornersUsed = onCorners,
                        defaultTableSpec = expected.table,
                    )
                }
            }
        }
        composeRule.onNodeWithText("No table nearby? Try a built-in sample photo").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(sample.title).performScrollTo().performClick()
        // The balls are laid out away from the main thread.
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Your table (", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun updateModeSkipsTheGameStepAndReturnsTheLayoutWithEveryBallKeepingItsNumber() {
        var updated: TableLayout? = null
        showUpdateScan(expectedFromSample(), onUpdated = { layout, _ -> updated = layout })

        composeRule.onNodeWithText("Step 2 of 2 • $UPDATE_CHECK_TITLE").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Next: Confirm Game").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(MISSING_BALL_QUESTION, substring = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsDisplayed().assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performClick()
        composeRule.waitForIdle()

        val layout: TableLayout = checkNotNull(updated) { "Use this table hands the layout back" }
        assertEquals(
            "every ball of the photo has the number of the ball it sits on",
            sample.groundTruthBallPositionsMeters.keys,
            layout.balls.map { it.number }.toSet(),
        )
        for (ball in layout.balls) {
            val spot = sample.groundTruthBallPositionsMeters.getValue(ball.number)
            assertTrue("ball ${ball.number} is within 5 cm of where it was expected", ball.position.distanceTo(spot) < 0.05)
        }
    }

    @Test
    fun anExpectedBallTheSampleDoesNotShowNeedsAnAnswerBeforeTheTableCanBeUsed() {
        val absent = (1..15).first { it !in sample.groundTruthBallPositionsMeters.keys }
        val lastSpot = Vec2(0.30, 0.30)
        var updated: TableLayout? = null
        showUpdateScan(expectedFromSample(extra = listOf(Ball(absent, lastSpot))), onUpdated = { layout, _ -> updated = layout })

        composeRule.onNodeWithText("Ball #$absent: $MISSING_BALL_QUESTION").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(KEEP_MISSING_BALL_TEXT).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(POTTED_MISSING_BALL_TEXT).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(OFF_TABLE_MISSING_BALL_TEXT).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithText(KEEP_MISSING_BALL_TEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(KEEP_MISSING_BALL_TEXT).assertIsSelected()
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        val kept = checkNotNull(updated) { "the layout is handed back" }.ballByNumber(absent)
        assertNotNull("a kept ball stays on the table", kept)
        assertEquals(lastSpot, kept?.position)
    }

    @Test
    fun aBallSaidToBePottedLeavesTheTable() {
        val absent = (1..15).first { it !in sample.groundTruthBallPositionsMeters.keys }
        var updated: TableLayout? = null
        showUpdateScan(expectedFromSample(extra = listOf(Ball(absent, Vec2(0.30, 0.30)))), onUpdated = { layout, _ -> updated = layout })

        composeRule.onNodeWithText(POTTED_MISSING_BALL_TEXT).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        val layout: TableLayout = checkNotNull(updated) { "the layout is handed back" }
        assertNull(layout.ballByNumber(absent))
        assertEquals(sample.groundTruthBallPositionsMeters.keys, layout.balls.map { it.number }.toSet())
    }

    @Test
    fun aBallSaidToBeOffTheTableLeavesTheTableAndIsHandedBackAsOffTheTable() {
        val absent = (1..15).first { it !in sample.groundTruthBallPositionsMeters.keys }
        var updated: TableLayout? = null
        var offTable: Set<Int>? = null
        showUpdateScan(
            expectedFromSample(extra = listOf(Ball(absent, Vec2(0.30, 0.30)))),
            onUpdated = { layout, off ->
                updated = layout
                offTable = off
            },
        )

        composeRule.onNodeWithText(OFF_TABLE_MISSING_BALL_TEXT).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(OFF_TABLE_MISSING_BALL_TEXT).assertIsSelected()
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        val layout: TableLayout = checkNotNull(updated) { "the layout is handed back" }
        assertNull("an off-table ball leaves the table like a potted one", layout.ballByNumber(absent))
        assertEquals(setOf(absent), offTable)
    }

    @Test
    fun aPottedBallIsNotReportedAsOffTheTable() {
        val absent = (1..15).first { it !in sample.groundTruthBallPositionsMeters.keys }
        var offTable: Set<Int>? = null
        showUpdateScan(
            expectedFromSample(extra = listOf(Ball(absent, Vec2(0.30, 0.30)))),
            onUpdated = { _, off -> offTable = off },
        )

        composeRule.onNodeWithText(POTTED_MISSING_BALL_TEXT).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(emptySet<Int>(), offTable)
    }

    @Test
    fun newTableModeStillAsksForTheGameAndNeverReturnsAnUpdate() {
        var updated: TableLayout? = null
        showUpdateScan(expectedFromSample(), onUpdated = { layout, _ -> updated = layout }, mode = PhotoScanMode.NEW_TABLE)

        composeRule.onNodeWithText("Step 2 of 3", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Next: Confirm Game").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Suggested Game Type & Confirmation").assertIsDisplayed()
        assertFalse(composeRule.onAllNodesWithText(USE_THIS_TABLE_TEXT).fetchSemanticsNodes().isNotEmpty())
        assertNull(updated)
    }
}
