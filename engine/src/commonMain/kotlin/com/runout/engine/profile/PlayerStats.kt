package com.runout.engine.profile

import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketKind
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import kotlin.math.sqrt

/** A confidence interval for a proportion. */
data class ProportionInterval(val low: Double, val high: Double)

/**
 * Confidence interval for a binomial proportion after Wilson (1927), "Probable inference, the law of succession, and
 * statistical inference", *Journal of the American Statistical Association* 22(158), 209-212. For `k` successes in `n`
 * trials and the normal quantile `z`, with `p = k / n`:
 *
 * > centre = (p + z^2 / 2n) / (1 + z^2 / n),   half-width = z * sqrt(p (1 - p) / n + z^2 / 4n^2) / (1 + z^2 / n)
 *
 * It stays inside `0..1` and is not degenerate at `k = 0` or `k = n`, which is why it is used for the small counts here.
 */
object BinomialInterval {
    /** The two-sided 90 % normal quantile (`z` with 5 % in each tail). */
    const val Z_90: Double = 1.6448536269514722

    /** The Wilson interval of [successes] in [trials] at the normal quantile [z]; `0..1` when there are no trials. */
    fun wilson(successes: Int, trials: Int, z: Double = Z_90): ProportionInterval {
        if (trials <= 0) return ProportionInterval(0.0, 1.0)
        val n = trials.toDouble()
        val p = successes.toDouble() / n
        val z2 = z * z
        val denominator = 1.0 + z2 / n
        val centre = (p + z2 / (2.0 * n)) / denominator
        val half = z * sqrt(p * (1.0 - p) / n + z2 / (4.0 * n * n)) / denominator
        return ProportionInterval((centre - half).coerceAtLeast(0.0), (centre + half).coerceAtMost(1.0))
    }
}

/** Whether a row of statistics is clearly below ([WEAK]) or above ([STRONG]) what the planner expected, or neither. */
enum class StatFlag { WEAK, STRONG, NONE }

/**
 * Attempts, makes and what was expected for one [key] (a group, a band, a spin class, ...).
 *
 * [attempts] is `n`, [made] is `k`, [expectedMade] is `e`, the sum of the planned make probabilities. [makeRate] is
 * `k / n`, [expectedRate] is `e / n`, [ratio] is `r = k / e` (`null` when nothing was expected) and
 * [intervalLow]..[intervalHigh] the Wilson 90 % interval of `k / n` ([BinomialInterval]). [flag] is the rule of
 * [PlayerStatsAggregator.flagOf].
 */
data class StatRow<K>(
    val key: K,
    val attempts: Int,
    val made: Int,
    val expectedMade: Double,
    val intervalLow: Double,
    val intervalHigh: Double,
    val flag: StatFlag,
) {
    val makeRate: Double get() = if (attempts > 0) made.toDouble() / attempts else 0.0
    val expectedRate: Double get() = if (attempts > 0) expectedMade / attempts else 0.0
    val ratio: Double? get() = if (expectedMade > RATIO_MIN_EXPECTED) made / expectedMade else null

    private companion object {
        const val RATIO_MIN_EXPECTED = 1e-9
    }
}

/**
 * Position play over the made shots whose table after the shot is known: [evaluated] is the number of shots counted and
 * [held] how many left the next ball at least [PlayerStatsAggregator.POSITION_HELD_FRACTION] as makeable as planned.
 * [rate] is `held / evaluated`, [intervalLow]..[intervalHigh] its Wilson 90 % interval and [expectedRate] the share of
 * the next shot's chance the planner expected to keep (see [PlayerStatsAggregator]); `null` without planned values.
 */
data class PositionStats(
    val evaluated: Int,
    val held: Int,
    val rate: Double?,
    val intervalLow: Double,
    val intervalHigh: Double,
    val expectedRate: Double?,
)

/**
 * The statistics of a set of shot records: [overall], the 15 (cut, distance) [groups] (those with at least one shot),
 * the breakdowns by speed band, vertical spin, side spin, pocket and along-rail, [position], and
 * [mostAccurateUpToSpeedUnits], the top of the highest speed band that is made at least
 * [PlayerStatsAggregator.SPEED_BAND_MIN_RATIO] of what was expected over at least
 * [PlayerStatsAggregator.SPEED_BAND_MIN_ATTEMPTS] shots (`null` when no band qualifies). [skipped] counts the records
 * that count for nothing (the player skipped the question), and [fouls] the fouls among the shots that count.
 */
