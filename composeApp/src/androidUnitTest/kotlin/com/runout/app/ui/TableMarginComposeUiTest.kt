package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.loadPathChipPosition
import com.runout.app.storage.savePathChipPosition
import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RunoutPlan
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The margin round the rails of the Plan table: the Path physics chip can sit in it and keeps its place, the table shrinks
 * by at most a tenth on a 360 dp phone, and the path inspector's X closes the inspector.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class TableMarginComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val scenario = SampleLayouts.all.first()
    private val table = scenario.layout.table
    private val plan: RunoutPlan = MultiShotPlanner.planRunout(
        layout = scenario.layout,
        rulesState = scenario.rulesState,
        playerProfile = PlayerProfile(),
        horizonShots = 2,
    ).first()

    /** A store that keeps only the chip's place, which is all the host below reads and writes. */
    private class ChipStore : SetupPreferencesStore {
        var chipText: String? = null
        override fun load(): SavedSetupPreferences? = null
        override fun save(preferences: SavedSetupPreferences) = Unit
        override fun loadAcceptedTermsVersion(): String? = null
        override fun saveAcceptedTermsVersion(version: String) = Unit
        override fun loadPathChipPositionText(): String? = chipText
        override fun savePathChipPositionText(text: String?) {
            chipText = text
        }
    }

    private var generation by mutableIntStateOf(0)

    /** The plan table on a 360 dp phone: the width the Plan screen leaves it (screen less 16 dp and 12 dp on each side). */
    private fun showPlanTable(store: ChipStore) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(PLAN_TABLE_WIDTH_DP.dp)) {
                    // A fresh canvas reads the stored place again, the way a new visit to the screen does.
                    key(generation) {
                        var position by remember { mutableStateOf(store.loadPathChipPosition() ?: PathChipPosition.Default) }
                        PoolTableCanvas(
                            layout = scenario.layout,
                            selectedShot = null,
                            activeRunoutPlan = plan,
                            focusedStepIndex = 0,
                            pathChipPosition = position,
                            onPathChipMoved = { moved ->
                                position = moved
                                store.savePathChipPosition(moved)
                            },
                            tableMargin = TABLE_MARGIN,
                        )
                    }
                }
            }
        }
    }

    private fun chipBounds(): Rect = composeRule.onNodeWithTag(PATH_CHIP_TAG).fetchSemanticsNode().boundsInRoot

    private fun canvasBounds(): Rect = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode().boundsInRoot

    private fun dragChip(total: Offset) {
        composeRule.onNodeWithTag(PATH_CHIP_TAG).performTouchInput {
            down(center)
            repeat(3) { moveBy(Offset(total.x / 3f, total.y / 3f)) }
            up()
        }
        composeRule.waitForIdle()
    }

    /** Where the rails start, in root coordinates: the outer edge of the wood. */
    private fun railOuterBounds(): Rect {
        val geometry = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode().planTableGeometry(table)
        val canvas = canvasBounds()
        return Rect(
            left = canvas.left + geometry.playLeft - geometry.railPaddingPx,
            top = canvas.top + geometry.playTop - geometry.railPaddingPx,
            right = canvas.left + geometry.playLeft + geometry.playWidth + geometry.railPaddingPx,
            bottom = canvas.top + geometry.playTop + geometry.playHeight + geometry.railPaddingPx,
        )
    }

    @Test
    fun theChipCanBeDraggedIntoTheMarginAndKeepsItsPlaceThroughTheStore() {
        val store = ChipStore()
        showPlanTable(store)

        // To the top left corner of the canvas, which is outside the rails now.
        dragChip(Offset(-8000f, -8000f))

        val canvas = canvasBounds()
        val rails = railOuterBounds()
        val chip = chipBounds()
        assertEquals(canvas.left, chip.left, 0.5f, "the chip reaches the canvas edge")
        assertEquals(canvas.top, chip.top, 0.5f)
        assertTrue(chip.left < rails.left - 1f, "the chip starts left of the rails: chip $chip, rails $rails")
        assertTrue(chip.top < rails.top - 1f, "the chip starts above the rails: chip $chip, rails $rails")
        assertEquals(PathChipPosition(0f, 0f), assertNotNull(store.loadPathChipPosition()), "the place is stored")

        // The bottom right corner too: past the rails on the other side.
        dragChip(Offset(8000f, 8000f))
        val farChip = chipBounds()
        val farRails = railOuterBounds()
        assertEquals(canvasBounds().right, farChip.right, 0.5f)
        assertEquals(canvasBounds().bottom, farChip.bottom, 0.5f)
        assertTrue(farChip.right > farRails.right + 1f, "the chip ends right of the rails: chip $farChip, rails $farRails")
        assertTrue(farChip.bottom > farRails.bottom + 1f)

        // Back to the margin, then a new visit to the screen: the chip is where it was left.
        dragChip(Offset(-8000f, -8000f))
        val left = chipBounds()
        generation += 1
        composeRule.waitForIdle()
        assertEquals(left, chipBounds(), "the stored fractions put the chip back in the margin")
        assertEquals(PathChipPosition(0f, 0f), store.loadPathChipPosition())
    }

    @Test
    fun aPlaceStoredBeforeTheMarginExistedStillShowsTheChipInsideTheCanvas() {
        val store = ChipStore().apply { savePathChipPosition(PathChipPosition(0.25f, 0.01f)) }
        showPlanTable(store)

        val canvas = canvasBounds()
        val chip = chipBounds()
        assertTrue(
            chip.left >= canvas.left - 0.5f && chip.top >= canvas.top - 0.5f &&
                chip.right <= canvas.right + 0.5f && chip.bottom <= canvas.bottom + 0.5f,
            "chip $chip is inside canvas $canvas",
        )
    }

    @Test
    fun onA360dpPhoneTheTableShrinksByAtMostTenPercent() {
        showPlanTable(ChipStore())

        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode()
        val width = canvas.size.width.toFloat()
        val density = canvas.layoutInfo.density.density
        assertEquals(PLAN_TABLE_WIDTH_DP * density, width, 1f, "the canvas takes the width it is offered")

        // What the same width gave before the margin: a canvas whose height follows the table's proportions.
        val before = computeTableCanvasGeometry(width, width / (table.lengthMeters / table.widthMeters).toFloat(), table)
        val after = canvas.planTableGeometry(table)
        val kept = after.pxPerMeter / before.pxPerMeter
        assertTrue(kept >= 0.90f - 0.002f, "the table keeps $kept of its size, at least 90 %")
        assertTrue(kept < 0.99f, "the margin is really there ($kept)")

        // And the margin is outside the rails: the wood starts inside the canvas by about the margin.
        val rails = railOuterBounds()
        val bounds = canvasBounds()
        val marginPx = tableMarginPx(width, bounds.height, TABLE_MARGIN.value * density, fitContainer = false)
        assertTrue(marginPx > 8f * density, "the margin is at least 8 dp: ${marginPx / density} dp")
        assertTrue(marginPx < TABLE_MARGIN.value * density, "a 360 dp phone cuts the 24 dp back: ${marginPx / density} dp")
        for ((name, free) in listOf(
            "left" to rails.left - bounds.left,
            "top" to rails.top - bounds.top,
            "right" to bounds.right - rails.right,
            "bottom" to bounds.bottom - rails.bottom,
        )) {
            assertTrue(free >= marginPx - 1.5f, "the $name margin is ${free / density} dp, not ${marginPx / density} dp")
        }
    }

    @Test
    fun theMarginIsTheFullTwentyFourDpWhereTheScreenHasRoomAndNeverCostsMoreThanTenPercent() {
        val requested = 24f * 3f
        assertEquals(requested, tableMarginPx(2000f, 800f, requested, fitContainer = false), 0.001f)
        assertEquals(requested, tableMarginPx(2000f, 1600f, requested, fitContainer = true), 0.001f)
        // A narrow canvas cuts it back: 5 % of the width on each side is 10 % of the table.
        assertEquals(0.05f * 912f, tableMarginPx(912f, 456f, requested, fitContainer = false), 0.001f)
        // A canvas that fills its room is held to its short side (the fullscreen table of a landscape phone).
        assertEquals(0.05f * 540f, tableMarginPx(1900f, 540f, requested, fitContainer = true), 0.001f)
        assertEquals(0f, tableMarginPx(912f, 456f, 0f, fitContainer = false), 0f)

        for ((w, h) in listOf(912f to 456f, 1900f to 540f, 700f to 500f)) {
            val fit = h < w
            val margin = tableMarginPx(w, h, requested, fitContainer = fit)
            val without = computeTableCanvasGeometry(w, h, table).pxPerMeter
            val with = computeTableCanvasGeometry(w, h, table, margin).pxPerMeter
            assertTrue(with >= without * 0.90f - 0.001f, "${w}x$h keeps ${with / without} of the table")
        }
    }

    @Test
    fun theFullscreenTableKeepsAMarginTooAndTheChipCanSitInIt() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(640.dp).height(300.dp)) {
                    PoolTableCanvas(
                        layout = scenario.layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        fitContainer = true,
                        isFullscreen = true,
                        onToggleFullscreen = {},
                        tableMargin = TABLE_MARGIN,
                    )
                }
            }
        }
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode()
        val width = canvas.size.width.toFloat()
        val height = canvas.size.height.toFloat()
        val density = canvas.layoutInfo.density.density
        val marginPx = tableMarginPx(width, height, TABLE_MARGIN.value * density, fitContainer = true)
        assertEquals(0.05f * height, marginPx, 0.01f, "the short side of the screen limits the margin")
        val before = computeTableCanvasGeometry(width, height, table)
        val after = canvas.planTableGeometry(table, fitContainer = true)
        assertTrue(after.pxPerMeter >= before.pxPerMeter * 0.90f - 0.001f, "the table keeps ${after.pxPerMeter / before.pxPerMeter}")
        assertTrue(after.playLeft - after.railPaddingPx >= marginPx - 1.5f, "the rails start inside the margin")

        dragChip(Offset(-8000f, -8000f))
        assertEquals(canvasBounds().left, chipBounds().left, 0.5f)
        assertTrue(chipBounds().left < canvasBounds().left + after.playLeft - after.railPaddingPx - 1f, "the chip is left of the rails")
    }

    @Test
    fun theCloseButtonIsAnXWithTheCloseNameAndClosesTheInspector() {
        showPlanTable(ChipStore())
        composeRule.onNodeWithTag(PATH_CHIP_TAG).performClick()
        composeRule.waitForIdle()

        val close = composeRule.onNodeWithContentDescription(CALLOUT_CLOSE_DESCRIPTION)
        close.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        assertEquals(
            0,
            composeRule.onAllNodesWithText("Close").fetchSemanticsNodes().size,
            "the word is gone: the X carries the name",
        )
        // Back and Next stay text.
        composeRule.onNodeWithText("‹ Back").assertIsDisplayed()
        composeRule.onNodeWithText("Next ›").assertIsDisplayed()

        close.performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Close").fetchSemanticsNodes().size, "the inspector is closed")
        composeRule.onNodeWithTag(PATH_CHIP_TAG).assertIsDisplayed()
    }

    private companion object {
        /** A 360 dp screen less the Plan screen's 16 dp margin and the card's 12 dp padding on each side. */
        const val PLAN_TABLE_WIDTH_DP = 360 - 2 * 16 - 2 * 12
    }
}
