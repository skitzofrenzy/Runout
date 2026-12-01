package com.runout.engine.planner

import com.runout.engine.PlannerScenarios
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.CushionId
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.TipOffset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * [RestTargetSolver] on typed-in layouts of [PlannerScenarios]. Where an analytic result exists the solver is held to it
 * (a stun on a straight-in shot stops at the contact point; follow and draw stops grow with speed); tolerances are the
 * ones the simulation can meet, and every assertion message prints the measured values.
 */
class RestTargetSolverTest {
    private val table = PlannerScenarios.table
    private val r = table.ballRadiusMeters
    private val rules = PlannerScenarios.nineBall
    private val profile = PlannerScenarios.intermediate

    private fun stepFor(layout: TableLayout, ballNumber: Int, pocketId: PocketId, rules: GameRulesState = this.rules): PlannedShotStep {
        val plan = MultiShotPlanner.planRunout(
            layout, rules, profile, horizonShots = 1,
            customFirstShotTargetBallNumber = ballNumber, customFirstShotPocketId = pocketId,
        ).firstOrNull()
        assertNotNull(plan, "The planner has a stroke for ball $ballNumber into $pocketId")
        return plan.steps.first()
    }

    private fun f(v: Double): String = ((v * 1000.0).roundToInt() / 1000.0).toString()

    private fun describe(c: RestTargetCandidate): String =
        "${c.family} ${c.cushions.map { it.label }} u=${c.speedUnits} tip=${f(c.tip.sideRatio)}/${f(c.tip.verticalRatio)} " +
            "miss=${f(c.missMeters)} make=${f(c.makeProbability)} rest=(${f(c.achievedRest.x)}, ${f(c.achievedRest.y)})"

    private fun describe(result: RestTargetResult): String =
        "reachable=${result.reachable}, ${result.simulations} simulations: " + result.candidates.joinToString(" | ") { describe(it) }

    // -- The straight-in shot ----------------------------------------------------------------------------------------
    // Ball 1 at (2.20, 0.34) is straight in to the foot-left corner from the cue ball at (1.90, 0.64): the line of centres
    // runs along the diagonal (0.707, -0.707), and the cue ball meets the object ball with its centre 2R before it.

    private val straightIn: TableLayout = PlannerScenarios.stopShot
    private val straightInStep: PlannedShotStep by lazy { stepFor(straightIn, 1, PocketId.FOOT_LEFT) }
    private val lineOfCentres = Vec2(0.30, -0.30).normalized()
    private val contactPoint: Vec2 = Vec2(2.20, 0.34) - lineOfCentres * (2.0 * r)

    private fun solveStraightIn(target: Vec2, maxResults: Int = 3): RestTargetResult =
        RestTargetSolver.solve(straightIn, rules, profile, straightInStep, target, maxResults)

    @Test
    fun aStunOnAStraightInShotStopsAtTheContactPoint() {
        val result = solveStraightIn(contactPoint)
        val message = "target at the contact point (${f(contactPoint.x)}, ${f(contactPoint.y)}): ${describe(result)}"
        assertTrue(result.reachable, message)
        assertTrue(result.candidates.first().missMeters <= 0.02, message)
        val stun = result.candidates.firstOrNull { it.family == CueBallSpinPreset.STUN }
        assertNotNull(stun, "A stun stroke is among the ways to the contact point: $message")
        assertTrue(stun.missMeters <= 0.02, "The stun stroke stops within 2 cm of the contact point: $message")
        assertTrue(stun.cushions.isEmpty(), "A stun on a straight-in shot meets no cushion: $message")
    }

    @Test
    fun followAndDrawReachTargetsAlongTheLineOfCentres() {
        for (distance in listOf(0.15, 0.30)) {
            val ahead = contactPoint + lineOfCentres * distance
            val resultAhead = solveStraightIn(ahead)
            val messageAhead = "$distance m past the contact point: ${describe(resultAhead)}"
            assertTrue(resultAhead.reachable, messageAhead)
            val follow = resultAhead.candidates.firstOrNull { it.family == CueBallSpinPreset.FOLLOW && it.missMeters <= 0.03 }
            assertNotNull(follow, "A follow stroke runs through to the target: $messageAhead")
            assertTrue(follow.tip.verticalRatio > -0.1, "Follow is played at or above centre ball: $messageAhead")

            val behind = contactPoint - lineOfCentres * distance
            val resultBehind = solveStraightIn(behind)
            val messageBehind = "$distance m behind the contact point: ${describe(resultBehind)}"
            assertTrue(resultBehind.reachable, messageBehind)
            val draw = resultBehind.candidates.firstOrNull { it.family == CueBallSpinPreset.DRAW && it.missMeters <= 0.03 }
            assertNotNull(draw, "A draw stroke brings the cue ball back to the target: $messageBehind")
            assertTrue(draw.tip.verticalRatio < 0.0, "Draw is played below centre ball: $messageBehind")
        }
    }