data class PlayerStats(
    val overall: StatRow<String>,
    val groups: List<StatRow<ShotGroup>>,
    val bySpeed: List<StatRow<SpeedBand>>,
    val bySpin: List<StatRow<SpinClass>>,
    val bySideSpin: List<StatRow<Boolean>>,
    val byPocket: List<StatRow<PocketKind>>,
    val byAlongRail: List<StatRow<Boolean>>,
    val position: PositionStats,
    val mostAccurateUpToSpeedUnits: Double?,
    val skipped: Int,
    val fouls: FoulSummary = FoulSummary(),
)

/**
 * The fouls among [shots] counted shots: [count] of them were fouls and [mostCommon] is the kind that was recorded more
 * often than every other kind, `null` when no foul was recorded or two kinds are tied for most. A made shot with a foul
 * is a foul here and still a made shot in the rows of [PlayerStats], because the ball dropped.
 */
data class FoulSummary(
    val count: Int = 0,
    val shots: Int = 0,
    val mostCommon: FoulKind? = null,
) {
    companion object {
        /** The summary of [counted], the records that count (the player said whether the shot was made). */
        fun of(counted: List<ShotAttemptRecord>): FoulSummary {
            val kinds = counted.mapNotNull { it.outcome.foul }
            val perKind = kinds.groupingBy { it }.eachCount()
            val top = perKind.values.maxOrNull()
            val leaders = perKind.filterValues { it == top }.keys
            return FoulSummary(count = kinds.size, shots = counted.size, mostCommon = leaders.singleOrNull())
        }
    }
}

/**
 * The value of the best next shot, for the position statistics: the best make probability, over the legal balls and
 * pockets, from [layout] under [rules] for a player of [profile].
 */
fun interface NextShotValue {
    fun bestMakeProbability(layout: TableLayout, rules: GameRulesState, profile: PlayerProfile): Double

    companion object {
        /**
         * The default: the largest [com.runout.engine.planner.ShotRecommendation.makeProbability] among
         * [OneShotPlanner.rankShots], `0` when there is no legal pot.
         */
        val RankShots: NextShotValue = NextShotValue { layout, rules, profile ->
            OneShotPlanner.rankShots(layout, rules, playerProfile = profile).maxOfOrNull { it.makeProbability } ?: 0.0
        }
    }
}

/**
 * Turns shot records into [PlayerStats].
 *
 * **What counts.** A record counts when the player said whether the shot was made (`made != null`); the others are
 * [PlayerStats.skipped]. All shots of a group are taken as independent trials whose success probability is the
 * planner's [PlannedShotSnapshot.plannedMakeProbability], which is the assumption behind the expected counts `e`: a
 * group made less often than `e` says the player is weaker than the model for that kind of shot, not that the model
 * is wrong.
 *
 * **Weak and strong** ([flagOf]). A group is weak when it has `n >= 8` shots and the upper end of its Wilson 90 %
 * interval is below the expected rate `e / n`, or `n >= 15` and `r = k / e < 0.8`; strong when `n >= 8` and the lower
 * end of the interval is above `e / n`, or `n >= 15` and `r > 1.2`. Nothing is flagged on fewer shots, and a row with
 * nothing expected has no ratio.
 *
 * **Position.** For a made shot whose [ShotOutcome.layoutAfter] and cue ball's rest are known, the next ball's best make
 * probability is computed from the cue ball where it stopped and from where the plan had put it
 * ([NextShotValue]), with the other balls where they are after the shot; the shot held position when the first is at
 * least [POSITION_HELD_FRACTION] (0.8) of the second. A shot with no next ball, or none makeable from the planned rest,
 * is not counted. Under 8-ball the group is taken from the ball potted. The expected rate is, as an approximation, the
 * mean over those shots of the planner's expected share of the next shot's chance that survives the cue ball's
 * scatter ([PlannedShotSnapshot.plannedPositionProbability] over the next ball's best make probability from the
 * planned rest, at most 1); the event "keeps 80 %" is a different one, so this is a reference, not an exact
 * probability, and the advice built on it ([TrainingAdvisor]) allows a 20 % margin and needs 15 shots.
 *
 * The next-shot value is computed with [NextShotValue.RankShots] by default, which runs the planner twice per record
 * and is the cost of this function; pass a cached [NextShotValue] to avoid it.
 */
