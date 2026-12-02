package com.runout.app.ui

import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.DisplacedBallPath
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import com.runout.engine.physics.TrajectoryPath
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.ShotRecommendation

/**
 * The line the table draws for an object ball, from where it starts to where it stops or drops.
 *
 * A simulated line bends wherever the ball meets another ball or a cushion; [endsInPocket] is true when it ends in a
 * hole, and [stopsShort] when the ball stays on the table (the table rings the spot where it stops). A straight pot line,
 * drawn only when there is no simulation, ends at the aim point on the mouth with neither set, and the table carries it
 * on faintly to the hole.
 */
internal data class ObjectBallLine(
    val points: List<Vec2>,
    val endsInPocket: Boolean,
    val stopsShort: Boolean,
)

/** The path of a moving ball as it is drawn: the sampled curve when there is one, else the contact vertices. */
internal fun DisplacedBallPath.drawPoints(): List<Vec2> = sampledPoints.ifEmpty { points }

/**
 * The object ball's line for [step]: its simulated path, so a kiss on another ball bends it at the contact and a ball it
 * misses after the kiss is drawn missing; or, for a step with no simulation, the straight line to the pocket.
 */
internal fun objectBallLine(step: PlannedShotStep): ObjectBallLine {
    val simulation = step.uncertainty.postShotSimulation
    val path = simulation?.targetBallTrajectory
    val points = path?.drawPoints()?.takeIf { it.size >= 2 }
    if (path != null && points != null) {
        val dropped = path.pocketedIn != null
        return ObjectBallLine(points, endsInPocket = dropped, stopsShort = !dropped)
    }
    return ObjectBallLine(
        points = listOf(step.targetBall.position, step.pocketCenter),
        endsInPocket = false,
        stopsShort = simulation != null && !simulation.targetBallPotted,
    )
}

/**
 * The object ball's line for [shot] on [table]: the simulated path of the recommended stroke when the shot carries its
 * simulation ([ShotRecommendation.postShotSimulation]); otherwise the straight line along the aim, to the aim point on
 * the mouth when the ball gets that far at the stroke's speed and to where it stops when it does not. `null` when the cue
 * ball stops before it reaches the object ball.
 */
internal fun objectBallLine(shot: ShotRecommendation, table: TableSpec): ObjectBallLine? {
    val aim = shot.aim
    val preImpact = SpinPhysics.computePreImpactCueState(
        cueSpeedMps = shot.recommendedCueSpeedMps,
        // The preset names the state at the object ball; use the tip that produces it, else the nearest fixed tip.
        tip = shot.solvedTip(table) ?: TipOffset.fromPreset(shot.recommendedSpin),
        cueToGhostDistanceMeters = aim.cueToGhostDistanceMeters,
        table = table,
    )
    if (preImpact.state == SpinPhysics.ImpactSpinState.STOPPED_SHORT) return null

    val simulation = shot.postShotSimulation?.takeIf { !it.cueBallStoppedBeforeImpact }
    val path = simulation?.targetBallTrajectory
    val points = path?.drawPoints()?.takeIf { it.size >= 2 }
    if (path != null && points != null) {
        val dropped = path.pocketedIn != null
        return ObjectBallLine(points, endsInPocket = dropped, stopsShort = !dropped)
    }

    val ballRadius = shot.targetBall.radiusMeters
    val launchSpeed = MotionPhysics.transferredObjectBallInitialSpeedMps(
        cueImpactSpeedMps = preImpact.impactSpeedMps,
        cutAngleRad = aim.cutAngleRadians,
    )
    val rollDistance = MotionPhysics.objectBallStoppingDistanceMeters(
        initialObjectSpeedMps = launchSpeed,
        muS = table.cloth.slidingFrictionMuS,
        muR = table.cloth.rollingResistanceMuR,
    )
    // The object ball drops once its centre passes the fall edge, the same edge the engine tests.
    val dropDistance = (
        PocketEntry.distanceToFallEdge(aim.objectBallPos, aim.objectBallDirection, shot.pocket)
            ?: aim.objectToPocketDistanceMeters
        ).coerceAtLeast(0.02)
    if (rollDistance >= dropDistance) {
        return ObjectBallLine(listOf(aim.objectBallPos, aim.pocketAimPos), endsInPocket = false, stopsShort = false)
    }
    val rawStop = aim.objectBallPos + aim.objectBallDirection * rollDistance
    val stop = Vec2(
        x = rawStop.x.coerceIn(ballRadius, (table.lengthMeters - ballRadius).coerceAtLeast(ballRadius)),
        y = rawStop.y.coerceIn(ballRadius, (table.widthMeters - ballRadius).coerceAtLeast(ballRadius)),
    )
    return ObjectBallLine(listOf(aim.objectBallPos, stop), endsInPocket = false, stopsShort = true)
}

/**
 * The cue ball's path after contact for [shot]'s recommended stroke: the simulated one when the shot carries its
 * simulation, which meets the other balls on the table, else the planner's path on an open table.
 */
internal fun recommendedCueBallPath(shot: ShotRecommendation): TrajectoryPath? =
    shot.postShotSimulation?.takeIf { !it.cueBallStoppedBeforeImpact }?.cueBallTrajectory
        ?: shot.cueBallPaths[shot.recommendedSpin]

/** The other balls [shot]'s recommended stroke moves, each with its simulated path; empty without a simulation. */
internal fun movedBalls(shot: ShotRecommendation): List<DisplacedBallPath> =
    shot.postShotSimulation?.takeIf { !it.cueBallStoppedBeforeImpact }?.disturbedBalls.orEmpty()