    @Test
    fun theFinalHeadingSaysWhichWayTheCueBallWasTravellingWhenItStopped() {
        val ahead = solveStraightIn(contactPoint + lineOfCentres * 0.30)
        val follow = ahead.candidates.firstOrNull { it.family == CueBallSpinPreset.FOLLOW && it.missMeters <= 0.03 }
        assertNotNull(follow, "A follow stroke runs through to the target: ${describe(ahead)}")
        val forward = assertNotNull(follow.finalHeading, "The follow stroke ends moving: ${describe(follow)}")
        assertEquals(1.0, forward.length(), 1e-9)
        assertTrue(forward.dot(lineOfCentres) > 0.9, "Follow runs on along the line of centres: ${f(forward.x)}, ${f(forward.y)}")

        val behind = solveStraightIn(contactPoint - lineOfCentres * 0.30)
        val draw = behind.candidates.firstOrNull { it.family == CueBallSpinPreset.DRAW && it.missMeters <= 0.03 }
        assertNotNull(draw, "A draw stroke comes back to the target: ${describe(behind)}")
        val backward = assertNotNull(draw.finalHeading, "The draw stroke ends moving: ${describe(draw)}")
        assertTrue(backward.dot(lineOfCentres) < -0.9, "Draw comes back along the line of centres: ${f(backward.x)}, ${f(backward.y)}")
    }