object PlayerStatsAggregator {
    /** Fewest shots at which a group can be flagged by its interval. */
    const val FLAG_MIN_ATTEMPTS_INTERVAL: Int = 8

    /** Fewest shots at which a group can be flagged by its ratio. */
    const val FLAG_MIN_ATTEMPTS_RATIO: Int = 15

    /** A group is weak below this ratio of made to expected. */
    const val WEAK_RATIO: Double = 0.8

    /** A group is strong above this ratio of made to expected. */
    const val STRONG_RATIO: Double = 1.2

    /** A speed band has to be made at least this share of what was expected to count as accurate. */
    const val SPEED_BAND_MIN_RATIO: Double = 0.85

    /** Fewest shots in a speed band for it to count as accurate. */
    const val SPEED_BAND_MIN_ATTEMPTS: Int = 8

    /** Position is held when the next ball is at least this share as makeable as from the planned rest. */
    const val POSITION_HELD_FRACTION: Double = 0.8

    /** Planned next-ball values below this count as no next shot. */
    private const val MIN_NEXT_VALUE: Double = 1e-6

    /**
     * The statistics of [records]; with [filter], the id of a saved table, only the shots played on that table. [tableFor] gives the
     * table of a record (the default rebuilds it from the record, [nominalTable]); [nextShotValue] is the value of the
     * best next shot used for position.
     */
    fun aggregate(
        records: List<ShotAttemptRecord>,
        filter: String? = null,
        tableFor: (ShotAttemptRecord) -> TableSpec = { it.nominalTable() },
        nextShotValue: NextShotValue = NextShotValue.RankShots,
    ): PlayerStats {
        val selected = if (filter == null) records else records.filter { it.tableProfileId == filter }
        val counted = selected.filter { it.made != null }
        val typed = counted.map { it to ShotClassifier.classify(it) }

        fun <K> rows(keyOf: (ShotType) -> K, order: Comparator<K>): List<StatRow<K>> =
            typed.groupBy { keyOf(it.second) }
                .map { (key, group) -> row(key, group.map { it.first }) }
                .sortedWith { a, b -> order.compare(a.key, b.key) }

        val groups = rows({ it.group }, compareBy<ShotGroup> { it.cut.ordinal }.thenBy { it.distance.ordinal })
        val bySpeed = rows({ it.speed }, compareBy<SpeedBand> { it.ordinal })
        val mostAccurate = bySpeed
            .filter { it.attempts >= SPEED_BAND_MIN_ATTEMPTS && (it.ratio ?: 0.0) >= SPEED_BAND_MIN_RATIO }
            .maxByOrNull { it.key.ordinal }
            ?.let { ShotClassifier.speedBandTopUnits(it.key) }
        return PlayerStats(
            overall = row("overall", counted),
            groups = groups,
            bySpeed = bySpeed,
            bySpin = rows({ it.spin }, compareBy<SpinClass> { it.ordinal }),
            bySideSpin = rows({ it.sideSpin }, compareBy<Boolean> { it }),
            byPocket = rows({ it.pocket }, compareBy<PocketKind> { it.ordinal }),
            byAlongRail = rows({ it.alongRail }, compareBy<Boolean> { it }),
            position = position(counted, tableFor, nextShotValue),
            mostAccurateUpToSpeedUnits = mostAccurate,
            skipped = selected.size - counted.size,
            fouls = FoulSummary.of(counted),
        )
    }

    /** The row of [key] over [records] (all with a recorded outcome). */
    private fun <K> row(key: K, records: List<ShotAttemptRecord>): StatRow<K> {
        val n = records.size
        val k = records.count { it.made == true }
        val e = records.sumOf { it.planned.plannedMakeProbability.coerceIn(0.0, 1.0) }
        val interval = BinomialInterval.wilson(k, n)
        return StatRow(key, n, k, e, interval.low, interval.high, flagOf(n, k, e, interval))
    }

