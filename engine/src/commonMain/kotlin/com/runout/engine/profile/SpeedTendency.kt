package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The effective speed ratio of one made shot: [ratio] is the factor `s` on the planned speed at which the same stroke
 * leaves the cue ball where it stopped, to within [residualMeters].
 */
data class SpeedRatioResult(val ratio: Double, val residualMeters: Double)

/**
 * How much faster or slower than planned the player's strokes ran, shot by shot.
 *
 * For a made shot with a recorded cue-ball rest, the planned stroke (the aim the planner computes from the layout before
 * the shot, the planned tip) is simulated at the speeds `s * v`, `s` from [MIN_RATIO] to [MAX_RATIO], with the same
 * simulation the planner uses for a candidate stroke ([TableCollisionSimulator.simulatePostImpact] on the
 * spin-compensated aim of [SpinPhysics.solveCompensatedAim], keeping its geometric pot line as the planners do). The
 * rest `rest(s)` is the cue ball's place in the resulting layout. An [SCAN_POINTS]-point scan finds the best speed and a
 * golden-section search refines it between its two neighbours, minimising `|rest(s) - actual rest|`.
 *
 * The shot is accepted only when
 * 1. the planned stroke pots the target in the planned pocket without scratching at the speed tried (a candidate that
 *    does not is not a stroke that produced this outcome),
 * 2. the best residual is at most [MAX_RESIDUAL_METERS] (a larger one means the cue ball took another path: a different
 *    contact, spin, or a ball in the way), and
 * 3. the rest responds to speed: it moves by at least [MIN_REST_TRAVEL_METERS] over the scan, that is about 3 cm for a
 *    change of 0.1 in the ratio, which is the size of a placement error of the balls (a centre-ball shot that leaves the
 *    cue ball close to the contact says little about speed).
 *
 * Assumptions: the player aimed the planned line with the planned tip and the table's cloth is the one passed in; with
 * the wrong cloth the ratio absorbs the difference, which is why a ratio belongs to a table ([SpeedTendency]).
 */
object EffectiveSpeedRatioEstimator {
    const val MIN_RATIO: Double = 0.6
    const val MAX_RATIO: Double = 1.6
    const val SCAN_POINTS: Int = 11
    const val MAX_RESIDUAL_METERS: Double = 0.15
    const val MIN_REST_TRAVEL_METERS: Double = 0.30

    /** Width of the bracket at which the golden-section search stops. */
    private const val SEARCH_TOLERANCE: Double = 0.002

    private val GOLDEN: Double = (sqrt(5.0) - 1.0) / 2.0

