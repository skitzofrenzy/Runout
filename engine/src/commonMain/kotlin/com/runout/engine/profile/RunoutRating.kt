package com.runout.engine.profile

import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableSpec
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow

/** How far a [RunoutRating] can be trusted: it is [LOCKED] until the player's stats unlock, then gets surer with shots. */
enum class RatingState {
    /** Fewer than [RunoutRating.UNLOCK_SHOTS] shots the aim fit used: no rating yet. */
    LOCKED,

    /** The stats are unlocked and the range is still wide. */
    EARLY,

    /** [RunoutRating.PROVISIONAL_SHOTS] shots with [RunoutRating.PROVISIONAL_CUTS] hard cuts and a range narrow enough to tell neighbouring skill levels apart. */
    PROVISIONAL,

    /** [RunoutRating.SETTLED_SHOTS] shots with [RunoutRating.SETTLED_CUTS] hard cuts, a narrow range and a passing cuts check. */
    SETTLED,
}

/** Why a rating that has the shots for its next [RatingState] has not reached it. */
enum class RatingHold {
    /** The 90 % range is wider than the next state allows. */
    RANGE_TOO_WIDE,

    /** One end of the range is the end of what the fit can measure, so the range is cut there. */
    RANGE_AT_EDGE,

    /** The cuts of half-ball or thinner drop at a rate the fitted spread does not expect ([CutsCheck]). */
    CUTS_CHECK_FAILED,
}

/**
 * The 90 % range of a rating on the rating scale: [low]..[high], each clamped to the scale. [lowAtEdge] is `true` when
 * [low] is where the fit's range of spreads is cut by the end of its grid (the wildest spread the fit can measure), and
 * [highAtEdge] likewise for [high] (the steadiest). The two ends can sit unevenly around the rating.
 */
data class RatingRange(val low: Double, val high: Double, val lowAtEdge: Boolean, val highAtEdge: Boolean) {
    /** [low] as a whole number, as the screens show it. */
    val lowWhole: Int get() = RunoutRating.whole(low)

    /** [high] as a whole number, as the screens show it. */
    val highWhole: Int get() = RunoutRating.whole(high)
}

/**
 * The cuts check: among the [cuts] counted shots that were cuts of half-ball or thinner, [made] dropped where the fitted
 * spread expects [expectedMade]. [observedLow]..[observedHigh] is the 90 % Wilson range ([BinomialInterval]) of the made
 * rate scaled to [cuts] shots, in shots. The check [passed] when [expectedMade] lies inside it.
 */
data class CutsCheck(
    val cuts: Int,
    val made: Int,
    val expectedMade: Double,
    val observedLow: Double,
    val observedHigh: Double,
) {
    /** `true` when the expected count lies inside the 90 % range of the observed one. */
    val passed: Boolean get() = expectedMade in observedLow..observedHigh

    /** `true` when the cuts dropped less often than expected: the check failed from above. */
    val weakerThanExpected: Boolean get() = expectedMade > observedHigh
}

/** What the next state asks for: [shotsTarget] shots the fit used and [cutsTarget] cuts of half-ball or thinner. */
data class RatingProgress(
    val next: RatingState,
    val shots: Int,
    val shotsTarget: Int,
    val cuts: Int,
    val cutsTarget: Int,
)

