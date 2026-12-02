package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.BallBallContact
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallState
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Swerve from the cue ball's own curved slide (massé spin of an elevated cue, Alciatore technical proof A.19), the
 * ball-ball contact between balls of different mass, and the contact time of two decelerating balls.
 */
class SwerveAndMassRatioTest {

    private val table = TableSpec.nineFootPool()
    private val motion = BallMotion(table.cloth)
    private val g = MotionPhysics.GRAVITY_M_S2
    private val muS = table.cloth.slidingFrictionMuS
    private val e = MotionPhysics.BALL_BALL_RESTITUTION

    private fun rad(deg: Double) = deg * PI / 180.0
    private fun deg(rad: Double) = rad * 180.0 / PI

    private fun swerve(side: Double, elevationDeg: Double, speed: Double, distance: Double, vertical: Double = 0.0) =
        SpinPhysics.computeSwerveAngleRadians(
            TipOffset(sideRatio = side, verticalRatio = vertical, elevationRadians = rad(elevationDeg)),
            speed,
            distance,
            table,
        )

    // ---------------------------------------------------------------------------------------------
    // Swerve
    // ---------------------------------------------------------------------------------------------

    @Test
    fun levelCueOrCentreBallGivesNoSwerveAtAnyDistance() {
        for (distance in listOf(0.1, 0.5, 1.0, 2.0)) {
            for (speed in listOf(0.8, 2.0, 4.0)) {
                assertEquals(0.0, swerve(0.4, 0.0, speed, distance), 0.0, "level cue")
                assertEquals(0.0, swerve(0.0, 10.0, speed, distance), 0.0, "no english")
            }
        }
        // A level strike's slip lies along the path, so the slide is straight.
        val level = SpinPhysics.cueBallStateAfterStrike(2.0, TipOffset(sideRatio = 0.4, elevationRadians = 0.0), Vec2(1.0, 0.0))
        assertEquals(0.0, level.slipVelocity.y, 0.0)
    }

    @Test
    fun strikeSpinsTheBallAboutItsPathByTanElevation() {
        val v = 2.0
        val d = Vec2(1.0, 0.0)
        for (elevationDeg in listOf(3.0, 8.0, 20.0)) {
            val theta = rad(elevationDeg)
            val tip = TipOffset(sideRatio = 0.3, verticalRatio = -0.2, elevationRadians = theta)
            val s = SpinPhysics.cueBallStateAfterStrike(v, tip, d)
            assertEquals(v, s.velocity.length(), 1e-12)
            // Follow/draw along the path: 5/2 (b/R) v / cos(theta); massé spin across it: 5/2 (a/R) v tan(theta),
            // toward the right of the path for right english; side spin -5/2 (a/R) v whatever the elevation.
            assertEquals(2.5 * -0.2 * v / cos(theta), s.spinVelocity.dot(d), 1e-12)
            assertEquals(2.5 * 0.3 * v * tan(theta), s.spinVelocity.dot(d.rotate(PI / 2.0)), 1e-12)
            assertEquals(-2.5 * 0.3 * v, s.sideSpinSurfaceSpeedMps, 1e-12)
        }
    }

    @Test
    fun swerveCurvesTowardTheEnglishAndGrowsWithElevation() {
        var previous = 0.0
        for (elevationDeg in listOf(1.0, 3.0, 6.0, 10.0, 20.0, 30.0)) {
            val right = swerve(0.3, elevationDeg, 2.0, 1.2)
            val left = swerve(-0.3, elevationDeg, 2.0, 1.2)
            assertTrue(right > previous, "right english swerves right, more with elevation: $elevationDeg deg -> $right")
            assertEquals(-right, left, 1e-12, "left english mirrors right english")
            previous = right
        }
    }

