package com.runout.engine.profile

import com.runout.engine.model.Ball
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAim
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The fitted personal aim error: [aimErrorStdRad] is `sigma_aim` (the cue-line spread at
 * [PlayerProfile.REFERENCE_STROKE_SPEED_MPS]) and [speedAccuracySlope] is `beta`, both the maximum a posteriori values on
 * the fitting grid; [aimErrorLowRad]..[aimErrorHighRad] is the 90 % profile-likelihood interval of `sigma_aim`
 * ([lowAtGridEdge] / [highAtGridEdge] say that an end of it is the end of the grid, so the interval is cut there);
 * [recordCount] is the number of made or missed records the fit used and [madeCount] how many of them were made.
 */
data class AimErrorFit(
    val aimErrorStdRad: Double,
    val speedAccuracySlope: Double,
    val aimErrorLowRad: Double,
    val aimErrorHighRad: Double,
    val lowAtGridEdge: Boolean,
    val highAtGridEdge: Boolean,
    val recordCount: Int,
    val madeCount: Int,
)

/**
 * Maximum a posteriori fit of the personal aim error `(sigma_aim, beta)` to made and missed shots (the speed-accuracy law
 * of [PlayerProfile.cueLineSpreadAt], after Schmidt et al. 1979).
 *
 * **Model.** Shot `i` is made with probability `P_i(sigma_aim, beta)`, the planner's make probability
 * ([ExecutionErrorModel.makeProbability]) of the stroke it planned (the layout before the shot, the target, pocket, speed
 * and tip of the record) for a player with that error, clamped to `[0.001, 0.999]` so that no single shot can rule a value
 * out; shots are independent. The log-likelihood is `sum y ln P + (1 - y) ln (1 - P)`.
 *
 * **Priors.** `ln sigma_aim ~ N(ln sigma_questionnaire, 0.5^2)` and `beta ~ N(0.5, 0.25^2)` truncated to `[0, 1.5]`.
 *
 * **Optimiser.** The posterior is evaluated on a grid: `sigma_aim` at 31 log-spaced values in `[0.0006, 0.012]` rad
 * (steps of about 10.5 %) and `beta` in `{0, 0.25, 0.5, 0.75, 1.0, 1.25}`; the largest is the MAP. The interval for
 * `sigma_aim` is the set of grid values whose profile (the best `beta` for each) has a deviance `2 (max - profile)` of at
 * most 2.706, the 90 % point of a chi-squared with one degree of freedom (Wilks 1938; profile-likelihood intervals,
 * Venzon and Moolgavkar 1988), with the ends found by linear interpolation of the deviance in `ln sigma_aim`. The
 * profile is of the posterior, so with a prior this weak it is the likelihood interval pulled slightly toward the
 * questionnaire value.
 *
 * **Why it is cheap.** The cue-line angles that pot the ball do not depend on the player's error, and the planner's make
 * probability is, at each of three speed nodes, a sum of normal masses of those intervals
 * ([ExecutionErrorModel.makeProbabilityOfNodes]). The speed nodes themselves depend on `sigma_aim` (the speed error is
 * tied to it, [ExecutionErrorModel.speedErrorFraction]) and not on `beta`: the intervals are computed once for each
 * distinct node of each shot and every grid candidate then costs a few normal distribution function evaluations. The
 * probabilities are exactly those of [ExecutionErrorModel.makeProbability] for a profile at the grid values.
 *
 * **Assumptions** (stated because the fit is only as good as they are): the player played the planned stroke at the
 * planned speed and tip, so that every other cause of a miss (a speed that ran off, a different tip, a bad stance) is
 * counted into the fitted spread; the shots recorded are not selected by their outcome (a player who skips the question
 * after a miss would bias the fit toward steadiness); the table's pockets and cloth are those passed in; shots are
 * independent. With fewer than [MIN_RECORDS] made or missed records it returns `null`.
 *
 * **Weights.** The fit of prepared shots can weight each shot's log-likelihood term (see [fitShots]); [RunoutRating] uses
 * that to let newer shots count more. [fit] itself counts every shot once.
 */
object AimErrorEstimator {
    const val MIN_RECORDS: Int = 20

    const val SIGMA_MIN_RAD: Double = 0.0006
    const val SIGMA_MAX_RAD: Double = 0.012
    const val SIGMA_STEPS: Int = 31
    val SLOPES: List<Double> = listOf(0.0, 0.25, 0.5, 0.75, 1.0, 1.25)

    const val PRIOR_LN_SIGMA_SD: Double = 0.5
    const val PRIOR_SLOPE_MEAN: Double = 0.5
    const val PRIOR_SLOPE_SD: Double = 0.25
    const val PRIOR_SLOPE_MAX: Double = 1.5

    /** Probabilities are held to `[PROBABILITY_FLOOR, 1 - PROBABILITY_FLOOR]` in the likelihood. */
    const val PROBABILITY_FLOOR: Double = 0.001

    /** The 90 % point of a chi-squared distribution with one degree of freedom. */
    const val DEVIANCE_90: Double = 2.705543454095404