/**
 * The Runout Rating of one player at one moment.
 *
 * [rating] is the figure on [RunoutRating.MIN_RATING]..[RunoutRating.MAX_RATING] to one decimal, `null` while [state] is
 * [RatingState.LOCKED]. [plusMinus] is half the width of the 90 % [range] as a whole number and [range] the range itself.
 * [fit] is the weighted aim fit behind them (its spread is the `sigma` of the scale, in radians); [shotsUsed] counts the
 * shots it used, [effectiveShots] is what they are worth once newer shots count more, and [cutsUsed] counts the cuts of
 * half-ball or thinner among them. [cutsCheck] is `null` without any such cut. [hold] says why the next state is not
 * reached when its counts are, and [progress] what it asks for (`null` once settled). [closestStartingProfile] is the
 * starting profile nearest to the rating.
 *
 * [changeSinceLastSession] is the rating minus the rating before the latest session (both to one decimal), `null` before
 * a second session, when that earlier rating was still locked, and when [recalculated]; `0.0` is "no change".
 * [newestShotEpochMs] is the time of the newest shot counted; the rating is [stale] when it is older than
 * [RunoutRating.STALE_AFTER_DAYS] days. [provisionalAgain] is `true` when a gap of more than
 * [RunoutRating.PROVISIONAL_AGAIN_AFTER_DAYS] days separates the player from the rest of their counted shots and fewer
 * than [RunoutRating.NEW_SHOTS_AFTER_BREAK] shots follow it ([shotsSinceLongBreak] says how many); the [state] is then
 * capped at [RatingState.PROVISIONAL]. [recalculated] is `true` when the physics version differs from the one the last
 * shown rating used.
 */
data class RatingResult(
    val state: RatingState,
    val rating: Double?,
    val plusMinus: Int?,
    val range: RatingRange?,
    val fit: AimErrorFit?,
    val shotsUsed: Int,
    val effectiveShots: Double,
    val cutsUsed: Int,
    val cutsCheck: CutsCheck?,
    val hold: RatingHold?,
    val progress: RatingProgress?,
    val closestStartingProfile: ExperienceLevel?,
    val changeSinceLastSession: Double?,
    val newestShotEpochMs: Long?,
    val stale: Boolean,
    val provisionalAgain: Boolean,
    val shotsSinceLongBreak: Int?,
    val recalculated: Boolean,
)

/** A counted shot: what the rating keeps of a record between fits. */
internal class RatedShot(
    val recordedAtEpochMs: Long,
    val cut: CutBand,
    val prepared: AimErrorEstimator.PreparedShot,
)

/**
 * Prepared shots kept between ratings, keyed by record id, so that a new shot costs the work of one shot and not of
 * the whole window. An entry is reused while the record, its table and the shaft are equal to the ones it was prepared
 * for; otherwise the shot is prepared again. A record that cannot be rebuilt is remembered as such. Entries the last
 * rating did not need are dropped. Not thread safe: use one cache from one place at a time.
 */
class RatingShotCache {
    private class Entry(
        val record: ShotAttemptRecord,
        val table: TableSpec,
        val shaft: ShaftType,
        val shot: RatedShot?,
    )

    private val entries = HashMap<String, Entry>()
    private val touched = HashSet<String>()

    /** How many shots this cache has prepared since it was made (a reuse does not count). */
    var preparedCount: Int = 0
        private set

    /** How many records the cache holds. */
    val size: Int get() = entries.size

    internal fun rated(record: ShotAttemptRecord, table: TableSpec, shaft: ShaftType): RatedShot? {
        touched += record.id
        val cached = entries[record.id]
        if (cached != null && cached.shaft == shaft && cached.record == record && cached.table == table) return cached.shot
        preparedCount++
        val prepared = AimErrorEstimator.prepare(record, table, shaft)
        val shot = prepared?.let { RatedShot(record.recordedAtEpochMs, ShotClassifier.cutBand(record.planned.cutAngleRad), it) }
        entries[record.id] = Entry(record, table, shaft, shot)
        return shot
    }

    /** Starts a rating: entries it does not touch are dropped when [finish] is called. */
    internal fun begin() {
        touched.clear()
    }

    internal fun finish() {
        entries.keys.retainAll(touched)
    }

    /** Forgets every prepared shot. */
    fun clear() {
        entries.clear()
        touched.clear()
    }
}

