package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/**
 * The part of the Path physics chip's [outer] box (its 48 dp target) that takes presses, in the same coordinates as
 * [pill] (the visible chip, which lies inside [outer]) and [keepClear].
 *
 * The pill always takes presses. Above and below it, and beside it when the pill is narrower than the box, the target
 * grows toward the edge of [outer] only as far as it meets none of the [keepClear] rectangles: the places on the table
 * that answer a touch themselves (a pocket, a ball, a path marker, the cloth). A press there goes to the table, so a
 * target that is larger than the chip never takes a tap meant for a pocket or a drag meant for a ball.
 *
 * The result is a rectangle; a rectangle in [keepClear] that lies in a corner of it, off the four strips, is not looked at.
 */
internal fun pathChipTouchRect(pill: Rect, outer: Rect, keepClear: List<Rect>): Rect {
    var up = max(0f, pill.top - outer.top)
    var down = max(0f, outer.bottom - pill.bottom)
    var left = max(0f, pill.left - outer.left)
    var right = max(0f, outer.right - pill.right)
    for (blocked in keepClear) {
        val overColumns = blocked.left < pill.right && blocked.right > pill.left
        val overRows = blocked.top < pill.bottom && blocked.bottom > pill.top
        if (overColumns) {
            // The blocked area starts above the pill's top edge: the target stops at the blocked area's lower edge.
            if (blocked.top < pill.top && blocked.bottom > outer.top) up = min(up, max(0f, pill.top - blocked.bottom))
            if (blocked.bottom > pill.bottom && blocked.top < outer.bottom) down = min(down, max(0f, blocked.top - pill.bottom))
        }
        if (overRows) {
            if (blocked.left < pill.left && blocked.right > outer.left) left = min(left, max(0f, pill.left - blocked.right))
            if (blocked.right > pill.right && blocked.left < outer.right) right = min(right, max(0f, blocked.left - pill.right))
        }
    }
    return Rect(pill.left - left, pill.top - up, pill.right + right, pill.bottom + down)
}

/** A round place on the canvas that answers a touch of its own: where it is drawn and how far from there a press is its. */
internal data class TouchCircle(val centre: Offset, val radiusPx: Float)

/**
 * What on the canvas answers a touch of its own, as the rectangles the Path physics chip's enlarged target keeps clear of
 * (see [pathChipTouchRect]), in canvas pixels: the cloth inside the cushions (with the zoom and pan applied) and the square
 * round each of [circles] (the pockets that can be chosen, the balls that can be pressed, the path markers, the cue ball
 * stop handle), a little more than they take.
 */
internal fun tableTouchAreas(
    geometry: TableCanvasGeometry,
    canvasSize: Size,
    zoomScale: Float,
    panOffset: Offset,
    circles: List<TouchCircle>,
): List<Rect> = buildList {
    val clothTopLeft = baseToScreenCanvasOffset(Offset(geometry.playLeft, geometry.playTop), canvasSize, zoomScale, panOffset)
    val clothBottomRight = baseToScreenCanvasOffset(
        Offset(geometry.playLeft + geometry.playWidth, geometry.playTop + geometry.playHeight),
        canvasSize,
        zoomScale,
        panOffset,
    )
    add(Rect(clothTopLeft, clothBottomRight))
    for ((centre, radius) in circles) add(Rect(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius))
}
