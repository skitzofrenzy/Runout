package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tap, then drag on the table canvas: a tap picks a ball for a short window and a drag that starts near it in that window
 * moves it even when the finger lands on a neighbour; a ball held in a drag sits where the finger puts it, in the inline table
 * and the fullscreen one, at any zoom, even when the room round the table changes while the ball is held.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BallSelectionComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val table = SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }.layout.table
    private val r = table.ballRadiusMeters
    private val centre = Vec2(table.lengthMeters * 0.5, table.widthMeters * 0.5)

    /** Ball 1 and ball 2 touch; ball 3 sits in the cleft behind them; the cue ball is well away. */
    private val cluster = TableLayout(
        table = table,
        balls = listOf(
            Ball(number = 0, position = Vec2(table.lengthMeters * 0.2, table.widthMeters * 0.5)),
            Ball(number = 1, position = centre),
            Ball(number = 2, position = Vec2(centre.x + 2 * r + 0.001, centre.y)),
            Ball(number = 3, position = Vec2(centre.x + r + 0.0005, centre.y + 1.8 * r)),
        ),
    )

    /** What the canvas told its caller, and the table it is given back. */
    private class Held(start: TableLayout) {
        var layout by mutableStateOf(start)
        var dragging by mutableStateOf(false)
        val tapped = mutableListOf<Int>()
        var clothTaps = 0
        var moves = 0

        fun move(id: Int, to: Vec2) {
            moves += 1
            layout = layout.copy(balls = layout.balls.map { if (it.id == id) it.copy(position = to) else it })
        }
    }

    /** The same balls with ball 1 alone, so a press on it cannot land on a neighbour. */
    private val alone = cluster.copy(
        balls = cluster.balls.filter { it.number != 3 }.map {
            if (it.number == 1) it.copy(position = Vec2(table.lengthMeters * 0.4, table.widthMeters * 0.35)) else it
        },
    )

    private lateinit var held: Held
    private var fullscreen = false

    private fun show(
        start: TableLayout = cluster,
        fullscreenTable: Boolean = false,
        marks: TableBallMarks = TableBallMarks(),
        screenReader: Boolean? = null,
        reducedMotion: Boolean? = null,
    ) {
        held = Held(start)
        fullscreen = fullscreenTable
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(
                    LocalScreenReaderOn provides screenReader,
                    LocalReducedMotion provides reducedMotion,
                ) {
                    if (fullscreenTable) {
                        // The fullscreen screen: the table takes what the bar under it leaves, and the bar is shorter while a
                        // ball is held (the plan steps aside), so the canvas grows once the drag has started.
                        Column(modifier = Modifier.width(400.dp).height(300.dp)) {
                            TableUnderTest(marks, Modifier.weight(1f).fillMaxWidth(), fit = true)
                            Box(modifier = Modifier.fillMaxWidth().height(if (held.dragging) 20.dp else 100.dp))
                        }
                    } else {
                        Box(modifier = Modifier.width(390.dp)) { TableUnderTest(marks, Modifier, fit = false) }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun TableUnderTest(marks: TableBallMarks, modifier: Modifier, fit: Boolean) {
        PoolTableCanvas(
            layout = held.layout,
            selectedShot = null,
            modifier = modifier,
            onMoveBall = { id, to -> held.move(id, to) },
            onDragStateChanged = { held.dragging = it },
            fitContainer = fit,
            isFullscreen = fit,
            tableMargin = TABLE_MARGIN,
            ballMarks = marks,
            onTapBall = { held.tapped += it },
            onTapCloth = { held.clothTaps += 1 },
        )
    }

    private fun canvas() = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)

    private var zoom = 1f

    /** Where ball [id] is drawn now: the canvas as it is now, at the zoom the test set. */
    private fun onScreen(id: Int): Offset {
        val node = canvas().fetchSemanticsNode()
        val geometry = node.planTableGeometry(table, fitContainer = fullscreen)
        val ball = assertNotNullBall(id)
        return baseToScreenCanvasOffset(
            geometry.toCanvasOffset(ball.position),
            Size(node.size.width.toFloat(), node.size.height.toFloat()),
            zoom,
            Offset.Zero,
        )
    }

    private fun assertNotNullBall(id: Int): Ball = held.layout.ballById(id) ?: error("no ball $id")

    /** [value] dp in pixels: the test device is xxhdpi. */
    private fun dp(value: Float) = value * 3f

    private fun tap(at: Offset) {
        canvas().performTouchInput { click(at) }
        composeRule.waitForIdle()
    }

    /** Presses at [from] and moves the finger by [by] in four steps, then lifts. */
    private fun drag(from: Offset, by: Offset) {
        canvas().performTouchInput {
            down(from)
            repeat(4) { moveBy(Offset(by.x / 4f, by.y / 4f)) }
            up()
        }
        composeRule.waitForIdle()
    }

    private fun assertPicked(expected: Boolean) {
        val node = composeRule.onNodeWithTag(BALL_SELECTION_TAG)
        if (expected) node.assertExists() else node.assertDoesNotExist()
    }

    private fun assertNear(expected: Offset, actual: Offset, message: String, tolerancePx: Float = 2f) {
        assertTrue(
            abs(expected.x - actual.x) <= tolerancePx && abs(expected.y - actual.y) <= tolerancePx,
            "$message: expected $expected, was $actual",
        )
    }

    @Test
    fun aTapThenADragStartedOnANeighbourMovesTheTappedBall() {
        show()
        val ball1 = onScreen(1)
        val ball2 = onScreen(2)
        tap(ball1)
        assertPicked(true)

        val by = Offset(dp(40f), dp(-30f))
        drag(from = ball2, by = by)

        assertNear(ball1 + by, onScreen(1), "the tapped ball went with the finger")
        assertNear(ball2, onScreen(2), "its neighbour stayed")
        assertPicked(false)
    }

    @Test
    fun theBallKeepsItsPlaceUnderTheFingerInsteadOfJumpingToIt() {
        show()
        val ball1 = onScreen(1)
        val ball2 = onScreen(2)
        tap(ball1)
        canvas().performTouchInput {
            down(ball2)
            moveBy(Offset(dp(30f), 0f))
        }
        composeRule.waitForIdle()
        assertNear(ball1 + Offset(dp(30f), 0f), onScreen(1), "it moved by the finger's displacement, not to the finger")
        canvas().performTouchInput { up() }
    }

    @Test
    fun afterTheWindowADragOnTheNeighbourMovesTheNeighbour() {
        show()
        val ball1 = onScreen(1)
        val ball2 = onScreen(2)
        tap(ball1)
        composeRule.mainClock.advanceTimeBy(BALL_SELECTION_WINDOW_MS + 100)
        composeRule.waitForIdle()
        assertPicked(false)

        val by = Offset(dp(0f), dp(50f))
        drag(from = ball2, by = by)

        assertNear(ball2 + by, onScreen(2), "the ball under the finger moved")
        assertNear(ball1, onScreen(1), "the ball tapped a moment ago stayed")
    }

    @Test
    fun theWindowIsOneAndAHalfSecondsFromTheTap() {
        show()
        tap(onScreen(1))
        composeRule.mainClock.advanceTimeBy(BALL_SELECTION_WINDOW_MS - 200 - 50)
        composeRule.waitForIdle()
        assertPicked(true)
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        assertPicked(false)
    }

    @Test
    fun withAScreenReaderTheWindowIsTenSecondsAndTheTapIsAnnounced() {
        show(screenReader = true)
        tap(onScreen(1))
        composeRule.mainClock.advanceTimeBy(BALL_SELECTION_WINDOW_MS + 500)
        composeRule.waitForIdle()
        assertPicked(true)
        composeRule.onNodeWithContentDescription("Ball 1 selected. Double-tap and hold, then drag to move it.").assertExists()
        composeRule.mainClock.advanceTimeBy(BALL_SELECTION_SCREEN_READER_WINDOW_MS)
        composeRule.waitForIdle()
        assertPicked(false)
    }

    @Test
    fun withAnimationsOffTheWindowStillEndsAtOnceWithoutAFade() {
        show(reducedMotion = true)
        tap(onScreen(1))
        composeRule.mainClock.advanceTimeBy(BALL_SELECTION_WINDOW_MS - 100)
        composeRule.waitForIdle()
        assertPicked(true)
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.waitForIdle()
        assertPicked(false)
    }

    @Test
    fun aTapOnBareClothLetsGoOfTheBall() {
        show()
        val ball1 = onScreen(1)
        val ball2 = onScreen(2)
        tap(ball1)
        assertPicked(true)
        tap(onScreen(0) + Offset(dp(10f), dp(45f)))
        assertPicked(false)
        assertEquals(1, held.clothTaps)

        val by = Offset(dp(40f), 0f)
        drag(from = ball2, by = by)
        assertNear(ball2 + by, onScreen(2), "the ball under the finger moved")
        assertNear(ball1, onScreen(1), "the ball tapped before the cloth stayed")
    }

    @Test
    fun aTapOnAnotherBallPicksThatBallAndStartsTheWindowAgain() {
        show()
        val ball1 = onScreen(1)
        val ball2 = onScreen(2)
        tap(ball1)
        composeRule.mainClock.advanceTimeBy(1_000)
        tap(ball2)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        assertPicked(true)
        assertEquals(listOf(1, 2), held.tapped)

        val by = Offset(dp(-40f), 0f)
        drag(from = ball1, by = by)
        assertNear(ball2 + by, onScreen(2), "the second ball is the one picked")
        assertNear(ball1, onScreen(1), "the first ball stayed")
    }

    @Test
    fun aPinchLetsGoOfTheBall() {
        show()
        tap(onScreen(1))
        assertPicked(true)
        val c = canvas().fetchSemanticsNode().size.let { Offset(it.width / 2f, it.height / 2f) }
        canvas().performTouchInput {
            pinch(c + Offset(-dp(20f), 0f), c + Offset(dp(20f), 0f), c + Offset(-dp(60f), 0f), c + Offset(dp(60f), 0f))
        }
        composeRule.waitForIdle()
        assertPicked(false)
    }

    @Test
    fun aDragStartedFarFromThePickedBallMovesTheBallUnderTheFingerAndEndsThePick() {
        show()
        val ball1 = onScreen(1)
        val cue = onScreen(0)
        tap(ball1)
        val by = Offset(0f, dp(40f))
        drag(from = cue, by = by)
        assertNear(cue + by, onScreen(0), "the cue ball under the finger moved")
        assertNear(ball1, onScreen(1), "the picked ball stayed")
        assertPicked(false)
    }

    @Test
    fun aTapOnABallPassesThroughToTheCaller() {
        show()
        tap(onScreen(2))
        assertEquals(listOf(2), held.tapped)
        assertEquals(0, held.clothTaps)
    }

    @Test
    fun aBallThatMayNotBeMovedIsNeverPicked() {
        held = Held(cluster)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(390.dp)) {
                    PoolTableCanvas(layout = held.layout, selectedShot = null, tableMargin = TABLE_MARGIN)
                }
            }
        }
        composeRule.waitForIdle()
        tap(onScreen(1))
        assertPicked(false)
    }

    private fun assertBallFollowsFinger(fromBall: Int, by: Offset, resizesWhileHeld: Boolean) {
        val ball = onScreen(fromBall)
        val grab = Offset(dp(5f), dp(4f))
        val sizeBefore = canvas().fetchSemanticsNode().size
        canvas().performTouchInput { down(ball + grab) }
        composeRule.waitForIdle()
        for (step in 1..4) {
            canvas().performTouchInput { moveBy(Offset(by.x / 4f, by.y / 4f)) }
            composeRule.waitForIdle()
        }
        if (resizesWhileHeld) {
            assertNotEquals(sizeBefore, canvas().fetchSemanticsNode().size, "the canvas grew while the ball was held")
        }
        // The finger is at the press plus the move; the ball is where it was from the finger at the press, on what is drawn now.
        assertNear(ball + by, onScreen(fromBall), "ball $fromBall sits under the finger", tolerancePx = dp(1f))
        canvas().performTouchInput { up() }
        composeRule.waitForIdle()
    }

    @Test
    fun inTheInlineTableADragOfTwoHundredDpMovesTheBallTwoHundredDp() {
        show(start = alone)
        assertBallFollowsFinger(1, Offset(dp(150f), dp(60f)), resizesWhileHeld = false)
    }

    @Test
    fun inTheFullscreenTableTheBallFollowsTheFingerWhileTheTableIsFittedAgain() {
        show(start = alone, fullscreenTable = true)
        assertBallFollowsFinger(1, Offset(dp(60f), dp(-30f)), resizesWhileHeld = true)
    }

    @Test
    fun theBallFollowsTheFingerAtTwiceTheZoomToo() {
        show(start = alone, fullscreenTable = true)
        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        composeRule.waitForIdle()
        zoom = 2f
        assertBallFollowsFinger(1, Offset(dp(40f), dp(25f)), resizesWhileHeld = true)
    }

    @Test
    fun theMagnifierNamesWhichOfTwoBallsWithOneNumberIsHeld() {
        val twins = TableLayout(
            table = table,
            balls = listOf(
                Ball(number = 3, position = Vec2(centre.x - 0.3, centre.y)),
                Ball(number = 3, position = Vec2(centre.x + 0.3, centre.y), id = Ball.FIRST_DUPLICATE_ID),
                Ball(number = 5, position = Vec2(centre.x, centre.y + 0.2)),
            ),
        )
        val marks = TableBallMarks(
            duplicates = setOf(3, Ball.FIRST_DUPLICATE_ID),
            ordinals = mapOf(3 to 1, Ball.FIRST_DUPLICATE_ID to 2),
        )
        show(start = twins, marks = marks)

        canvas().performTouchInput { down(onScreen(Ball.FIRST_DUPLICATE_ID)); moveBy(Offset(dp(30f), 0f)) }
        composeRule.waitForIdle()
        assertEquals("Moving Ball #3 · 2", badgeText())
        canvas().performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(BALL_DRAG_BADGE_TAG).assertDoesNotExist()

        canvas().performTouchInput { down(onScreen(3)); moveBy(Offset(dp(30f), 0f)) }
        composeRule.waitForIdle()
        assertEquals("Moving Ball #3 · 1", badgeText())
        canvas().performTouchInput { up() }
        composeRule.waitForIdle()

        canvas().performTouchInput { down(onScreen(5)); moveBy(Offset(dp(30f), 0f)) }
        composeRule.waitForIdle()
        assertEquals("Moving Ball #5", badgeText())
        canvas().performTouchInput { up() }
        composeRule.waitForIdle()
    }

    private fun badgeText(): String? = composeRule.onNodeWithTag(BALL_DRAG_BADGE_TAG).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
}