/**
 * The Runout Rating: Runout's own measure of how steady a player's potting is, worked out from their recorded shots.
 *
 * **Scale.** `R = 500 + 200 * log2(0.0021 rad / sigma)`, where `sigma` is the fitted cue-line spread
 * ([AimErrorFit.aimErrorStdRad], at [PlayerProfile.REFERENCE_STROKE_SPEED_MPS]). Every halving of the spread adds 200.
 * 500 is the spread of Runout's own Casual / League starting profile ([PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD]), 250 and
 * 632 are those of its New to Pool and Advanced / Competitive profiles; they are assumptions made before the player is
 * known, not averages of anyone. The figure is rounded to one decimal and kept on [MIN_RATING]..[MAX_RATING]. The
 * range's two ends come from the ends of the fit's 90 % interval, and the plus-minus is half the range's width on this
 * scale: `100 * log2(high / low)`.
 *
 * **Shots.** The window is the [WINDOW_SHOTS] most recent records with a made or missed outcome; those the fit can use
 * (their planned pot rebuilds on their table) are the shots used. Each shot is weighted by `0.5^(k / 150)` with `k` the
 * number of newer shots used, so a shot from [HALF_LIFE_SHOTS] shots ago counts half as much; the weights are scaled to
 * sum to the effective sample size `(sum w)^2 / sum w^2`, which keeps the meaning of the fit's deviance-based range.
 * Fouls do not enter. The fit is [AimErrorEstimator]'s, with these weights.
 *
 * **States.** [stateFor] holds the rules: [RatingState.LOCKED] below [UNLOCK_SHOTS] shots used; [RatingState.EARLY]
 * from there; [RatingState.PROVISIONAL] with [PROVISIONAL_SHOTS] shots including [PROVISIONAL_CUTS] cuts of half-ball or
 * thinner ([CutBand.HALF], [CutBand.QUARTER], [CutBand.THIN]), a range whose high end is at most
 * [PROVISIONAL_MAX_RANGE_RATIO] times its low end and neither end at the edge of the fit; [RatingState.SETTLED] with
 * [SETTLED_SHOTS] including [SETTLED_CUTS], a ratio of at most [SETTLED_MAX_RANGE_RATIO] and a passing [CutsCheck].
 *
 * **Cuts check.** Among the shots used, the cuts of half-ball or thinner must drop about as often as the fitted spread
 * and slope expect: the sum of their make probabilities must lie inside the 90 % Wilson range of the made count. The
 * counts are plain counts, without the recency weights.
 *
 * **Change, age and physics.** The change is the rating minus the rating worked out without the latest session (a
 * session ends after [SESSION_GAP_MS] without a recorded shot). The time and the physics version are inputs: nothing here
 * reads a clock.
 */
object RunoutRating {
    /** The rating of the anchor spread: Runout's Casual / League starting profile. */
    const val ANCHOR_RATING: Double = 500.0

    /** The anchor spread, in radians: the spread of [PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD]. */
    const val ANCHOR_SPREAD_RAD: Double = PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD

    /** Points a rating gains when the spread halves. */
    const val POINTS_PER_HALVING: Double = 200.0

    const val MIN_RATING: Double = 0.0
    const val MAX_RATING: Double = 999.9

    /** Rating below which the closest starting profile is New to Pool (the geometric midpoint of 250 and 500). */
    const val NEW_TO_CASUAL_EDGE: Double = 375.0

    /** Rating from which the closest starting profile is Advanced / Competitive (the midpoint of 500 and 632). */
    const val CASUAL_TO_ADVANCED_EDGE: Double = 566.0

    /** The most recent records the rating is worked out from. */
    const val WINDOW_SHOTS: Int = 300

    /** A shot this many shots older than the newest counts half as much. */
    const val HALF_LIFE_SHOTS: Double = 150.0

    /** Shots the fit used from which the rating unlocks ([AimErrorEstimator.MIN_RECORDS]). */
    const val UNLOCK_SHOTS: Int = AimErrorEstimator.MIN_RECORDS
    const val PROVISIONAL_SHOTS: Int = 50
    const val PROVISIONAL_CUTS: Int = 15
    const val SETTLED_SHOTS: Int = 100
    const val SETTLED_CUTS: Int = 30

    /** The most the range's high end may exceed its low end by, as a ratio, to be provisional. */
    const val PROVISIONAL_MAX_RANGE_RATIO: Double = 1.6

