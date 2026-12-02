package com.runout.engine.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PracticeStagesTest {
    private val hour = 3_600_000L
    private val dayMs = 24 * hour

    /** 2026-12-02T00:00:00Z. */
    private val base = 1_796_169_600_000L

    private val utcDay: (Long) -> Long = { PracticeStages.dayKey(it, 0L) }

    /** The time [hours] after the start of the UTC day [day] counted from [base]. */
    private fun at(day: Int, hours: Double = 12.0): Long = base + day * dayMs + (hours * hour).toLong()

    private fun shot(
        time: Long,
        made: Boolean? = true,
        source: UpdateSource = UpdateSource.DRAG,
        placed: Boolean? = false,
        reason: MissReason? = null,
    ) = XpEvent.ShotRecorded(time, made, source, placed, reason)

    private fun earn(vararg events: XpEvent) = PracticeStages.earn(events.toList(), utcDay)

    // ---- the stage curve -----------------------------------------------------------------------------------------

    @Test
    fun theStageCurveIs150nMinus1SquaredPlus100nMinus1() {
        val expected = listOf(
            0, 250, 800, 1650, 2800, 4250, 6000, 8050, 10400, 13050, 16000, 19250,
            22800, 26650, 30800, 35250, 40000, 45050, 50400, 56050,
        )
        for (n in 1..20) {
            val k = n - 1
            assertEquals(150 * k * k + 100 * k, PracticeStages.xpForStage(n), "stage $n")
            assertEquals(expected[n - 1], PracticeStages.xpForStage(n), "stage $n against the table")
            assertEquals(expected[n - 1], PracticeStages.STAGES[n - 1].xpToReach)
        }
        // Each stage takes 300 XP more than the one before.
        for (n in 2..19) {
            val step = PracticeStages.xpForStage(n + 1) - PracticeStages.xpForStage(n)
            val before = PracticeStages.xpForStage(n) - PracticeStages.xpForStage(n - 1)
            assertEquals(300, step - before, "stage $n")
        }
        assertFailsWith<IllegalArgumentException> { PracticeStages.xpForStage(0) }
    }

    @Test
    fun theStageIsTheHighestOpenOneWhoseThresholdIsReached() {
        assertEquals(1, PracticeStages.stageOf(0))
        assertEquals(1, PracticeStages.stageOf(-50))
        assertEquals(1, PracticeStages.stageOf(249))
        assertEquals(2, PracticeStages.stageOf(250))
        assertEquals(2, PracticeStages.stageOf(799))
        assertEquals(3, PracticeStages.stageOf(800))
        assertEquals(11, PracticeStages.stageOf(19_249))
        assertEquals(12, PracticeStages.stageOf(19_250))
        // Stages 13 and above are defined but closed: the stage stays 12 however much XP there is.
        assertEquals(12, PracticeStages.stageOf(22_800))
        assertEquals(12, PracticeStages.stageOf(1_000_000))
        // An update that opens more stages places the player at once.
        assertEquals(13, PracticeStages.stageOf(22_800, openStages = 13))
        assertEquals(20, PracticeStages.stageOf(56_050, openStages = 20))
        assertEquals(20, PracticeStages.stageOf(1_000_000, openStages = 25))
    }

    @Test
    fun theStageNeverGoesDown() {
        assertEquals(5, PracticeStages.stageReached(previousStage = 5, totalXp = 0))
        assertEquals(5, PracticeStages.stageReached(previousStage = 5, totalXp = 2_800))
        assertEquals(6, PracticeStages.stageReached(previousStage = 5, totalXp = 4_250))
        var last = 1
        for (xp in 0..60_000 step 50) {
            val stage = PracticeStages.stageOf(xp)
            assertTrue(stage >= last, "stage at $xp XP")
            last = stage
        }
    }

    @Test
    fun theProgressMatchesTheCardExampleAndTheTopStage() {
        val progress = PracticeStages.progress(2_390)
        assertEquals(4, progress.stage.number)
        assertEquals("Back Again", progress.stage.name)
        assertEquals(5, progress.next?.number)
        assertEquals(740, progress.xpIntoStage)
        assertEquals(410, progress.xpToNext)
        assertEquals(740.0 / 1_150.0, progress.fraction, 1e-12)
        assertFalse(progress.isTopForNow)

        val start = PracticeStages.progress(0)
        assertEquals(1, start.stage.number)
        assertEquals(0.0, start.fraction, 0.0)
        assertEquals(250, start.xpToNext)

        val top = PracticeStages.progress(19_250 + 2_140)
        assertEquals(12, top.stage.number)
        assertNull(top.next)
        assertTrue(top.isTopForNow)
        assertEquals(1.0, top.fraction, 0.0)
        assertEquals(0, top.xpToNext)
        assertEquals(2_140, top.xpPastTop)

        // With a stage more open, the same XP is no longer past the top.
        val wider = PracticeStages.progress(19_250 + 2_140, openStages = 13)
        assertEquals(12, wider.stage.number)
        assertEquals(13, wider.next?.number)
        assertEquals(22_800 - 21_390, wider.xpToNext)
    }

    @Test
    fun theStagesAreDataWithTwelveOpenAndNamesThatStayAwayFromSkillWords() {
        assertEquals(20, PracticeStages.STAGES.size)
        assertEquals(12, PracticeStages.STAGES.count { it.open })
        assertTrue(PracticeStages.STAGES.take(12).all { it.open && it.reward != null })
        assertTrue(PracticeStages.STAGES.drop(12).all { !it.open && it.reward == null })
        assertEquals((1..20).toList(), PracticeStages.STAGES.map { it.number })
        assertEquals(20, PracticeStages.STAGES.map { it.name }.toSet().size)
        assertEquals("Chalked Up", PracticeStages.stage(1)?.name)
        assertEquals("Late Session", PracticeStages.stage(12)?.name)
        assertEquals("Part of the Furniture", PracticeStages.stage(20)?.name)
        assertNull(PracticeStages.stage(21))
        val banned = listOf(
            "pro", "advanced", "casual", "new", "beginner", "competitive", "league", "expert", "master", "champion",
            "shark", "hustler",
        )
        for (stage in PracticeStages.STAGES) {
            val words = stage.name.lowercase().split(' ', '-')
            assertTrue(words.none { it in banned }, "stage name ${stage.name}")
        }
        assertEquals(BadgeTier.STANDARD, PracticeStages.badgeOf(9))
        assertEquals(BadgeTier.SILVER, PracticeStages.badgeOf(10))
        assertEquals(BadgeTier.SILVER, PracticeStages.badgeOf(11))
        assertEquals(BadgeTier.GOLD, PracticeStages.badgeOf(12))
        assertEquals(StageReward.SILVER_BADGE_RING, PracticeStages.stage(10)?.reward)
        assertEquals(StageReward.GOLD_BADGE_RING, PracticeStages.stage(12)?.reward)
        assertEquals(StageReward.BLUE_CLOTH, PracticeStages.stage(3)?.reward)
    }

    // ---- XP from shots -------------------------------------------------------------------------------------------

    @Test
    fun aRecordedShotEarns10AndTheFirstOfTheDayAlsoEarnsTheActiveDay() {
        val result = earn(shot(at(0)))
        assertEquals(35, result.totalXp)
        assertEquals(35, result.xpOnDay(utcDay(at(0))))
        val second = earn(shot(at(0)), shot(at(0, 13.0)))
        assertEquals(45, second.totalXp)
    }

    @Test
    fun aMissEarnsWhatAMakeEarnsAndSayingHowItMissedEarnsALittleMore() {
        val made = earn(shot(at(0), made = true)).totalXp
        val missed = earn(shot(at(0), made = false)).totalXp
        assertEquals(made, missed)
        assertEquals(made + 2, earn(shot(at(0), made = false, reason = MissReason.THIN)).totalXp)
        // A reason on a made shot is not a thing the player says; it earns nothing.
        assertEquals(made, earn(shot(at(0), made = true, reason = MissReason.THIN)).totalXp)
        // "Not sure" is a reason chosen.
        assertEquals(made + 2, earn(shot(at(0), made = false, reason = MissReason.NOT_SURE)).totalXp)
    }

    @Test
    fun aSkippedQuestionEarnsNothingAndStartsNoActiveDay() {
        val result = earn(shot(at(0), made = null), shot(at(0, 13.0), made = null, source = UpdateSource.PHOTO))
        assertEquals(0, result.totalXp)
        assertTrue(result.days.isEmpty())
    }

    @Test
    fun theUpdateBonusesAre5ByHandAndTenFromAPhotoInPlaceOfIt() {
        val plain = earn(shot(at(0))).totalXp
        assertEquals(plain + 5, earn(shot(at(0), source = UpdateSource.DRAG, placed = true)).totalXp)
        assertEquals(plain + 10, earn(shot(at(0), source = UpdateSource.PHOTO, placed = true)).totalXp)
        assertEquals(plain + 10, earn(shot(at(0), source = UpdateSource.PHOTO, placed = false)).totalXp)
        // Done without moving the cue ball, and shots recorded before that was stored, earn no by-hand bonus.
        assertEquals(plain, earn(shot(at(0), source = UpdateSource.DRAG, placed = false)).totalXp)
        assertEquals(plain, earn(shot(at(0), source = UpdateSource.DRAG, placed = null)).totalXp)
        assertEquals(plain, earn(shot(at(0), source = UpdateSource.OUTCOME_ONLY, placed = true)).totalXp)
        // An older shot from a photo still earns the photo bonus.
        assertEquals(plain + 10, earn(shot(at(0), source = UpdateSource.PHOTO, placed = null)).totalXp)
    }

    @Test
    fun theShotLimitIs50AShotAndTheStatsAreNotItsBusiness() {
        val events = (0 until 60).map { shot(at(0, 8.0 + it * 0.1)) }
        val result = PracticeStages.earn(events, utcDay)
        assertEquals(50 * 10 + 25, result.totalXp)
        val day = assertNotNull(result.days[utcDay(at(0))])
        assertEquals(50, day.countOf(XpSource.RECORD_SHOT))
        assertTrue(day.isFull(XpSource.RECORD_SHOT))
        assertFalse(day.isFull(XpSource.PLAY_RACK))
        // The next day starts again.
        val twoDays = PracticeStages.earn(events + events.map { shot(it.atEpochMs + dayMs) }, utcDay)
        assertEquals(2 * (50 * 10 + 25), twoDays.totalXp)
    }

    @Test
    fun theBonusesAreLimitedWithTheirShot() {
        val events = (0 until 55).map { shot(at(0, 8.0 + it * 0.1), made = false, source = UpdateSource.PHOTO, reason = MissReason.THICK) }
        val day = assertNotNull(PracticeStages.earn(events, utcDay).days[utcDay(at(0))])
        assertEquals(50, day.countOf(XpSource.UPDATE_FROM_PHOTO))
        assertEquals(50, day.countOf(XpSource.SAY_HOW_IT_MISSED))
    }

    // ---- the daily cap ---------------------------------------------------------------------------------------------

    @Test
    fun theDayStopsAt1000XpFromTheLimitedSources() {
        // 50 missed shots from a photo with a reason: 22 each is 1,100, and the active day adds 25.
        val shots = (0 until 50).map {
            shot(at(0, 8.0 + it * 0.1), made = false, source = UpdateSource.PHOTO, reason = MissReason.THIN)
        }
        val racks = (0 until 4).map { XpEvent.RackPlayed(at(0, 20.0 + it), shotCount = 9, finished = true) }
        val result = PracticeStages.earn(shots + racks, utcDay)
        val day = assertNotNull(result.days[utcDay(at(0))])
        assertEquals(1_000, day.totalXp)
        assertEquals(1_000, result.totalXp)
        assertTrue(day.capReached)
        // The racks came after the cap was full, so they earned nothing.
        assertEquals(0, day.xpBySource[XpSource.PLAY_RACK] ?: 0)
        // The grant that crossed the line was cut to what fitted: 25 + 44 * 22 = 993, so the 45th shot earns 7.
        assertEquals(XpGrant(utcDay(at(0)), XpSource.RECORD_SHOT, 7, shots[44].atEpochMs), result.grants.last())
        assertEquals(25 + 44 * 22 + 7, result.totalXp)
        // The day after has its own 1,000.
        val twoDays = PracticeStages.earn(shots + shots.map { shot(it.atEpochMs + dayMs, false, UpdateSource.PHOTO, null, MissReason.THIN) }, utcDay)
        assertEquals(2_000, twoDays.totalXp)
    }

    @Test
    fun noDayEarnsMoreThanTheCapWhateverTheMix() {
        val events = ArrayList<XpEvent>()
        for (i in 0 until 60) events += shot(at(0, 6.0 + i * 0.05), made = i % 2 == 0, source = UpdateSource.PHOTO, reason = MissReason.THICK)
        for (i in 0 until 6) events += XpEvent.RackPlayed(at(0, 10.0 + i), 9, true)
        for (i in 0 until 9) events += XpEvent.DrillSetLogged(at(0, 11.0 + i * 0.1), "drill-${i % 4}")
        for (i in 0 until 12) events += XpEvent.ScorekeeperRack(at(0, 14.0 + i * 0.1))
        for (i in 0 until 6) events += XpEvent.PhotoScanned(at(0, 15.0 + i * 0.1))
        val result = PracticeStages.earn(events, utcDay)
        assertEquals(1_000, result.xpOnDay(utcDay(at(0))))
        assertEquals(result.totalXp, result.days.values.sumOf { it.totalXp })
    }

    // ---- the other sources -----------------------------------------------------------------------------------------

    @Test
    fun aFinishedRackOf5ShotsEarns50AndTheActiveDay() {
        assertEquals(50 + 25, earn(XpEvent.RackPlayed(at(0), 5, true)).totalXp)
    }

    @Test
    fun aRackUnder5ShotsOrLeftUnfinishedEarnsNothing() {
        assertEquals(0, earn(XpEvent.RackPlayed(at(0), 4, true)).totalXp)
        assertEquals(0, earn(XpEvent.RackPlayed(at(0), 12, false)).totalXp)
    }

    @Test
    fun fourRacksADayCount() {
        val racks = (0 until 5).map { XpEvent.RackPlayed(at(0, 8.0 + it), 9, true) }
        val result = PracticeStages.earn(racks, utcDay)
        assertEquals(4 * 50 + 25, result.totalXp)
        assertEquals(4, assertNotNull(result.days[utcDay(at(0))]).countOf(XpSource.PLAY_RACK))
    }

    @Test
    fun drillSetsEarn30WithTwoPerDrillAndSixInAllAndNeverTheSamples() {
        val sameDrill = (0 until 3).map { XpEvent.DrillSetLogged(at(0, 8.0 + it), "d1") }
        assertEquals(2 * 30 + 25, PracticeStages.earn(sameDrill, utcDay).totalXp)
        val eight = (0 until 8).map { XpEvent.DrillSetLogged(at(0, 8.0 + it * 0.5), "d${it / 2}") }
        assertEquals(6 * 30 + 25, PracticeStages.earn(eight, utcDay).totalXp)
        assertEquals(0, earn(XpEvent.DrillSetLogged(at(0), "d1", builtInSample = true)).totalXp)
        // The next day the per-drill count starts again.
        val twoDays = PracticeStages.earn(sameDrill + sameDrill.map { it.copy(atEpochMs = it.atEpochMs + dayMs) }, utcDay)
        assertEquals(2 * (2 * 30 + 25), twoDays.totalXp)
    }

    @Test
    fun theActiveDayIsEarnedOnceByAShotRackDrillSetOrScorekeeperRackAndByNothingElse() {
        assertEquals(25 + 30, earn(XpEvent.DrillSetLogged(at(0), "d1")).totalXp)
        assertEquals(25 + 10, earn(XpEvent.ScorekeeperRack(at(0))).totalXp)
        assertEquals(25 + 50, earn(XpEvent.RackPlayed(at(0), 9, true)).totalXp)
        assertEquals(25 + 10, earn(shot(at(0))).totalXp)
        // A table, a note, a scan, a lesson and a calibration are not play.
        assertEquals(25, earn(XpEvent.TableSaved(at(0), "t1")).totalXp)
        assertEquals(15, earn(XpEvent.TableDescribed(at(0), "t1")).totalXp)
        assertEquals(15, earn(XpEvent.PhotoScanned(at(0))).totalXp)
        assertEquals(20, earn(XpEvent.LessonFinished(at(0), "l1")).totalXp)
        assertEquals(40, earn(XpEvent.TableCalibrated(at(0), "t1")).totalXp)
        // One active day however many things happen, and one more on the next day.
        val mixed = earn(shot(at(0)), XpEvent.DrillSetLogged(at(0, 13.0), "d1"), XpEvent.ScorekeeperRack(at(0, 14.0)))
        assertEquals(25 + 10 + 30 + 10, mixed.totalXp)
        assertEquals(1, mixed.days.values.single().countOf(XpSource.ACTIVE_DAY))
        assertEquals(2 * 25 + 20, earn(shot(at(0)), shot(at(1))).totalXp)
    }

    @Test
    fun aTableSavedEarns25OnceAndTwoADay() {
        val three = (0 until 3).map { XpEvent.TableSaved(at(0, 8.0 + it), "t$it") }
        assertEquals(2 * 25, PracticeStages.earn(three, utcDay).totalXp)
        val twice = earn(XpEvent.TableSaved(at(0), "t1"), XpEvent.TableSaved(at(1), "t1"))
        assertEquals(25, twice.totalXp)
    }

    @Test
    fun aTableDescriptionEarns15OncePerTablePerDayAndThreeADay() {
        assertEquals(15, earn(XpEvent.TableDescribed(at(0), "t1"), XpEvent.TableDescribed(at(0, 13.0), "t1")).totalXp)
        val four = (0 until 4).map { XpEvent.TableDescribed(at(0, 8.0 + it), "t$it") }
        assertEquals(3 * 15, PracticeStages.earn(four, utcDay).totalXp)
        assertEquals(2 * 15, earn(XpEvent.TableDescribed(at(0), "t1"), XpEvent.TableDescribed(at(1), "t1")).totalXp)
    }

    @Test
    fun scansScoresAndLessonsHaveTheirLimits() {
        val scans = (0 until 5).map { XpEvent.PhotoScanned(at(0, 8.0 + it)) }
        assertEquals(4 * 15, PracticeStages.earn(scans, utcDay).totalXp)

        val racks = (0 until 12).map { XpEvent.ScorekeeperRack(at(0, 8.0 + it * 0.1)) }
        assertEquals(25 + 10 * 10, PracticeStages.earn(racks, utcDay).totalXp)

        // A lesson earns once ever; five different lessons a day.
        assertEquals(20, earn(XpEvent.LessonFinished(at(0), "l1"), XpEvent.LessonFinished(at(3), "l1")).totalXp)
        val lessons = (0 until 6).map { XpEvent.LessonFinished(at(0, 8.0 + it), "l$it") }
        assertEquals(5 * 20, PracticeStages.earn(lessons, utcDay).totalXp)
    }

    @Test
    fun aScorekeeperTakeBackRemovesTheLatestRackOfTheDay() {
        val result = earn(
            XpEvent.ScorekeeperRack(at(0, 8.0)),
            XpEvent.ScorekeeperRack(at(0, 9.0)),
            XpEvent.ScorekeeperRack(at(0, 10.0), takeBack = true),
        )
        assertEquals(25 + 10, result.totalXp)
        val day = result.days.values.single()
        assertEquals(1, day.countOf(XpSource.KEEP_SCORE))
        assertEquals(10, day.xpBySource[XpSource.KEEP_SCORE])
        assertEquals(-10, result.grants.last().xp)
        // A take-back with nothing to take back does nothing.
        assertEquals(0, earn(XpEvent.ScorekeeperRack(at(0), takeBack = true)).totalXp)
        // Taking back frees the place in the daily limit.
        val twelve = (0 until 10).map { XpEvent.ScorekeeperRack(at(0, 8.0 + it * 0.1)) } +
            XpEvent.ScorekeeperRack(at(0, 12.0), takeBack = true) + XpEvent.ScorekeeperRack(at(0, 13.0))
        assertEquals(25 + 10 * 10, PracticeStages.earn(twelve, utcDay).totalXp)
    }

    @Test
    fun aCalibrationEarns40OncePerTableInThirtyDays() {
        val result = PracticeStages.earn(
            listOf(
                XpEvent.TableCalibrated(at(0), "t1"),
                XpEvent.TableCalibrated(at(29), "t1"),
                XpEvent.TableCalibrated(at(30), "t1"),
                XpEvent.TableCalibrated(at(30, 13.0), "t2"),
            ),
            utcDay,
        )
        assertEquals(40 + 40 + 40, result.totalXp)
        assertEquals(listOf(0, 30), result.grants.filter { it.xp == 40 }.take(2).map { ((it.atEpochMs - base) / dayMs).toInt() })
    }

    // ---- local days, order, determinism ------------------------------------------------------------------------------

    @Test
    fun daysAreLocalCalendarDays() {
        val utcMinus4 = -4 * hour
        // 02:30 UTC on 2 December is 22:30 on 1 December at UTC-4; 04:30 UTC is 00:30 on 2 December.
        val late = base + 2 * hour + hour / 2
        val early = base + 4 * hour + hour / 2
        assertEquals(20_788L, PracticeStages.dayKey(late, utcMinus4))
        assertEquals(20_789L, PracticeStages.dayKey(early, utcMinus4))
        assertEquals(20_789L, PracticeStages.dayKey(late, 0L))
        assertEquals(20_789L, PracticeStages.dayKey(early, 0L))
        val events = listOf(shot(late), shot(early))
        // In the player's zone these are two days (two active days); in UTC they are one.
        assertEquals(2 * 25 + 2 * 10, PracticeStages.earn(events) { PracticeStages.dayKey(it, utcMinus4) }.totalXp)
        assertEquals(25 + 2 * 10, PracticeStages.earn(events, utcDay).totalXp)
        // Before 1970 the day numbers still floor.
        assertEquals(-1L, PracticeStages.dayKey(-1L, 0L))
        assertEquals(0L, PracticeStages.dayKey(0L, 0L))
    }

    @Test
    fun theOrderOfTheEventsDoesNotMatterAndTheSameEventsGiveTheSameResult() {
        val events: List<XpEvent> = (0 until 70).map { shot(at(0, 6.0 + it * 0.2), made = it % 3 != 0, source = if (it % 2 == 0) UpdateSource.PHOTO else UpdateSource.DRAG, placed = it % 5 == 0, reason = if (it % 3 == 0) MissReason.THIN else null) } +
            XpEvent.RackPlayed(at(0, 20.0), 9, true) + XpEvent.DrillSetLogged(at(1), "d1") + XpEvent.TableSaved(at(2), "t")
        val forward = PracticeStages.earn(events, utcDay)
        val shuffled = PracticeStages.earn(events.shuffled(kotlin.random.Random(7)), utcDay)
        assertEquals(forward, shuffled)
        assertEquals(forward, PracticeStages.earn(events, utcDay))
    }

    // ---- milestones ----------------------------------------------------------------------------------------------

    @Test
    fun milestonesAreReachedOnCountsAlone() {
        fun reached(shots: Int, used: Int, cuts: Int, placed: Int) =
            PracticeStages.milestonesReached(MilestoneCounts(shots, used, cuts, placed))
        assertEquals(emptyList<Milestone>(), reached(0, 0, 0, 0))
        assertEquals(listOf(Milestone.FIRST_SHOT), reached(1, 1, 0, 0))
        assertEquals(listOf(Milestone.FIRST_SHOT), reached(19, 19, 9, 0))
        assertEquals(listOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED), reached(20, 20, 0, 0))
        // 50 shots without 15 hard cuts do not reach the third milestone; with 15 they do.
        assertEquals(listOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED), reached(60, 50, 14, 0))
        assertEquals(
            listOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED, Milestone.FIFTY_SHOTS),
            reached(60, 50, 15, 0),
        )
        assertEquals(
            listOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED, Milestone.FIFTY_SHOTS),
            reached(120, 99, 40, 39),
        )
        assertEquals(
            listOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED, Milestone.FIFTY_SHOTS, Milestone.HUNDRED_SHOTS, Milestone.FORTY_PLACED_MADE),
            reached(120, 100, 30, 40),
        )
        // 40 placed made shots alone reach their own milestone.
        assertEquals(listOf(Milestone.FIRST_SHOT, Milestone.FORTY_PLACED_MADE), reached(45, 5, 0, 40))
    }

    @Test
    fun milestonesPayOnceAndTheirXpIsFixed() {
        assertEquals(listOf(50, 100, 150, 200, 150), Milestone.entries.map { it.xp })
        val counts = MilestoneCounts(recordedShots = 60, shotsUsed = 55, hardCuts = 16, madeWithCueBallPlaced = 3)
        val first = PracticeStages.newMilestones(counts, emptySet())
        assertEquals(listOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED, Milestone.FIFTY_SHOTS), first)
        assertEquals(300, first.sumOf { it.xp })
        assertEquals(emptyList<Milestone>(), PracticeStages.newMilestones(counts, first.toSet()))
        val later = counts.copy(shotsUsed = 100, hardCuts = 30)
        assertEquals(listOf(Milestone.HUNDRED_SHOTS), PracticeStages.newMilestones(later, first.toSet()))
    }

    @Test
    fun theSourcesAreDataWithTheirXpAndLimits() {
        fun rule(source: XpSource) = source.xp to source.dailyLimit
        assertEquals(10 to 50, rule(XpSource.RECORD_SHOT))
        assertEquals(5 to 50, rule(XpSource.UPDATE_BY_HAND))
        assertEquals(10 to 50, rule(XpSource.UPDATE_FROM_PHOTO))
        assertEquals(2 to 50, rule(XpSource.SAY_HOW_IT_MISSED))
        assertEquals(50 to 4, rule(XpSource.PLAY_RACK))
        assertEquals(30 to 6, rule(XpSource.LOG_DRILL_SET))
        assertEquals(25 to 1, rule(XpSource.ACTIVE_DAY))
        assertEquals(25 to 2, rule(XpSource.SAVE_TABLE))
        assertEquals(15 to 3, rule(XpSource.DESCRIBE_TABLE))
        assertEquals(15 to 4, rule(XpSource.SCAN_TABLE_PHOTO))
        assertEquals(10 to 10, rule(XpSource.KEEP_SCORE))
        assertEquals(20 to 5, rule(XpSource.FINISH_LESSON))
        assertEquals(40 to null, rule(XpSource.CALIBRATE_TABLE))
        assertEquals(
            setOf(XpSource.SCAN_TABLE_PHOTO, XpSource.KEEP_SCORE, XpSource.FINISH_LESSON, XpSource.CALIBRATE_TABLE),
            XpSource.entries.filter { it.fromActivityLog }.toSet(),
        )
        assertEquals(1_000, PracticeStages.DAILY_XP_CAP)
    }
}