    /** The weak or strong flag of [attempts] shots with [made] makes where [expected] were expected; see the class notes. */
    fun flagOf(attempts: Int, made: Int, expected: Double, interval: ProportionInterval = BinomialInterval.wilson(made, attempts)): StatFlag {
        if (attempts < FLAG_MIN_ATTEMPTS_INTERVAL) return StatFlag.NONE
        val expectedRate = expected / attempts
        val ratio = if (expected > 1e-9 && attempts >= FLAG_MIN_ATTEMPTS_RATIO) made / expected else null
        return when {
            interval.high < expectedRate || (ratio != null && ratio < WEAK_RATIO) -> StatFlag.WEAK
            interval.low > expectedRate || (ratio != null && ratio > STRONG_RATIO) -> StatFlag.STRONG
            else -> StatFlag.NONE
        }
    }

    private fun position(
        counted: List<ShotAttemptRecord>,
        tableFor: (ShotAttemptRecord) -> TableSpec,
        nextShotValue: NextShotValue,
    ): PositionStats {
        var evaluated = 0
        var held = 0
        var retentionSum = 0.0
        var retentionCount = 0
        for (record in counted) {
            if (record.made != true) continue
            val values = nextBallValues(record, tableFor(record), nextShotValue) ?: continue
            val (actual, planned) = values
            if (planned < MIN_NEXT_VALUE) continue
            evaluated++
            if (actual >= POSITION_HELD_FRACTION * planned) held++
            record.planned.plannedPositionProbability?.let {
                retentionSum += (it / planned).coerceIn(0.0, 1.0)
                retentionCount++
            }
        }
        val interval = BinomialInterval.wilson(held, evaluated)
        return PositionStats(
            evaluated = evaluated,
            held = held,
            rate = if (evaluated > 0) held.toDouble() / evaluated else null,
            intervalLow = interval.low,
            intervalHigh = interval.high,
            expectedRate = if (retentionCount > 0) retentionSum / retentionCount else null,
        )
    }

    /**
     * The next ball's best make probability from the cue ball where it stopped and from where the plan had put it, for a
     * made shot of [record] on [table]; `null` when the record lacks the table after the shot, either rest, or has no
     * next ball (the game ball was potted, or no ball is left).
     */
    internal fun nextBallValues(
        record: ShotAttemptRecord,
        table: TableSpec,
        nextShotValue: NextShotValue,
    ): Pair<Double, Double>? {
        val after = record.outcome.layoutAfter ?: return null
        val plannedRest = record.planned.plannedCueRest ?: return null
        val actualRest = record.outcome.actualCueRest ?: after.spotOf(0) ?: return null
        val target = record.planned.targetBall
        val rulesBefore = GameRulesState(record.gameType)
        val targetId = record.planned.targetBallId
        val targetBall = record.layoutBefore.toLayout(table).ballById(targetId) ?: return null
        if (target == record.gameType.requiredEndBallNumber) return null
        val rulesAfter = MultiShotPlanner.rulesAfterPotting(rulesBefore, targetBall)

        val others = after.balls.filter { it.number != 0 && it.id != targetId }
        if (others.isEmpty()) return null
        fun layoutWithCueAt(rest: BallSpot): TableLayout =
            LayoutSnapshot(others + BallSpot(0, rest.x, rest.y)).toLayout(table)

        val profile = PlayerProfile(
            aimErrorStdRad = record.aimErrorStdRadAtTime.takeIf { it.isFinite() && it >= 0.0 }
                ?: PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD,
            speedAccuracySlope = record.speedAccuracySlopeAtTime.takeIf { it.isFinite() }
                ?.coerceIn(PlayerProfile.MIN_SPEED_ACCURACY_SLOPE, PlayerProfile.MAX_SPEED_ACCURACY_SLOPE)
                ?: PlayerProfile.DEFAULT_SPEED_ACCURACY_SLOPE,
        )
        val actualValue = nextShotValue.bestMakeProbability(layoutWithCueAt(actualRest), rulesAfter, profile)
        val plannedValue = nextShotValue.bestMakeProbability(layoutWithCueAt(plannedRest), rulesAfter, profile)
        return actualValue to plannedValue
    }
}
