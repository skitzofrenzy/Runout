package com.runout.app.ui

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Edit Balls tray: a number on the table twice shows its count, and the tray never adds the second ball. */
class EditBallsTrayTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private fun ball(number: Int, x: Double, y: Double, id: Int = number) = Ball(number, Vec2(x, y), r, id = id)

    private val withTwins = TableLayout(
        table,
        listOf(ball(0, 0.6, 0.6), ball(3, 1.2, 0.4), ball(3, 1.8, 0.9, id = Ball.FIRST_DUPLICATE_ID + 3), ball(5, 2.0, 0.5)),
    )

    @Test
    fun aChipShowsTheCountOnlyWhenTheNumberIsOnTheTableTwice() {
        assertEquals("3", editBallsChipLabel(3, 0))
        assertEquals("3", editBallsChipLabel(3, 1))
        assertEquals("3 ×2", editBallsChipLabel(3, 2))
        assertEquals("10 ×2", editBallsChipLabel(10, 2))
        assertEquals("3, 2 balls on the table", editBallsChipDescription(3, 2))
    }

    @Test
    fun theTrayTakesTheSecondBallOffFirstAndNeverAddsATwin() {
        val ids = { layout: TableLayout -> layout.ballsNumbered(3).map { it.id } }
        assertEquals(listOf(3, Ball.FIRST_DUPLICATE_ID + 3), ids(withTwins))

        // Each tap on the chip takes one off, the second ball first.
        val oneLeft = SampleLayouts.toggleObjectBall(withTwins, 3)
        assertEquals(listOf(3), ids(oneLeft))
        val noneLeft = SampleLayouts.toggleObjectBall(oneLeft, 3)
        assertEquals(emptyList(), ids(noneLeft))

        // A tap on an empty chip adds one ball, with its own number as id; the next takes it off again.
        val added = SampleLayouts.toggleObjectBall(noneLeft, 3)
        assertEquals(listOf(3), ids(added))
        assertEquals(emptyList(), ids(SampleLayouts.toggleObjectBall(added, 3)))

        // No path through the tray puts a number on the table twice.
        assertEquals(oneLeft, SampleLayouts.addMissingBall(oneLeft, 3))
        assertEquals(withTwins, SampleLayouts.addMissingBall(withTwins, 3))
    }
}