    /** The most the range's high end may exceed its low end by, as a ratio, to be settled. */
    const val SETTLED_MAX_RANGE_RATIO: Double = 1.4

    /** Shots further apart than this (in milliseconds) belong to different sessions: two hours. */
    const val SESSION_GAP_MS: Long = 2L * 60L * 60L * 1000L

    private const val DAY_MS: Long = 24L * 60L * 60L * 1000L

    /** The newest counted shot is stale when it is more than this many days old. */
    const val STALE_AFTER_DAYS: Int = 90

    /** The rating is provisional again after a gap of more than this many days, until [NEW_SHOTS_AFTER_BREAK] new shots. */
    const val PROVISIONAL_AGAIN_AFTER_DAYS: Int = 365

    /** New shots after a long gap that bring a rating back to where it was. */
    const val NEW_SHOTS_AFTER_BREAK: Int = 20

    /** The cuts that the cuts check and the state counts cover: half-ball or thinner (22.5 degrees or more). */
    val HARD_CUTS: Set<CutBand> = setOf(CutBand.HALF, CutBand.QUARTER, CutBand.THIN)

    /** `500 + 200 * log2(0.0021 / sigma)` for a spread of [spreadRad] radians, without rounding or clamping. */
    fun scaleOf(spreadRad: Double): Double =
        ANCHOR_RATING + POINTS_PER_HALVING * log2(ANCHOR_SPREAD_RAD / spreadRad)

    /** The rating of a fitted spread of [spreadRad] radians: [scaleOf] rounded to one decimal and kept on the scale. */
    fun ratingForSpread(spreadRad: Double): Double {
        val raw = scaleOf(spreadRad)
        if (raw.isNaN()) return MIN_RATING
        return roundToTenth(raw).coerceIn(MIN_RATING, MAX_RATING)
    }

    /** The spread, in radians, whose unrounded rating is [rating]: the inverse of [scaleOf]. */
    fun spreadForRating(rating: Double): Double =
        ANCHOR_SPREAD_RAD * 2.0.pow((ANCHOR_RATING - rating) / POINTS_PER_HALVING)

    /** Half the width, on the rating scale, of a range of spreads [lowRad]..[highRad]: `100 * log2(high / low)`. */
    fun halfWidth(lowRad: Double, highRad: Double): Double = POINTS_PER_HALVING / 2.0 * log2(highRad / lowRad)

    /** [value] rounded to one decimal, halves rounding up. */
    fun roundToTenth(value: Double): Double = floor(value * 10.0 + 0.5) / 10.0

    /** [value] rounded to a whole number, halves rounding up, and not above 999 (the screens show whole numbers). */
    fun whole(value: Double): Int = floor(value + 0.5).toInt().coerceAtMost(999)

    /** The starting profile whose rating is nearest to [rating], by the midpoints [NEW_TO_CASUAL_EDGE] and [CASUAL_TO_ADVANCED_EDGE]. */
    fun closestStartingProfile(rating: Double): ExperienceLevel = when {
        rating < NEW_TO_CASUAL_EDGE -> ExperienceLevel.BEGINNER
        rating < CASUAL_TO_ADVANCED_EDGE -> ExperienceLevel.INTERMEDIATE
        else -> ExperienceLevel.ADVANCED
    }

    /**
     * The recency weights of [count] shots, oldest first: the weight of the shot with `k` newer ones is
     * `0.5^(k / HALF_LIFE_SHOTS)`, all scaled by one factor so that they sum to the effective sample size
     * ([effectiveSampleSize]).
     */
    fun recencyWeights(count: Int): DoubleArray {
        if (count <= 0) return DoubleArray(0)
        val raw = DoubleArray(count) { i -> 0.5.pow((count - 1 - i) / HALF_LIFE_SHOTS) }
        val sum = raw.sum()
        val ess = sum * sum / raw.sumOf { it * it }
        val scale = ess / sum
        return DoubleArray(count) { raw[it] * scale }
    }

