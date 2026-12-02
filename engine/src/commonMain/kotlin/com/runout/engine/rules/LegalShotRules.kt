package com.runout.engine.rules

import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.profile.FoulKind

/**
 * What the rules make of a stroke that does not pot its ball as planned: a legal miss, after which the turn simply
 * passes, or one of the fouls that hand the opponent ball in hand. The same test reads any stroke, potted or not,
 * because a pocketed ball meets the cushion rule; [foul] is then the foul a pot commits (a scratch, a ball off the
 * table), or `null`.
 *
 * @property foul The foul as the player records it, `null` for [LEGAL].
 */
enum class MissKind(val foul: FoulKind?) {
    /** A legal ball was struck first, and then a ball was pocketed or some ball reached a cushion or a jaw facing. */
    LEGAL(null),

    /**
     * The cue ball met another ball before the one aimed at, and the rules do not allow that ball first. Judged only
     * where the cue line can be followed to its first ball.
     */
    WRONG_BALL_FIRST(FoulKind.WRONG_BALL_FIRST),

    /**
     * No ball was pocketed and no ball reached a cushion after the first contact; also a cue ball that stops before it
     * reaches any ball, since then nothing is struck and nothing reaches a cushion either.
     */
    NO_CUSHION(FoulKind.NO_CUSHION),

    /** The cue ball dropped into a pocket. */
    SCRATCH(FoulKind.SCRATCH),

    /** A ball met a cushion faster than the table's hard-shot limit ([TableSpec.ballLeavesTable]), so it may leave the table. */
    BALL_OFF_TABLE(FoulKind.BALL_OFF_TABLE),
    ;

    /** True for every kind but [LEGAL]: the opponent gets ball in hand. */
    val isFoul: Boolean
        get() = foul != null
}

/**
 * The legal-shot test of the rules: the first ball struck must be a legal one, and then a ball must be pocketed or some
 * ball (the cue ball included) must reach a cushion. Every function takes the [RuleSet] the answer is read under,
 * [RuleSet.WPA] by default.
 */
object LegalShotRules {
    /**
     * How close, in metres, a moving ball's centre must come to a cushion line for the ball to count as touching the
     * cushion when the simulation records no impulse there (a ball rolled to rest against it, or pushed along it).
     */
    const val CUSHION_TOLERANCE_METERS: Double = 2e-3

    /**
     * True when, after the cue ball's first contact, some ball reached a cushion in [simulation] on [table]. A jaw facing
     * or a jaw tip of a pocket is a cushion: the simulator counts a ball meeting one as a cushion contact
     * ([PostShotTableSimulation.maxCushionImpactSpeedMps] is above zero once any ball, the cue ball included, presses on
     * a cushion or a facing). A moved object ball also counts when its path comes within [CUSHION_TOLERANCE_METERS] of a
     * cushion line where the cushion is there, not cut away by a pocket's mouth: a ball that dies on a pocket's shelf
     * without touching a facing has not reached a cushion. A ball's starting point is not looked at.
     *
     * Under [RuleSet.WPA] a ball touching a cushion at the start counts only if it leaves and comes back, but a ball is
     * taken as not frozen unless that is declared, and the engine has no such declaration: every contact counts.
     */
    fun reachesCushionAfterContact(
        simulation: PostShotTableSimulation,
        table: TableSpec,
        ruleSet: RuleSet = RuleSet.WPA,
    ): Boolean = when (ruleSet) {
        RuleSet.WPA -> simulation.maxCushionImpactSpeedMps > 0.0 ||
            simulation.cueBallTrajectory.cushionContacts > 0 ||
            objectBallPathTouchesCushion(simulation, table)
    }

    private fun objectBallPathTouchesCushion(simulation: PostShotTableSimulation, table: TableSpec): Boolean {
        val paths = listOfNotNull(simulation.targetBallTrajectory) + simulation.disturbedBalls
        return paths.any { path -> path.points.drop(1).any { touchesCushion(it, table) } }
    }

    /** Whether a ball centred at [p] lies against a cushion line at a point where a cushion is ([PocketGeometry.isInMouth]). */
    private fun touchesCushion(p: Vec2, table: TableSpec): Boolean {
        val reach = table.ballRadiusMeters + CUSHION_TOLERANCE_METERS
        val length = table.lengthMeters
        val width = table.widthMeters
        fun cushionAt(contact: Vec2): Boolean = table.pockets.none { PocketGeometry.isInMouth(contact, it) }
        return (p.x <= reach && cushionAt(Vec2(0.0, p.y))) ||
            (p.x >= length - reach && cushionAt(Vec2(length, p.y))) ||
            (p.y <= reach && cushionAt(Vec2(p.x, 0.0))) ||
            (p.y >= width - reach && cushionAt(Vec2(p.x, width)))
    }

    /**
     * What [simulation] of a stroke on [table] is under the rules, read in this order (the first that applies):
     *
     * 1. the cue ball stops before it reaches the ball: [MissKind.NO_CUSHION];
     * 2. [firstContactLegal] is false (the cue ball met a ball the rules do not allow first): [MissKind.WRONG_BALL_FIRST];
     * 3. no object ball was pocketed and no ball reached a cushion ([reachesCushionAfterContact]): [MissKind.NO_CUSHION];
     * 4. the cue ball dropped: [MissKind.SCRATCH];
     * 5. a ball met a cushion over the table's hard-shot limit: [MissKind.BALL_OFF_TABLE];
     * 6. otherwise [MissKind.LEGAL].
     *
     * Under [RuleSet.WPA] each of these fouls costs the same (ball in hand), and only one is counted for a shot; the
     * order is the one the plan's messages follow.
     */
    fun missKind(
        simulation: PostShotTableSimulation,
        table: TableSpec,
        firstContactLegal: Boolean = true,
        ruleSet: RuleSet = RuleSet.WPA,
    ): MissKind {
        if (simulation.cueBallStoppedBeforeImpact) return MissKind.NO_CUSHION
        val pocketed = simulation.targetBallTrajectory?.pocketedIn != null ||
            simulation.disturbedBalls.any { it.pocketedIn != null }
        return missKind(
            ballStruck = true,
            firstContactLegal = firstContactLegal,
            ballPocketed = pocketed,
            cushionAfterContact = pocketed || reachesCushionAfterContact(simulation, table, ruleSet),
            cueBallScratched = simulation.cueBallTrajectory.hitsScratchPocket != null,
            ballLeavesTable = table.ballLeavesTable(simulation),
            ruleSet = ruleSet,
        )
    }

    /**
     * [missKind] from what is already known of a stroke: whether the cue ball struck a ball at all ([ballStruck]),
     * whether that first ball was a legal one, whether an object ball was pocketed, whether a ball reached a cushion after
     * the contact, whether the cue ball dropped and whether a ball left the table.
     */
    fun missKind(
        ballStruck: Boolean,
        firstContactLegal: Boolean,
        ballPocketed: Boolean,
        cushionAfterContact: Boolean,
        cueBallScratched: Boolean,
        ballLeavesTable: Boolean,
        ruleSet: RuleSet = RuleSet.WPA,
    ): MissKind = when (ruleSet) {
        RuleSet.WPA -> when {
            !ballStruck -> MissKind.NO_CUSHION
            !firstContactLegal -> MissKind.WRONG_BALL_FIRST
            !ballPocketed && !cushionAfterContact -> MissKind.NO_CUSHION
            cueBallScratched -> MissKind.SCRATCH
            ballLeavesTable -> MissKind.BALL_OFF_TABLE
            else -> MissKind.LEGAL
        }
    }
}
