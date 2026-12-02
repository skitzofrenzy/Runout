package com.runout.engine.rules

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import com.runout.engine.profile.FoulKind
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The rule set a foul is read under. The rules the engine follows are the WPA rules (2025 edition); the other rule sets
 * (APA, CSI) differ in places, and each function here takes the rule set as a parameter so that adding one is a new
 * case in a `when`, which the compiler then asks every rule to answer.
 */
enum class RuleSet {
    /** World Pool-Billiard Association rules. */
    WPA,
}

/** Where the player who has ball in hand may place the cue ball. */
enum class BallInHandArea {
    /** Anywhere on the table. */
    ANYWHERE,

    /** Only behind the head string (between the head cushion and the line through the head spot). */
    BEHIND_HEAD_STRING,
}

/**
 * What a recorded foul does to the table.
 *
 * @property layout The table after the foul: the balls where they stopped, with the game ball put back when
 * [gameBallRespotted] says so. After a scratch the cue ball is not on it.
 * @property rackLost True when the foul put the 8-ball down or off the table in 8-ball: the rack is lost.
 * @property gameBallRespotted True when the 9-ball (in 9-ball) or the 10-ball (in 10-ball) went down or off the table on
 * the foul and has been put back on the foot spot, or as close behind it as it fits.
 * @property gameBallNumber The number of the game's last ball.
 * @property ballInHand Where the next player may place the cue ball.
 */
data class FoulAftermath(
    val layout: TableLayout,
    val rackLost: Boolean,
    val gameBallRespotted: Boolean,
    val gameBallNumber: Int,
    val ballInHand: BallInHandArea,
)

/**
 * What the rules say happens after a foul: who gets ball in hand and where, what happens to the game ball, and when the
 * rack is lost. Every function takes the [RuleSet] the answer is read under, [RuleSet.WPA] by default.
 */
object FoulRules {
    /** The gap left between the respotted ball and a ball it is placed next to, so the two do not overlap. */
    const val RESPOT_CLEARANCE_METERS: Double = 1e-4

    /**
     * Where the next player may place the cue ball after a foul. Under WPA the player has ball in hand anywhere on the
     * table.
     */
    fun ballInHandArea(ruleSet: RuleSet = RuleSet.WPA): BallInHandArea = when (ruleSet) {
        RuleSet.WPA -> BallInHandArea.ANYWHERE
    }

    /**
     * True when the game ball is respotted after a foul that put it down or off the table in [gameType]. Under WPA the
     * 9-ball and the 10-ball are put back, so a foul never wins the game; the 8-ball is not (see [losesRack]).
     */
    fun respotsGameBall(gameType: GameType, ruleSet: RuleSet = RuleSet.WPA): Boolean = when (ruleSet) {
        RuleSet.WPA -> gameType == GameType.NINE_BALL || gameType == GameType.TEN_BALL
    }

    /**
     * True when a foul that put the game's last ball down or off the table loses the rack: in 8-ball, the 8-ball.
     */
    fun losesRack(gameType: GameType, ruleSet: RuleSet = RuleSet.WPA): Boolean = when (ruleSet) {
        RuleSet.WPA -> gameType == GameType.EIGHT_BALL
    }

    /**
     * The table after [foul] in [gameType]. [before] is the table before the shot and [afterShot] the balls where they
     * stopped. A game ball that was on [before] and is not on [afterShot] went down or off the table: it loses the rack in
     * 8-ball and is put back in 9-ball and 10-ball. After a scratch the cue ball is taken off the table, wherever the
     * balls were entered, because it went into a pocket.
     */
    fun aftermath(
        gameType: GameType,
        foul: FoulKind,
        before: TableLayout,
        afterShot: TableLayout,
        ruleSet: RuleSet = RuleSet.WPA,
    ): FoulAftermath {
        val after = if (foul == FoulKind.SCRATCH) {
            afterShot.copy(balls = afterShot.balls.filterNot { it.isCueBall })
        } else {
            afterShot
        }
        val gameBall = gameType.requiredEndBallNumber
        val gameBallGone = before.ballByNumber(gameBall) != null && after.ballByNumber(gameBall) == null
        val spot = if (gameBallGone && respotsGameBall(gameType, ruleSet)) gameBallRespot(after, ruleSet) else null
        val layout = if (spot != null) {
            // The respotted ball keeps the id it had before the shot.
            val id = before.ballByNumber(gameBall)?.id ?: gameBall
            after.copy(balls = (after.balls + Ball(gameBall, spot, after.table.ballRadiusMeters, id = id)).sortedBy { it.number })
        } else {
            after
        }
        return FoulAftermath(
            layout = layout,
            rackLost = gameBallGone && losesRack(gameType, ruleSet),
            gameBallRespotted = spot != null,
            gameBallNumber = gameBall,
            ballInHand = ballInHandArea(ruleSet),
        )
    }

    /**
     * Where a game ball goes back to on [layout] (a table that does not hold it): the foot spot, or, when another ball
     * covers it, the nearest spot behind it on the line from the foot spot to the foot cushion where the ball fits. When
     * nothing behind the spot fits, the nearest spot in front of it on that line; `null` when no spot on the line fits.
     */
    fun gameBallRespot(layout: TableLayout, ruleSet: RuleSet = RuleSet.WPA): Vec2? = when (ruleSet) {
        RuleSet.WPA -> footSpotOrBehind(layout)
    }

    private fun footSpotOrBehind(layout: TableLayout): Vec2? {
        val table = layout.table
        val radius = table.ballRadiusMeters
        val foot = table.footSpot()
        val minX = radius
        val maxX = table.lengthMeters - radius

        fun fits(x: Double): Boolean {
            if (x < minX || x > maxX) return false
            val at = Vec2(x, foot.y)
            return layout.balls.none { other -> at.distanceTo(other.position) < radius + other.radiusMeters }
        }

        // The ball sits on the line, so it can only be blocked at the spot itself or just clear of a blocking ball.
        val candidates = buildList {
            add(foot.x)
            for (other in layout.balls) {
                val contact = radius + other.radiusMeters
                val dy = abs(other.position.y - foot.y)
                if (dy >= contact) continue
                val along = sqrt(contact * contact - dy * dy) + RESPOT_CLEARANCE_METERS
                add(other.position.x + along)
                add(other.position.x - along)
            }
        }
        val behind = candidates.filter { it >= foot.x }.sorted()
        val inFront = candidates.filter { it < foot.x }.sortedDescending()
        val x = (behind + inFront).firstOrNull { fits(it) } ?: return null
        return Vec2(x, foot.y)
    }
}
