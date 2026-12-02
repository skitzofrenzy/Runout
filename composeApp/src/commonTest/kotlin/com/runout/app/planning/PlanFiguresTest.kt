package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The figures behind the plan-at-a-glance card: the level series, the level chances and the player's own series. */
class PlanFiguresTest {
    private val scenario = SampleLayouts.all.first()
    private val setupProfile = PlayerProfile.fromQuestionnaire(ExperienceLevel.INTERMEDIATE, ShaftType.STANDARD, 3, 3)

    private fun plan(profile: PlayerProfile = setupProfile, horizon: Int = 3): RollingPlanState =
        RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, profile, horizon = horizon)

    private fun request(
        plan: RollingPlanState = plan(),
        youProfile: PlayerProfile? = null,
        levelProfile: PlayerProfile = setupProfile,
    ) = PlanFiguresRequest(plan, RunoutOdds.estimateWindow(plan), levelProfile, youProfile)

    private val never = { false }

    @Test
    fun whenThePlanWasPlannedWithTheLevelProfileItsOwnFiguresAreTheLevelSeriesAtOnce() {
        val request = request()
        val figures = PlanFiguresCalculator.initial(request)

        val level = assertNotNull(figures.level)
        assertEquals(request.steps.map { it.uncertainty.makeProbability }, level.steps.map { it.makeProbability })
        assertEquals(request.steps.map { it.positionChance }, level.steps.map { it.positionChance })
        assertEquals(request.estimate?.positionAware, level.runoutChance)
        assertNull(figures.you, "no own series while the stats are locked")
        assertNull(figures.levelChances, "the level chances are worked out after")
        assertEquals(ExperienceLevel.INTERMEDIATE, figures.experience)
    }

    @Test
    fun theGlanceAveragesTheStepsOfTheWindow() {
        val request = request(plan = plan(horizon = 3))
        val glance = assertNotNull(PlanFiguresCalculator.initial(request).glance)

        val makes = request.steps.map { it.uncertainty.makeProbability }
        assertEquals(makes.sum() / makes.size, assertNotNull(glance.level.averageMake), 1e-12)
        assertEquals(request.steps.size, glance.shotsCounted)
        val positions = request.steps.mapNotNull { it.positionChance }
        if (positions.isNotEmpty()) assertEquals(positions.sum() / positions.size, assertNotNull(glance.level.averagePosition), 1e-12)
        assertNull(glance.levelChances)
        assertNull(glance.likelyLevel)
    }

    @Test
    fun aPlanMadeWithAnotherProfileIsPlayedAgainForTheLevelSeries() {
        // A plan made with a wilder aim than the setup profile's: the level series is the same shots with the setup aim.
        val own = setupProfile.copy(aimErrorStdRad = setupProfile.aimErrorStdRad * 2.0)
        val request = request(plan = plan(profile = own), levelProfile = setupProfile)
        val initial = PlanFiguresCalculator.initial(request)
        assertNull(initial.level, "the plan's own figures are not the level's")

        val series = assertNotNull(PlanFiguresCalculator.levelSeries(request, never))
        assertEquals(request.steps.size, series.steps.size)
        val levelAverage = series.steps.map { it.makeProbability }.average()
        val ownAverage = request.steps.map { it.uncertainty.makeProbability }.average()
        assertTrue(levelAverage >= ownAverage, "a steadier aim makes more of the same shots: $levelAverage vs $ownAverage")
    }

    @Test
    fun theLevelChancesCoverEveryLevelInOrderAndTheOwnLevelIsTheSeriesChance() {
        val request = request()
        val series = assertNotNull(PlanFiguresCalculator.levelSeries(request, never))
        val chances = assertNotNull(PlanFiguresCalculator.levelChances(request, series, never))

        assertEquals(ExperienceLevel.entries.toSet(), chances.keys)
        assertTrue(chances.getValue(ExperienceLevel.BEGINNER) <= chances.getValue(ExperienceLevel.INTERMEDIATE) + 1e-12)
        assertTrue(chances.getValue(ExperienceLevel.INTERMEDIATE) <= chances.getValue(ExperienceLevel.ADVANCED) + 1e-12)
        assertEquals(series.runoutChance, chances.getValue(ExperienceLevel.INTERMEDIATE), 1e-12)
    }

    @Test
    fun theYouSeriesIsThePlanPlayedWithTheOwnProfileAndIsMissingWhileLocked() {
        val steadier = setupProfile.copy(aimErrorStdRad = setupProfile.aimErrorStdRad * 0.6)
        val request = request(youProfile = steadier)
        val you = assertNotNull(PlanFiguresCalculator.youSeries(request, never))
        val level = assertNotNull(PlanFiguresCalculator.levelSeries(request, never))

        assertEquals(request.steps.size, you.steps.size)
        assertTrue(you.steps.map { it.makeProbability }.average() >= level.steps.map { it.makeProbability }.average() - 1e-9)
        assertNull(PlanFiguresCalculator.youSeries(request(youProfile = null), never))
    }

    @Test
    fun aStoppedSeriesIsNeverPartial() {
        val wilder = setupProfile.copy(aimErrorStdRad = setupProfile.aimErrorStdRad * 1.5)
        val request = request(youProfile = wilder)
        assertNull(PlanFiguresCalculator.youSeries(request) { true })
        val series = assertNotNull(PlanFiguresCalculator.levelSeries(request, never))
        assertNull(PlanFiguresCalculator.levelChances(request, series) { true })
    }

    @Test
    fun theCacheReturnsWhatWasKeptForTheSameWindowAndProfilesAndNothingForAnother() {
        val first = request()
        val cache = PlanFiguresCache()
        val figures = PlanFiguresCalculator.initial(first).copy(levelChances = mapOf(ExperienceLevel.INTERMEDIATE to 0.5))
        cache.put(first, figures)

        // The same window and profiles: the kept parts come back, even for a state copied since.
        val again = PlanFiguresRequest(first.plan.copy(windowComplete = true), first.estimate, setupProfile, null)
        assertSame(first.plan.window, again.plan.window)
        assertEquals(figures.levelChances, cache.resume(again).levelChances)

        // Another window (a new plan), or another level profile, is not served from it.
        val other = request(plan = plan(horizon = 2))
        assertNotSame(first.plan.window, other.plan.window)
        assertNull(cache.resume(other).levelChances)
        val otherLevel = PlanFiguresRequest(first.plan, first.estimate, setupProfile.copy(aimErrorStdRad = 0.005), null)
        assertNull(cache.resume(otherLevel).levelChances)
    }

    @Test
    fun theCacheKeepsTheYouSeriesOnlyForTheProfileItWasPlayedWith() {
        val withFit = setupProfile.copy(aimErrorStdRad = setupProfile.aimErrorStdRad * 0.8)
        val first = request(youProfile = withFit)
        val series = assertNotNull(PlanFiguresCalculator.youSeries(first, never))
        val cache = PlanFiguresCache()
        cache.put(first, PlanFiguresCalculator.initial(first).copy(you = SeriesFigures.of(series)))

        assertNotNull(cache.resume(first).you)
        val another = PlanFiguresRequest(first.plan, first.estimate, setupProfile, withFit.copy(aimErrorStdRad = 0.009))
        assertNull(cache.resume(another).you)
    }

    @Test
    fun theCacheForgetsTheOldestPlanWhenFull() {
        val cache = PlanFiguresCache(capacity = 2)
        val requests = List(3) { request(plan = plan(horizon = 1 + it)) }
        requests.forEach { cache.put(it, PlanFiguresCalculator.initial(it).copy(levelChances = mapOf(ExperienceLevel.BEGINNER to 0.1))) }

        assertNull(cache.resume(requests[0]).levelChances)
        assertNotNull(cache.resume(requests[1]).levelChances)
        assertNotNull(cache.resume(requests[2]).levelChances)
    }
}