    /** `(sum w)^2 / sum w^2` of the raw recency weights of [count] shots: what they are worth as equally weighted shots. */
    fun effectiveSampleSize(count: Int): Double {
        if (count <= 0) return 0.0
        val raw = DoubleArray(count) { i -> 0.5.pow((count - 1 - i) / HALF_LIFE_SHOTS) }
        val sum = raw.sum()
        return sum * sum / raw.sumOf { it * it }
    }

    /**
     * The state for a fit of [shots] shots (the shots used), [cuts] of them cuts of half-ball or thinner, a range of
     * spreads whose high end is [rangeRatio] times its low end ([lowAtEdge] / [highAtEdge] say that an end is the end of
     * the fit's grid) and a cuts check that [cutsCheckPassed]. The age rules are not applied here.
     */
    fun stateFor(
        shots: Int,
        cuts: Int,
        rangeRatio: Double,
        lowAtEdge: Boolean,
        highAtEdge: Boolean,
        cutsCheckPassed: Boolean,
    ): RatingState {
        if (shots < UNLOCK_SHOTS) return RatingState.LOCKED
        val atEdge = lowAtEdge || highAtEdge
        val provisional = shots >= PROVISIONAL_SHOTS && cuts >= PROVISIONAL_CUTS &&
            rangeRatio <= PROVISIONAL_MAX_RANGE_RATIO && !atEdge
        val settled = provisional && shots >= SETTLED_SHOTS && cuts >= SETTLED_CUTS &&
            rangeRatio <= SETTLED_MAX_RANGE_RATIO && cutsCheckPassed
        return when {
            settled -> RatingState.SETTLED
            provisional -> RatingState.PROVISIONAL
            else -> RatingState.EARLY
        }
    }

    /**
     * Why the state after [state] is not reached although its counts are: `null` when the counts are not met, when
     * there is no next state or when nothing holds it back. For [RatingState.EARLY] the next state is provisional, for
     * [RatingState.PROVISIONAL] it is settled. The cuts check is looked at first (it can be the only thing wrong with a
     * narrow range), then the edge, then the width.
     */
    fun holdFor(
        state: RatingState,
        shots: Int,
        cuts: Int,
        rangeRatio: Double,
        lowAtEdge: Boolean,
        highAtEdge: Boolean,
        cutsCheckPassed: Boolean,
    ): RatingHold? = when (state) {
        RatingState.EARLY -> when {
            shots < PROVISIONAL_SHOTS || cuts < PROVISIONAL_CUTS -> null
            lowAtEdge || highAtEdge -> RatingHold.RANGE_AT_EDGE
            rangeRatio > PROVISIONAL_MAX_RANGE_RATIO -> RatingHold.RANGE_TOO_WIDE
            else -> null
        }
        RatingState.PROVISIONAL -> when {
            shots < SETTLED_SHOTS || cuts < SETTLED_CUTS -> null
            !cutsCheckPassed -> RatingHold.CUTS_CHECK_FAILED
            rangeRatio > SETTLED_MAX_RANGE_RATIO -> RatingHold.RANGE_TOO_WIDE
            else -> null
        }
        else -> null
    }

    /** What the state after [state] asks for, given [shots] and [cuts] so far; `null` once settled. */
    fun progressFor(state: RatingState, shots: Int, cuts: Int): RatingProgress? = when (state) {
        RatingState.LOCKED -> RatingProgress(RatingState.EARLY, shots, UNLOCK_SHOTS, cuts, 0)
        RatingState.EARLY -> RatingProgress(RatingState.PROVISIONAL, shots, PROVISIONAL_SHOTS, cuts, PROVISIONAL_CUTS)
        RatingState.PROVISIONAL -> RatingProgress(RatingState.SETTLED, shots, SETTLED_SHOTS, cuts, SETTLED_CUTS)
        RatingState.SETTLED -> null
    }

