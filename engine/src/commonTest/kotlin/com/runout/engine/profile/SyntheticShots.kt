package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import kotlin.random.Random

/** A pot attempt drawn at random for a test: the table, the stroke and the aim the planner would use for it. */
internal class SyntheticShot(
    val layout: TableLayout,
    val target: Ball,
    val pocket: PocketSpec,
    val geometricAim: AimGeometry,
    val speedUnits: Double,
    val speedMps: Double,
    val tip: TipOffset,
)

/** Seeded random shots on a table: cue ball, object ball, up to four other balls, any pocket, a plain stroke. */
internal object SyntheticShots {
    private val SPEED_UNITS = listOf(2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0)
    private val VERTICAL_TIPS = listOf(0.0, 0.0, 0.3, -0.3)
    private val SIDE_TIPS = listOf(0.0, 0.0, 0.0, 0.2, -0.2)

    /**
     * [count] playable shots: cue ball 0.3 to [maxCueToObject] from the object ball (number 1), object ball no further
     * than [maxObjectToPocket] from the pocket's aim point, cut at most 75 degrees, no other ball on either path.
     */
    fun random(
        count: Int,
        seed: Int,
        table: TableSpec = TableSpec.nineFootPool(),
        maxCueToObject: Double = 1.6,
        maxObjectToPocket: Double = 1.4,
        allowObstacles: Boolean = true,
        shaft: ShaftType = ShaftType.STANDARD,
    ): List<SyntheticShot> {
        val random = Random(seed)
        val r = table.ballRadiusMeters
        val shots = ArrayList<SyntheticShot>(count)
        var attempts = 0
        while (shots.size < count) {
            check(++attempts < count * 400) { "Could not draw $count playable shots" }
            fun spot() = Vec2(
                r + random.nextDouble() * (table.lengthMeters - 2 * r),
                r + random.nextDouble() * (table.widthMeters - 2 * r),
            )
            val objectPos = spot()
            val cuePos = spot()
            if (cuePos.distanceTo(objectPos) !in 0.3..maxCueToObject) continue
            val balls = arrayListOf(
                Ball(0, cuePos, r),
                Ball(1, objectPos, r),
            )
            val extra = if (allowObstacles) random.nextInt(0, 5) else 0
            for (n in 0 until extra) {
                val p = spot()
                if (balls.any { it.position.distanceTo(p) < 2.2 * r }) continue
                balls += Ball(2 + n, p, r)
            }
            val layout = TableLayout(table, balls)
            val pocket = table.pockets[random.nextInt(table.pockets.size)]
            val aim = GhostBallAiming.computeAimGeometry(
                cueBall = balls[0],
                objectBall = balls[1],
                pocket = pocket,
                otherBalls = balls,
            )
            if (!aim.isShotPlayable || kotlin.math.abs(aim.cutAngleRadians) > MAX_CUT_RAD) continue
            if (aim.objectToPocketDistanceMeters > maxObjectToPocket) continue
            val units = SPEED_UNITS[random.nextInt(SPEED_UNITS.size)]
            val speed = PlayerProfile.speedForUnits(units)
            val tip = TipOffset(
                sideRatio = SIDE_TIPS[random.nextInt(SIDE_TIPS.size)],
                verticalRatio = VERTICAL_TIPS[random.nextInt(VERTICAL_TIPS.size)],
            )
            val compensated = SpinPhysics.solveCompensatedAim(
                aim, r, r, speed, tip, shaft, table,
            ) ?: continue
            shots += SyntheticShot(layout, balls[1], pocket, compensated.geometricAim, units, speed, tip)
        }
        return shots
    }

    private const val MAX_CUT_RAD: Double = 75.0 * kotlin.math.PI / 180.0
}
