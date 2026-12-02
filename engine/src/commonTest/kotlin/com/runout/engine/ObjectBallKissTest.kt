package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutionErrorModel
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * An object ball whose line to the pocket meets another ball. Ball 1 is potted into the foot-right corner; ball 2 sits
 * beside its line, near ball 1 or near the pocket, with its centre a set distance from the line: a full hit (on the line),
 * a half-ball hit (one radius off), a thin hit (one millimetre inside contact), a graze inside the clearance the aiming
 * check allows (0.3 mm inside contact) and a near miss (2 mm outside contact). For each, what the planners offer, what
 * the simulation does with the stroke, and the path the table draws for ball 1 (the simulated one).
 */
class ObjectBallKissTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val rules = GameRulesState(gameType = GameType.NINE_BALL)
    private val profile = PlayerProfile()
    private val pocket = table.pockets.first { it.id == PocketId.FOOT_RIGHT }
    private val cue = Ball(0, Vec2(1.20, 0.50), r)
    private val one = Ball(1, Vec2(1.90, 0.85), r)
    private val nine = Ball(9, Vec2(0.40, 0.30), r)
    private val openAim = GhostBallAiming.computeAimGeometry(cue, one, pocket, emptyList(), table = table)

    private enum class Contact(val offsetMeters: (Double) -> Double) {
        FULL({ 0.0 }),
        HALF({ it }),
        THIN({ 2.0 * it - 0.001 }),
        GRAZE({ 2.0 * it - 0.0003 }),
        NEAR_MISS({ 2.0 * it + 0.002 }),
    }

    /** Ball 2 [along] metres down ball 1's line to the pocket, its centre [contact]'s offset to the left of the line. */
    private fun layout(contact: Contact, along: Double): TableLayout {
        val dir = openAim.objectBallDirection
        val left = Vec2(-dir.y, dir.x)
        val two = Ball(2, one.position + dir * along + left * contact.offsetMeters(r), r)
        return TableLayout(table, listOf(cue, one, two, nine))
    }

    private val nearObjectBall = 0.20
    private val nearPocket get() = openAim.objectToPocketDistanceMeters - 0.10

    private fun TableLayout.two(): Ball = balls.first { it.id == 2 }

    private fun aimOn(layout: TableLayout): AimGeometry =
        GhostBallAiming.computeAimGeometry(cue, one, pocket, layout.balls, table = table)

    private fun offeredByOneShot(layout: TableLayout) =
        OneShotPlanner.rankShots(layout, rules, playerProfile = profile).filter { it.targetBall.id == 1 && it.pocket.id == pocket.id }

    private fun firstStep(layout: TableLayout): PlannedShotStep? =
        MultiShotPlanner.planRunout(layout, rules, profile, horizonShots = 1).firstOrNull()?.steps?.firstOrNull()

    private fun PlannedShotStep?.isBallOneIntoFootRight(): Boolean = this != null && targetBall.id == 1 && pocketId == pocket.id

    /** Ball 1's simulated path has a vertex where it touches ball 2 where ball 2 stood. */
    private fun assertBendsAtBallTwo(simulation: PostShotTableSimulation, layout: TableLayout, case: String) {
        val path = assertNotNull(simulation.targetBallTrajectory, case)
        assertEquals(listOf(2), path.ballContactIds.take(1), "$case: ball 1 meets ball 2 first")
        val twoStart = layout.two().position
        val contact = path.points.drop(1).minByOrNull { abs(it.distanceTo(twoStart) - 2.0 * r) }
        assertNotNull(contact, case)
        assertTrue(abs(contact.distanceTo(twoStart) - 2.0 * r) < 0.001, "$case: a vertex at the contact, got $contact")
    }

    @Test
    fun contactsTheAimingCheckBlocksAreNotOfferedAndTheSimulationBendsBallOne() {
        // How each stroke ends in the simulation (a stun stroke at 2 m/s): ball 1 is knocked off its line every time;
        // near the pocket a full or thin contact still drops it (a kiss), which the aiming check does not offer.
        val potsAfterKiss = mapOf(
            (Contact.FULL to false) to false, (Contact.HALF to false) to false, (Contact.THIN to false) to false,
            (Contact.FULL to true) to true, (Contact.HALF to true) to false, (Contact.THIN to true) to true,
        )
        for (contact in listOf(Contact.FULL, Contact.HALF, Contact.THIN)) {
            for (nearThePocket in listOf(false, true)) {
                val case = "$contact ${if (nearThePocket) "near the pocket" else "near ball 1"}"
                val layout = layout(contact, if (nearThePocket) nearPocket else nearObjectBall)
                val aim = aimOn(layout)
                assertFalse(aim.isObjectToPocketClear, "$case: the aiming check blocks the line")
                assertTrue(offeredByOneShot(layout).isEmpty(), "$case: the one-shot planner does not offer it")
                assertFalse(firstStep(layout).isBallOneIntoFootRight(), "$case: the run-out planner does not plan it")
                val rolling = RollingRunoutPlanner.start(layout, rules, profile, horizon = 1).window?.steps?.firstOrNull()
                assertFalse(rolling.isBallOneIntoFootRight(), "$case: the rolling plan does not show it")

                val simulation = TableCollisionSimulator.simulatePostImpact(layout, one, aim, 2.0, TipOffset())
                assertBendsAtBallTwo(simulation, layout, case)
                assertTrue(ExecutionErrorModel.isKissed(simulation), case)
                assertTrue(simulation.disturbedBalls.any { it.ballId == 2 }, "$case: ball 2 moves and is drawn")
                assertEquals(
                    potsAfterKiss.getValue(contact to nearThePocket),
                    ExecutionErrorModel.pottedAsIntended(simulation, pocket),
                    "$case: pot after the kiss",
                )
            }
        }
    }

    @Test
    fun aGrazeInsideTheAimingClearanceIsAKissScoredByTheSimulation() {
        for (along in listOf(nearObjectBall, nearPocket)) {
            val case = "graze at ${(along * 100).toInt()} cm"
            val layout = layout(Contact.GRAZE, along)
            val aim = aimOn(layout)
            // The aiming check allows half a millimetre: the straight line passes, but it does touch ball 2.
            assertTrue(aim.isObjectToPocketClear, case)
            assertTrue(ExecutionErrorModel.objectPathMeetsBall(aim, pocket, one, layout.balls), case)

            // The run-out planner's stroke: kissed in its simulation, still dropping (a kiss that pots stays allowed),
            // and scored by the simulation, not the closed form.
            val step = assertNotNull(firstStep(layout), case)
            assertTrue(step.isBallOneIntoFootRight(), "$case: planned, got ${step.targetBall.number} -> ${step.pocketId}")
            val nominal = assertNotNull(step.uncertainty.postShotSimulation, case)
            assertTrue(ExecutionErrorModel.isKissed(nominal), "$case: the planned stroke kisses ball 2")
            assertTrue(step.legalAsPlanned && ExecutionErrorModel.pottedAsIntended(nominal, pocket), case)
            assertBendsAtBallTwo(nominal, layout, case)
            val stepAim = step.compensatedAim.geometricAim
            val simulated = ExecutionErrorModel.simulatedMakeProbability(
                layout, one, pocket, stepAim, step.cueSpeedMps, step.recommendedTip, profile, nominal,
            )
            assertEquals(simulated, step.uncertainty.makeProbability, 1e-12, "$case: the make chance is the simulation's")
            val closedForm = ExecutionErrorModel.makeProbability(
                table, one, r, pocket, stepAim, step.cueSpeedMps, step.recommendedTip, profile, layout.balls,
            )
            println("$case: make simulated ${"%.3f".format(simulated)}, closed form ${"%.3f".format(closedForm)}")
            assertTrue(simulated > 0.0 && simulated < 1.0, case)

            // The one-shot planner simulates the same kind of stroke and scores it the same way.
            val shot = offeredByOneShot(layout).single()
            val shotSimulation = assertNotNull(shot.postShotSimulation, "$case: the one-shot stroke carries its simulation")
            if (ExecutionErrorModel.isKissed(shotSimulation)) {
                assertTrue(ExecutionErrorModel.pottedAsIntended(shotSimulation, pocket), case)
            }
        }
    }

    @Test
    fun aNearMissIsNoKissAndKeepsTheClosedForm() {
        for (along in listOf(nearObjectBall, nearPocket)) {
            val case = "near miss at ${(along * 100).toInt()} cm"
            val layout = layout(Contact.NEAR_MISS, along)
            val aim = aimOn(layout)
            assertTrue(aim.isObjectToPocketClear, case)
            assertFalse(ExecutionErrorModel.objectPathMeetsBall(aim, pocket, one, layout.balls), case)
            val step = assertNotNull(firstStep(layout), case)
            assertTrue(step.isBallOneIntoFootRight(), case)
            val nominal = assertNotNull(step.uncertainty.postShotSimulation, case)
            assertFalse(ExecutionErrorModel.isKissed(nominal), case)
            assertTrue(nominal.disturbedBalls.none { it.ballId == 2 }, "$case: ball 2 stays where it is")
            val stepAim = step.compensatedAim.geometricAim
            val closedForm = ExecutionErrorModel.makeProbability(
                table, one, r, pocket, stepAim, step.cueSpeedMps, step.recommendedTip, profile, layout.balls,
            )
            assertEquals(closedForm, step.uncertainty.makeProbability, 1e-12, case)
            // Ball 2 still narrows the window: the same pot with ball 2 off the table is easier.
            val clear = TableLayout(table, layout.balls.filter { it.id != 2 })
            val unobstructed = ExecutionErrorModel.makeProbability(
                table, one, r, pocket, stepAim, step.cueSpeedMps, step.recommendedTip, profile, clear.balls,
            )
            assertTrue(closedForm < unobstructed, "$case: $closedForm against $unobstructed")
            assertTrue(offeredByOneShot(layout).single().postShotSimulation == null, "$case: no simulation needed")
        }
    }

    /**
     * A long pot with ball 2 grazed 0.25 mm inside contact, 12 cm from ball 1: the aiming check lets the straight line
     * through, but every stroke that gets ball 1 to ball 2 kisses it off its line and it misses the pocket. Before, the
     * one-shot planner offered it with the closed form's chance (about 0.3).
     */
    @Test
    fun aKissedObjectBallThatMissesThePocketIsNeitherOfferedNorScoredAsAPot() {
        val longCue = Ball(0, Vec2(0.70, 0.35), r)
        val longOne = Ball(1, Vec2(1.30, 0.55), r)
        val dir = GhostBallAiming.computeAimGeometry(longCue, longOne, pocket, emptyList(), table = table).objectBallDirection
        val two = Ball(2, longOne.position + dir * 0.12 + Vec2(-dir.y, dir.x) * (2.0 * r - 0.00025), r)
        val layout = TableLayout(table, listOf(longCue, longOne, two, Ball(9, Vec2(0.40, 1.00), r)))
        val aim = GhostBallAiming.computeAimGeometry(longCue, longOne, pocket, layout.balls, table = table)
        assertTrue(aim.isShotPlayable)
        assertTrue(ExecutionErrorModel.objectPathMeetsBall(aim, pocket, longOne, layout.balls))

        // The closed form alone, for a medium stroke: it treats the touching lines as misses but not the nominal one.
        val closedForm = ExecutionErrorModel.makeProbability(table, longOne, r, pocket, aim, 2.0, TipOffset(), profile, layout.balls)
        assertTrue(closedForm > 0.2, "closed form $closedForm")

        val offered = OneShotPlanner.rankShots(layout, rules, playerProfile = profile)
            .filter { it.targetBall.id == 1 && it.pocket.id == pocket.id }
        assertTrue(offered.size <= 1)
        for (shot in offered) {
            val simulation = assertNotNull(shot.postShotSimulation)
            assertFalse(
                ExecutionErrorModel.isKissed(simulation) && !ExecutionErrorModel.pottedAsIntended(simulation, pocket),
                "a stroke kissed off its line is not offered",
            )
            // What is left reaches ball 2 too softly to matter, and is scored as the near-certain miss it is.
            assertTrue(shot.makeProbability < 0.01, "make ${shot.makeProbability}")
        }
        val step = firstStep(layout)
        assertNotNull(step)
        assertNotEquals(pocket.id to 1, step.pocketId to step.targetBall.id, "the run-out planner pots ball 1 elsewhere")
    }
}