    /**
     * The cuts check for [cuts] shots of which [made] dropped, where the fitted spread expects [expectedMade]: it passes
     * when the expected count lies inside the 90 % Wilson range ([BinomialInterval.wilson]) of the made count.
     */
    fun cutsCheck(cuts: Int, made: Int, expectedMade: Double): CutsCheck {
        val interval = BinomialInterval.wilson(made, cuts)
        return CutsCheck(cuts, made, expectedMade, interval.low * cuts, interval.high * cuts)
    }

    /**
     * The number of shots after the last gap of more than [PROVISIONAL_AGAIN_AFTER_DAYS] days in [shotTimesEpochMs]
     * (ascending, counted shots) followed by [nowEpochMs], where the gap after the newest shot is to [nowEpochMs]; `null`
     * when there is no such gap.
     */
    fun shotsAfterLongBreak(shotTimesEpochMs: List<Long>, nowEpochMs: Long): Int? {
        val limit = PROVISIONAL_AGAIN_AFTER_DAYS * DAY_MS
        if (shotTimesEpochMs.isEmpty()) return null
        if (nowEpochMs - shotTimesEpochMs.last() > limit) return 0
        for (i in shotTimesEpochMs.size - 1 downTo 1) {
            if (shotTimesEpochMs[i] - shotTimesEpochMs[i - 1] > limit) return shotTimesEpochMs.size - i
        }
        return null
    }

    /**
     * The rating of [records] at [nowEpochMs].
     *
     * [records] are the player's stored shots in any order (those without an outcome count for nothing).
     * [questionnaireAimErrorStdRad] centres the fit's prior ([AimErrorEstimator.fit]); [tableFor] and [shaftType] are as
     * there. [physicsVersion] is the version of the physics the shots are scored with now and [shownPhysicsVersion] the
     * one the rating last shown to the player used (`null` when none was shown). [cache] keeps the prepared shots between
     * calls: pass the same one every time to make a new shot cost one shot's preparation. The result is the same with an
     * empty cache, and the same for the same inputs in any order.
     */
    fun compute(
        records: List<ShotAttemptRecord>,
        questionnaireAimErrorStdRad: Double,
        nowEpochMs: Long,
        physicsVersion: Int,
        shownPhysicsVersion: Int? = null,
        tableFor: (ShotAttemptRecord) -> TableSpec = { it.nominalTable() },
        shaftType: ShaftType = ShaftType.STANDARD,
        cache: RatingShotCache = RatingShotCache(),
    ): RatingResult {
        cache.begin()
        val recorded = records.filter { it.made != null }
            .sortedWith(compareBy<ShotAttemptRecord>({ it.recordedAtEpochMs }, { it.id }))
        fun shotsOf(list: List<ShotAttemptRecord>): List<RatedShot> =
            list.takeLast(WINDOW_SHOTS).mapNotNull { cache.rated(it, tableFor(it), shaftType) }

        val shots = shotsOf(recorded)
        val weighted = weightedFit(shots, questionnaireAimErrorStdRad)
        val recalculated = shownPhysicsVersion != null && shownPhysicsVersion != physicsVersion
        val cuts = shots.count { it.cut in HARD_CUTS }
        val newest = shots.lastOrNull()?.recordedAtEpochMs
        val ess = effectiveSampleSize(shots.size)

        if (weighted == null) {
            cache.finish()
            return RatingResult(
                state = RatingState.LOCKED, rating = null, plusMinus = null, range = null, fit = null,
                shotsUsed = shots.size, effectiveShots = ess, cutsUsed = cuts, cutsCheck = null, hold = null,
                progress = progressFor(RatingState.LOCKED, shots.size, cuts), closestStartingProfile = null,
                changeSinceLastSession = null, newestShotEpochMs = newest, stale = false, provisionalAgain = false,
                shotsSinceLongBreak = null, recalculated = recalculated,
            )
        }

        val fit: AimErrorFit = weighted
        val rating = ratingForSpread(fit.aimErrorStdRad)
        val range = RatingRange(
            low = scaleOf(fit.aimErrorHighRad).coerceIn(MIN_RATING, MAX_RATING),
            high = scaleOf(fit.aimErrorLowRad).coerceIn(MIN_RATING, MAX_RATING),
            lowAtEdge = fit.highAtGridEdge,
            highAtEdge = fit.lowAtGridEdge,
        )
        val ratio = fit.aimErrorHighRad / fit.aimErrorLowRad
        val check = cutsCheckOf(shots, fit)
        val checkPassed = check?.passed ?: true
        val unaged = stateFor(shots.size, cuts, ratio, fit.lowAtGridEdge, fit.highAtGridEdge, checkPassed)

        val sinceBreak = shotsAfterLongBreak(shots.map { it.recordedAtEpochMs }, nowEpochMs)
        val again = sinceBreak != null && sinceBreak < NEW_SHOTS_AFTER_BREAK && unaged >= RatingState.PROVISIONAL
        val state = if (again && unaged == RatingState.SETTLED) RatingState.PROVISIONAL else unaged
        val stale = newest != null && nowEpochMs - newest > STALE_AFTER_DAYS * DAY_MS

        val change = if (recalculated) {
            null
        } else {
            val before = beforeLatestSession(recorded)
            weightedFit(shotsOf(before), questionnaireAimErrorStdRad)
                ?.let { roundToTenth(rating - ratingForSpread(it.aimErrorStdRad)) }
        }
        cache.finish()

        return RatingResult(
            state = state,
            rating = rating,
            plusMinus = whole(halfWidth(fit.aimErrorLowRad, fit.aimErrorHighRad)),
            range = range,
            fit = fit,
            shotsUsed = shots.size,
            effectiveShots = ess,
            cutsUsed = cuts,
            cutsCheck = check,
            hold = if (again) null else holdFor(state, shots.size, cuts, ratio, fit.lowAtGridEdge, fit.highAtGridEdge, checkPassed),
            progress = progressFor(state, shots.size, cuts),
            closestStartingProfile = closestStartingProfile(rating),
            changeSinceLastSession = change,
            newestShotEpochMs = newest,
            stale = stale,
            provisionalAgain = again,
            shotsSinceLongBreak = if (again) sinceBreak else null,
            recalculated = recalculated,
        )
    }

