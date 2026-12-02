package com.runout.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.app.planning.ChosenStopOutcome
import com.runout.app.planning.ChosenStopResult
import com.runout.app.planning.PlanCommand
import com.runout.app.planning.applyPlanCommand
import com.runout.app.planning.applyStopCommand
import com.runout.app.planning.solveChosenStop
import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The cue ball stop handle on the table canvas: its drag, tap, Back and second-finger behaviour, who wins a press near a
 * ball, when it is hidden, and what the table and the cards show for a result.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ChooseStopHandleComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val scenario = SampleLayouts.all.first()
    private val planState: RollingPlanState = RollingRunoutPlanner.start(
        layout = scenario.layout,
        rules = scenario.rulesState,
        profile = PlayerProfile(),
        horizon = 2,
    )
    private val handle: Vec2 = assertNotNull(cueStopHandleSpot(planState, false, false, false, false, false))
    private val table = scenario.layout.table

    /** What the canvas told its caller. */
    private class Calls {
        val drags = mutableListOf<Vec2>()
        val released = mutableListOf<Vec2>()
        var cancelled = 0
        val ballMoves = mutableListOf<Pair<Int, Vec2>>()
        val dragStates = mutableListOf<Boolean>()
    }

    @Composable
    private fun TestCanvas(
        calls: Calls,
        spot: Vec2? = handle,
        overlay: ChooseStopOverlay = ChooseStopOverlay(),
        layout: TableLayout = scenario.layout,
        isDraggingBall: Boolean = false,
    ) {
        Box(modifier = Modifier.width(390.dp).height(240.dp)) {
            PoolTableCanvas(
                layout = layout,
                selectedShot = null,
                activeRunoutPlan = planState.window,
                focusedStepIndex = 0,
                isDraggingBall = isDraggingBall,
                onMoveBall = { number, position -> calls.ballMoves += number to position },
                onDragStateChanged = { calls.dragStates += it },
                chooseStopHandle = spot,
                chooseStopOverlay = overlay,
                onChooseStopDrag = { calls.drags += it },
                onChooseStopReleased = { calls.released += it },
                onChooseStopCancelled = { calls.cancelled += 1 },
            )
        }
    }

    private fun setCanvas(
        calls: Calls = Calls(),
        spot: Vec2? = handle,
        overlay: ChooseStopOverlay = ChooseStopOverlay(),
        layout: TableLayout = scenario.layout,
        isDraggingBall: Boolean = false,
    ): Calls {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                TestCanvas(calls, spot, overlay, layout, isDraggingBall)
            }
        }
        composeRule.waitForIdle()
        return calls
    }

    private fun canvasSize() = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode().size

    private fun geometry() = canvasSize().let { computeTableCanvasGeometry(it.width.toFloat(), it.height.toFloat(), table) }

    private fun handleOnScreen(): Offset = geometry().toCanvasOffset(handle)

    /** Presses the handle's centre, moves the finger by [total] in three steps (past the touch slop) and lifts it. */
    private fun dragHandle(total: Offset) {
        val start = handleOnScreen()
        composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).performTouchInput {
            down(start)
            repeat(3) { moveBy(Offset(total.x / 3f, total.y / 3f)) }
            up()
        }
        composeRule.waitForIdle()
    }

    private fun assertNear(expected: Vec2, actual: Vec2, message: String) =
        assertTrue(expected.distanceTo(actual) < 1e-4, "$message: expected $expected, got $actual")

    // ---- Drag --------------------------------------------------------------------------------------------------

    @Test
    fun draggingTheHandleAsksOnceOnReleaseForTheSpotTheFingerLeft() {
        val calls = setCanvas()
        val total = Offset(60f, 40f)

        dragHandle(total)

        assertEquals(1, calls.released.size, "one request, on release")
        assertTrue(calls.drags.isNotEmpty(), "the caller hears the drag")
        assertEquals(calls.released.single(), calls.drags.last(), "the release is where the last move left the ghost")
        assertEquals(0, calls.cancelled)
        // The same mapping a ball drag uses: the press-to-finger displacement added to the ring, then screen to table metres.
        val expected = clampStopSpot(geometry().toTableMeters(handleOnScreen() + total), table)
        assertNear(expected, calls.released.single(), "the dropped point in table metres")
        assertTrue(calls.ballMoves.isEmpty(), "no ball moved")
        assertTrue(calls.dragStates.isEmpty(), "the ball-drag state was never set, so the plan never restarts")
    }

    @Test
    fun aDropOutsideTheTableIsHeldOnTheCloth() {
        val calls = setCanvas()

        dragHandle(Offset(6000f, 6000f))

        val dropped = calls.released.single()
        assertNear(Vec2(table.lengthMeters - table.ballRadiusMeters, table.widthMeters - table.ballRadiusMeters), dropped, "the far corner of the cloth")
        dragHandle(Offset(-6000f, -6000f))
        assertNear(Vec2(table.ballRadiusMeters, table.ballRadiusMeters), calls.released.last(), "the near corner of the cloth")
    }

    @Test
    fun aDropBackOnTheCurrentStopAsksForNothing() {
        val calls = setCanvas()
        val start = handleOnScreen()

        composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).performTouchInput {
            down(start)
            moveBy(Offset(80f, 0f))
            moveBy(Offset(-80f, 0f))
            up()
        }
        composeRule.waitForIdle()

        assertTrue(calls.released.isEmpty(), "within 2 cm of the stop nothing is searched")
        assertEquals(1, calls.cancelled, "the drag ended without a request")
    }

    @Test
    fun aTapOnTheHandleOpensThePathInspectorAtTheRestMarkerAndAsksForNothing() {
        val calls = setCanvas()
        val start = handleOnScreen()

        composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).performTouchInput {
            down(start)
            moveBy(Offset(2f, 2f))
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Cue ball rests").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()
        assertTrue(calls.released.isEmpty() && calls.drags.isEmpty(), "a tap is not a drag")
        assertEquals(0, calls.cancelled)
    }

    @Test
    fun aDragThatStartsOnABallMovesTheBallNotTheHandle() {
        val ball = scenario.layout.objectBalls().first()
        // The ball sits on the handle: the press is on its disc, so the ball wins.
        val covered = scenario.layout.copy(
            balls = scenario.layout.balls.map { if (it.number == ball.number) it.copy(position = handle) else it },
        )
        val calls = setCanvas(layout = covered)

        dragHandle(Offset(60f, 0f))

        assertTrue(calls.ballMoves.isNotEmpty(), "the ball was dragged")
        assertEquals(ball.number, calls.ballMoves.first().first)
        assertTrue(calls.released.isEmpty() && calls.drags.isEmpty(), "the handle did not take the drag")
    }

    @Test
    fun aDragOnTheHandleDoesNotReachAnEnclosingHorizontalDraggable() {
        val deltas = mutableListOf<Float>()
        val calls = Calls()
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
                            activeRunoutPlan = planState.window,
                            focusedStepIndex = 0,
                            chooseStopHandle = handle,
                            onChooseStopReleased = { calls.released += it },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Control: a sideways swipe on the part of the draggable the table does not cover reaches it.
        composeRule.onNodeWithTag("outer").performTouchInput {
            down(Offset(60f, 270.dp.toPx()))
            repeat(3) { moveBy(Offset(60f, 0f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue(deltas.isNotEmpty(), "the stand-in menu reacts to a swipe of its own")

        deltas.clear()
        dragHandle(Offset(240f, 0f))
        assertTrue(deltas.isEmpty(), "a swipe that started on the handle stays with the handle")
        assertEquals(1, calls.released.size)
    }

    // ---- Back and a second finger ------------------------------------------------------------------------------

    @Test
    fun backWhileDraggingCancelsTheDragAndNothingIsAsked() {
        val calls = setCanvas()
        val start = handleOnScreen()
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)

        canvas.performTouchInput {
            down(start)
            repeat(3) { moveBy(Offset(20f, 10f)) }
        }
        composeRule.waitForIdle()
        assertTrue(calls.drags.isNotEmpty(), "the drag is under way")

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, calls.cancelled, "Back cancelled the drag")

        canvas.performTouchInput {
            moveBy(Offset(20f, 10f))
            up()
        }
        composeRule.waitForIdle()

        assertTrue(calls.released.isEmpty(), "nothing is submitted when the finger lifts after Back")
        assertEquals(1, calls.cancelled, "and the cancel is reported once")
    }

    @Test
    fun aSecondFingerCancelsTheDragAndNothingIsAsked() {
        val calls = setCanvas()
        val start = handleOnScreen()

        composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).performTouchInput {
            down(start)
            repeat(3) { moveBy(Offset(20f, 10f)) }
            down(1, Offset(40f, 40f))
            moveBy(1, Offset(10f, 10f))
            up(1)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, calls.cancelled, "the second finger cancelled the drag")
        assertTrue(calls.released.isEmpty(), "nothing is submitted")
    }

    // ---- When the handle is not there --------------------------------------------------------------------------

    @Test
    fun withNoHandleOfferedThereIsNoNodeAndAPressAskForNothing() {
        val calls = setCanvas(spot = null)

        composeRule.onAllNodesWithTag(STOP_HANDLE_TAG).assertCountEquals(0)
        dragHandle(Offset(60f, 40f))

        assertTrue(calls.released.isEmpty() && calls.drags.isEmpty() && calls.cancelled == 0)
    }

    @Test
    fun theHandleIsHiddenWhileABallIsDragged() {
        val calls = setCanvas(isDraggingBall = true)

        composeRule.onAllNodesWithTag(STOP_HANDLE_TAG).assertCountEquals(0)
        dragHandle(Offset(60f, 40f))

        assertTrue(calls.released.isEmpty() && calls.drags.isEmpty())
    }

    // ---- Accessibility -----------------------------------------------------------------------------------------

    @Test
    fun theHandleNodeNamesItselfStatesWhoPlannedItAndHasA48DpTarget() {
        setCanvas()

        val node = composeRule.onNodeWithTag(STOP_HANDLE_TAG)
        node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val config = node.fetchSemanticsNode().config
        assertEquals(
            "Cue ball stop. Double-tap for details. Double-tap and hold, then drag to choose where it stops.",
            config.getOrNull(SemanticsProperties.ContentDescription)?.single(),
        )
        assertEquals("Planned by Runout", config.getOrNull(SemanticsProperties.StateDescription))
        assertEquals("Show details", config[SemanticsActions.OnClick].label)
    }

    @Test
    fun theHandleStateSaysHowCloseTheChosenStrokeLands() {
        setCanvas(overlay = ChooseStopOverlay(stateDescription = "Your spot, stops 4 cm away"))

        val config = composeRule.onNodeWithTag(STOP_HANDLE_TAG).fetchSemanticsNode().config
        assertEquals("Your spot, stops 4 cm away", config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun showDetailsOnTheHandleOpensThePathInspectorLikeATap() {
        setCanvas()

        composeRule.onNodeWithTag(STOP_HANDLE_TAG).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Cue ball rests").assertIsDisplayed()
    }

    // ---- What the table and the cards show for a result --------------------------------------------------------

    private fun unreachableResult(): ChosenStopResult {
        val done = applyStopCommand(
            planState,
            PlanCommand.ChooseStop(Vec2(12.0, 9.0)),
            emptyMap(),
            ::solveChosenStop,
            ::applyPlanCommand,
            { false },
        )
        val result = assertNotNull(done.results[1])
        assertEquals(ChosenStopOutcome.NOT_REACHED, result.outcome)
        assertNotNull(result.closest, "the search found a closest stop")
        return result
    }

    @Test
    fun aSpotNoStrokeReachesShowsTheHintRingLabelAndTheMessage() {
        val result = unreachableResult()
        val overlay = chooseStopOverlayFor(planState, result, units = UnitSystem.METRIC)
        val ui = ChosenStopUi(result, isWorking = false, displayMode = AppDisplayMode.SIMPLE, units = UnitSystem.METRIC)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column {
                    TestCanvas(Calls(), overlay = overlay)
                    // The card says the same thing as the step bar: the message, then how to use the ring.
                    YourStopBlock(ui)
                    StopBarLineRow(ui.barLine()!!)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(CLOSEST_STOP_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Closest").assertIsDisplayed()
        val message = ChosenStopWording.notReachedMessage(result, units = UnitSystem.METRIC)
        assertTrue(message.startsWith("No stroke stops there. Closest: "), message)
        composeRule.onAllNodesWithText(message).assertCountEquals(2)
        composeRule.onNodeWithText("Drag the stop to the amber ring to use it.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Details").assertCountEquals(0)
    }

    @Test
    fun theHintRingGoesWithATapOnEmptyCloth() {
        val overlay = chooseStopOverlayFor(planState, unreachableResult(), units = UnitSystem.METRIC)
        setCanvas(overlay = overlay)
        composeRule.onNodeWithTag(CLOSEST_STOP_TAG).assertIsDisplayed()

        // A tap well away from every ball, marker and pocket: the middle of the head end of the cloth.
        val geometry = geometry()
        val empty = geometry.toCanvasOffset(Vec2(table.lengthMeters * 0.12, table.widthMeters * 0.5))
        composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).performTouchInput {
            down(empty)
            up()
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag(CLOSEST_STOP_TAG).assertCountEquals(0)
    }

    @Test
    fun theSimpleCardShowsTheSentenceAndTheNextBallLine() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                YourStopBlock(ChosenStopUi(chosenStopResult(), isWorking = false, displayMode = AppDisplayMode.SIMPLE, units = UnitSystem.METRIC))
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Your stop").assertIsDisplayed()
        composeRule.onNodeWithText(
            "To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. " +
                "Lands about 4 cm away.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Next ball #4: closer, a straighter angle, an easier pot.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Ways to get there", substring = true).assertCountEquals(0)
    }

    @Test
    fun theProCardShowsTheFiguresAndTheWaysToGetThere() {
        val ways = listOf(
            stopCandidate(miss = 0.04, make = 0.88),
            stopCandidate(speed = 7.0, height = 0.0, family = CueBallSpinPreset.STUN, miss = 0.06, make = 0.91),
            stopCandidate(speed = 8.5, height = 0.40, family = CueBallSpinPreset.FOLLOW, miss = 0.03, make = 0.80),
        )
        val picked = mutableListOf<Int>()
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                YourStopBlock(
                    ChosenStopUi(
                        result = chosenStopResult(candidates = ways),
                        isWorking = false,
                        displayMode = AppDisplayMode.PRO,
                        units = UnitSystem.METRIC,
                        onPickWay = { picked += it },
                    ),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Stops 4 cm from your spot").assertIsDisplayed()
        composeRule.onNodeWithText("Speed 6.25 · 1.43 m/s · tip side 0.00 R, height −0.30 R").assertIsDisplayed()
        composeRule.onNodeWithText("Route: off the right long cushion, then the foot cushion").assertIsDisplayed()
        composeRule.onNodeWithText("Change from plan: speed −0.75 (7 → 6.25), height −0.20 R").assertIsDisplayed()
        composeRule.onNodeWithText("Next ball #4: 40 cm away, 15° cut, 94 % (plan: 85 cm, 32°, 86 %)").assertIsDisplayed()
        composeRule.onNodeWithText("Ways to get there (3)").assertIsDisplayed()
        composeRule.onNodeWithText("Draw · speed 6.25 · right long, foot").assertIsDisplayed()
        composeRule.onNodeWithText("4 cm off · make 88 %").assertIsDisplayed()
        composeRule.onNodeWithText("Stun · speed 7 · right long, foot").assertIsDisplayed()

        // The applied way is the selected one; a tap on another asks for it.
        assertTrue(composeRule.onNodeWithTag("${STOP_WAY_TAG_PREFIX}0").fetchSemanticsNode().config[SemanticsProperties.Selected])
        composeRule.onNodeWithTag("${STOP_WAY_TAG_PREFIX}1").assertHeightIsAtLeast(56.dp)
        composeRule.onNodeWithTag("${STOP_WAY_TAG_PREFIX}1").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(1), picked)
    }

    @Test
    fun withOneWayOnlyTheProCardShowsNoList() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                YourStopBlock(ChosenStopUi(chosenStopResult(), isWorking = false, displayMode = AppDisplayMode.PRO, units = UnitSystem.METRIC))
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Ways to get there", substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("Stops 4 cm from your spot").assertIsDisplayed()
    }

    @Test
    fun workingAndFailedStatesUseTheGuidesLines() {
        var ui by mutableStateOf(ChosenStopUi(result = null, isWorking = true, displayMode = AppDisplayMode.SIMPLE, units = UnitSystem.METRIC))
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column {
                    YourStopBlock(ui)
                    ui.barLine()?.let { StopBarLineRow(it) }
                }
            }
        }
        composeRule.waitForIdle()
        // The loader appears once the work has lasted past the show delay.
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Working it out…").fetchSemanticsNodes().size == 2
        }
        composeRule.onAllNodesWithText("Working it out…").assertCountEquals(2)

        ui = ChosenStopUi(
            result = chosenStopResult(candidates = emptyList(), outcome = ChosenStopOutcome.FAILED),
            isWorking = false,
            displayMode = AppDisplayMode.PRO,
            units = UnitSystem.METRIC,
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Couldn't work out a stroke for that spot. The plan is unchanged.").assertCountEquals(2)
    }

    @Test
    fun theStepBarLineOffersDetailsOnlyForAStrokeThatWasApplied() {
        var details = 0
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                StopBarLineRow(
                    ChosenStopUi(chosenStopResult(), isWorking = false, displayMode = AppDisplayMode.PRO, units = UnitSystem.METRIC, onShowDetails = { details += 1 })
                        .barLine()!!,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Stops 4 cm from your spot · 2 cushions").assertIsDisplayed()
        composeRule.onNodeWithText("Details").assertHeightIsAtLeast(48.dp).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, details)
        val live = composeRule.onNodeWithTag(STOP_BAR_LINE_TAG).fetchSemanticsNode().config
        assertEquals(
            ChosenStopWording.announcement(chosenStopResult(), simple = false, units = UnitSystem.METRIC),
            live.getOrNull(SemanticsProperties.ContentDescription)?.single(),
            "a screen reader hears the whole result",
        )
        assertNotNull(live.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun noBlockAndNoLineWhileNothingHasBeenAsked() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                val ui = ChosenStopUi(result = null, isWorking = false, displayMode = AppDisplayMode.SIMPLE, units = UnitSystem.METRIC)
                YourStopBlock(ui)
                ui.barLine()?.let { StopBarLineRow(it) }
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag(YOUR_STOP_BLOCK_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithTag(STOP_BAR_LINE_TAG).assertCountEquals(0)
    }

    @Test
    fun withImperialSetTheSimpleCardSpeaksInInches() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                YourStopBlock(ChosenStopUi(chosenStopResult(), isWorking = false, displayMode = AppDisplayMode.SIMPLE, units = UnitSystem.IMPERIAL))
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(
            "To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. " +
                "Lands about 1.6 in away.",
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText(" cm", substring = true).assertCountEquals(0)
    }

    @Test
    fun withImperialSetTheProCardShowsFeetPerSecondAndInches() {
        val ways = listOf(
            stopCandidate(miss = 0.04, make = 0.88),
            stopCandidate(speed = 7.0, height = 0.0, family = CueBallSpinPreset.STUN, miss = 0.06, make = 0.91),
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                YourStopBlock(
                    ChosenStopUi(
                        result = chosenStopResult(candidates = ways),
                        isWorking = false,
                        displayMode = AppDisplayMode.PRO,
                        units = UnitSystem.IMPERIAL,
                    ),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Stops 1.6 in from your spot").assertIsDisplayed()
        composeRule.onNodeWithText("Speed 6.25 · 4.7 ft/s · tip side 0.00 R, height −0.30 R").assertIsDisplayed()
        composeRule.onNodeWithText("Next ball #4: 16 in away, 15° cut, 94 % (plan: 33 in, 32°, 86 %)").assertIsDisplayed()
        composeRule.onNodeWithText("1.6 in off · make 88 %").assertIsDisplayed()
        composeRule.onNodeWithText("2.4 in off · make 91 %").assertIsDisplayed()
        composeRule.onAllNodesWithText(" cm", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("m/s", substring = true).assertCountEquals(0)
    }
}
