package com.runout.engine.planner

import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.PocketEntry
import com.runout.engine.rules.RuleSet

/**
 * One shot of a [PlanSeries]: the shot's figures for the series' profile.
 *
 * [makeProbability] is the make probability of the shot's stroke ([ExecutionErrorModel.makeProbability]);
 * [positionChance] its cue-ball control ([PlannedShotStep.positionChance], `null` on the shot that ends the rack and on a
 * shot that does not pot as planned); [scratchProbability] and [landingSpreadRadiusMeters] come from the profile's
 * landing cloud; [nominalNextMake] and [expectedNextMake] are the next-shot figures behind the position chance
 * ([PlannedShotStep.nominalNextMake], [PlannedShotStep.expectedNextMake]).
 */
data class SeriesStep(
    val stepNumber: Int,
    val targetBallNumber: Int,
    val makeProbability: Double,
    val positionChance: Double?,
    val scratchProbability: Double,
    val landingSpreadRadiusMeters: Double,
    val nominalNextMake: Double?,
    val expectedNextMake: Double?,
)

/**
 * A plan's shots, with the same strokes, played by [profile]: each shot's figures ([steps], in playing order) and the
 * position-aware run-out estimate of the shots ([estimate], [RunoutOdds.estimate] with the profile's own landing clouds
 * and make probabilities). [runoutChance] is its [RunoutEstimate.positionAware].
 */
data class PlanSeries(
    val profile: PlayerProfile,
    val steps: List<SeriesStep>,
    val estimate: RunoutEstimate,
) {
    val runoutChance: Double
        get() = estimate.positionAware
}

/**
 * Plays a plan's shots again with another player's errors.
 *
 * **What stays and what changes.** A shot is its target, pocket and stroke: the cue line to the contact point (the
 * spin-compensated aim's [com.runout.engine.physics.SpinCompensatedAim.geometricAim]), the cue speed and the tip. None
 * of these change. Without error the stroke plays the same whoever plays it, so the nominal simulation, the table each
 * shot leaves and therefore the table the next shot is played from are those of the plan. What changes is the error:
 * the other profile's cue-line spread at the stroke's speed and its speed error give each shot its own make probability
 * and its own nine-point landing cloud ([ExecutionErrorModel.evaluateShotUncertainty], eight perturbed simulations a
 * shot, the nominal one being the plan's own), and from that cloud the shot's position chance and the run-out estimate.
 *
 * **Cost.** For each shot, eight table simulations, one make probability and up to nine next-shot evaluations; then the
 * run-out estimate ([RunoutOdds.estimate]: up to nine one-shot rankings for each shot but the last). About one run-out
 * estimate in all.
 */
object PlanEvaluator {
    /**
     * The series of [steps] (a plan or window, in order, from [startLayout] under [rules]) for [profile], or `null` when
     * [steps] is empty or [shouldStop] returned true before it was done: it is polled before each shot and by the
     * run-out estimate, and nothing partial is ever returned.
     *
     * When [plannedWith], the profile the steps were planned with, is [profile], the steps' own figures are the series
     * and no shot is played again; [planEstimate], the run-out estimate already worked out for them with that profile,
     * then saves the estimate too. Misses are judged under [ruleSet] (the planner's default is [RuleSet.WPA]).
     */
    fun evaluate(
        steps: List<PlannedShotStep>,
        startLayout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean = { false },
        plannedWith: PlayerProfile? = null,
        planEstimate: RunoutEstimate? = null,
        ruleSet: RuleSet = RuleSet.WPA,
    ): PlanSeries? {
        if (steps.isEmpty()) return null
        if (plannedWith == profile) {
            val estimate = planEstimate ?: RunoutOdds.estimate(steps, startLayout, rules, profile, shouldStop) ?: return null
            return fromPlan(steps, profile, estimate)
        }
        val replayed = replay(steps, startLayout, rules, profile, shouldStop, ruleSet) ?: return null
        val estimate = RunoutOdds.estimate(replayed, startLayout, rules, profile, shouldStop) ?: return null
        return fromPlan(replayed, profile, estimate)
    }

    /** The series of [steps] as they are: their own figures, for [profile] (the one they were planned with), with [estimate]. */
    fun fromPlan(steps: List<PlannedShotStep>, profile: PlayerProfile, estimate: RunoutEstimate): PlanSeries =
        PlanSeries(profile, steps.map(::seriesStep), estimate)

    private fun seriesStep(step: PlannedShotStep): SeriesStep = SeriesStep(
        stepNumber = step.stepNumber,
        targetBallNumber = step.targetBall.number,
        makeProbability = step.uncertainty.makeProbability,
        positionChance = step.positionChance,
        scratchProbability = step.uncertainty.scratchProbability,
        landingSpreadRadiusMeters = step.uncertainty.landingSpreadRadiusMeters,
        nominalNextMake = step.nominalNextMake,
        expectedNextMake = step.expectedNextMake,
    )

    /**
     * [steps] played again by [profile]: each step with its execution-error evaluation and the figures that follow from
     * it (position chance, hold, next-shot figures) worked out for the profile, everything else as planned. `null` when
     * stopped. The steps' scores and pot window figures are left as they were: they rank and describe the plan, they are
     * not part of a series.
     */
    internal fun replay(
        steps: List<PlannedShotStep>,
        startLayout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean,
        ruleSet: RuleSet = RuleSet.WPA,
    ): List<PlannedShotStep>? {
        val windows = PocketEntry.Cache.shared(startLayout.table)
        val probe = MultiShotPlanner.PositionProbe(profile, windows)
        var before = startLayout
        var rulesBefore = rules
        val replayed = ArrayList<PlannedShotStep>(steps.size)
        for (step in steps) {
            if (shouldStop()) return null
            val layout = before
            val pocket = layout.table.pockets.firstOrNull { it.id == step.pocketId }
            val uncertainty = if (pocket == null) {
                step.uncertainty
            } else {
                ExecutionErrorModel.evaluateShotUncertaintyIf(
                    layout = layout,
                    targetBall = step.targetBall,
                    pocket = pocket,
                    aim = step.compensatedAim.geometricAim,
                    cueSpeedMps = step.cueSpeedMps,
                    tip = step.recommendedTip,
                    playerProfile = profile,
                    keepNominal = { true },
                    maxScratchProbability = Double.POSITIVE_INFINITY,
                    windows = windows,
                    legalFirstBallNumbers = rulesBefore.legalTargetBalls(layout).mapTo(HashSet()) { it.number },
                    ruleSet = ruleSet,
                    nominalSimulation = step.uncertainty.postShotSimulation,
                ) ?: step.uncertainty
            }
            val after = step.resultingLayout ?: uncertainty.postShotSimulation?.resultingLayout
            val rulesAfter = MultiShotPlanner.rulesAfterPotting(rulesBefore, step.targetBall)
            val figures = if (step.positionSuccessProbability == null || after == null) {
                null
            } else {
                probe.figures(uncertainty, after, rulesAfter.legalTargetBalls(after))
            }
            replayed += step.copy(
                uncertainty = uncertainty,
                positionSuccessProbability = figures?.let {
                    (it.expectedNext * (1.0 - uncertainty.scratchProbability)).coerceIn(0.0, 1.0)
                },
                positionHoldProbability = figures?.hold ?: 1.0,
                positionChance = figures?.positionChance,
                nextBallNumber = figures?.nextBallNumber?.takeIf { it != 0 },
                nominalNextMake = figures?.nominalNext,
                expectedNextMake = figures?.expectedNext,
            )
            before = after ?: layout
            rulesBefore = rulesAfter
        }
        return replayed
    }
}