    /** The `sigma_aim` value of grid index [index] (`0 until` [SIGMA_STEPS]). */
    fun sigmaAt(index: Int): Double =
        SIGMA_MIN_RAD * (SIGMA_MAX_RAD / SIGMA_MIN_RAD).pow(index.toDouble() / (SIGMA_STEPS - 1))

    /** The grid index whose [sigmaAt] is nearest to [sigma] on the log scale, clamped to the grid. */
    internal fun sigmaIndexOf(sigma: Double): Int {
        val position = ln(sigma / SIGMA_MIN_RAD) / ln(SIGMA_MAX_RAD / SIGMA_MIN_RAD) * (SIGMA_STEPS - 1)
        return if (position.isNaN()) 0 else position.roundToInt().coerceIn(0, SIGMA_STEPS - 1)
    }

    /**
     * The fit to [records] (those with a recorded outcome), with `sigma_aim`'s prior centred on
     * [questionnaireAimErrorStdRad] (the profile's value from the quick-start questions). [tableFor] gives each record's
     * table and [shaftType] the player's cue shaft (it sets the squirt the planned aim allows for).
     */
    fun fit(
        records: List<ShotAttemptRecord>,
        questionnaireAimErrorStdRad: Double,
        tableFor: (ShotAttemptRecord) -> TableSpec = { it.nominalTable() },
        shaftType: ShaftType = ShaftType.STANDARD,
    ): AimErrorFit? {
        val shots = records.filter { it.made != null }.mapNotNull { prepare(it, tableFor(it), shaftType) }
        if (shots.size < MIN_RECORDS) return null
        return fitShots(shots, questionnaireAimErrorStdRad)
    }

    /**
     * The fit to [shots] that are already prepared. [weights], when given, holds one non-negative weight per shot (in the
     * order of [shots]) that multiplies that shot's term of the log-likelihood; the prior is not weighted. Without
     * weights every shot counts once, which is the fit of [fit]. [AimErrorFit.recordCount] and
     * [AimErrorFit.madeCount] are always plain counts of the shots.
     */
    internal fun fitShots(
        shots: List<PreparedShot>,
        questionnaireAimErrorStdRad: Double,
        weights: DoubleArray? = null,
    ): AimErrorFit {
        require(weights == null || weights.size == shots.size) { "one weight per shot" }
        val centre = ln(questionnaireAimErrorStdRad.takeIf { it > 0.0 } ?: PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD)
        val profiles = Array(SIGMA_STEPS) { j ->
            Array(SLOPES.size) { k -> PlayerProfile(aimErrorStdRad = sigmaAt(j), speedAccuracySlope = SLOPES[k]) }
        }
        val logPosterior = Array(SIGMA_STEPS) { DoubleArray(SLOPES.size) }
        for (j in 0 until SIGMA_STEPS) {
            val priorSigma = -0.5 * ((ln(sigmaAt(j)) - centre) / PRIOR_LN_SIGMA_SD).let { it * it }
            for (k in SLOPES.indices) {
                var logLikelihood = 0.0
                for ((i, shot) in shots.withIndex()) {
                    val p = shot.probability(j, profiles[j][k]).coerceIn(PROBABILITY_FLOOR, 1.0 - PROBABILITY_FLOOR)
                    val term = if (shot.made) ln(p) else ln(1.0 - p)
                    logLikelihood += if (weights == null) term else weights[i] * term
                }
                val priorSlope = -0.5 * ((SLOPES[k] - PRIOR_SLOPE_MEAN) / PRIOR_SLOPE_SD).let { it * it }
                logPosterior[j][k] = logLikelihood + priorSigma + priorSlope
            }
        }

        var bestJ = 0
        var bestK = 0
        for (j in 0 until SIGMA_STEPS) for (k in SLOPES.indices) {
            if (logPosterior[j][k] > logPosterior[bestJ][bestK]) {
                bestJ = j
                bestK = k
            }
        }
        val best = logPosterior[bestJ][bestK]
        val deviance = DoubleArray(SIGMA_STEPS) { j -> 2.0 * (best - logPosterior[j].max()) }

        var lowIndex = bestJ
        while (lowIndex > 0 && deviance[lowIndex - 1] <= DEVIANCE_90) lowIndex--
        var highIndex = bestJ
        while (highIndex < SIGMA_STEPS - 1 && deviance[highIndex + 1] <= DEVIANCE_90) highIndex++
        val lowAtEdge = lowIndex == 0
        val highAtEdge = highIndex == SIGMA_STEPS - 1
        val low = if (lowAtEdge) sigmaAt(0) else crossing(lowIndex, lowIndex - 1, deviance)
        val high = if (highAtEdge) sigmaAt(SIGMA_STEPS - 1) else crossing(highIndex, highIndex + 1, deviance)
        return AimErrorFit(
            aimErrorStdRad = sigmaAt(bestJ),
            speedAccuracySlope = SLOPES[bestK],
            aimErrorLowRad = low,
            aimErrorHighRad = high,
            lowAtGridEdge = lowAtEdge,
            highAtGridEdge = highAtEdge,
            recordCount = shots.size,
            madeCount = shots.count { it.made },
        )
    }

