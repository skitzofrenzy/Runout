package com.runout.engine.planner

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.rules.LegalShotRules
import com.runout.engine.rules.MissKind
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One stroke as a planner chooses it: the ball the cue ball is meant to meet, the contact geometry [aim] (the ghost-ball
 * position, the line the cue ball travels and the direction the object ball leaves in), the cue speed at the tip and the
 * [tip] offset. The aim is the one [TableCollisionSimulator.simulatePostImpact] takes, so a planned shot's
 * [SpinCompensatedAim.geometricAim][com.runout.engine.physics.SpinCompensatedAim.geometricAim] or a
 * [ShotRecommendation.aim] can be used as it is.
 */
data class Stroke(
    val targetBall: Ball,
    val aim: AimGeometry,
    val cueSpeedMps: Double,
    val tip: TipOffset,
)

/**
 * A [Stroke] as the player executes it, with the errors that were drawn: [cueLineErrorRad] is the turn of the cue line
 * (radians, positive counter-clockwise), [speedFactor] the speed played over the speed meant, and [sideTipError] and
 * [verticalTipError] the tip's offsets from the one meant, as fractions of the ball radius.
 */
data class StrokeSample(
    val stroke: Stroke,
    val cueLineErrorRad: Double,
    val speedFactor: Double,
    val sideTipError: Double,
    val verticalTipError: Double,
)

/** An object ball that dropped, and the pocket it dropped in; [ballId] is its [com.runout.engine.model.Ball.id]. */
data class PottedBall(val ballNumber: Int, val pocketId: PocketId, val ballId: Int = ballNumber)

/**
 * What an executed stroke did to the table.
 *
 * [firstContactBall] is the ball the cue ball met first (`null` when it met none, or stopped short of it), and
 * [legalFirstContact] says whether the rules allowed that ball. [potted] are the object balls that dropped, in the
 * order the simulator lists them (the first ball struck first). [cushionAfterContact] is true when, after the contact,
 * the cue ball or any other ball reached a cushion or a jaw facing ([LegalShotRules.reachesCushionAfterContact]).
 * [ballLeavesTable] is true when some ball met a cushion faster than the table's hard-shot limit
 * ([TableSpec.ballLeavesTable]); such a stroke is a foul. [resultingLayout] is the table when everything has stopped,
 * with the cue ball where it rests (a cue ball that dropped is still listed, at the last position the simulation gives
 * it); [simulation] is the whole simulation, `null` when no ball was struck.
 */
data class ExecutedOutcome(
    val firstContactBall: Int?,
    val legalFirstContact: Boolean,
    val potted: List<PottedBall>,
    val cueBallScratched: Boolean,
    val cushionAfterContact: Boolean,
    val ballLeavesTable: Boolean,
    val resultingLayout: TableLayout,
    val simulation: PostShotTableSimulation?,
) {
    /**
     * What the rules make of the stroke ([LegalShotRules.missKind]): [MissKind.LEGAL] for a legal shot, potted or not,
     * else the foul that hands the opponent ball in hand.
     */
    val missKind: MissKind
        get() = LegalShotRules.missKind(
            ballStruck = firstContactBall != null,
            firstContactLegal = legalFirstContact,
            ballPocketed = potted.isNotEmpty(),
            cushionAfterContact = cushionAfterContact,
            cueBallScratched = cueBallScratched,
            ballLeavesTable = ballLeavesTable,
        )
}

/**
 * Draws the stroke a player really plays when he means a given one, and simulates it, for the Monte-Carlo estimates of
 * [RunoutOdds].
 *
 * **What is drawn.** Four independent normal errors, in this order:
 *
 * - the cue line turns by `N(0, sigma)`, `sigma` being [ExecutionErrorModel.cueLineErrorStdRad] at the speed the
 *   stroke means: the player's spread at that speed ([PlayerProfile.cueLineSpreadAt]) and, with side spin, the
 *   misjudged share of the allowance for it. That is the same error the make probability integrates, so a long run of
 *   samples pots a ball as often as [ExecutionErrorModel.makeProbability] says it is potted;
 * - the speed is `v * N(1, s)`, `s` being [ExecutionErrorModel.speedErrorFraction], never below [MIN_SPEED_MPS];
 * - the tip's side and vertical offsets each move by `N(0, `[TIP_SPREAD_RATIO]` R)`, the spread of the landing stencil
 *   ([ExecutionErrorModel.evaluateShotUncertainty]). A tip offset changes the spin the cue ball leaves with, so it moves
 *   where the cue ball stops; the squirt it would add to the cue line is not added, because the cue-line error already
 *   is the whole error of the line (a second count would make an executed pot less likely than the make probability
 *   the planners rank with).
 *
 * Every draw comes from the [Random] passed in, so equal seeds give equal strokes.
 */
