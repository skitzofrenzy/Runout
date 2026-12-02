package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RunoutPlan
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Path physics chip's box is 48 dp tall, but the part of it that takes presses stops short of what on the table answers a
 * touch of its own: a tap on a pocket or a drag on a ball beside the chip reaches the table, the pill still opens the
 * inspector and drags, and the whole box takes presses where nothing on the table is under it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PathChipTouchAreaComposeUiTest {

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

    private val chosenPockets = mutableListOf<PocketId>()
    private val movedBalls = mutableListOf<Pair<Int, Vec2>>()
    private var chip by mutableStateOf(PathChipPosition.Default)
    private var layout by mutableStateOf(scenario.layout)

    /** The inline Plan table of a 411 dp phone: the width the screen leaves it, with the margin round the rails. */
    private fun showInlineTable() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(INLINE_TABLE_WIDTH_DP.dp)) {
                    PoolTableCanvas(
                        layout = layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        availablePockets = table.pockets.map { it.id },
                        onSelectPocket = { pocket, _ -> chosenPockets += pocket },
                        onMoveBall = { id, to ->
                            movedBalls += id to to
                            layout = layout.copy(balls = layout.balls.map { if (it.id == id) it.copy(position = to) else it })
                        },
                        pathChipPosition = chip,
                        tableMargin = TABLE_MARGIN,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun canvas() = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)

    private fun canvasBounds(): Rect = canvas().fetchSemanticsNode().boundsInRoot

    private fun boxBounds(): Rect = composeRule.onNodeWithTag(PATH_CHIP_TAG).fetchSemanticsNode().boundsInRoot

    private fun pillBounds(): Rect =
        composeRule.onNodeWithTag(PATH_CHIP_PILL_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun touchBounds(): Rect =
        composeRule.onNodeWithTag(PATH_CHIP_TOUCH_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun geometry() = canvas().fetchSemanticsNode().planTableGeometry(table)

    /** Where [pocket]'s tap point is, in root coordinates. */
    private fun pocketTapPointInRoot(pocket: PocketId): Offset =
        canvasBounds().topLeft + geometry().toCanvasOffset(pocketTapPoint(table.pockets.first { it.id == pocket }))

    /** Puts the box at [left] and [top] in root coordinates (as near as the canvas allows). */
    private fun placeBox(left: Float, top: Float) {
        val canvas = canvasBounds()
        val box = boxBounds()
        chip = PathChipPosition(
            fractionX = (left - canvas.left) / (canvas.width - box.width),
            fractionY = (top - canvas.top) / (canvas.height - box.height),
        )
        composeRule.waitForIdle()
    }

    private fun tapAt(point: Offset) {
        canvas().performTouchInput { click(point) }
        composeRule.waitForIdle()
    }

    private fun dragFrom(point: Offset, by: Offset) {
        canvas().performTouchInput {
            down(point)
            repeat(4) { moveBy(Offset(by.x / 4f, by.y / 4f)) }
            up()
        }
        composeRule.waitForIdle()
    }

    /** Root coordinates to canvas coordinates, which is what a touch on the canvas node is given in. */
    private fun inCanvas(root: Offset): Offset = root - canvasBounds().topLeft

    @Test
    fun aTapOnAPocketUnderTheEnlargedBoxButOutsideThePillChoosesThePocket() {
        showInlineTable()
        val pocket = pocketTapPointInRoot(PocketId.HEAD_LEFT)
        // The box goes where the pocket's tap point is inside the 48 dp box, beside the pill.
        placeBox(left = pocket.x - 20f, top = pocket.y - boxBounds().height / 2f)

        val box = boxBounds()
        val pill = pillBounds()
        assertTrue(box.contains(pocket), "the pocket's tap point $pocket is inside the 48 dp box $box")
        assertTrue(!pill.contains(pocket) && pocket.x < pill.left, "and outside the pill $pill")

        tapAt(inCanvas(pocket))

        assertEquals(listOf(PocketId.HEAD_LEFT), chosenPockets, "the pocket was chosen")
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Close").fetchSemanticsNodes().size, "the inspector stayed closed")
    }

    @Test
    fun aDragThatStartsOnABallUnderTheEnlargedBoxButOutsideThePillMovesTheBallNotTheChip() {
        chip = PathChipPosition(0.4f, 0.35f)
        showInlineTable()
        val pill = pillBounds()
        val boxBefore = boxBounds()
        // An object ball goes a few pixels below the pill, inside the 48 dp box.
        val ball = layout.objectBalls().first()
        val spotInRoot = Offset(pill.center.x, pill.bottom + 8f)
        assertTrue(boxBefore.contains(spotInRoot), "the ball's spot $spotInRoot is inside the box $boxBefore")
        val spot = geometry().toTableMeters(inCanvas(spotInRoot))
        layout = layout.copy(balls = layout.balls.map { if (it.id == ball.id) it.copy(position = spot) else it })
        composeRule.waitForIdle()

        dragFrom(inCanvas(spotInRoot), Offset(60f, 30f))

        assertTrue(movedBalls.isNotEmpty() && movedBalls.all { it.first == ball.id }, "the ball moved: $movedBalls")
        assertEquals(boxBefore, boxBounds(), "the chip stayed where it was")
    }

    @Test
    fun aTapOnThePillOpensTheInspectorEvenOverAPocket() {
        showInlineTable()
        // A pocket along the bottom rail, so the box can be centred on its tap point.
        val pocket = pocketTapPointInRoot(PocketId.HEAD_RIGHT)
        placeBox(left = pocket.x - boxBounds().width / 2f, top = pocket.y - boxBounds().height / 2f)
        assertTrue(pillBounds().contains(pocket), "the pocket is under the pill")

        tapAt(inCanvas(pocket))

        composeRule.onNodeWithContentDescription("Close").assertExists()
        assertTrue(chosenPockets.isEmpty(), "the pill took the tap")
    }

    @Test
    fun theChipStillDragsFromItsPillOverABall() {
        chip = PathChipPosition(0.4f, 0.35f)
        showInlineTable()
        val ball = layout.objectBalls().first()
        val pill = pillBounds()
        val spot = geometry().toTableMeters(inCanvas(pill.center))
        layout = layout.copy(balls = layout.balls.map { if (it.id == ball.id) it.copy(position = spot) else it })
        composeRule.waitForIdle()
        val before = boxBounds()

        dragFrom(inCanvas(pill.center), Offset(0f, 150f))

        assertTrue(boxBounds().top > before.top + 60f, "the chip moved off the ball")
        assertTrue(movedBalls.isEmpty(), "the ball stayed")
    }

    @Test
    fun onTheInlineTableTheTouchAreaStopsShortOfThePocketBesideTheChip() {
        showInlineTable()
        val pocket = pocketTapPointInRoot(PocketId.HEAD_LEFT)
        placeBox(left = pocket.x - 20f, top = pocket.y - boxBounds().height / 2f)

        val touch = touchBounds()
        val pill = pillBounds()
        assertTrue(touch.contains(pill.topLeft) && touch.contains(pill.center), "the pill is a target")
        assertEquals(pill.left, touch.left, 0.5f, "nothing left of the pill takes presses: the pocket is there")
    }

    @Test
    fun theWholeBoxTakesPressesWhereNothingOnTheTableIsUnderIt() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                // A tall fullscreen-style canvas: the table sits in the middle and the top margin is empty.
                Box(modifier = Modifier.width(INLINE_TABLE_WIDTH_DP.dp).height(600.dp)) {
                    PoolTableCanvas(
                        layout = layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        fitContainer = true,
                        isFullscreen = true,
                        onToggleFullscreen = {},
                        pathChipPosition = PathChipPosition(0f, 0f),
                        tableMargin = TABLE_MARGIN,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(PATH_CHIP_TOUCH_TAG, useUnmergedTree = true).assertHeightIsAtLeast(48.dp)
        assertEquals(boxBounds(), touchBounds(), "the touch area is the whole box")

        // A tap just below the pill, in the part of the box the pill does not fill, opens the inspector.
        val pill = pillBounds()
        tapAt(inCanvas(Offset(pill.center.x, pill.bottom + 6f)))
        composeRule.onNodeWithContentDescription("Close").assertExists()
    }

    private companion object {
        /** A 411 dp phone less the Plan screen's 16 dp margin and the card's 12 dp padding on each side. */
        const val INLINE_TABLE_WIDTH_DP = 411 - 2 * 16 - 2 * 12
    }
}