    /** `sigma_aim` at which the deviance reaches [DEVIANCE_90] between grid index [inside] (below it) and [outside] (above it). */
    private fun crossing(inside: Int, outside: Int, deviance: DoubleArray): Double {
        val fraction = (DEVIANCE_90 - deviance[inside]) / (deviance[outside] - deviance[inside])
        val logSigma = ln(sigmaAt(inside)) + fraction * (ln(sigmaAt(outside)) - ln(sigmaAt(inside)))
        return exp(logSigma)
    }

    /**
     * The records among [records] that [fit] counts: those with a recorded outcome whose planned shot can be rebuilt on
     * their table ([tableFor]) as a playable pot. Cheap (no probabilities are worked out), so a screen can show how close
     * the player is to the [MIN_RECORDS] a fit needs.
     */
    fun usableRecords(
        records: List<ShotAttemptRecord>,
        tableFor: (ShotAttemptRecord) -> TableSpec = { it.nominalTable() },
        shaftType: ShaftType = ShaftType.STANDARD,
    ): List<ShotAttemptRecord> = records.filter { rebuild(it, tableFor(it), shaftType) != null }

    /** A recorded stroke rebuilt as a playable pot: everything the fit needs before it works out any probability. */
    private class Rebuilt(
        val made: Boolean,
        val layout: TableLayout,
        val target: Ball,
        val cueRadiusMeters: Double,
        val pocket: PocketSpec,
        val geometric: GhostBallAim,
        val speed: Double,
        val tip: TipOffset,
    )

    /**
     * The planned stroke of [record] on [table] rebuilt, or `null` when it cannot be (no outcome, the balls are missing
     * from the layout, or the planned pot is no longer a playable aim).
     */
    private fun rebuild(record: ShotAttemptRecord, table: TableSpec, shaftType: ShaftType): Rebuilt? {
        val made = record.made ?: return null
        val planned = record.planned
        val layout = record.layoutBefore.toLayout(table)
        val cue = layout.cueBall() ?: return null
        val target = layout.ballById(planned.targetBallId) ?: return null
        val pocket = record.plannedPocket(table) ?: return null
        val aim = GhostBallAiming.computeAimGeometry(cue, target, pocket, layout.balls)
        if (!aim.isShotPlayable) return null
        val tip = TipOffset(sideRatio = planned.tipSide, verticalRatio = planned.tipVertical)
        val speed = planned.cueSpeedMps
        val geometric = SpinPhysics.solveCompensatedAim(
            aim, cue.radiusMeters, target.radiusMeters, speed, tip, shaftType, table,
        )?.geometricAim ?: return null
        if (!geometric.isShotPlayable) return null
        return Rebuilt(made, layout, target, cue.radiusMeters, pocket, geometric, speed, tip)
    }

    /**
     * The planned stroke of [record] on [table] prepared for the fit, or `null` when it cannot be rebuilt (the balls are
     * missing from the layout, or the planned pot is no longer a playable aim) or has no outcome.
     */
    internal fun prepare(record: ShotAttemptRecord, table: TableSpec, shaftType: ShaftType): PreparedShot? {
        val rebuilt = rebuild(record, table, shaftType) ?: return null
        val made = rebuilt.made
        val layout = rebuilt.layout
        val target = rebuilt.target
        val pocket = rebuilt.pocket
        val geometric = rebuilt.geometric
        val speed = rebuilt.speed
        val tip = rebuilt.tip
        val windows = PocketEntry.Cache.shared(table)
        val nodes = Array(SIGMA_STEPS) { j ->
            val speedFraction = ExecutionErrorModel.speedErrorFraction(PlayerProfile(aimErrorStdRad = sigmaAt(j)))
            ExecutionErrorModel.makeSpeedNodes(
                table, target, rebuilt.cueRadiusMeters, pocket, geometric, speed, tip, speedFraction, layout.balls, windows,
            )
        }
        val judgement = ExecutionErrorModel.sideSpinJudgementRad(shaftType, geometric, speed, tip, table)
        return PreparedShot(made, speed, judgement, nodes)
    }

    /**
     * A recorded stroke with everything about it that does not depend on the player's error worked out: its [made]
     * outcome, the planned [speedMps], the side-spin [judgement] and, for each grid value of `sigma_aim`, the nodes of
     * the speed-error integral with their cue-line intervals.
     */
    internal class PreparedShot(
        val made: Boolean,
        val speedMps: Double,
        val judgement: Double,
        private val nodesBySigma: Array<List<ExecutionErrorModel.MakeSpeedNode>>,
    ) {
        /**
         * The make probability of the stroke for the grid value [sigmaIndex] of `sigma_aim` and the slope of [profile]
         * (whose aim error must be [sigmaAt] of [sigmaIndex]): the planner's value for that profile.
         */
        fun probability(sigmaIndex: Int, profile: PlayerProfile): Double {
            val cueLineError = ExecutionErrorModel.combineCueLineError(profile.cueLineSpreadAt(speedMps), judgement)
            return ExecutionErrorModel.makeProbabilityOfNodes(nodesBySigma[sigmaIndex], cueLineError)
        }
    }
}