    @Test
    fun swerveGrowsWithTheSlideAndMatchesTheClosedFormSlideAtItsEnd() {
        val v = 2.5
        val tip = TipOffset(sideRatio = 0.3, elevationRadians = rad(5.0))
        val start = SpinPhysics.cueBallStateAfterStrike(v, tip, Vec2(1.0, 0.0))
        // Closed-form slide (constant friction muS g against the initial slip): end point of the slide.
        val u0 = start.slipVelocity
        val tSlide = 2.0 * u0.length() / (7.0 * muS * g)
        val end = start.velocity * tSlide - u0.normalized() * (0.5 * muS * g * tSlide * tSlide)
        val swerveAtSlideEnd = swerve(0.3, 5.0, v, end.length())
        assertEquals(atan(end.y / end.x), swerveAtSlideEnd, 1e-9)

        // Grows with the distance the ball has slid, then keeps approaching the final direction once it rolls.
        val finalDirection = atan(0.3 * sin(rad(5.0)) / cos(rad(5.0)))
        var previous = 0.0
        for (distance in listOf(0.05, 0.1, 0.2, 0.4, 0.6, 0.8, 1.2, 1.8, 2.4)) {
            val now = swerve(0.3, 5.0, v, distance)
            assertTrue(now > previous, "swerve grows with distance: $distance m -> $now")
            assertTrue(now < finalDirection, "it stays inside the final direction")
            previous = now
        }
    }

    @Test
    fun finalDirectionIsTheCoriolisAngleOfTechnicalProofA19() {
        // Alciatore, technical proof A.19, Equation 7 and its worked example: english a = 0.5 R cos(45 deg), as much draw
        // at 4 degrees of elevation (2.193 deg) or follow at 3 degrees (0.784 deg).
        val a = 0.5 * cos(rad(45.0))
        val v = 6.0 * 0.44704
        for ((vertical, elevationDeg, expectedDeg) in listOf(Triple(-a, 4.0, 2.193), Triple(a, 3.0, 0.784))) {
            val theta = rad(elevationDeg)
            val tip = TipOffset(sideRatio = a, verticalRatio = vertical, elevationRadians = theta)
            val rolling = motion.endOfPhase(SpinPhysics.cueBallStateAfterStrike(v, tip, Vec2(1.0, 0.0)))
            val angle = Vec2(1.0, 0.0).angleTo(rolling.velocity)
            assertEquals(atan(a * sin(theta) / (cos(theta) + vertical)), angle, 1e-12)
            assertEquals(expectedDeg, deg(angle), 0.0005)
        }
    }

    @Test
    fun slowLongShotsSwerveMoreThanFastOnes() {
        // A slow stroke ends its slide sooner, so over the same long distance its swerve is closer to fully developed.
        val distance = 1.6
        val slow = swerve(0.3, 3.0, 1.0, distance)
        val fast = swerve(0.3, 3.0, 4.0, distance)
        assertTrue(slow > 1.5 * fast, "slow $slow vs fast $fast")
    }

    @Test
    fun compensatedAimReportsTheSimulatedSwerve() {
        val tip = TipOffset(sideRatio = 0.3, verticalRatio = 0.0)
        val cue = Vec2(0.8, 0.6)
        val objectBall = Vec2(1.8, 0.6)
        val aim = assertNotNull(
            SpinPhysics.solveCompensatedAim(
                cue, objectBall, table.pocketById(PocketId.FOOT_RIGHT).mouthCenter,
                table.ballRadiusMeters, table.ballRadiusMeters, 1.6, tip,
                com.runout.engine.model.ShaftType.STANDARD, table,
            ),
        )
        val distance = aim.compensatedGhostBallCenter.distanceTo(cue)
        assertEquals(SpinPhysics.computeSwerveAngleRadians(tip, 1.6, distance, table), aim.swerveAngleRadians, 0.0)
        assertEquals(-(aim.squirtAngleRadians + aim.swerveAngleRadians), aim.netCueAimAdjustmentRadians, 0.0)
    }