    /**
     * The effective speed ratio of [record] on [table] for a player whose cue has [shaftType] (it changes the squirt that
     * the planned aim allows for), or `null` when the shot was not made, has no recorded cue-ball rest, cannot be
     * rebuilt from the record, or fails the acceptance rules above.
     */
    fun estimate(
        record: ShotAttemptRecord,
        table: TableSpec,
        shaftType: ShaftType = ShaftType.STANDARD,
    ): SpeedRatioResult? {
        if (record.made != true) return null
        val actual = record.outcome.actualCueRest?.position ?: return null
        val planned = record.planned
        val layout = record.layoutBefore.toLayout(table)
        val cue = layout.cueBall() ?: return null
        val target = layout.ballByNumber(planned.targetBall) ?: return null
        val pocket = record.plannedPocket(table) ?: return null
        val aim = GhostBallAiming.computeAimGeometry(cue, target, pocket, layout.balls)
        if (!aim.isShotPlayable) return null
        val tip = TipOffset(sideRatio = planned.tipSide, verticalRatio = planned.tipVertical)
        val plannedSpeed = planned.cueSpeedMps
        val compensated = SpinPhysics.solveCompensatedAim(
            aim, cue.radiusMeters, target.radiusMeters, plannedSpeed, tip, shaftType, table,
        ) ?: return null

        fun restAt(ratio: Double): Vec2? {
            val simulation = TableCollisionSimulator.simulatePostImpact(
                layout = layout,
                targetBall = target,
                aim = compensated.geometricAim,
                cueSpeedMps = ratio * plannedSpeed,
                tip = tip,
            )
            if (!ExecutionErrorModel.pottedAsIntended(simulation, pocket)) return null
            if (simulation.cueBallTrajectory.hitsScratchPocket != null) return null
            return simulation.resultingLayout.cueBall()?.position
        }

        fun residualAt(ratio: Double): Double = restAt(ratio)?.distanceTo(actual) ?: Double.POSITIVE_INFINITY

        val step = (MAX_RATIO - MIN_RATIO) / (SCAN_POINTS - 1)
        val rests = ArrayList<Vec2?>(SCAN_POINTS)
        var bestRatio = Double.NaN
        var bestResidual = Double.POSITIVE_INFINITY
        for (i in 0 until SCAN_POINTS) {
            val ratio = MIN_RATIO + step * i
            val rest = restAt(ratio)
            rests += rest
            val residual = rest?.distanceTo(actual) ?: Double.POSITIVE_INFINITY
            if (residual < bestResidual) {
                bestResidual = residual
                bestRatio = ratio
            }
        }
        if (bestResidual.isInfinite()) return null

        var lo = max(MIN_RATIO, bestRatio - step)
        var hi = min(MAX_RATIO, bestRatio + step)
        var x1 = hi - GOLDEN * (hi - lo)
        var x2 = lo + GOLDEN * (hi - lo)
        var f1 = residualAt(x1)
        var f2 = residualAt(x2)
        while (hi - lo > SEARCH_TOLERANCE) {
            if (f1 <= f2) {
                hi = x2
                x2 = x1
                f2 = f1
                x1 = hi - GOLDEN * (hi - lo)
                f1 = residualAt(x1)
            } else {
                lo = x1
                x1 = x2
                f1 = f2
                x2 = lo + GOLDEN * (hi - lo)
                f2 = residualAt(x2)
            }
            if (f1 < bestResidual) {
                bestResidual = f1
                bestRatio = x1
            }
            if (f2 < bestResidual) {
                bestResidual = f2
                bestRatio = x2
            }
        }

        if (bestResidual > MAX_RESIDUAL_METERS) return null
        val reachable = rests.filterNotNull()
        var travel = 0.0
        for (a in reachable) for (b in reachable) travel = max(travel, a.distanceTo(b))
        if (travel < MIN_REST_TRAVEL_METERS) return null
        return SpeedRatioResult(bestRatio, bestResidual)
    }
}

/** How the player says a table rolls: slower or faster than a normal one. */
enum class TableSpeedFeel { SLOW, NORMAL, FAST }

/** One accepted effective speed ratio: [ratio] of a shot at [recordedAtEpochMs] on [tableKey], planned at [plannedSpeedMps]. */
data class SpeedRatioObservation(
    val tableKey: String,
    val recordedAtEpochMs: Long,
    val ratio: Double,
    val plannedSpeedMps: Double,
)

/**
 * The speed tendency over a set of accepted shots: [medianRatio] is the median of the ratios (taken on `ln s`, so the
 * middle of two is their geometric mean), [count] the shots, [intervalLow]..[intervalHigh] the notch interval
 * `median +- 1.58 * IQR / sqrt(n)` of McGill, Tukey and Larsen (1978), "Variations of box plots", *The American
 * Statistician* 32(1), 12-16, computed on `ln s` and mapped back, and [medianPlannedSpeedMps] the median planned speed of
 * those shots (what an example in a sentence is based on).
 */
data class SpeedEstimate(
    val medianRatio: Double,
    val count: Int,
    val intervalLow: Double,
    val intervalHigh: Double,
    val medianPlannedSpeedMps: Double,
) {
    /**
     * Whether the tendency is worth advice: at least [SpeedTendency.MIN_COUNT_FOR_ADVICE] shots and a median at least
     * [SpeedTendency.ADVICE_THRESHOLD] away from 1.
     */
    val isNotable: Boolean
        get() = count >= SpeedTendency.MIN_COUNT_FOR_ADVICE &&
            abs(medianRatio - 1.0) >= SpeedTendency.ADVICE_THRESHOLD - 1e-12
}