object StrokeSampler {
    /** Standard deviation of each tip offset's error, as a fraction of the ball radius (the landing stencil's step). */
    const val TIP_SPREAD_RATIO: Double = 0.05

    /** Slowest stroke the sampler plays, m/s: a speed error never reverses the stroke. */
    const val MIN_SPEED_MPS: Double = 0.05

    private const val MAX_CUT_RAD: Double = 1.45
    private const val GRAZING_CUT_RAD: Double = 89.5 * PI / 180.0
    private const val FIRST_CONTACT_TIE_METERS: Double = 1e-9

    /** [stroke] as a player of [profile] might play it on [table]; see [sampleDetailed] for the errors drawn. */
    fun sample(stroke: Stroke, profile: PlayerProfile, table: TableSpec, random: Random): Stroke =
        sampleDetailed(stroke, profile, table, random).stroke

    /** [sample], with the errors that were drawn. */
    fun sampleDetailed(stroke: Stroke, profile: PlayerProfile, table: TableSpec, random: Random): StrokeSample {
        val sigmaCue = ExecutionErrorModel.cueLineErrorStdRad(profile, stroke.aim, stroke.cueSpeedMps, stroke.tip, table)
        val lineError = sigmaCue * gaussian(random)
        val speedFactor = 1.0 + ExecutionErrorModel.speedErrorFraction(profile) * gaussian(random)
        val sideError = TIP_SPREAD_RATIO * gaussian(random)
        val verticalError = TIP_SPREAD_RATIO * gaussian(random)

        val speed = (stroke.cueSpeedMps * speedFactor).coerceAtLeast(MIN_SPEED_MPS)
        val tip = TipOffset(
            sideRatio = stroke.tip.sideRatio + sideError,
            verticalRatio = stroke.tip.verticalRatio + verticalError,
            elevationRadians = stroke.tip.elevationRadians,
        )
        return StrokeSample(
            stroke = stroke.copy(aim = turnedAim(stroke.aim, lineError), cueSpeedMps = speed, tip = tip),
            cueLineErrorRad = lineError,
            speedFactor = speed / stroke.cueSpeedMps,
            sideTipError = sideError,
            verticalTipError = verticalError,
        )
    }