    // ---------------------------------------------------------------------------------------------
    // Mass ratio
    // ---------------------------------------------------------------------------------------------

    @Test
    fun unequalMassHeadOnCollisionMatchesTheClosedForm() {
        val v = 1.8
        val n = Vec2(1.0, 0.0)
        for ((m1, m2) in listOf(0.170 to 0.156, 0.156 to 0.170, 0.200 to 0.165, 0.165 to 0.330)) {
            val out = BallBallContact.resolve(
                BallState(Vec2.ZERO, n * v), BallState(Vec2(0.057, 0.0)), n,
                restitution = e, ballBallFrictionMu = 0.0, strikingMassKg = m1, struckMassKg = m2,
            )
            // v1' = (m1 - e m2) v / (m1 + m2), v2' = (1 + e) m1 v / (m1 + m2).
            assertEquals((m1 - e * m2) * v / (m1 + m2), out.striking.velocity.x, 1e-12, "$m1 on $m2")
            assertEquals((1.0 + e) * m1 * v / (m1 + m2), out.struck.velocity.x, 1e-12, "$m1 on $m2")
            assertEquals(m1 * v, m1 * out.striking.velocity.x + m2 * out.struck.velocity.x, 1e-12, "momentum")
            assertEquals(e * v, out.struck.velocity.x - out.striking.velocity.x, 1e-12, "restitution")
        }
    }

    @Test
    fun unequalMassFrictionConservesMomentumAndSharesTheAngularImpulse() {
        val rng = Random(7)
        repeat(200) {
            val m1 = 0.14 + 0.08 * rng.nextDouble()
            val m2 = 0.14 + 0.08 * rng.nextDouble()
            val striking = BallState(
                Vec2.ZERO,
                Vec2(0.4 + 2.0 * rng.nextDouble(), rng.nextDouble() - 0.5),
                Vec2(rng.nextDouble() * 3.0 - 1.5, rng.nextDouble() - 0.5),
                rng.nextDouble() * 2.0 - 1.0,
            )
            val struck = BallState(Vec2(0.057, 0.0), Vec2(rng.nextDouble() - 0.5, 0.0), Vec2.ZERO, rng.nextDouble() - 0.5)
            val n = Vec2(1.0, 0.0).rotate(rng.nextDouble() * 1.2 - 0.6)
            val out = BallBallContact.resolve(striking, struck, n, e, 0.06, m1, m2)
            val dv1 = out.striking.velocity - striking.velocity
            val dv2 = out.struck.velocity - struck.velocity
            assertEquals(0.0, (dv1 * m1 + dv2 * m2).length(), 1e-12, "linear momentum")
            // Equal and opposite friction forces at the contact: the same angular impulse on both balls, so
            // m * Delta(R omega) is the same for both (equal radii).
            val dw1 = out.striking.spinVelocity - striking.spinVelocity
            val dw2 = out.struck.spinVelocity - struck.spinVelocity
            assertEquals(0.0, (dw1 * m1 - dw2 * m2).length(), 1e-12, "horizontal-axis angular impulse")
            val ds1 = out.striking.sideSpinSurfaceSpeedMps - striking.sideSpinSurfaceSpeedMps
            val ds2 = out.struck.sideSpinSurfaceSpeedMps - struck.sideSpinSurfaceSpeedMps
            assertEquals(ds1 * m1, ds2 * m2, 1e-12, "vertical-axis angular impulse")
            // Energy never rises.
            val before = m1 * striking.kineticEnergyPerKg() + m2 * struck.kineticEnergyPerKg()
            val after = m1 * out.striking.kineticEnergyPerKg() + m2 * out.struck.kineticEnergyPerKg()
            assertTrue(after <= before + 1e-12, "energy $before -> $after")
            // The throw depends on the approach, not on the masses.
            val equal = BallBallContact.resolve(striking, struck, n, e, 0.06)
            assertEquals(equal.throwRadians, out.throwRadians, 0.0)
        }
    }

