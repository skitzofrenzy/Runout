package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import kotlin.math.hypot
import kotlin.math.max

/** The state a screen reader hears for a cue ball stop the player has not moved. */
const val DEFAULT_HANDLE_STATE: String = "Planned by Runout"

/** Test tag of the cue ball stop handle (the accessibility node over the table). */
internal const val STOP_HANDLE_TAG: String = "cueBallStopHandle"

/** Test tag of the "Closest" label beside the hint ring. */
internal const val CLOSEST_STOP_TAG: String = "closestStopLabel"

/** Radius, in dp, of the handle's smallest touch target: a 48 dp circle. */
internal const val STOP_HANDLE_MIN_TARGET_RADIUS_DP: Float = 24f

/** The grip's ticks: how far they stand clear of the ring, how long and how thick they are, all in dp. */
internal const val STOP_GRIP_CLEAR_DP: Float = 2f
internal const val STOP_GRIP_LENGTH_DP: Float = 4f
internal const val STOP_GRIP_THICKNESS_DP: Float = 2f

/** How far, in dp, the touch target reaches past the ring and its ticks once the ring is larger than the minimum. */
internal const val STOP_TARGET_MARGIN_DP: Float = 8f

/** A spot dropped this close to the current stop (metres) asks for nothing. */
internal const val STOP_UNCHANGED_METERS: Double = 0.02

/**
 * The radius, in pixels, of the handle's touch target on screen at any zoom: a 48 dp circle, or the ring with its ticks
 * plus a margin when that is larger (zoomed in). [ringRadiusPx] is the stop ring's radius on screen.
 */
internal fun stopHandleTargetRadiusPx(ringRadiusPx: Float, density: Float): Float =
    max(
        STOP_HANDLE_MIN_TARGET_RADIUS_DP * density,
        ringRadiusPx + (STOP_GRIP_CLEAR_DP + STOP_GRIP_LENGTH_DP + STOP_TARGET_MARGIN_DP) * density,
    )

/** True when [touch] lies within [targetRadiusPx] of the handle's centre on screen, [handleScreen]. */
internal fun isOnStopHandle(touch: Offset, handleScreen: Offset, targetRadiusPx: Float): Boolean =
    hypot(touch.x - handleScreen.x, touch.y - handleScreen.y) <= targetRadiusPx

/**
 * [point] held to the cloth, one ball radius inside the cushion noses, so a dropped spot is one a cue ball can sit on.
 * The cloth is the rectangle `0..lengthMeters` by `0..widthMeters` ([TableSpec]).
 */
internal fun clampStopSpot(point: Vec2, table: TableSpec): Vec2 {
    val radius = table.ballRadiusMeters
    return Vec2(
        point.x.coerceIn(radius, (table.lengthMeters - radius).coerceAtLeast(radius)),
        point.y.coerceIn(radius, (table.widthMeters - radius).coerceAtLeast(radius)),
    )
}

/** True when a spot dropped at [dropped] differs enough from the handle's place [handle] to be worth a search. */
internal fun isWorthSearching(handle: Vec2, dropped: Vec2): Boolean = handle.distanceTo(dropped) >= STOP_UNCHANGED_METERS

/**
 * What the table draws around the cue ball stop besides the handle itself.
 *
 * @property spot Where the finger lifted last (the cross), or `null` when there is no result to show.
 * @property plannerStop The planner's own stop, kept as a faint ring while the stroke on screen is the player's choice.
 * @property closestStop The closest reachable stop of a spot no stroke reaches (the hint ring), or `null`.
 * @property nextBallNumber The ball the plan plays next, and [nextBallPosition] where it lies: the Pro magnifier's badge
 *   gives the distance to it.
 * @property stateDescription The handle's state for a screen reader.
 */
data class ChooseStopOverlay(
    val spot: Vec2? = null,
    val plannerStop: Vec2? = null,
    val closestStop: Vec2? = null,
    val nextBallNumber: Int? = null,
    val nextBallPosition: Vec2? = null,
    val stateDescription: String = DEFAULT_HANDLE_STATE,
)