/**
 * The part of a speed tendency that belongs to the player and the part that belongs to each table.
 * [separated] is `false` when only the combined effect per table is known (one uncalibrated table): then [playerRatio]
 * is `null` and [tableRatios] holds each table's combined ratio. Otherwise [playerRatio] is the player's factor
 * (`exp(b_player)`) and [tableRatios] each table's own factor (`exp(b_table)`), so that a shot on a table runs at about
 * their product.
 */
data class SpeedAttribution(
    val separated: Boolean,
    val playerRatio: Double?,
    val tableRatios: Map<String, Double>,
)

/**
 * Speed tendency of a player: [overall] and [byTable] estimates over the last [WINDOW] accepted shots of each, and the
 * [attribution] between player and tables. [accepted] and [rejected] count the made shots that did and did not give an
 * effective speed ratio (see [EffectiveSpeedRatioEstimator]).
 *
 * **Attribution.** Player and table are confounded on one table: the data only gives their sum. The model is
 * `ln s = b_player + b_table + e` with `e` the shot-to-shot noise (taken as the pooled robust spread of the tables'
 * `ln s`, at least [MIN_NOISE_SD]) and the independent priors (Gaussian, as a penalised least squares)
 *
 * - `b_player ~ N(0, 0.15^2)`,
 * - `b_table ~ N(prior_t, 0.10^2)`, with `prior_t = ln 1.15` when the player says the table rolls fast, `ln 0.87` slow and
 *   0 otherwise,
 * - `b_table ~ N(0, 0.03^2)` for a table with a calibrated profile (its cloth is then measured, so the table's own effect
 *   is small whatever was said).
 *
 * With two or more tables with at least [MIN_COUNT_FOR_TABLE] accepted shots the maximum a posteriori values solve the
 * normal equations of that least squares on the tables' medians (each carrying the variance `noise^2 / n_t`). With one
 * table the combined value is all there is, and the player's share is reported only when that table is calibrated.
 * The priors are estimates, not measurements: they decide how a table's total is split, and the split is only as good as
 * what the player said about the table.
 */