    @Test
    fun equalMassesReproduceTheEqualMassContactExactly() {
        val rng = Random(11)
        repeat(300) {
            val striking = BallState(
                Vec2(rng.nextDouble(), rng.nextDouble()),
                Vec2(0.2 + 3.0 * rng.nextDouble(), rng.nextDouble() * 2.0 - 1.0),
                Vec2(rng.nextDouble() * 4.0 - 2.0, rng.nextDouble() * 2.0 - 1.0),
                rng.nextDouble() * 3.0 - 1.5,
            )
            val struck = BallState(
                Vec2(rng.nextDouble(), rng.nextDouble()),
                Vec2(rng.nextDouble() - 0.5, rng.nextDouble() - 0.5),
                Vec2(rng.nextDouble() - 0.5, rng.nextDouble() - 0.5),
                rng.nextDouble() - 0.5,
            )
            val n = Vec2(1.0, 0.0).rotate(rng.nextDouble() * 2.0 * PI)
            val mu = 0.02 + 0.1 * rng.nextDouble()
            val restitution = 0.85 + 0.13 * rng.nextDouble()
            val mass = 0.10 + 0.2 * rng.nextDouble()
            val byDefault = BallBallContact.resolve(striking, struck, n, restitution, mu)
            val sameMass = BallBallContact.resolve(striking, struck, n, restitution, mu, mass, mass)
            assertEquals(byDefault, sameMass, "equal masses of any size give the same contact, bit for bit")

            // The equal-mass contact itself: j_n = (1 + e)/2 v_n along n plus the friction impulse, applied whole to
            // each ball, and 5/2 of the friction impulse to each ball's spins.
            val nn = n.normalized()
            val vn = (striking.velocity - struck.velocity).dot(nn)
            if (vn > 0.0) {
                val t = nn.rotate(-PI / 2.0)
                val jn = 0.5 * (1.0 + restitution) * vn
                val f = SpinPhysics.ballBallFrictionImpulse(
                    (striking.velocity - struck.velocity).dot(t) - (striking.sideSpinSurfaceSpeedMps + struck.sideSpinSurfaceSpeedMps),
                    (striking.spinVelocity + struck.spinVelocity).dot(nn),
                    jn,
                    mu,
                )
                val impulse = nn * jn + t * f.lateral
                assertEquals(striking.velocity - impulse, byDefault.striking.velocity)
                assertEquals(struck.velocity + impulse, byDefault.struck.velocity)
                assertEquals(striking.spinVelocity + nn * (-2.5 * f.vertical), byDefault.striking.spinVelocity)
                assertEquals(struck.sideSpinSurfaceSpeedMps + 2.5 * f.lateral, byDefault.struck.sideSpinSurfaceSpeedMps, 0.0)
            }
        }
    }

    @Test
    fun simulatorUsesTheBallsMasses() {
        val r = table.ballRadiusMeters
        // First contact: a stun cue ball straight into a ball sent toward a corner pocket. An equal-mass cue ball keeps
        // only (1 - e)/2 of its speed; a heavier one follows the object ball at (m1 - e m2)/(m1 + m2).
        val pocket = table.pocketById(PocketId.FOOT_RIGHT).mouthCenter
        val dir = (Vec2(table.lengthMeters / 2.0, table.widthMeters / 2.0) - pocket).normalized() * -1.0
        val objectPos = pocket - dir * 0.7
        val ghost = objectPos - dir * (2.0 * r)
        val cuePos = ghost - dir * 0.6
        val aim = AimGeometry(
            cueBallPos = cuePos,
            objectBallPos = objectPos,
            pocketAimPos = pocket,
            ghostBallCenter = ghost,
            aimDirection = dir,
            objectBallDirection = dir,
            cueToGhostDistanceMeters = 0.6,
            objectToPocketDistanceMeters = 0.7,
            cutAngleRadians = 0.0,
            isCutPossible = true,
            isCueToGhostClear = true,
            isObjectToPocketClear = true,
        )
        val stun = assertNotNull(SpinPhysics.tipForImpactState(CueBallSpinPreset.STUN, 2.5, 0.6, table, elevationRadians = 0.0))
        fun cueProgressPastContact(cueMass: Double): Double {
            val layout = TableLayout(table, listOf(Ball(0, cuePos, r, massKg = cueMass), Ball(1, objectPos, r)))
            val sim = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, 2.5, stun)
            return sim.cueBallTrajectory.sampledPoints.maxOf { (it - ghost).dot(dir) }
        }
        val equal = cueProgressPastContact(Ball.DEFAULT_POOL_BALL_MASS_KG)
        val heavy = cueProgressPastContact(0.22)
        assertTrue(equal < 0.05, "equal masses: the stun cue ball nearly stops ($equal m)")
        assertTrue(heavy > equal + 0.2, "a heavier cue ball follows through: equal $equal m, heavy $heavy m")