    @Test
    fun theFinalHeadingIgnoresATrailingStretchShorterThanAMillimetre() {
        val path = listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(1.0, 0.5), Vec2(1.0, 0.5004))
        assertEquals(Vec2(0.0, 1.0), RestTargetSolver.finalHeading(path))
        assertEquals(null, RestTargetSolver.finalHeading(listOf(Vec2(0.2, 0.2))))
        assertEquals(null, RestTargetSolver.finalHeading(emptyList()))
    }

    /** The distance the cue ball stops from the contact point, along the line of centres, positive past it, for a stroke on the straight-in shot. */
    private fun stopAlongLineOfCentres(tip: TipOffset, speedUnits: Double): Double {
        val cue = straightIn.cueBall()!!
        val target = straightIn.ballByNumber(1)!!
        val pocket = table.pocketById(PocketId.FOOT_LEFT)
        val aim = assertNotNull(MultiShotPlanner.playableAim(straightIn, cue, target, pocket))
        val stroke = assertNotNull(
            MultiShotPlanner.nominalStroke(straightIn, cue, target, pocket, aim, speedUnits, tip, profile),
            "The stroke at $speedUnits with $tip reaches the object ball",
        )
        assertTrue(stroke.legal, "The stroke at $speedUnits with $tip pots the ball without a scratch")
        val rest = assertNotNull(stroke.simulation.resultingLayout.cueBall()).position
        return (rest - contactPoint).dot(lineOfCentres)
    }

    @Test
    fun theStopOfAFollowOrDrawStrokeGrowsWithSpeed() {
        val follow = listOf(3.0, 3.5, 4.0, 4.5, 5.0).map { it to stopAlongLineOfCentres(TipOffset(0.0, 0.35), it) }
        for (i in 1 until follow.size) {
            assertTrue(
                follow[i].second > follow[i - 1].second + 0.01,
                "Follow runs farther past the contact point at a higher speed: " + follow.joinToString { "u=${it.first}: ${f(it.second)} m" },
            )
        }
        val draw = listOf(6.5, 7.0, 7.5, 8.0).map { it to stopAlongLineOfCentres(TipOffset(0.0, -0.40), it) }
        for (i in 1 until draw.size) {
            assertTrue(
                draw[i].second < draw[i - 1].second - 0.01,
                "Draw comes back farther from the contact point at a higher speed: " + draw.joinToString { "u=${it.first}: ${f(it.second)} m" },
            )
        }
    }

    // -- Targets that cannot be reached ------------------------------------------------------------------------------

    @Test
    fun aTargetFarFromAnyStrokeIsNotReachableAndTheClosestStopIsReturned() {
        val target = Vec2(0.40, 1.00)
        val result = solveStraightIn(target)
        val message = "target (${f(target.x)}, ${f(target.y)}): ${describe(result)}"
        assertFalse(result.reachable, message)
        val best = assertNotNull(result.candidates.firstOrNull(), "The closest stop is still returned: $message")
        assertTrue(best.missMeters > RestTargetSolver.REACHABLE_MISS_METERS, message)
        assertEquals(best.achievedRest.distanceTo(target), best.missMeters, 1e-9, message)
        // The nearest stop of the straight-in shot is the farthest draw: much closer to the target than the planner's own stop.
        val plannedMiss = PlannerScenarios.landing(straightInStep).distanceTo(target)
        assertTrue(best.missMeters < plannedMiss, "The closest stop (${f(best.missMeters)} m) beats the planned one (${f(plannedMiss)} m)")
    }

    @Test
    fun aTargetInsideATightClusterOfBallsIsNotReachable() {
        // Seven touching balls, one in the middle: no cue ball rests inside, and the nearest free spot is 4R from the middle one.
        val centre = Vec2(1.00, 0.95)
        val ring = (0 until 6).map { i ->
            val angle = i * PI / 3.0
            centre + Vec2(cos(angle), sin(angle)) * (2.0 * r + 1e-4)
        }
        val cluster = (listOf(centre) + ring).mapIndexed { i, p -> Ball(number = 3 + i, position = p, radiusMeters = r) }
        val layout = TableLayout(straightIn.table, straightIn.balls + cluster)
        val step = stepFor(layout, 1, PocketId.FOOT_LEFT)
        val result = RestTargetSolver.solve(layout, rules, profile, step, centre)
        val message = "target at the middle of the cluster: ${describe(result)}"
        assertFalse(result.reachable, message)
        val best = assertNotNull(result.candidates.firstOrNull(), message)
        assertTrue(best.missMeters >= 4.0 * r - 0.005, "The nearest stop is a cue ball away from the ring, 4R = ${f(4.0 * r)} m: $message")
    }

    // -- The ranking -------------------------------------------------------------------------------------------------

    private data class Stroke(val name: String, val miss: Double, val make: Double)

    private fun order(vararg strokes: Stroke): List<String> =
        RestTargetSolver.orderByMissThenMake(strokes.toList(), { it.miss }, { it.make }).map { it.name }

    @Test
    fun amongStrokesThatReachTheSpotTheHigherMakeChanceWins() {
        assertEquals(
            listOf("firm", "soft"),
            order(Stroke("soft", 0.010, 0.60), Stroke("firm", 0.035, 0.90)),
            "Both reach the spot: the more likely pot wins",
        )
        assertEquals(
            listOf("gentle", "near"),
            order(Stroke("near", 0.005, 0.56), Stroke("gentle", 0.070, 0.86)),
            "A stroke 7 cm away with a much better make chance beats one almost on the spot",
        )
        assertEquals(
            listOf("likely", "near"),
            order(Stroke("near", 0.085, 0.40), Stroke("likely", 0.099, 0.80)),
            "Both within the reach: the more likely wins",
        )
        assertEquals(
            listOf("near", "close"),
            order(Stroke("close", 0.030, 0.801), Stroke("near", 0.005, 0.804)),
            "Strokes that show the same percent are equally likely: the nearer one wins",
        )
    }

    @Test
    fun strokesBeyondTheReachFollowThoseThatReachByMiss() {
        assertEquals(
            listOf("near", "far", "farther"),
            order(Stroke("farther", 0.140, 0.99), Stroke("near", 0.085, 0.40), Stroke("far", 0.110, 0.95)),
            "A stroke that stops beyond the reach is not promoted over one that reaches the spot, however likely it is",
        )
        assertEquals(
            listOf("a", "b", "c"),
            order(Stroke("a", 0.040, 0.50), Stroke("b", 0.050, 0.50), Stroke("c", 0.060, 0.50)),
            "Equal chances inside the reach keep the order by miss",
        )
    }

    @Test
    fun whenNothingReachesTheNearestComesFirstAndOnlyNearTiesAreRankedByMakeChance() {
        assertEquals(
            listOf("a", "b", "c"),
            order(Stroke("a", 0.20, 0.30), Stroke("b", 0.21, 0.20), Stroke("c", 0.26, 0.90)),
            "The tie window follows the nearest stop: a stroke more than 3 cm behind it stays behind however likely it is",
        )
        assertEquals(
            listOf("tied", "nearest", "far"),
            order(Stroke("nearest", 0.20, 0.30), Stroke("tied", 0.215, 0.70), Stroke("far", 0.30, 0.99)),
            "Within 3 cm of the nearest stop the more likely wins",
        )
        assertEquals(emptyList(), order())
    }

    @Test
    fun theFirstStrokeIsTheMostLikelyOneAmongThoseThatReachTheSpot() {
        for ((target, name) in listOf(contactPoint + lineOfCentres * 0.15 to "past", contactPoint - lineOfCentres * 0.15 to "behind")) {
            val result = solveStraightIn(target)
            val first = result.candidates.first()
            assertTrue(result.reachable, "$name the contact point: ${describe(result)}")
            for (other in result.candidates.drop(1)) {
                if (other.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS) {
                    assertTrue(
                        (first.makeProbability * 100.0).roundToInt() >= (other.makeProbability * 100.0).roundToInt(),
                        "$name the contact point: the first stroke is at least as likely as another that reaches the spot: ${describe(result)}",
                    )
                }
            }
        }
    }

    @Test
    fun aStrokeThatReachesTheSpotIsNeverPassedOverForOneThatMakesLessOfIt() {
        // Whatever the spot, no stroke the solver ranked behind the first reaches it with a better make chance than the first's.
        for (target in listOf(Vec2(2.00, 0.65), Vec2(1.40, 0.50), Vec2(0.60, 0.20), Vec2(2.30, 0.30))) {
            val result = RestTargetSolver.solve(cut, rules, profile, cutStep, target, maxResults = 3)
            val first = result.candidates.first()
            if (!result.reachable) continue
            for (other in result.candidates.drop(1)) {
                assertTrue(other.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS, "An alternative also reaches the spot: ${describe(result)}")
                assertTrue(
                    (first.makeProbability * 100.0).roundToInt() >= (other.makeProbability * 100.0).roundToInt(),
                    "target (${f(target.x)}, ${f(target.y)}): ${describe(result)}",
                )
            }
        }
    }

    // -- Routes ------------------------------------------------------------------------------------------------------
    // Ball 1 at (2.00, 0.90) goes into the foot-right corner from the cue ball at (1.40, 0.70), a cut of about 16 degrees.

    private val cut: TableLayout = PlannerScenarios.naturalAngle
    private val cutStep: PlannedShotStep by lazy { stepFor(cut, 1, PocketId.FOOT_RIGHT) }

    @Test
    fun aPathThatLeavesTheObjectBallTowardTheFootCushionIsFoundAndNamesIt() {
        val target = Vec2(0.60, 0.20)
        val result = RestTargetSolver.solve(cut, rules, profile, cutStep, target)
        val message = "target (${f(target.x)}, ${f(target.y)}), across the table after the foot cushion: ${describe(result)}"
        assertTrue(result.reachable, message)
        val best = result.candidates.first()
        assertEquals(listOf(CushionId.FOOT), best.cushions, "The best route is one rebound, off the foot cushion: $message")
        assertTrue(best.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS, message)
        assertEquals(CueBallSpinPreset.FOLLOW, best.family, message)
    }

    @Test
    fun aDirectDrawAndAOneRailFollowToTheSameSpotAreBothReturned() {
        val target = Vec2(2.00, 0.65)
        val result = RestTargetSolver.solve(cut, rules, profile, cutStep, target)
        val message = "target (${f(target.x)}, ${f(target.y)}): ${describe(result)}"
        val direct = result.candidates.firstOrNull { it.family == CueBallSpinPreset.DRAW && it.cushions.isEmpty() }
        val oneRail = result.candidates.firstOrNull { it.family == CueBallSpinPreset.FOLLOW && it.cushions == listOf(CushionId.FOOT) }
        assertNotNull(direct, "A draw that meets no cushion is returned: $message")
        assertNotNull(oneRail, "A follow off the foot cushion is returned: $message")
        assertTrue(direct.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS, message)
        assertTrue(oneRail.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS, message)
        assertTrue(result.candidates.size <= 3, message)
    }

    @Test
    fun everyCandidateIsADifferentRouteAndHonoursTheStrokeScale() {
        for (target in listOf(Vec2(2.00, 0.65), Vec2(1.40, 0.50), Vec2(0.60, 0.20), Vec2(2.30, 0.30))) {
            val result = RestTargetSolver.solve(cut, rules, profile, cutStep, target, maxResults = 3)
            val message = "target (${f(target.x)}, ${f(target.y)}): ${describe(result)}"
            assertTrue(result.candidates.size in 1..3, message)
            val routes = result.candidates.map { it.family to it.cushions }
            assertEquals(routes.size, routes.toSet().size, "No two candidates are the same route: $message")
            for (c in result.candidates) {
                assertEquals(PlayerProfile.snapSpeedUnits(c.speedUnits), c.speedUnits, 0.0, "Speed is a quarter mark: $message")
                assertTrue(c.tip.isWithinMiscueLimit, "The tip is within the miscue limit: $message")
                assertTrue(c.makeProbability in 0.0..1.0, message)
                assertEquals(c.achievedRest.distanceTo(target), c.missMeters, 1e-9, message)
            }
            assertEquals(
                result.candidates.first().missMeters <= RestTargetSolver.REACHABLE_MISS_METERS,
                result.reachable,
                "reachable says whether the best candidate stops within 10 cm: $message",
            )
            assertEquals(1, RestTargetSolver.solve(cut, rules, profile, cutStep, target, maxResults = 1).candidates.size, message)
        }
    }

    @Test
    fun theSolverIsDeterministic() {
        val target = Vec2(1.40, 0.50)
        val first = RestTargetSolver.solve(cut, rules, profile, cutStep, target)
        val second = RestTargetSolver.solve(cut, rules, profile, cutStep, target)
        assertEquals(first, second)
    }

    // -- The rest the planner continues from -------------------------------------------------------------------------

    @Test
    fun theAchievedRestIsWherePlanningContinuesFromAfterTheSameStroke() {
        val cases = listOf(
            Triple(straightIn, straightInStep, contactPoint + lineOfCentres * 0.15),
            Triple(cut, cutStep, Vec2(0.60, 0.20)),
            Triple(cut, cutStep, Vec2(2.00, 0.65)),
        )
        for ((layout, step, target) in cases) {
            val result = RestTargetSolver.solve(layout, rules, profile, step, target)
            assertTrue(result.candidates.isNotEmpty(), "target (${f(target.x)}, ${f(target.y)}): ${describe(result)}")
            for (c in result.candidates) {
                val replanned = MultiShotPlanner.planRunout(
                    layout, rules, profile, horizonShots = 1,
                    customFirstShotTip = c.tip,
                    customFirstShotSpeedUnits = c.speedUnits,
                    customFirstShotTargetBallNumber = step.targetBall.number,
                    customFirstShotPocketId = step.pocketId,
                ).firstOrNull()
                assertNotNull(replanned, "The planner accepts the stroke ${describe(c)}")
                val continued = assertNotNull(replanned.steps.first().resultingLayout?.cueBall()).position
                assertTrue(
                    continued.distanceTo(c.achievedRest) < 1e-6,
                    "The planner continues from (${f(continued.x)}, ${f(continued.y)}) after ${describe(c)}",
                )
                assertEquals(c.makeProbability, replanned.steps.first().uncertainty.makeProbability, 1e-9, describe(c))
                val others = layout.balls.filter { !it.isCueBall && it.number != step.targetBall.number }
                for (ball in others) {
                    assertTrue(
                        ball.position.distanceTo(c.achievedRest) >= 2.0 * r - 1e-6,
                        "The rest of ${describe(c)} is clear of ball ${ball.number} (${f(ball.position.distanceTo(c.achievedRest))} m)",
                    )
                }
            }
        }
    }

    // -- Cancellation and refusals -----------------------------------------------------------------------------------

    @Test
    fun aStopRequestEndsTheSearchEarly() {
        val target = Vec2(1.40, 0.50)
        val full = RestTargetSolver.solve(cut, rules, profile, cutStep, target)
        assertTrue(full.simulations > 200, "A full search simulates many strokes (${full.simulations})")
        assertFalse(full.stopped)

        var polls = 0
        val stoppedEarly = RestTargetSolver.solve(cut, rules, profile, cutStep, target) { ++polls > 40 }
        assertTrue(stoppedEarly.stopped, "The result says it was stopped")
        assertTrue(stoppedEarly.candidates.isEmpty())
        assertFalse(stoppedEarly.reachable)
        assertTrue(stoppedEarly.simulations in 1..40, "It stopped after at most 40 simulations (${stoppedEarly.simulations}, ${full.simulations} in a full search)")

        val immediately = RestTargetSolver.solve(cut, rules, profile, cutStep, target) { true }
        assertTrue(immediately.stopped)
        assertEquals(0, immediately.simulations)
    }

    @Test
    fun aStopRequestAtAnyPointEitherStopsTheSearchOrLeavesTheResultUnchanged() {
        val target = Vec2(1.40, 0.50)
        val full = RestTargetSolver.solve(cut, rules, profile, cutStep, target)
        for (budget in listOf(1, 10, 100, 300, 500, 700, full.simulations, full.simulations + 200)) {
            var polls = 0
            val result = RestTargetSolver.solve(cut, rules, profile, cutStep, target) { ++polls > budget }
            if (result.stopped) {
                assertTrue(result.candidates.isEmpty() && !result.reachable, "A stopped search reports nothing (budget $budget)")
                assertTrue(result.simulations <= full.simulations, "budget $budget: ${result.simulations} of ${full.simulations} simulations")
            } else {
                assertEquals(full, result, "A search that was not stopped finds what a full one finds (budget $budget)")
            }
        }
    }

    @Test
    fun noStrokeIsReturnedForABallThatIsNotALegalTarget() {
        // Ball 2 is not a legal target in nine-ball while ball 1 is on the table.
        val notLegal = straightInStep.copy(targetBall = straightIn.ballByNumber(2)!!)
        val refused = RestTargetSolver.solve(straightIn, rules, profile, notLegal, contactPoint)
        assertTrue(refused.candidates.isEmpty() && !refused.reachable && !refused.stopped, describe(refused))
        assertEquals(0, refused.simulations)
    }

    @Test
    fun noStrokeIsReturnedWhenTheShotCannotBePlayed() {
        // A ball covers the line to the object ball: the cue ball cannot reach it.
        val blocker = Ball(number = 3, position = Vec2(2.05, 0.49), radiusMeters = r)
        val layout = TableLayout(straightIn.table, straightIn.balls + blocker)
        val result = RestTargetSolver.solve(layout, rules, profile, straightInStep, contactPoint)
        assertTrue(result.candidates.isEmpty() && !result.reachable, describe(result))
    }

    // -- The cushion of a contact ------------------------------------------------------------------------------------

    @Test
    fun aCushionIsNamedFromWhereTheCueBallMeetsIt() {
        val l = table.lengthMeters
        val w = table.widthMeters
        assertEquals(listOf(CushionId.HEAD), CushionId.touchedAt(Vec2(r, 0.60), table))
        assertEquals(listOf(CushionId.FOOT), CushionId.touchedAt(Vec2(l - r, 0.60), table))
        assertEquals(listOf(CushionId.LEFT), CushionId.touchedAt(Vec2(1.20, r), table))
        assertEquals(listOf(CushionId.RIGHT), CushionId.touchedAt(Vec2(1.20, w - r), table))
        assertEquals(listOf(CushionId.FOOT, CushionId.LEFT), CushionId.touchedAt(Vec2(l - r, r), table), "A corner is two cushions")
        assertEquals(listOf(CushionId.HEAD, CushionId.RIGHT), CushionId.touchedAt(Vec2(r, w - r), table))
        assertEquals(listOf(CushionId.FOOT), CushionId.touchedAt(Vec2(l - r, 0.20), table), "Nearer the foot cushion than the left one")
    }
}
