package com.runout.app.ui

import android.os.Looper
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RunoutPlan
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PathChipComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * A Compose test whose composition ends while background work is still running can finish with that work
     * outside a composition never becoming idle. Keep the main looper turning for a moment so late results land.
     */
    @After
    fun letLateBackgroundWorkLand() {
        repeat(DRAIN_ROUNDS) {
            CoroutineScope(AndroidUiDispatcher.Main).launch { }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(DRAIN_PAUSE_MS)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val scenario = SampleLayouts.all.first()
    private val plan: RunoutPlan = MultiShotPlanner.planRunout(
        layout = scenario.layout,
        rulesState = scenario.rulesState,
        playerProfile = PlayerProfile(),
        horizonShots = 2,
    ).first()

    private fun chipBounds(): Rect = composeRule.onNodeWithTag(PATH_CHIP_TAG).fetchSemanticsNode().boundsInRoot

    private fun canvasBounds(): Rect = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode().boundsInRoot

    /** Presses the chip's centre and moves the finger by [total] in three steps, so the move passes the touch slop. */
    private fun dragChip(total: Offset) {
        composeRule.onNodeWithTag(PATH_CHIP_TAG).performTouchInput {
            down(center)
            repeat(3) { moveBy(Offset(total.x / 3f, total.y / 3f)) }
            up()
        }
        composeRule.waitForIdle()
    }

    private fun setCanvas(
        initial: PathChipPosition = PathChipPosition.Default,
        moves: MutableList<PathChipPosition> = mutableListOf(),
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(390.dp).height(240.dp)) {
                    PoolTableCanvas(
                        layout = scenario.layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        pathChipPosition = initial,
                        onPathChipMoved = { moves += it },
                    )
                }
            }
        }
    }

    @Test
    fun draggingTheChipMovesItAndDoesNotOpenTheInspector() {
        val moves = mutableListOf<PathChipPosition>()
        setCanvas(moves = moves)
        val before = chipBounds()

        dragChip(Offset(180f, 90f))

        val after = chipBounds()
        assertTrue(after.left > before.left + 100f, "the chip followed the finger to the right")
        assertTrue(after.top > before.top + 50f, "the chip followed the finger down")
        assertEquals(1, moves.size, "the new place is reported once, when the drag ends")
        assertNotEquals(PathChipPosition.Default, moves.single())
        assertEquals(0, composeRule.onAllNodesWithText("Close").fetchSemanticsNodes().size, "the inspector stays closed")
    }

    @Test
    fun aTapOnTheChipOpensTheInspectorAndLeavesItWhereItIs() {
        val moves = mutableListOf<PathChipPosition>()
        setCanvas(moves = moves)
        val before = chipBounds()

        composeRule.onNodeWithTag(PATH_CHIP_TAG).performTouchInput {
            down(center)
            moveBy(Offset(2f, 2f))
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Close").assertIsDisplayed()
        assertTrue(moves.isEmpty(), "a tap does not report a new place")
        composeRule.onNodeWithText("Close").performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals(before, chipBounds())
    }

    @Test
    fun theChipStaysInsideTheCanvasWhenDraggedPastAnyEdge() {
        val moves = mutableListOf<PathChipPosition>()
        setCanvas(initial = PathChipPosition(0.5f, 0.5f), moves = moves)

        for ((offset, expected) in listOf(
            Offset(4000f, 4000f) to PathChipPosition(1f, 1f),
            Offset(-8000f, -8000f) to PathChipPosition(0f, 0f),
        )) {
            dragChip(offset)
            val canvas = canvasBounds()
            val chip = chipBounds()
            assertTrue(
                chip.left >= canvas.left - 0.5f && chip.top >= canvas.top - 0.5f &&
                    chip.right <= canvas.right + 0.5f && chip.bottom <= canvas.bottom + 0.5f,
                "chip $chip is inside canvas $canvas",
            )
            assertEquals(expected, moves.last())
        }
    }

    @Test
    fun aBallTheChipCoveredCanBeDraggedOnceTheChipIsMoved() {
        val covered = scenario.layout.objectBalls().first()
        val balls = mutableListOf<Pair<Int, Vec2>>()
        var layout by mutableStateOf(scenario.layout)
        setCanvasWithLayout({ layout }, balls)

        // The ball goes under the chip, which sits in the middle of the canvas.
        val canvasSize = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode().size
        val geometry = computeTableCanvasGeometry(canvasSize.width.toFloat(), canvasSize.height.toFloat(), scenario.layout.table)
        val spot = geometry.toTableMeters(Offset(canvasSize.width / 2f, canvasSize.height / 2f))
        layout = scenario.layout.copy(
            balls = scenario.layout.balls.map { if (it.number == covered.number) it.copy(position = spot) else it },
        )
        composeRule.waitForIdle()

        // A press there belongs to the chip: it moves, and the ball stays.
        val chipBefore = chipBounds()
        dragChip(Offset(0f, 150f))
        assertTrue(chipBounds().top > chipBefore.top + 60f, "the chip moved off the ball")
        assertTrue(balls.isEmpty(), "the ball did not move while the chip had it covered")

        // The same press now reaches the ball.
        composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).performTouchInput {
            down(center)
            repeat(3) { moveBy(Offset(40f, 0f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue(balls.isNotEmpty(), "the ball can be dragged")
        assertEquals(covered.number, balls.first().first)
    }

    private fun setCanvasWithLayout(layout: () -> TableLayout, balls: MutableList<Pair<Int, Vec2>>) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(390.dp).height(240.dp)) {
                    PoolTableCanvas(
                        layout = layout(),
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        pathChipPosition = PathChipPosition(0.5f, 0.5f),
                        onMoveBall = { number, position -> balls += number to position },
                    )
                }
            }
        }
    }

    @Test
    fun theMoveToTheOtherCornerActionTogglesTheChipBetweenTwoCorners() {
        val moves = mutableListOf<PathChipPosition>()
        setCanvas(moves = moves)
        val start = chipBounds()

        fun runAction() {
            val actions = composeRule.onNodeWithTag(PATH_CHIP_TAG).fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
            actions.first { it.label == PATH_CHIP_MOVE_ACTION_LABEL }.action()
            composeRule.waitForIdle()
        }

        runAction()
        val corner = chipBounds()
        assertTrue(corner.left > start.left + 100f, "the chip is in the right corner")
        assertEquals(canvasBounds().right, corner.right, 1f)

        runAction()
        assertEquals(start, chipBounds(), "the second use brings it back")
        assertEquals(listOf(PathChipPosition.OtherCorner, PathChipPosition.Default), moves)
    }

    @Test
    fun theChipKeepsItsRoleLabelAndAtLeast48DpOfTouchTarget() {
        setCanvas()

        val node = composeRule.onNodeWithTag(PATH_CHIP_TAG)
        node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val config = node.fetchSemanticsNode().config
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
        assertEquals(PATH_CHIP_LABEL, assertNotNull(config.getOrNull(SemanticsProperties.Text)).single().text)
    }

    @Test
    fun aDragThatStartsOnTheChipDoesNotReachAnEnclosingHorizontalDraggable() {
        val deltas = mutableListOf<Float>()
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                // The draggable stands in for the side menu, which opens on a sideways swipe.
                val state = rememberDraggableState { deltas += it }
                Box(
                    modifier = Modifier
                        .width(390.dp)
                        .height(300.dp)
                        .testTag("outer")
                        .draggable(state, Orientation.Horizontal),
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                        PoolTableCanvas(
                            layout = scenario.layout,
                            selectedShot = null,
                            activeRunoutPlan = plan,
                            focusedStepIndex = 0,
                        )
                    }
                }
            }
        }

        // Control: a sideways swipe on the part of the draggable the table does not cover reaches it.
        composeRule.onNodeWithTag("outer").performTouchInput {
            down(Offset(60f, 270.dp.toPx()))
            repeat(3) { moveBy(Offset(60f, 0f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue(deltas.isNotEmpty(), "the stand-in menu reacts to a swipe of its own")

        deltas.clear()
        dragChip(Offset(240f, 0f))
        assertTrue(deltas.isEmpty(), "a swipe that started on the chip stays with the chip")
    }
}

private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