data class SpeedTendency(
    val overall: SpeedEstimate?,
    val byTable: Map<String, SpeedEstimate>,
    val attribution: SpeedAttribution?,
    val accepted: Int,
    val rejected: Int,
) {
    companion object {
        /** Number of most recent accepted shots a tendency is taken over. */
        const val WINDOW: Int = 30

        /** Fewest accepted shots for advice. */
        const val MIN_COUNT_FOR_ADVICE: Int = 8

        /** `|median s - 1|` from which a tendency is advised on. */
        const val ADVICE_THRESHOLD: Double = 0.08

        /** Fewest accepted shots on a table for it to enter the attribution. */
        const val MIN_COUNT_FOR_TABLE: Int = 5

        /** Smallest shot-to-shot spread of `ln s` assumed in the attribution. */
        const val MIN_NOISE_SD: Double = 0.03

        const val PLAYER_PRIOR_SD: Double = 0.15
        const val TABLE_PRIOR_SD: Double = 0.10
        const val CALIBRATED_TABLE_PRIOR_SD: Double = 0.03
        val FAST_TABLE_PRIOR: Double = ln(1.15)
        val SLOW_TABLE_PRIOR: Double = ln(0.87)

        /** Key of the shots played on a table that was never saved. */
        const val UNSAVED_TABLE_KEY: String = "(unsaved)"

        private const val NOTCH_FACTOR: Double = 1.58
        private const val IQR_TO_SD: Double = 1.349

        /** The tendency of [records] on a table that is the same for every record (the table of the record is not read). */
        fun of(
            records: List<ShotAttemptRecord>,
            table: TableSpec,
            feedback: Map<String, TableSpeedFeel> = emptyMap(),
            calibratedTableIds: Set<String> = emptySet(),
            shaftType: ShaftType = ShaftType.STANDARD,
        ): SpeedTendency = of(records, { table }, feedback, calibratedTableIds, shaftType)

        /**
         * The tendency of [records]: every record is run through [EffectiveSpeedRatioEstimator] on the table
         * [tableFor] gives it, then [fromObservations]. [feedback] is what the player said of each table (by table id)
         * and [calibratedTableIds] the tables that have a calibrated profile.
         */
        fun of(
            records: List<ShotAttemptRecord>,
            tableFor: (ShotAttemptRecord) -> TableSpec = { it.nominalTable() },
            feedback: Map<String, TableSpeedFeel> = emptyMap(),
            calibratedTableIds: Set<String> = emptySet(),
            shaftType: ShaftType = ShaftType.STANDARD,
        ): SpeedTendency {
            val observations = ArrayList<SpeedRatioObservation>()
            var rejected = 0
            for (record in records) {
                if (record.made != true) continue
                val result = EffectiveSpeedRatioEstimator.estimate(record, tableFor(record), shaftType)
                if (result == null) {
                    rejected++
                } else {
                    observations += SpeedRatioObservation(
                        tableKey = record.tableProfileId ?: UNSAVED_TABLE_KEY,
                        recordedAtEpochMs = record.recordedAtEpochMs,
                        ratio = result.ratio,
                        plannedSpeedMps = record.planned.cueSpeedMps,
                    )
                }
            }
            return fromObservations(observations, feedback, calibratedTableIds, rejected)
        }

        /** The tendency of accepted [observations]; see the class notes for the attribution and its inputs. */
        fun fromObservations(
            observations: List<SpeedRatioObservation>,
            feedback: Map<String, TableSpeedFeel> = emptyMap(),
            calibratedTableIds: Set<String> = emptySet(),
            rejected: Int = 0,
        ): SpeedTendency {
            val recentFirst = observations.sortedByDescending { it.recordedAtEpochMs }
            val perTable = recentFirst.groupBy { it.tableKey }.mapValues { (_, list) -> list.take(WINDOW) }
            val byTable = perTable.mapValues { (_, list) -> estimateOf(list) }
            return SpeedTendency(
                overall = if (observations.isEmpty()) null else estimateOf(recentFirst.take(WINDOW)),
                byTable = byTable,
                attribution = attribute(perTable, feedback, calibratedTableIds),
                accepted = observations.size,
                rejected = rejected,
            )
        }

        private fun estimateOf(observations: List<SpeedRatioObservation>): SpeedEstimate {
            val logs = observations.map { ln(it.ratio) }.sorted()
            val median = quantile(logs, 0.5)
            val iqr = quantile(logs, 0.75) - quantile(logs, 0.25)
            val half = NOTCH_FACTOR * iqr / sqrt(logs.size.toDouble())
            return SpeedEstimate(
                medianRatio = exp(median),
                count = logs.size,
                intervalLow = exp(median - half),
                intervalHigh = exp(median + half),
                medianPlannedSpeedMps = quantile(observations.map { it.plannedSpeedMps }.sorted(), 0.5),
            )
        }

        /** Linear-interpolation quantile (type 7 of Hyndman and Fan 1996) of the ascending [sorted]. */
        private fun quantile(sorted: List<Double>, p: Double): Double {
            if (sorted.isEmpty()) return Double.NaN
            val position = p * (sorted.size - 1)
            val below = position.toInt()
            val above = min(below + 1, sorted.size - 1)
            return sorted[below] + (position - below) * (sorted[above] - sorted[below])
        }

        private fun attribute(
            perTable: Map<String, List<SpeedRatioObservation>>,
            feedback: Map<String, TableSpeedFeel>,
            calibratedTableIds: Set<String>,
        ): SpeedAttribution? {
            val tables = perTable.filter { it.value.size >= MIN_COUNT_FOR_TABLE }
            if (tables.isEmpty()) return null
            val keys = tables.keys.sorted()
            val counts = keys.map { tables.getValue(it).size.toDouble() }
            val medians = keys.map { key -> quantile(tables.getValue(key).map { ln(it.ratio) }.sorted(), 0.5) }

            if (keys.size == 1) {
                val key = keys[0]
                if (key !in calibratedTableIds) {
                    return SpeedAttribution(false, null, mapOf(key to exp(medians[0])))
                }
            }

            val noise = max(MIN_NOISE_SD, pooledSpread(keys.map { tables.getValue(it) }))
            val priorMean = DoubleArray(keys.size)
            val priorSd = DoubleArray(keys.size)
            keys.forEachIndexed { i, key ->
                if (key in calibratedTableIds) {
                    priorMean[i] = 0.0
                    priorSd[i] = CALIBRATED_TABLE_PRIOR_SD
                } else {
                    priorMean[i] = when (feedback[key]) {
                        TableSpeedFeel.FAST -> FAST_TABLE_PRIOR
                        TableSpeedFeel.SLOW -> SLOW_TABLE_PRIOR
                        else -> 0.0
                    }
                    priorSd[i] = TABLE_PRIOR_SD
                }
            }

            // Unknowns: b_player, b_table_1 .. b_table_T. Normal equations of the penalised least squares.
            val size = keys.size + 1
            val matrix = Array(size) { DoubleArray(size) }
            val rhs = DoubleArray(size)
            val noiseVariance = noise * noise
            matrix[0][0] += 1.0 / (PLAYER_PRIOR_SD * PLAYER_PRIOR_SD)
            for (i in keys.indices) {
                val weight = counts[i] / noiseVariance
                matrix[0][0] += weight
                matrix[0][i + 1] += weight
                matrix[i + 1][0] += weight
                matrix[i + 1][i + 1] += weight + 1.0 / (priorSd[i] * priorSd[i])
                rhs[0] += weight * medians[i]
                rhs[i + 1] += weight * medians[i] + priorMean[i] / (priorSd[i] * priorSd[i])
            }
            val solution = solve(matrix, rhs) ?: return null
            return SpeedAttribution(
                separated = true,
                playerRatio = exp(solution[0]),
                tableRatios = keys.indices.associate { keys[it] to exp(solution[it + 1]) },
            )
        }

        /** The within-table spread of `ln s` pooled over [tables], from each table's IQR (`IQR / 1.349` is a normal's sd). */
        private fun pooledSpread(tables: List<List<SpeedRatioObservation>>): Double {
            var weighted = 0.0
            var degrees = 0
            for (table in tables) {
                if (table.size < 2) continue
                val logs = table.map { ln(it.ratio) }.sorted()
                val sd = (quantile(logs, 0.75) - quantile(logs, 0.25)) / IQR_TO_SD
                weighted += (logs.size - 1) * sd * sd
                degrees += logs.size - 1
            }
            return if (degrees > 0) sqrt(weighted / degrees) else 0.0
        }

        /** Solves `matrix * x = rhs` by Gaussian elimination with partial pivoting; `null` when it is singular. */
        private fun solve(matrix: Array<DoubleArray>, rhs: DoubleArray): DoubleArray? {
            val n = rhs.size
            val a = Array(n) { matrix[it].copyOf() }
            val b = rhs.copyOf()
            for (column in 0 until n) {
                var pivot = column
                for (row in column + 1 until n) if (abs(a[row][column]) > abs(a[pivot][column])) pivot = row
                if (abs(a[pivot][column]) < 1e-12) return null
                val swapRow = a[column]
                a[column] = a[pivot]
                a[pivot] = swapRow
                val swapValue = b[column]
                b[column] = b[pivot]
                b[pivot] = swapValue
                for (row in column + 1 until n) {
                    val factor = a[row][column] / a[column][column]
                    for (k in column until n) a[row][k] -= factor * a[column][k]
                    b[row] -= factor * b[column]
                }
            }
            val x = DoubleArray(n)
            for (row in n - 1 downTo 0) {
                var sum = b[row]
                for (k in row + 1 until n) sum -= a[row][k] * x[k]
                x[row] = sum / a[row][row]
            }
            return x
        }
    }
}
