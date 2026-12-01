package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.TableLayout
import com.runout.engine.profile.FoulKind
import com.runout.engine.rules.BallInHandArea
import com.runout.engine.rules.FoulAftermath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The table after a foul was recorded: the player's run is over and the opponent has ball in hand. [aftermath] holds the
 * table (the balls where they stopped, the game ball put back when the rules say so), whether the rack is lost and where
 * the cue ball may be placed; [rules] are the rules the plan continues under.
 *
 * It describes the table the foul left, so it only holds while the table in use still is that table ([isFor]): any change
 * of the balls or the rules, by the player or by another screen, ends it.
 */
internal data class BallInHandState(
    val foul: FoulKind,
    val aftermath: FoulAftermath,
    val rules: GameRulesState,
) {
    /** The table the foul left. */
    val layout: TableLayout get() = aftermath.layout

    /** True when the table in use is still the one this foul left. */
    fun isFor(currentLayout: TableLayout, currentRules: GameRulesState): Boolean =
        currentLayout == layout && currentRules == rules
}

/**
 * The cue ball being placed with ball in hand. [layout] is the table with the cue ball where it stands now; only the cue
 * ball can be moved, it cannot overlap another ball, and [area] says where it may go. A value: every move returns a new
 * placement, and nothing outside it changes until the caller takes [layout] when the player is done.
 */
internal data class BallInHandPlacement(
    val layout: TableLayout,
    val area: BallInHandArea,
) {
    /**
     * The cue ball moved to [position]: kept on the playing surface (the whole bed, the shelf of a pocket included, but
     * not past a fall edge, where the ball would be in the pocket) and inside [area], and left where it was if it would
     * overlap a ball.
     */
    fun moveCueBall(position: Vec2): BallInHandPlacement {
        val table = layout.table
        val allowed = when (area) {
            BallInHandArea.ANYWHERE -> position
            BallInHandArea.BEHIND_HEAD_STRING -> Vec2(position.x.coerceAtMost(table.headSpot().x), position.y)
        }
        return copy(layout = SampleLayouts.moveBallSafely(layout, CUE_BALL_NUMBER, allowed))
    }

    companion object {
        private const val CUE_BALL_NUMBER = 0

        /**
         * The placement that starts on [layout]: the cue ball where it stopped, or, when it went in or off the table, on
         * the head spot or the nearest free point to it.
         */
        fun start(layout: TableLayout, area: BallInHandArea): BallInHandPlacement {
            if (layout.cueBall() != null) return BallInHandPlacement(layout, area)
            val table = layout.table
            val radius = table.ballRadiusMeters
            val spot = nearestFreeSpot(layout, table.headSpot()) ?: return BallInHandPlacement(
                SampleLayouts.addMissingBall(layout, CUE_BALL_NUMBER),
                area,
            )
            return BallInHandPlacement(layout.copy(balls = layout.balls + Ball(CUE_BALL_NUMBER, spot, radius)), area)
        }

        /** The free point nearest to [target] on [layout]'s playing surface (rings of growing radius around it), or `null` when none is free. */
        private fun nearestFreeSpot(layout: TableLayout, target: Vec2): Vec2? {
            val table = layout.table
            val radius = table.ballRadiusMeters
            fun isFree(at: Vec2): Boolean = table.playingSurface.contains(at, radius) &&
                layout.balls.none { at.distanceTo(it.position) < radius + it.radiusMeters }
            if (isFree(target)) return target
            val step = radius / 2
            for (ring in 1..MAX_RINGS) {
                val distance = ring * step
                val found = (0 until RING_POINTS)
                    .map { i ->
                        val angle = 2.0 * PI * i / RING_POINTS
                        Vec2(target.x + cos(angle) * distance, target.y + sin(angle) * distance)
                    }
                    .filter { isFree(it) }
                    .minByOrNull { it.distanceTo(target) }
                if (found != null) return found
            }
            return null
        }

        private const val MAX_RINGS = 200
        private const val RING_POINTS = 24
    }
}
