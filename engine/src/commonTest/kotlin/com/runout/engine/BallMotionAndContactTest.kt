package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallContactParams
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.BallBallContact
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallMotionPhase
import com.runout.engine.physics.BallState
import com.runout.engine.physics.CueBallEventKind
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The ball-state model after contact: the vector sliding law, the contact law, and the simulator that carries every
 * ball's velocity and spin through slides, rolls and collisions.
 */
class BallMotionAndContactTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val g = MotionPhysics.GRAVITY_M_S2
    private val muS = table.cloth.slidingFrictionMuS
    private val muR = table.cloth.rollingResistanceMuR
    private val motion = BallMotion(table.cloth)
    private val e = MotionPhysics.BALL_BALL_RESTITUTION

    private fun degrees(rad: Double) = rad * 180.0 / PI

    /**
     * Friction impulse per unit mass, closed form, of a contact with normal impulse [jn] whose surfaces slide at
     * [slide] m/s: the friction curve's `mu(|u|) * j_n`, but never more than the `|u| / 7` that stops the sliding.
     */
    private fun frictionImpulseMagnitude(slide: Double, jn: Double, muAtOneMps: Double = table.ballContact.frictionMu): Double =
        minOf(SpinPhysics.ballBallFrictionAtSlidingSpeed(abs(slide), muAtOneMps) * jn, abs(slide) / 7.0)

    /**
     * Spin `w` along the line a cue ball keeps after meeting a ball at rest straight on, arriving at [v] with spin
     * factor [k]: `k v - 5/2 * sign(k) * min(mu(|k| v) * (1 + e)/2 * v, |k| v / 7)`.
     */
    private fun straightInSpinKept(v: Double, k: Double): Double =
        k * v - kotlin.math.sign(k) * 2.5 * frictionImpulseMagnitude(k * v, 0.5 * (1.0 + e) * v)

    /** Aim geometry of a cut of [cutDeg] at a ball on open cloth, pot line +x, ghost [distance] from the cue ball. */
    private fun openAim(cutDeg: Double, distance: Double = 0.4, objectAt: Vec2 = Vec2(1.30, 0.635)): AimGeometry {
        val d = Vec2(1.0, 0.0)
        val ghost = objectAt - d * (2.0 * r)
        val aimDir = d.rotate(-cutDeg * PI / 180.0)
        val cue = ghost - aimDir * distance
        return AimGeometry(
            cueBallPos = cue,
            objectBallPos = objectAt,
            pocketAimPos = objectAt + d * 0.8,
            ghostBallCenter = ghost,
            aimDirection = aimDir,
            objectBallDirection = d,
            cueToGhostDistanceMeters = distance,
            objectToPocketDistanceMeters = 0.8,
            cutAngleRadians = aimDir.angleTo(d),
            isCutPossible = true,
            isCueToGhostClear = true,
            isObjectToPocketClear = true,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Sliding and rolling in closed form
    // ---------------------------------------------------------------------------------------------

    @Test
    fun slidingBallFollowsTheVectorSlideLawThenRolls() {
        val v0 = Vec2(1.1, 0.3)
        val w0 = Vec2(-0.5, 0.4)
        val s = BallState(Vec2(1.0, 0.6), v0, w0)
        val u0 = v0 - w0
        val uHat = u0.normalized()
        assertEquals(BallMotionPhase.SLIDING, motion.phaseOf(s))

        val tSlide = 2.0 * u0.length() / (7.0 * muS * g)
        assertEquals(tSlide, motion.timeToRoll(s), 1e-12)
        assertEquals(tSlide, MotionPhysics.slideToRollTimeSeconds(u0.length(), muS), 1e-12)
        for (f in listOf(0.0, 0.2, 0.5, 0.9)) {
            val t = f * tSlide
            assertEquals(0.0, motion.velocityAt(s, t).distanceTo(v0 - uHat * (muS * g * t)), 1e-12)
            assertEquals(0.0, motion.spinAt(s, t).distanceTo(w0 + uHat * (2.5 * muS * g * t)), 1e-12)
            assertEquals(0.0, motion.positionAt(s, t).distanceTo(s.position + v0 * t - uHat * (0.5 * muS * g * t * t)), 1e-12)
            // The slip shrinks along a fixed direction.
            val u = motion.stateAt(s, t).slipVelocity
            if (u.length() > 1e-9) assertEquals(0.0, u.normalized().distanceTo(uHat), 1e-9)
        }
        val end = motion.endOfPhase(s)
        val vf = (v0 * 5.0 + w0 * 2.0) / 7.0
        assertEquals(0.0, end.velocity.distanceTo(vf), 1e-12)
        assertEquals(0.0, end.spinVelocity.distanceTo(vf), 1e-12)
        assertEquals(BallMotionPhase.ROLLING, motion.phaseOf(end))

        // Then it rolls straight at muR * g and stops after |vf| / (muR g), v^2 / (2 muR g) farther on.
        val tStop = vf.length() / (muR * g)
        assertEquals(tSlide + tStop, motion.timeToStop(s), 1e-9)
        val rest = motion.advance(s, tSlide + tStop + 1.0)
        assertEquals(BallMotionPhase.STATIONARY, motion.phaseOf(rest))
        val rollDistance = MotionPhysics.rollingStoppingDistanceMeters(vf.length(), muR)
        assertEquals(0.0, rest.position.distanceTo(end.position + vf.normalized() * rollDistance), 1e-9)
    }

    @Test
    fun stunBallReachesFiveSeventhsAndSlidesTwelveFortyNinths() {
        val v = 1.7
        val s = BallState(Vec2(0.5, 0.5), Vec2(v, 0.0))
        val end = motion.endOfPhase(s)
        assertEquals(5.0 / 7.0 * v, end.velocity.length(), 1e-12)
        assertEquals(12.0 * v * v / (49.0 * muS * g), end.position.distanceTo(s.position), 1e-12)
        assertEquals(1, motion.chordPieces(s, motion.phaseDuration(s)), "A slide without spin is straight")
    }

    @Test
    fun timeToReachCoordinateSolvesTheQuadraticInTheRightDirection() {
        // x(t) = 0.2 + 1.0 t - 0.5 t^2 reaches 0.5 at t = 1 - sqrt(0.4) going up, never comes back up to 0.9.
        val t = assertNotNull(BallMotion.timeToReachCoordinate(0.2, 1.0, -1.0, 0.5, +1, 5.0))
        assertEquals(1.0 - kotlin.math.sqrt(0.4), t, 1e-12)
        assertNull(BallMotion.timeToReachCoordinate(0.2, 1.0, -1.0, 0.9, +1, 5.0))
        // Crossing the same line on the way back is a crossing in the other direction.
        val back = assertNotNull(BallMotion.timeToReachCoordinate(0.2, 1.0, -1.0, 0.5, -1, 5.0))
        assertEquals(1.0 + kotlin.math.sqrt(0.4), back, 1e-12)
        assertNull(BallMotion.timeToReachCoordinate(0.2, 1.0, -1.0, 0.5, +1, 0.1), "beyond the horizon")
    }

    @Test
    fun contactTimeMatchesBruteForceIncludingGrazingPasses() {
        val d = 2.0 * r
        val horizon = 0.8
        // A sliding ball curving past or into a ball at rest, and two moving balls.
        val cases = listOf(
            Pair(BallState(Vec2(0.5, 0.5), Vec2(1.2, 0.0), Vec2(-0.6, 0.5)), BallState(Vec2(0.9, 0.56))),
            Pair(BallState(Vec2(0.5, 0.5), Vec2(1.2, 0.0), Vec2(-0.6, 0.5)), BallState(Vec2(0.9, 0.62))),
            Pair(BallState(Vec2(0.5, 0.5), Vec2(1.0, 0.2)), BallState(Vec2(1.0, 0.5), Vec2(-0.4, 0.3))),
            Pair(BallState(Vec2(0.5, 0.5), Vec2(1.0, 0.0), Vec2(1.0, 0.0)), BallState(Vec2(1.0, 0.5 + d - 1e-5))),
            Pair(BallState(Vec2(0.5, 0.5), Vec2(1.0, 0.0), Vec2(1.0, 0.0)), BallState(Vec2(1.0, 0.5 + d + 1e-5))),
        )
        for ((a, b) in cases) {
            val accA = motion.acceleration(a)
            val accB = motion.acceleration(b)
            val hA = motion.phaseDuration(a)
            val hB = motion.phaseDuration(b)
            val h = minOf(horizon, hA, hB)
            val found = BallMotion.contactTime(a.position, a.velocity, accA, b.position, b.velocity, accB, d, h)
            // Brute force on a fine time grid.
            var brute: Double? = null
            val steps = 200_000
            for (i in 0..steps) {
                val t = h * i / steps
                val pa = a.position + a.velocity * t + accA * (0.5 * t * t)
                val pb = b.position + b.velocity * t + accB * (0.5 * t * t)
                if (pa.distanceTo(pb) <= d) {
                    brute = t
                    break
                }
            }
            if (brute == null) {
                assertNull(found, "no contact expected")
            } else {
                assertNotNull(found, "contact expected near $brute")
                assertEquals(brute, found, h / steps + 1e-8)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Contact law
    // ---------------------------------------------------------------------------------------------

    @Test
    fun stunCueBallLeavesAlongTheTangentWithPerfectRestitutionAndInsideItOtherwise() {
        val v = 1.5
        for ((cutDeg, insideDeg) in listOf(30.0 to 3.47, 10.0 to 11.23)) {
            val phi = cutDeg * PI / 180.0
            val n = Vec2(1.0, 0.0)
            val incoming = BallState(Vec2.ZERO, n.rotate(-phi) * v)
            val struck = BallState(Vec2(2.0 * r, 0.0))

            val elastic = BallBallContact.resolve(incoming, struck, n, restitution = 1.0, ballBallFrictionMu = 0.0)
            assertEquals(0.0, elastic.striking.velocity.dot(n), 1e-12, "e = 1: exactly along the tangent line")
            assertEquals(v * sin(phi), elastic.striking.velocity.length(), 1e-12)
            assertEquals(v * cos(phi), elastic.struck.velocity.dot(n), 1e-12)

            val real = BallBallContact.resolve(incoming, struck, n, restitution = e, ballBallFrictionMu = 0.0)
            assertEquals(0.5 * (1.0 + e) * v * cos(phi), real.struck.velocity.dot(n), 1e-12)
            assertEquals(0.5 * (1.0 - e) * v * cos(phi), real.striking.velocity.dot(n), 1e-12)
            val inside = 90.0 - degrees(abs(real.striking.velocity.angleTo(n)))
            assertEquals(degrees(atan(0.5 * (1.0 - e) * cos(phi) / sin(phi))), inside, 1e-9)
            assertEquals(insideDeg, inside, 0.01)
            // Without friction the contact does not touch the spin.
            assertEquals(incoming.spinVelocity, real.striking.spinVelocity)
        }
    }

    @Test
    fun rollingCueBallDeflectionFollowsFromTheLawNotACase() {
        fun rollingDeflectionDeg(cutDeg: Double, restitution: Double): Double {
            val phi = cutDeg * PI / 180.0
            val n = Vec2(1.0, 0.0)
            val aim = n.rotate(-phi)
            val incoming = BallState.rolling(Vec2.ZERO, aim)
            val out = BallBallContact.resolve(incoming, BallState(Vec2(2.0 * r, 0.0)), n, restitution, 0.0).striking
            val vf = motion.endOfPhase(out).velocity
            return abs(degrees(aim.angleTo(vf)))
        }
        // The 30° rule: 33.7° at half-ball with e = 1, and between quarter- and three-quarter-ball not far from 30°.
        assertEquals(33.67, rollingDeflectionDeg(30.0, 1.0), 0.01)
        for (sinCut in listOf(0.25, 0.75)) {
            assertTrue(rollingDeflectionDeg(degrees(asin(sinCut)), 1.0) in 27.0..34.0)
        }
        // With real restitution the cue ball keeps a little speed along the line of centres and deflects less.
        val real = rollingDeflectionDeg(30.0, e)
        assertTrue(real in 31.0..32.5, "half-ball with e = $e: $real°")
    }

    @Test
    fun drawOnACutFollowsTheTangentLineThenCurvesBack() {
        val aim = openAim(30.0)
        val layout = TableLayout(table, listOf(Ball(0, aim.cueBallPos, r), Ball(1, aim.objectBallPos, r)))
        val speed = 2.0
        val tip = assertNotNull(SpinPhysics.tipForImpactState(CueBallSpinPreset.DRAW, speed, aim.cueToGhostDistanceMeters, table))
        val sim = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, speed, tip)
        val post = SpinPhysics.computePostImpactCueState(aim, speed, tip, table)
        val v0 = post.cue.velocity
        val w0 = post.cue.spinVelocity
        val u0 = v0 - w0

        // Leaves close to the tangent line of the contact.
        val n = post.objectBall.velocity.rotate(post.throwRadians).normalized()
        assertTrue(90.0 - degrees(abs(v0.angleTo(n))) < 6.0)
        val pts = sim.cueBallTrajectory.sampledPoints
        assertEquals(aim.aimDirection.angleTo(v0), sim.cueBallTrajectory.initialDeflectionAngleRad, 1e-12)
        assertTrue(abs((pts[1] - pts[0]).normalized().cross(v0.normalized())) < 0.15, "the first chord starts along the launch line")

        // The slide ends 2|u0| / (7 muS g) later at (5 v0 + 2 w0) / 7, on the parabola x0 + v0 t - muS g t^2 u_hat / 2.
        val tSlide = 2.0 * u0.length() / (7.0 * muS * g)
        val slideEnd = post.cue.position + v0 * tSlide - u0.normalized() * (0.5 * muS * g * tSlide * tSlide)
        val event = sim.cueBallEvents.first()
        assertEquals(CueBallEventKind.SLIDE_ENDS, event.kind)
        assertEquals(0.0, event.position.distanceTo(slideEnd), 1e-9)
        val vf = (v0 * 5.0 + w0 * 2.0) / 7.0
        assertEquals(vf.length(), event.speedOutMps, 1e-9)
        assertTrue(vf.dot(aim.objectBallDirection) < 0.0, "Draw finishes behind the tangent line")

        // It bends one way only: every turn between successive chords up to the slide end has the same sign.
        val endIndex = pts.indexOfFirst { it.distanceTo(slideEnd) < 1e-9 }
        assertTrue(endIndex >= 3)
        var turnSign = 0.0
        for (i in 1 until endIndex) {
            val turn = (pts[i] - pts[i - 1]).cross(pts[i + 1] - pts[i])
            if (abs(turn) < 1e-14) continue
            if (turnSign == 0.0) turnSign = turn
            assertTrue(turn * turnSign > 0.0)
        }
        // After that it rolls straight along vf to its next contact or to rest.
        val lastDir = (pts[endIndex + 1] - slideEnd).normalized()
        assertEquals(0.0, lastDir.distanceTo(vf.normalized()), 1e-9)
    }

    @Test
    fun straightFollowAndDrawTravelTheClosedFormDistanceIncludingRestitution() {
        val pocket = table.pocketById(PocketId.FOOT_RIGHT)
        val ob = Vec2(1.70, 0.85)
        val potDir = (com.runout.engine.physics.PocketGeometry.aimPoint(ob, pocket, r) - ob).normalized()
        val ghost = ob - potDir * (2.0 * r)
        for ((speed, preset) in listOf(1.0 to CueBallSpinPreset.FOLLOW, 2.0 to CueBallSpinPreset.DRAW)) {
            val cue = ghost - potDir * 0.3
            val aim = com.runout.engine.physics.GhostBallAiming.computeAimGeometry(Ball(0, cue, r), Ball(1, ob, r), pocket)
            val tip = assertNotNull(SpinPhysics.tipForImpactState(preset, speed, aim.cueToGhostDistanceMeters, table))
            val pre = SpinPhysics.computePreImpactCueState(speed, tip, aim.cueToGhostDistanceMeters, table)
            val layout = TableLayout(table, listOf(Ball(0, cue, r), Ball(1, ob, r)))
            val sim = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, speed, tip)
            assertTrue(sim.targetBallPotted)

            // Along the line: the cue ball keeps v' = (1 - e)/2 v and the spin w that friction at the contact leaves
            // of k v; it slides to (5 v' + 2 w)/7.
            val v = pre.impactSpeedMps
            val vKept = 0.5 * (1.0 - e) * v
            val w = straightInSpinKept(v, pre.impactSpinFactorK)
            assertTrue(abs(w) < abs(pre.impactSpinFactorK * v), "$preset: the contact takes some of the spin")
            val slip = vKept - w
            val tSlide = 2.0 * abs(slip) / (7.0 * muS * g)
            val slideTravel = vKept * tSlide - kotlin.math.sign(slip) * 0.5 * muS * g * tSlide * tSlide
            val vRoll = (5.0 * vKept + 2.0 * w) / 7.0
            val expected = slideTravel + kotlin.math.sign(vRoll) * vRoll * vRoll / (2.0 * muR * g)
            val travelled = (sim.cueBallTrajectory.points.last() - ghost).dot(potDir)
            assertEquals(expected, travelled, 1e-9, "$preset")

            // Without restitution (the cue ball keeping nothing along the line) the closed form differs noticeably:
            // follow runs about a fifth farther with it, draw comes back shorter.
            val vRollNoE = 2.0 * w / 7.0
            val noRestitution = kotlin.math.sign(w) * 0.5 * muS * g * (2.0 * abs(w) / (7.0 * muS * g)).let { it * it } +
                kotlin.math.sign(vRollNoE) * vRollNoE * vRollNoE / (2.0 * muR * g)
            if (preset == CueBallSpinPreset.FOLLOW) {
                assertTrue(travelled > 1.15 * noRestitution)
            } else {
                assertTrue(travelled < 0.0 && abs(travelled) < 0.95 * abs(noRestitution))
            }
        }
    }

    @Test
    fun objectBallSlidesThenRollsAtTheTransferredSpeed() {
        val aim = openAim(25.0, distance = 0.5, objectAt = Vec2(0.9, 0.5))
        val layout = TableLayout(table, listOf(Ball(0, aim.cueBallPos, r), Ball(1, aim.objectBallPos, r)))
        val speed = 0.8
        val tip = TipOffset()
        val sim = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, speed, tip)
        val post = SpinPhysics.computePostImpactCueState(aim, speed, tip, table)
        val v = post.impactSpeedMps
        val n = post.objectBall.velocity.rotate(post.throwRadians).normalized()

        // Launch: (1 + e)/2 v cos(phi) along the line of centres; the throw turns it onto the pot line.
        val normalPart = 0.5 * (1.0 + e) * v * aim.aimDirection.dot(n)
        assertEquals(normalPart, post.objectBall.velocity.dot(n), 1e-12)
        assertEquals(0.0, post.objectBall.velocity.normalized().distanceTo(aim.objectBallDirection), 1e-5)

        // The cue ball arrives rolling (k = 1), so its surface slides down past the object ball at k v cos(phi); the
        // friction impulse's vertical part gives the object ball backspin -5/2 j_v about the axis across the line of
        // centres: j_v = min(mu(|u|) j_n, |u| / 7) * (k v cos(phi)) / |u| with |u| the whole sliding speed.
        assertEquals(1.0, post.impactSpinFactorK, 1e-12)
        val cosPhi = aim.aimDirection.dot(n)
        val lateral = v * aim.aimDirection.dot(n.rotate(-PI / 2.0))
        val vertical = v * cosPhi
        val slide = kotlin.math.hypot(lateral, vertical)
        val jv = frictionImpulseMagnitude(slide, normalPart) * vertical / slide
        assertEquals(0.0, post.objectBall.spinVelocity.distanceTo(n * (-2.5 * jv)), 1e-12)
        assertTrue(post.objectBall.spinVelocity.dot(post.objectBall.velocity) < 0.0, "backspin off a following cue ball")

        // It slides to (5 v + 2 w) / 7 and then rolls; the backspin it picked up shortens its run a little against a
        // ball launched without spin at the same speed. The simulated rest point is the closed-form one.
        val launch = post.objectBallSpeedMps
        val obState = BallState(aim.objectBallPos, post.objectBall.velocity, post.objectBall.spinVelocity)
        val vf = (post.objectBall.velocity * 5.0 + post.objectBall.spinVelocity * 2.0) / 7.0
        assertEquals(0.0, motion.endOfPhase(obState).velocity.distanceTo(vf), 1e-12)
        assertTrue(vf.length() < 5.0 / 7.0 * launch)
        val path = assertNotNull(sim.targetBallTrajectory)
        assertNull(path.pocketedIn)
        val rest = motion.advance(obState, motion.timeToStop(obState) + 1.0).position
        assertEquals(0.0, rest.distanceTo(path.points.last()), 1e-9)
        val travel = path.points.first().distanceTo(path.points.last())
        val withoutSpin = MotionPhysics.objectBallStoppingDistanceMeters(launch, muS, muR)
        assertTrue(travel < withoutSpin && travel > 0.85 * withoutSpin, "$travel against $withoutSpin without spin")
        // Speed on the way: while it slides it is faster than a ball rolling the same total distance would be.
        val halfSlide = 0.5 * 12.0 * launch * launch / (49.0 * muS * g)
        val real = MotionPhysics.slideThenRollSpeedAfterDistanceMps(launch, halfSlide, muS, muR)
        assertEquals(kotlin.math.sqrt(launch * launch - 2.0 * muS * g * halfSlide), real, 1e-12)
        val equivalentRolling = MotionPhysics.rollingSpeedAfterDistanceMps(
            MotionPhysics.initialRollingSpeedForDistance(travel, muR), halfSlide, muR,
        )
        assertTrue(real > equivalentRolling * 1.1)
    }

    @Test
    fun secondaryCollisionCarriesTheCueBallsRollThroughTheContact() {
        // Pure contact law: a rolling ball hitting a ball at rest full follows through at 2/7 of its speed (e = 1),
        // and deflects 33.7° at half-ball, not the 60° of a frictionless velocity-only impulse.
        val v = 1.0
        val rolling = BallState.rolling(Vec2.ZERO, Vec2(v, 0.0))
        val full = BallBallContact.resolve(rolling, BallState(Vec2(2.0 * r, 0.0)), Vec2(1.0, 0.0), 1.0, 0.0)
        assertEquals(0.0, full.striking.velocity.length(), 1e-12)
        assertEquals(2.0 / 7.0 * v, motion.endOfPhase(full.striking).velocity.x, 1e-12)

        // Through the simulator: a stun shot whose cue ball, rolling by then, runs into a third ball.
        val aim = openAim(30.0, distance = 0.3, objectAt = Vec2(0.9, 0.9))
        val speed = 2.0
        val tip = assertNotNull(SpinPhysics.tipForImpactState(CueBallSpinPreset.STUN, speed, aim.cueToGhostDistanceMeters, table))
        val post = SpinPhysics.computePostImpactCueState(aim, speed, tip, table)
        val line = post.cue.velocity.normalized()
        for (offsetRatio in listOf(0.0, 1.0)) {
            // Full hit (offset 0) or half-ball (offset R) on a ball 0.35 m down the stun line.
            val side = Vec2(-line.y, line.x)
            val blocker = Ball(2, aim.ghostBallCenter + line * 0.35 + side * (offsetRatio * r), r)
            val layout = TableLayout(table, listOf(Ball(0, aim.cueBallPos, r), Ball(1, aim.objectBallPos, r), blocker))
            val sim = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, speed, tip)
            val contactIndex = sim.cueBallEvents.indexOfFirst { it.kind == CueBallEventKind.BALL_CONTACT }
            assertTrue(contactIndex >= 0)
            val contact = sim.cueBallEvents[contactIndex]
            assertEquals(2, contact.otherBallNumber)
            assertEquals(1.0, contact.verticalSpinBefore, 1e-9, "the cue ball arrives rolling")
            val slideEnd = sim.cueBallEvents.drop(contactIndex + 1).first { it.kind == CueBallEventKind.SLIDE_ENDS }
            val cuePts = sim.cueBallTrajectory.sampledPoints
            val atContact = cuePts.indexOfFirst { it.distanceTo(contact.position) < 1e-9 }
            val incoming = (cuePts[atContact] - cuePts[atContact - 1]).normalized()
            val endIdx = cuePts.indexOfFirst { it.distanceTo(slideEnd.position) < 1e-9 }
            val outgoing = (cuePts[endIdx + 1] - cuePts[endIdx]).normalized()
            if (offsetRatio == 0.0) {
                // Follows through at (5 (1 - e)/2 v + 2 w)/7, w the roll friction at the contact leaves of v: never
                // stops dead.
                val vIn = contact.speedInMps
                val expected = (5.0 * 0.5 * (1.0 - e) * vIn + 2.0 * straightInSpinKept(vIn, 1.0)) / 7.0
                assertEquals(expected, slideEnd.speedOutMps, 1e-3 * vIn)
                assertTrue(outgoing.dot(incoming) > 0.99)
            } else {
                // A half-ball hit (cut 30°) by a rolling ball that still carries the english the first contact gave
                // it: the contact law, friction included, then the slide to (5 v' + 2 w') / 7. The roll that friction
                // takes at the contact turns the ball a little wider than the frictionless 31.5°.
                val vIn = contact.speedInMps
                val sideSpin = -2.5 * vIn * contact.sideSpinBefore
                val phi = PI / 6.0
                val d = Vec2(1.0, 0.0)
                val n = d.rotate(phi)
                val t = n.rotate(-PI / 2.0)
                val lateral = d.dot(t) * vIn - sideSpin
                val vertical = d.dot(n) * vIn
                val slide = kotlin.math.hypot(lateral, vertical)
                val jn = 0.5 * (1.0 + e) * vIn * cos(phi)
                val share = frictionImpulseMagnitude(slide, jn) / slide
                val vAfter = d * vIn - n * jn - t * (share * lateral)
                val wAfter = d * vIn - n * (2.5 * share * vertical)
                val expected = abs(degrees(d.angleTo((vAfter * 5.0 + wAfter * 2.0) / 7.0)))
                val deflection = abs(degrees(incoming.angleTo(outgoing)))
                assertEquals(expected, deflection, 0.01, "rolling half-ball deflection")
                assertTrue(deflection in 31.5..36.0, "between the frictionless 31.5° and the tangent-line side: $deflection°")
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Friction at the contact: follow, draw and the spin handed on
    // ---------------------------------------------------------------------------------------------

    @Test
    fun straightInFollowAndDrawLoseTheClosedFormSpinAndTheObjectBallTakesItUp() {
        val n = Vec2(1.0, 0.0)
        for (v in listOf(0.5, 1.0, 2.0, 3.0)) {
            for (k in listOf(1.0, 0.5, -0.5, -1.0)) {
                val incoming = BallState(Vec2.ZERO, n * v, n * (k * v))
                val out = BallBallContact.resolve(incoming, BallState(Vec2(2.0 * r, 0.0)), n)
                // Straight on there is no sideways sliding: no throw, no side spin, nothing across the line.
                assertEquals(0.0, out.throwRadians, 1e-12)
                assertEquals(0.0, out.striking.sideSpinSurfaceSpeedMps, 1e-12)
                assertEquals(0.0, out.struck.sideSpinSurfaceSpeedMps, 1e-12)
                assertEquals(0.0, out.striking.spinVelocity.y, 1e-12)
                // Follow or draw: the cue ball keeps k v - 5/2 min(mu j_n, |k| v / 7) of it, and the object ball takes
                // the same change, the other way round (backspin off follow, topspin off draw).
                val kept = straightInSpinKept(v, k)
                assertEquals(kept, out.striking.spinVelocity.x, 1e-12, "v $v k $k")
                assertEquals(kept - k * v, out.struck.spinVelocity.x, 1e-12, "v $v k $k")
                assertTrue(abs(kept) < abs(k * v) && kept * k > 0.0, "some is lost, none reversed: v $v k $k")
                // The velocities are those of the frictionless contact.
                assertEquals(0.5 * (1.0 - e) * v, out.striking.velocity.x, 1e-12)
                assertEquals(0.5 * (1.0 + e) * v, out.struck.velocity.x, 1e-12)
            }
        }
        // Worked value: a rolling ball at 2 m/s slides past at 2 m/s, mu(2) = 0.00995 + 0.108 e^-2.176 = 0.0222, so it
        // loses 5/2 * 0.0222 * 1.93 = 0.107 m/s of its 2 m/s of roll.
        val rolling = BallBallContact.resolve(BallState.rolling(Vec2.ZERO, n * 2.0), BallState(Vec2(2.0 * r, 0.0)), n)
        assertEquals(1.893, rolling.striking.spinVelocity.x, 0.001)
    }

    @Test
    fun halfBallHitHandsTheObjectBallSpinOfTheOppositeSenseAndTheClosedFormSize() {
        val phi = 30.0 * PI / 180.0
        val n = Vec2(1.0, 0.0)
        val v = 1.5
        val aim = n.rotate(-phi)
        for (k in listOf(1.0, -0.5)) {
            val incoming = BallState(Vec2.ZERO, aim * v, aim * (k * v))
            val out = BallBallContact.resolve(incoming, BallState(Vec2(2.0 * r, 0.0)), n)
            // Sliding at the contact: v sin(phi) sideways, k v cos(phi) down; the impulse shares one direction.
            val lateral = v * sin(phi)
            val vertical = k * v * cos(phi)
            val slide = kotlin.math.hypot(lateral, vertical)
            val jn = 0.5 * (1.0 + e) * v * cos(phi)
            val share = frictionImpulseMagnitude(slide, jn) / slide
            val jt = share * lateral
            val jv = share * vertical
            // The object ball turns about the axis across the line of centres: against the cue ball's spin.
            assertEquals(0.0, out.struck.spinVelocity.distanceTo(n * (-2.5 * jv)), 1e-12)
            assertTrue(out.struck.spinVelocity.dot(n) * k < 0.0)
            // The cue ball keeps its spin less the same change, only along the line of centres.
            assertEquals(0.0, out.striking.spinVelocity.distanceTo(aim * (k * v) - n * (2.5 * jv)), 1e-12)
            // And the sideways part is the throw and the english handed on, as before.
            assertEquals(kotlin.math.atan2(jt, jn), out.throwRadians, 1e-12)
            assertEquals(2.5 * jt, out.struck.sideSpinSurfaceSpeedMps, 1e-12)
            assertEquals(2.5 * jt, out.striking.sideSpinSurfaceSpeedMps, 1e-12)
        }
        // Stun at the object ball: nothing slides vertically, so no follow or draw is lost or handed on.
        val stun = BallBallContact.resolve(BallState(Vec2.ZERO, aim * v), BallState(Vec2(2.0 * r, 0.0)), n)
        assertEquals(Vec2.ZERO, stun.striking.spinVelocity)
        assertEquals(Vec2.ZERO, stun.struck.spinVelocity)
    }

    @Test
    fun noSlipCapStopsTheSlidingAtTheContactWhateverTheFriction() {
        // Slow, little spin, a small cut and some english: friction could take more than |u| / 7, so the sliding
        // stops during the impact and more friction changes nothing.
        val n = Vec2(1.0, 0.0)
        val v = 0.3
        val aim = n.rotate(-4.0 * PI / 180.0)
        val incoming = BallState(Vec2.ZERO, aim * v, aim * (0.3 * v), sideSpinSurfaceSpeedMps = 0.01)
        val struck = BallState(Vec2(2.0 * r, 0.0))
        val t = n.rotate(-PI / 2.0)
        val lateral = (incoming.velocity - struck.velocity).dot(t) - incoming.sideSpinSurfaceSpeedMps
        val vertical = incoming.spinVelocity.dot(n)
        val jn = 0.5 * (1.0 + e) * v * aim.dot(n)
        assertTrue(SpinPhysics.ballBallFrictionAtSlidingSpeed(kotlin.math.hypot(lateral, vertical)) * jn > kotlin.math.hypot(lateral, vertical) / 7.0)

        val grippy = BallBallContact.resolve(incoming, struck, n, ballBallFrictionMu = BallContactParams.MAX_FRICTION_MU)
        for (mu in listOf(table.ballContact.frictionMu, 0.08)) {
            val out = BallBallContact.resolve(incoming, struck, n, ballBallFrictionMu = mu)
            assertEquals(out, grippy.copy(throwRadians = out.throwRadians))
            assertEquals(grippy.throwRadians, out.throwRadians, 1e-15)
        }
        // Sideways the surfaces leave rolling on each other: the slip after the impact is exactly zero.
        val after = (grippy.striking.velocity - grippy.struck.velocity).dot(t) -
            (grippy.striking.sideSpinSurfaceSpeedMps + grippy.struck.sideSpinSurfaceSpeedMps)
        assertEquals(0.0, after, 1e-14)
        // Vertically the impulse is |u_v| / 7: each ball's spin changes by 5/14 of the sliding, so the cue ball keeps
        // 9/14 of its spin along the line and the object ball takes 5/14 of it the other way.
        assertEquals(vertical * 9.0 / 14.0, grippy.striking.spinVelocity.dot(n), 1e-14)
        assertEquals(-vertical * 5.0 / 14.0, grippy.struck.spinVelocity.dot(n), 1e-14)
    }

    @Test
    fun contactConservesMomentumExactlyAndNeverAddsEnergy() {
        val random = Random(17)
        repeat(2000) {
            val va = Vec2(random.nextDouble(-4.0, 4.0), random.nextDouble(-4.0, 4.0))
            val a = BallState(
                Vec2.ZERO,
                va,
                Vec2(random.nextDouble(-4.0, 4.0), random.nextDouble(-4.0, 4.0)),
                random.nextDouble(-3.0, 3.0),
            )
            val n = va.normalized().rotate(random.nextDouble(-1.5, 1.5))
            val b = BallState(
                n * (2.0 * r),
                Vec2(random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0)),
                Vec2(random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0)),
                random.nextDouble(-1.0, 1.0),
            )
            val restitution = random.nextDouble(0.85, 1.0)
            val mu = random.nextDouble(BallContactParams.MIN_FRICTION_MU, BallContactParams.MAX_FRICTION_MU)
            val out = BallBallContact.resolve(a, b, n, restitution, mu)
            assertEquals(0.0, (out.striking.velocity + out.struck.velocity).distanceTo(a.velocity + b.velocity), 1e-12)
            val before = a.kineticEnergyPerKg() + b.kineticEnergyPerKg()
            val after = out.striking.kineticEnergyPerKg() + out.struck.kineticEnergyPerKg()
            assertTrue(after <= before + 1e-12, "$after > $before")
            // Equal and opposite friction at the contact turns both balls the same way.
            assertEquals(0.0, (out.striking.spinVelocity - a.spinVelocity).distanceTo(out.struck.spinVelocity - b.spinVelocity), 1e-12)
            assertEquals(
                out.striking.sideSpinSurfaceSpeedMps - a.sideSpinSurfaceSpeedMps,
                out.struck.sideSpinSurfaceSpeedMps - b.sideSpinSurfaceSpeedMps,
                1e-12,
            )
        }
    }

    @Test
    fun contactThrowIsTheThrowLawIncludingRestitutionAtTheNoSlipLimit() {
        val n = Vec2(1.0, 0.0)
        val random = Random(23)
        repeat(300) {
            val cut = random.nextDouble(-80.0, 80.0) * PI / 180.0
            val v = random.nextDouble(0.1, 5.0)
            val k = random.nextDouble(-1.2, 1.2)
            val side = random.nextDouble(-2.0, 2.0)
            val restitution = random.nextDouble(0.85, 1.0)
            val d = n.rotate(-cut)
            val incoming = BallState(Vec2.ZERO, d * v, d * (k * v), side)
            val out = BallBallContact.resolve(incoming, BallState(n * (2.0 * r)), n, restitution)
            val law = SpinPhysics.computeThrowAnglesRadians(cut, v, k, side, restitution = restitution).totalRadians
            assertEquals(law, out.throwRadians, 1e-12)
            assertEquals(law, BallBallContact.throwAngle(incoming, BallState(n * (2.0 * r)), n, restitution = restitution), 1e-12)
        }
        // Where friction limits the impulse, restitution cancels out of the throw; at the no-slip limit the throw is
        // atan(tan(phi) / 7 * 2 / (1 + e)), a little more than the perfectly elastic atan(tan(phi) / 7).
        val small = 3.0 * PI / 180.0
        assertEquals(kotlin.math.atan(kotlin.math.tan(small) / 7.0 * 2.0 / (1.0 + e)), SpinPhysics.computeThrowAnglesRadians(small, 0.4).totalRadians, 1e-12)
        assertEquals(kotlin.math.atan(kotlin.math.tan(small) / 7.0), SpinPhysics.computeThrowAnglesRadians(small, 0.4, restitution = 1.0).totalRadians, 1e-12)
        val half = PI / 6.0
        assertEquals(
            SpinPhysics.computeThrowAnglesRadians(half, 2.0, restitution = 1.0).totalRadians,
            SpinPhysics.computeThrowAnglesRadians(half, 2.0).totalRadians,
            1e-15,
        )
    }

    @Test
    fun presetTipsArePlayedThroughTheSameContactAndStunLosesNothing() {
        val aim = openAim(25.0, distance = 0.35)
        val speed = 2.4
        for (preset in CueBallSpinPreset.entries) {
            val tip = assertNotNull(SpinPhysics.tipForImpactState(preset, speed, aim.cueToGhostDistanceMeters, table))
            val pre = SpinPhysics.computePreImpactCueState(speed, tip, aim.cueToGhostDistanceMeters, table)
            val post = SpinPhysics.computePostImpactCueState(aim, speed, tip, table)
            // The path after contact starts from the state the contact law gives for the arrival state.
            val arriving = BallState(aim.ghostBallCenter, aim.aimDirection * pre.impactSpeedMps, aim.aimDirection * (pre.impactSpinFactorK * pre.impactSpeedMps))
            val line = BallBallContact.lineOfCentresForThrownDirection(arriving, aim.objectBallDirection, restitution = e)
            val out = BallBallContact.resolve(arriving, BallState(aim.objectBallPos), line)
            assertEquals(0.0, out.striking.velocity.distanceTo(post.cue.velocity), 1e-12)
            assertEquals(0.0, out.striking.spinVelocity.distanceTo(post.cue.spinVelocity), 1e-12)
            assertEquals(out.striking.spinVelocity.dot(aim.aimDirection) / pre.impactSpeedMps, post.spinFactorAfterContactK, 1e-12)
            when (preset) {
                CueBallSpinPreset.STUN -> assertEquals(0.0, post.spinFactorAfterContactK, 1e-9, "a stun arrival keeps no spin to lose")
                CueBallSpinPreset.FOLLOW -> assertTrue(post.spinFactorAfterContactK in 0.0..<pre.impactSpinFactorK)
                CueBallSpinPreset.DRAW -> assertTrue(post.spinFactorAfterContactK in pre.impactSpinFactorK..<0.0)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Whole-table properties
    // ---------------------------------------------------------------------------------------------

    @Test
    fun energyNeverIncreasesOnClothOrInContacts() {
        // Along a slide and a roll.
        val s = BallState(Vec2(1.0, 0.6), Vec2(1.4, -0.2), Vec2(-0.6, 0.3))
        var last = s.kineticEnergyPerKg()
        val total = motion.timeToStop(s)
        for (i in 1..200) {
            val energy = motion.advance(s, total * i / 200).kineticEnergyPerKg()
            assertTrue(energy <= last + 1e-12)
            last = energy
        }
        // Across contacts with spin, throw and restitution (no side spin).
        val states = listOf(
            BallState(Vec2.ZERO, Vec2(1.2, 0.1), Vec2(-0.5, 0.0)),
            BallState(Vec2.ZERO, Vec2(0.8, -0.3), Vec2(0.8, -0.3)),
            BallState(Vec2.ZERO, Vec2(2.0, 0.5), Vec2(0.0, 0.0)),
        )
        for (a in states) {
            for (cutDeg in listOf(0.0, 15.0, 30.0, 50.0, 70.0)) {
                val n = a.velocity.normalized().rotate(cutDeg * PI / 180.0)
                val b = BallState(n * (2.0 * r), Vec2(0.1, 0.05), Vec2(0.1, 0.05))
                val out = BallBallContact.resolve(a, b, n)
                val before = a.kineticEnergyPerKg() + b.kineticEnergyPerKg()
                val after = out.striking.kineticEnergyPerKg() + out.struck.kineticEnergyPerKg()
                assertTrue(after <= before + 1e-12, "cut $cutDeg: $after > $before")
                // Momentum is conserved (equal masses).
                assertEquals(0.0, (out.striking.velocity + out.struck.velocity).distanceTo(a.velocity + b.velocity), 1e-12)
            }
        }
    }

    @Test
    fun clusterBreakKeepsEveryBallOnTheTableAndIsDeterministic() {
        val aim = openAim(20.0, distance = 0.5, objectAt = Vec2(1.0, 0.6))
        val cluster = listOf(
            Ball(2, Vec2(1.30, 0.42), r), Ball(3, Vec2(1.36, 0.47), r), Ball(4, Vec2(1.30, 0.53), r),
            Ball(5, Vec2(1.42, 0.43), r), Ball(6, Vec2(1.25, 0.30), r),
        )
        val layout = TableLayout(table, listOf(Ball(0, aim.cueBallPos, r), Ball(1, aim.objectBallPos, r)) + cluster)
        for (preset in CueBallSpinPreset.entries) {
            val tip = SpinPhysics.tipForImpactState(preset, 3.5, aim.cueToGhostDistanceMeters, table) ?: TipOffset.fromPreset(preset)
            val first = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, 3.5, tip)
            val second = TableCollisionSimulator.simulatePostImpact(layout, layout.balls[1], aim, 3.5, tip)
            assertEquals(first, second)
            for (ball in first.resultingLayout.balls) {
                assertTrue(table.playingSurface.contains(ball.position, r), "ball ${ball.number} left the table: ${ball.position}")
            }
            // Every point of every path is on the slate (the nose rectangle or a pocket's mouth up to its fall edge),
            // except the last point of a pocketed ball: the hole.
            val cuePath = first.cueBallTrajectory.sampledPoints.let { if (first.cueBallTrajectory.hitsScratchPocket != null) it.dropLast(1) else it }
            val everyPath = listOf(cuePath) +
                (listOfNotNull(first.targetBallTrajectory) + first.disturbedBalls)
                    .map { if (it.pocketedIn != null) it.sampledPoints.dropLast(1) else it.sampledPoints }
            for (path in everyPath) {
                for (p in path) {
                    assertTrue(table.playingSurface.fits(p, r), "path point $p is off the slate")
                }
            }
        }
    }

    @Test
    fun drawnPathsFollowTheCurveWithinAMillimetre() {
        val aim = openAim(35.0, distance = 0.4)
        val speed = 3.0
        val tip = assertNotNull(SpinPhysics.tipForImpactState(CueBallSpinPreset.DRAW, speed, aim.cueToGhostDistanceMeters, table))
        val path = SpinPhysics.traceCueBallPathWithSpin(aim, speed, tip, table, r, maxBounces = 0)
        val post = SpinPhysics.computePostImpactCueState(aim, speed, tip, table)
        // Every point of the true slide lies within 1 mm of the sampled polyline.
        val tSlide = motion.timeToRoll(post.cue)
        val pts = path.sampledPoints
        for (i in 0..400) {
            val p = motion.positionAt(post.cue, tSlide * i / 400)
            var best = Double.MAX_VALUE
            for (j in 1 until pts.size) {
                val a = pts[j - 1]
                val ab = pts[j] - a
                val lenSq = ab.lengthSquared()
                val t = if (lenSq < 1e-24) 0.0 else ((p - a).dot(ab) / lenSq).coerceIn(0.0, 1.0)
                best = minOf(best, (a + ab * t).distanceTo(p))
            }
            assertTrue(best <= BallMotion.PATH_SAMPLE_TOLERANCE_METERS + 1e-9, "curve point $i is $best m off the drawn line")
        }
        // The contact-vertex polyline keeps only the start, contacts and end.
        assertEquals(path.cushionContacts + path.ballContacts + 2, path.points.size)
    }

    @Test
    fun throwCompensatedLineOfCentresSolvesToRounding() {
        fun residual(striking: BallState, target: Vec2): Double {
            val n = BallBallContact.lineOfCentresForThrownDirection(striking, target)
            val thrown = n.rotate(-BallBallContact.throwAngle(striking, BallState(n), n))
            return abs(thrown.angleTo(target))
        }
        // A slow thin cut with draw and running side spin, where plain fixed-point steps converge slowly.
        val target = Vec2(1.0, 0.0)
        val dir = target.rotate(-68.7 * PI / 180.0)
        val v = 1.31
        val hard = BallState(Vec2.ZERO, dir * v, dir * (-0.12 * v), 1.03)
        assertTrue(residual(hard, target) < 1e-6, "residual ${residual(hard, target)}")
        val random = Random(5)
        repeat(300) {
            val cut = random.nextDouble(-80.0, 80.0) * PI / 180.0
            val speed = random.nextDouble(0.2, 6.0)
            val d = target.rotate(-cut)
            val state = BallState(Vec2.ZERO, d * speed, d * (random.nextDouble(-1.0, 1.0) * speed), random.nextDouble(-2.0, 2.0))
            assertTrue(residual(state, target) < 1e-6, "cut ${cut * 180 / PI}, speed $speed")
        }
    }

    @Test
    fun angularVelocityHelpersFollowTheSpinConvention() {
        // w = R * (omegaY, -omegaX); side spin is R * omegaZ.
        val s = BallState(Vec2.ZERO, spinVelocity = Vec2(0.3, -0.6), sideSpinSurfaceSpeedMps = 0.9)
        assertEquals(0.6 / r, s.omegaX(r), 1e-12)
        assertEquals(0.3 / r, s.omegaY(r), 1e-12)
        assertEquals(0.9 / r, s.omegaZ(r), 1e-12)
        // A ball rolling along +x turns about the +y axis.
        assertTrue(BallState.rolling(Vec2.ZERO, Vec2(1.0, 0.0)).omegaY(r) > 0.0)
    }

    @Test
    fun timeToTravelStraightMatchesTheRollingLaw() {
        val rolling = BallState.rolling(Vec2.ZERO, Vec2(0.8, 0.0))
        val a = muR * g
        val d = 0.5
        val expected = (0.8 - sqrt(0.8 * 0.8 - 2.0 * a * d)) / a
        assertEquals(expected, assertNotNull(motion.timeToTravelStraight(rolling, d)), 1e-12)
        assertEquals(0.0, motion.timeToTravelStraight(rolling, 0.0))
        assertNull(motion.timeToTravelStraight(rolling, 0.8 * 0.8 / (2.0 * a) + 0.01), "it stops first")
        assertNull(motion.timeToTravelStraight(BallState(Vec2.ZERO), 0.1))
    }
}