        // Contacts during the run: a sliding cue ball meeting a ball twice its mass bounces back.
        val start = Vec2(0.8, 0.635)
        val obstacleAt = Vec2(1.1, 0.635)
        fun finalX(obstacleMass: Double): Double = TableCollisionSimulator.traceCueBall(
            table = table,
            cueState = BallState(start, Vec2(2.0, 0.0)),
            cueRadius = r,
            spin = CueBallSpinPreset.STUN,
            initialDeflectionAngleRad = 0.0,
            rollingDeflectionAngleRad = 0.0,
            obstacleBalls = listOf(Ball(5, obstacleAt, r, massKg = obstacleMass)),
        ).points.last().x
        val contactX = obstacleAt.x - 2.0 * r
        assertTrue(finalX(Ball.DEFAULT_POOL_BALL_MASS_KG) > contactX, "equal masses: the cue ball keeps going forward")
        assertTrue(finalX(0.33) < contactX - 0.05, "twice the mass: the cue ball comes back (${finalX(0.33)})")
    }

    // ---------------------------------------------------------------------------------------------
    // Contact time with deceleration
    // ---------------------------------------------------------------------------------------------

    @Test
    fun twoDeceleratingBallsMeetAtTheRootThatIncludesTheirDeceleration() {
        // Two rolling balls approaching head on along x, each slowing at muR g: the gap closes as
        // gap(t) = d0 - (vA + vB) t + (aA + aB) t^2 / 2, and they touch when it reaches 2R.
        val r = table.ballRadiusMeters
        val a = BallState.rolling(Vec2(0.5, 0.6), Vec2(0.9, 0.0))
        val b = BallState.rolling(Vec2(1.7, 0.6), Vec2(-0.6, 0.0))
        val accA = motion.acceleration(a)
        val accB = motion.acceleration(b)
        val decel = table.cloth.rollingResistanceMuR * g
        assertEquals(-decel, accA.x, 1e-12)
        val d0 = 1.2
        val closing = 1.5
        // decel t^2 - closing t + (d0 - 2R) = 0, first root.
        val expected = (closing - sqrt(closing * closing - 4.0 * decel * (d0 - 2.0 * r))) / (2.0 * decel)
        val horizon = minOf(motion.phaseDuration(a), motion.phaseDuration(b))
        val found = assertNotNull(BallMotion.contactTime(a.position, a.velocity, accA, b.position, b.velocity, accB, 2.0 * r, horizon))
        // contactTime stops refining once the separation's chord is below 1e-7 m, about 7e-8 s at this closing speed.
        assertEquals(expected, found, 1e-7)
        // Ignoring the deceleration would put the contact measurably earlier.
        val constantVelocity = (d0 - 2.0 * r) / closing
        assertTrue(abs(found - constantVelocity) > 1e-3, "deceleration matters: $found vs $constantVelocity")
    }
}