    /** The recency-weighted fit of [shots] (oldest first), or `null` below [UNLOCK_SHOTS] shots. */
    private fun weightedFit(shots: List<RatedShot>, questionnaireAimErrorStdRad: Double): AimErrorFit? {
        if (shots.size < UNLOCK_SHOTS) return null
        return AimErrorEstimator.fitShots(
            shots.map { it.prepared },
            questionnaireAimErrorStdRad,
            recencyWeights(shots.size),
        )
    }

    /** The cuts check of [shots] at the fitted spread and slope of [fit]; `null` without a cut of half-ball or thinner. */
    private fun cutsCheckOf(shots: List<RatedShot>, fit: AimErrorFit): CutsCheck? {
        val hard = shots.filter { it.cut in HARD_CUTS }
        if (hard.isEmpty()) return null
        val index = AimErrorEstimator.sigmaIndexOf(fit.aimErrorStdRad)
        val profile = PlayerProfile(aimErrorStdRad = fit.aimErrorStdRad, speedAccuracySlope = fit.speedAccuracySlope)
        val expected = hard.sumOf {
            it.prepared.probability(index, profile)
                .coerceIn(AimErrorEstimator.PROBABILITY_FLOOR, 1.0 - AimErrorEstimator.PROBABILITY_FLOOR)
        }
        return cutsCheck(hard.size, hard.count { it.prepared.made }, expected)
    }

    /** The records before the latest session of [recorded] (ascending): everything up to the last gap over [SESSION_GAP_MS]. */
    private fun beforeLatestSession(recorded: List<ShotAttemptRecord>): List<ShotAttemptRecord> {
        if (recorded.isEmpty()) return recorded
        var start = recorded.size - 1
        while (start > 0 &&
            recorded[start].recordedAtEpochMs - recorded[start - 1].recordedAtEpochMs <= SESSION_GAP_MS
        ) {
            start--
        }
        return recorded.subList(0, start)
    }
}