    /** A standard normal draw (Box-Muller; two uniform draws). */
    internal fun gaussian(random: Random): Double {
        val u1 = 1.0 - random.nextDouble()
        val u2 = random.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    /**
     * [aim] with the cue line turned by [offsetRad]: the cue ball meets the object ball where that line first comes
     * within a contact distance of it, and the object ball leaves along the line of centres there. A line that would
     * miss is held at the grazing cut.
     */
    private fun turnedAim(aim: AimGeometry, offsetRad: Double): AimGeometry {
        if (offsetRad == 0.0) return aim
        val contact = aim.objectBallPos.distanceTo(aim.ghostBallCenter)
        val line = aim.aimDirection.rotate(offsetRad)
        val hit = ExecutionErrorModel.objectBallDirectionForCueLine(aim.cueBallPos, aim.objectBallPos, line, contact)
            ?: run {
                val toObject = aim.objectBallPos - aim.cueBallPos
                val half = asin((contact * sin(GRAZING_CUT_RAD) / toObject.length()).coerceIn(0.0, 1.0))
                val centre = aim.aimDirection.angleTo(toObject.normalized())
                val held = if (offsetRad > centre) centre + half * 0.999 else centre - half * 0.999
                ExecutionErrorModel.objectBallDirectionForCueLine(
                    aim.cueBallPos, aim.objectBallPos, aim.aimDirection.rotate(held), contact,
                )
            }
            ?: return aim
        return aimAt(aim, aim.objectBallPos, hit.second, hit.first)
    }

    /** [aim] re-pointed at the ball at [ballPosition], met with the cue ball's centre at [ghost], leaving along [objectDirection]. */
    private fun aimAt(aim: AimGeometry, ballPosition: Vec2, ghost: Vec2, objectDirection: Vec2): AimGeometry {
        val toGhost = ghost - aim.cueBallPos
        val direction = toGhost.normalized()
        return aim.copy(
            objectBallPos = ballPosition,
            ghostBallCenter = ghost,
            aimDirection = direction,
            objectBallDirection = objectDirection,
            cutAngleRadians = direction.angleTo(objectDirection).coerceIn(-MAX_CUT_RAD, MAX_CUT_RAD),
            cueToGhostDistanceMeters = toGhost.length(),
        )
    }

    /**
     * Simulates [stroke] (usually a [sample]) on [layout] under [rules].
     *
     * The cue ball travels along the stroke's cue line and meets the first ball in its way: the stroke's own target
     * unless a nearer ball lies on the turned line, and then that ball is the one struck. The whole table is then
     * simulated ([TableCollisionSimulator.simulatePostImpact]) from that contact. A stroke whose cue ball stops short of
     * every ball, or whose cue line meets none, strikes nothing ([ExecutedOutcome.firstContactBall] is `null`).
     */
    fun simulateExecuted(layout: TableLayout, rules: GameRulesState, stroke: Stroke): ExecutedOutcome {
        val cue = layout.cueBall() ?: return noContact(layout, scratched = false, simulation = null)
        val intended = layout.ballById(stroke.targetBall.id) ?: stroke.targetBall
        val line = stroke.aim.aimDirection

        val first = ballMetFirst(layout, cue, line, intended.id, stroke.aim.cueToGhostDistanceMeters)
        val struck = first?.ball ?: intended
        val aim = first?.let { aimAt(stroke.aim, it.ball.position, it.ghost, it.objectDirection) } ?: stroke.aim

        val simulation = TableCollisionSimulator.simulatePostImpact(layout, struck, aim, stroke.cueSpeedMps, stroke.tip)
        if (simulation.cueBallStoppedBeforeImpact) {
            return noContact(simulation.resultingLayout, simulation.cueBallTrajectory.hitsScratchPocket != null, simulation)
        }

        val table = layout.table
        val potted = ArrayList<PottedBall>(2)
        simulation.targetBallTrajectory?.pocketedIn?.let { potted += PottedBall(struck.number, it, struck.id) }
        for (path in simulation.disturbedBalls) path.pocketedIn?.let { potted += PottedBall(path.ballNumber, it, path.ballId) }
        return ExecutedOutcome(
            firstContactBall = struck.number,
            legalFirstContact = rules.legalTargetBalls(layout).any { it.number == struck.number },
            potted = potted,
            cueBallScratched = simulation.cueBallTrajectory.hitsScratchPocket != null,
            cushionAfterContact = LegalShotRules.reachesCushionAfterContact(simulation, table),
            ballLeavesTable = table.ballLeavesTable(simulation),
            resultingLayout = simulation.resultingLayout,
            simulation = simulation,
        )
    }

    private fun noContact(layout: TableLayout, scratched: Boolean, simulation: PostShotTableSimulation?) = ExecutedOutcome(
        firstContactBall = null,
        legalFirstContact = false,
        potted = emptyList(),
        cueBallScratched = scratched,
        cushionAfterContact = false,
        ballLeavesTable = false,
        resultingLayout = layout,
        simulation = simulation,
    )

    /** A ball the cue ball meets on its line before the one it was aimed at, with the contact geometry. */
    internal class FirstBall(val ball: Ball, val ghost: Vec2, val objectDirection: Vec2)

    /**
     * The object ball of [layout] other than the ball whose id is [intendedId] that a cue ball leaving [cue]'s position along [line]
     * meets first, if it meets one before it has travelled [distanceToIntended] (the distance to its contact with the
     * intended ball), with the cue ball's centre at that contact ([FirstBall.ghost]) and the direction the struck ball
     * leaves in; `null` when the line is clear up to the intended ball. Ties within [FIRST_CONTACT_TIE_METERS] go to the
     * intended ball.
     */
    internal fun ballMetFirst(
        layout: TableLayout,
        cue: Ball,
        line: Vec2,
        intendedId: Int,
        distanceToIntended: Double,
    ): FirstBall? {
        var first: FirstBall? = null
        var distance = distanceToIntended
        for (ball in layout.objectBalls()) {
            if (ball.id == intendedId) continue
            val (direction, ghost) = ExecutionErrorModel.objectBallDirectionForCueLine(
                cue.position, ball.position, line, cue.radiusMeters + ball.radiusMeters,
            ) ?: continue
            val t = ghost.distanceTo(cue.position)
            if (t < distance - FIRST_CONTACT_TIE_METERS) {
                distance = t
                first = FirstBall(ball, ghost, direction)
            }
        }
        return first
    }
}
