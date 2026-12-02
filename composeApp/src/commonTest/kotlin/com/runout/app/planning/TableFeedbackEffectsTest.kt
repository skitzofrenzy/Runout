package com.runout.app.planning

import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.storage.HardShotFeel
import com.runout.app.storage.PocketFeel
import com.runout.app.storage.RailFeel
import com.runout.app.storage.TableFeedback
import com.runout.app.storage.TableSpeedFeel
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableKind
import com.runout.engine.model.TableSpec
import com.runout.engine.profile.TableSpeedFeel as EngineTableSpeedFeel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TableFeedbackEffectsTest {
    private val tolerance = 1e-12
    private val nineFoot = TableSpec.nineFootPool()
    private val now = 1_795_867_200_000L

    private fun assertClose(expected: Double, actual: Double, message: String) =
        assertTrue(kotlin.math.abs(expected - actual) < tolerance, "$message: expected $expected, was $actual")

    private fun save(
        choice: TableFeedbackChoice,
        profile: com.runout.engine.calibration.SavedTableProfile? = null,
        previous: TableFeedback? = null,
        sessionTable: TableSpec? = nineFoot,
        name: String = "Club table 3",
        id: String = "fb",
    ) = TableFeedbackEffects.prepareSave(
        profile = profile,
        previous = previous,
        choice = choice,
        sessionTable = sessionTable,
        newTableName = name,
        newProfileId = "table-1",
        feedbackId = id,
        nowEpochMs = now,
    )

    // ---- speed ------------------------------------------------------------------------------------------------

    @Test
    fun fastRollsWithAFifthLessResistanceAndSlowWithAQuarterMore() {
        val cloth = ClothParams(rollingResistanceMuR = 0.010)
        assertClose(0.008, TableFeedbackEffects.cloth(cloth, TableFeedbackChoice(speed = TableSpeedFeel.FAST)).rollingResistanceMuR, "fast")
        assertClose(0.0125, TableFeedbackEffects.cloth(cloth, TableFeedbackChoice(speed = TableSpeedFeel.SLOW)).rollingResistanceMuR, "slow")
    }

    @Test
    fun speedIsClampedToTheRangeTheClothAllows() {
        val fast = TableFeedbackEffects.cloth(ClothParams(rollingResistanceMuR = 0.005), TableFeedbackChoice(speed = TableSpeedFeel.FAST))
        assertClose(0.004, fast.rollingResistanceMuR, "fast is held at the lowest resistance")
        val slow = TableFeedbackEffects.cloth(ClothParams(rollingResistanceMuR = 0.024), TableFeedbackChoice(speed = TableSpeedFeel.SLOW))
        assertClose(0.025, slow.rollingResistanceMuR, "slow is held at the highest resistance")
    }

    @Test
    fun normalSpeedAndRailsLeaveTheClothExactlyAsItWas() {
        val odd = ClothParams(rollingResistanceMuR = 0.003, cushionRestitutionEc = 0.95)
        val choice = TableFeedbackChoice(speed = TableSpeedFeel.NORMAL, rails = RailFeel.NORMAL)
        assertEquals(odd, TableFeedbackEffects.cloth(odd, choice))
        assertEquals(odd, TableFeedbackEffects.cloth(odd, TableFeedbackChoice()))
    }

    @Test
    fun speedLeavesEveryOtherCoefficientAlone() {
        val cloth = ClothParams(slidingFrictionMuS = 0.23, cushionFrictionFc = 0.18)
        val fast = TableFeedbackEffects.cloth(cloth, TableFeedbackChoice(speed = TableSpeedFeel.FAST))
        assertEquals(cloth.slidingFrictionMuS, fast.slidingFrictionMuS)
        assertEquals(cloth.cushionFrictionFc, fast.cushionFrictionFc)
        assertEquals(cloth.spinningFrictionMuSp, fast.spinningFrictionMuSp)
        assertEquals(cloth.cushionRestitutionEc, fast.cushionRestitutionEc)
    }

    // ---- rails ------------------------------------------------------------------------------------------------

    @Test
    fun livelyRailsAddFiveHundredthsAndDeadRailsTakeSevenOff() {
        val cloth = ClothParams(cushionRestitutionEc = 0.75)
        assertClose(0.80, TableFeedbackEffects.cloth(cloth, TableFeedbackChoice(rails = RailFeel.LIVELY)).cushionRestitutionEc, "lively")
        assertClose(0.68, TableFeedbackEffects.cloth(cloth, TableFeedbackChoice(rails = RailFeel.DEAD)).cushionRestitutionEc, "dead")
    }

    @Test
    fun railBounceIsClampedToTheRangeTheCushionAllows() {
        val lively = TableFeedbackEffects.cloth(ClothParams(cushionRestitutionEc = 0.90), TableFeedbackChoice(rails = RailFeel.LIVELY))
        assertClose(ClothParams.MAX_CUSHION_RESTITUTION_EC, lively.cushionRestitutionEc, "lively is held at the top")
        val dead = TableFeedbackEffects.cloth(ClothParams(cushionRestitutionEc = 0.55), TableFeedbackChoice(rails = RailFeel.DEAD))
        assertClose(ClothParams.MIN_CUSHION_RESTITUTION_EC, dead.cushionRestitutionEc, "dead is held at the bottom")
    }

    // ---- pockets ----------------------------------------------------------------------------------------------

    @Test
    fun poolCutsAreOrderedFromTightestToLoosest() {
        assertEquals(
            listOf(PocketPreset.PRO_CUT, PocketPreset.TOURNAMENT, PocketPreset.BAR_BOX),
            TableFeedbackEffects.poolPocketsTightToLoose,
        )
    }

    @Test
    fun tightAndGenerousStepOneCutAndStopAtTheEnds() {
        fun step(from: PocketPreset?, feel: PocketFeel?, kind: TableKind = TableKind.POOL) =
            TableFeedbackEffects.pocketPreset(from, kind, feel)
        assertEquals(PocketPreset.PRO_CUT, step(PocketPreset.TOURNAMENT, PocketFeel.TIGHT))
        assertEquals(PocketPreset.BAR_BOX, step(PocketPreset.TOURNAMENT, PocketFeel.GENEROUS))
        assertEquals(PocketPreset.TOURNAMENT, step(PocketPreset.BAR_BOX, PocketFeel.TIGHT))
        assertEquals(PocketPreset.TOURNAMENT, step(PocketPreset.PRO_CUT, PocketFeel.GENEROUS))
        assertEquals(PocketPreset.PRO_CUT, step(PocketPreset.PRO_CUT, PocketFeel.TIGHT), "nothing tighter than the tightest")
        assertEquals(PocketPreset.BAR_BOX, step(PocketPreset.BAR_BOX, PocketFeel.GENEROUS), "nothing looser than the loosest")
        assertEquals(PocketPreset.BAR_BOX, step(PocketPreset.BAR_BOX, PocketFeel.NORMAL))
        assertEquals(PocketPreset.BAR_BOX, step(PocketPreset.BAR_BOX, null))
    }

    @Test
    fun snookerHasOneCutAndCustomPocketsStepFromTheDefaultCut() {
        assertEquals(
            PocketPreset.SNOOKER,
            TableFeedbackEffects.pocketPreset(PocketPreset.SNOOKER, TableKind.SNOOKER, PocketFeel.TIGHT),
        )
        assertEquals(
            PocketPreset.PRO_CUT,
            TableFeedbackEffects.pocketPreset(null, TableKind.POOL, PocketFeel.TIGHT),
            "custom pockets step from the tournament cut",
        )
        assertNull(TableFeedbackEffects.pocketPreset(null, TableKind.POOL, PocketFeel.NORMAL), "custom pockets stay custom")
    }

    // ---- hard shots -------------------------------------------------------------------------------------------

    @Test
    fun sometimesJumpSetsTheLimitFromTheSpeedPicked() {
        val atEight = TableFeedbackChoice(hardShots = HardShotFeel.SOMETIMES_JUMP, hardShotUnits = 8.0)
        assertEquals(PlayerProfile.speedForUnits(8.0), TableFeedbackEffects.hardShotLimitMps(null, atEight))
        assertEquals(
            PlayerProfile.speedForUnits(8.0),
            TableFeedbackEffects.hardShotLimitMps(null, TableFeedbackChoice(hardShots = HardShotFeel.SOMETIMES_JUMP)),
            "the slider starts at speed 8",
        )
        val atFour = atEight.copy(hardShotUnits = 4.0)
        assertEquals(PlayerProfile.speedForUnits(4.0), TableFeedbackEffects.hardShotLimitMps(9.0, atFour))
        assertTrue(PlayerProfile.speedForUnits(TableFeedbackEffects.MIN_HARD_SHOT_UNITS) > TableSpec.MIN_HARD_SHOT_LIMIT_MPS)
    }

    @Test
    fun stayOnRemovesTheLimitAndNoAnswerKeepsIt() {
        assertNull(TableFeedbackEffects.hardShotLimitMps(3.0, TableFeedbackChoice(hardShots = HardShotFeel.STAY_ON)))
        assertEquals(3.0, TableFeedbackEffects.hardShotLimitMps(3.0, TableFeedbackChoice(hardShots = null)))
    }

    // ---- replacing an earlier feedback ------------------------------------------------------------------------

    @Test
    fun aSecondFeedbackReplacesTheFirstOnesEffectInsteadOfAddingToIt() {
        val first = save(TableFeedbackChoice(speed = TableSpeedFeel.FAST, rails = RailFeel.LIVELY, pockets = PocketFeel.TIGHT), id = "fb-1")
        assertClose(0.008, first.profile.calibratedParams.cloth.rollingResistanceMuR, "after the first, fast")
        assertEquals(PocketPreset.PRO_CUT, first.result.pocketPreset)

        // The table in use now carries the first result; the second feedback still starts from the table as it was.
        val inUse = nineFoot.withClothParams(first.result.cloth).withPocketPreset(PocketPreset.PRO_CUT)
        val second = save(
            TableFeedbackChoice(speed = TableSpeedFeel.FAST, rails = RailFeel.LIVELY, pockets = PocketFeel.TIGHT),
            profile = first.profile,
            previous = first.feedback,
            sessionTable = inUse,
            id = "fb-2",
        )
        assertClose(0.008, second.profile.calibratedParams.cloth.rollingResistanceMuR, "fast again is not fast twice")
        assertClose(nineFoot.cloth.cushionRestitutionEc + 0.05, second.profile.calibratedParams.cloth.cushionRestitutionEc, "lively again")
        assertEquals(PocketPreset.PRO_CUT, second.result.pocketPreset, "tight again is not two steps tighter")

        val third = save(
            TableFeedbackChoice(speed = TableSpeedFeel.SLOW, rails = RailFeel.NORMAL, pockets = PocketFeel.NORMAL),
            profile = second.profile,
            previous = second.feedback,
            sessionTable = inUse,
            id = "fb-3",
        )
        assertClose(0.0125, third.profile.calibratedParams.cloth.rollingResistanceMuR, "slow replaces fast")
        assertClose(nineFoot.cloth.cushionRestitutionEc, third.profile.calibratedParams.cloth.cushionRestitutionEc, "normal rails go back")
        assertEquals(PocketPreset.TOURNAMENT, third.result.pocketPreset, "normal pockets go back to the cut before feedback")
        assertEquals(nineFoot.cloth, third.profile.baseTableSpec.cloth, "the cloth before feedback is kept as it was")
    }

    @Test
    fun aLaterHardShotAnswerReplacesTheEarlierOne() {
        val jump = save(TableFeedbackChoice(hardShots = HardShotFeel.SOMETIMES_JUMP, hardShotUnits = 8.0), id = "fb-1")
        assertEquals(PlayerProfile.speedForUnits(8.0), jump.result.hardShotLimitMps)
        assertEquals(PlayerProfile.speedForUnits(8.0), jump.profile.baseTableSpec.hardShotLimitMps)
        assertEquals(PlayerProfile.speedForUnits(8.0), jump.feedback.hardShotLimitMps)

        val inUse = nineFoot.withHardShotLimit(jump.result.hardShotLimitMps)
        val stay = save(
            TableFeedbackChoice(hardShots = HardShotFeel.STAY_ON),
            profile = jump.profile,
            previous = jump.feedback,
            sessionTable = inUse,
            id = "fb-2",
        )
        assertNull(stay.result.hardShotLimitMps)
        assertNull(stay.profile.baseTableSpec.hardShotLimitMps)
        assertNull(stay.feedback.hardShotLimitMps, "the limit is stored only for sometimes jump")
    }

    // ---- a table measured with the drills ---------------------------------------------------------------------

    @Test
    fun aCalibratedTableTakesOnlyThePocketsAndTheHardShotLimit() {
        val calibrated = SampleCalibrationSessions.defaultSavedProfiles().first()
        assertTrue(TableFeedbackEffects.isMeasured(calibrated))
        val inUse = calibrated.toEffectiveTableSpec().withPocketPreset(PocketPreset.TOURNAMENT)
        val result = save(
            TableFeedbackChoice(
                speed = TableSpeedFeel.FAST,
                rails = RailFeel.LIVELY,
                pockets = PocketFeel.TIGHT,
                hardShots = HardShotFeel.SOMETIMES_JUMP,
                hardShotUnits = 8.0,
            ),
            profile = calibrated,
            sessionTable = inUse,
        )
        assertEquals(calibrated.calibratedParams, result.profile.calibratedParams, "the measured values are kept")
        assertEquals(calibrated.calibratedParams.cloth, result.result.cloth)
        assertEquals(calibrated.slopeMap, result.profile.slopeMap)
        assertEquals(PocketPreset.PRO_CUT, result.result.pocketPreset)
        assertEquals(PlayerProfile.speedForUnits(8.0), result.result.hardShotLimitMps)
        assertEquals(PlayerProfile.speedForUnits(8.0), result.profile.baseTableSpec.hardShotLimitMps)
        // The answers are still stored.
        assertEquals(TableSpeedFeel.FAST, result.feedback.speed)
        assertEquals(RailFeel.LIVELY, result.feedback.rails)
    }

    @Test
    fun aTableDescribedOnlyByFeedbackIsNotMeasured() {
        val described = save(TableFeedbackChoice(speed = TableSpeedFeel.FAST)).profile
        assertTrue(!TableFeedbackEffects.isMeasured(described))
        assertTrue(!TableFeedbackEffects.isMeasured(TableFeedbackEffects.profileFromTable("x", "y", nineFoot, "2026-11-28")))
    }

    // ---- a table with no saved table yet ----------------------------------------------------------------------

    @Test
    fun aNewTableIsSavedFromTheTableInUseWithItsClothContactAndTodaysDate() {
        val custom = nineFoot.withClothParams(ClothParams(rollingResistanceMuR = 0.012, cushionRestitutionEc = 0.7))
        val fresh = TableFeedbackEffects.profileFromTable("table-1", "Club table 3", custom, "2026-11-28")
        assertEquals("table-1", fresh.id)
        assertEquals("Club table 3", fresh.profileName)
        assertEquals(custom.cloth, fresh.calibratedParams.cloth)
        assertEquals(custom.ballContact.frictionMu, fresh.calibratedParams.ballBallFrictionMuB)
        assertEquals(custom, fresh.baseTableSpec)

        val saved = save(TableFeedbackChoice(speed = TableSpeedFeel.FAST), sessionTable = custom, name = "  Club table 3  ")
        assertEquals("table-1", saved.profile.id)
        assertEquals("Club table 3", saved.profile.profileName, "the name is trimmed")
        assertEquals("2026-11-28", saved.profile.calibratedDateIso)
        assertEquals(saved.profile.id, saved.feedback.tableProfileId)
        assertClose(0.012 * 0.8, saved.profile.calibratedParams.cloth.rollingResistanceMuR, "feedback is applied to the cloth it started from")
        assertEquals(custom.cloth, saved.profile.baseTableSpec.cloth, "the table's own cloth is kept as the base")
    }

    @Test
    fun aNameIsAtMostFortyCharactersAndANoteTwoHundred() {
        val saved = save(TableFeedbackChoice(note = "x".repeat(500)), name = "n".repeat(100))
        assertEquals(TableFeedbackEffects.NAME_MAX_LENGTH, saved.profile.profileName.length)
        assertEquals(TableFeedbackEffects.NOTE_MAX_LENGTH, assertNotNull(saved.feedback.note).length)
    }

    @Test
    fun aBlankNoteIsStoredAsNoNote() {
        assertNull(save(TableFeedbackChoice(note = "   ")).feedback.note)
        assertEquals("Fast at the end", save(TableFeedbackChoice(note = " Fast at the end ")).feedback.note)
    }

    @Test
    fun theSavedFeedbackHoldsOnlyWhatThePlayerSaid() {
        val saved = save(
            TableFeedbackChoice(
                speed = TableSpeedFeel.SLOW,
                pockets = PocketFeel.GENEROUS,
                rails = RailFeel.DEAD,
                hardShots = HardShotFeel.SOMETIMES_JUMP,
                hardShotUnits = 6.0,
                note = "Sticky near the cushion",
            ),
            id = "fb-9",
        )
        assertEquals(
            TableFeedback(
                id = "fb-9",
                tableProfileId = "table-1",
                recordedAtEpochMs = now,
                speed = TableSpeedFeel.SLOW,
                pockets = PocketFeel.GENEROUS,
                rails = RailFeel.DEAD,
                hardShots = HardShotFeel.SOMETIMES_JUMP,
                hardShotLimitMps = PlayerProfile.speedForUnits(6.0),
                note = "Sticky near the cushion",
            ),
            saved.feedback,
        )
    }

    // ---- the sheet's starting point ---------------------------------------------------------------------------

    @Test
    fun theSheetStartsFromTheLastFeedbackOrFromNormal() {
        assertEquals(
            TableFeedbackChoice(speed = TableSpeedFeel.NORMAL, pockets = PocketFeel.NORMAL, rails = RailFeel.NORMAL),
            TableFeedbackEffects.choiceOf(null),
        )
        val saved = save(
            TableFeedbackChoice(
                speed = TableSpeedFeel.FAST,
                pockets = PocketFeel.TIGHT,
                rails = RailFeel.LIVELY,
                hardShots = HardShotFeel.SOMETIMES_JUMP,
                hardShotUnits = 6.5,
                note = "hello",
            ),
        ).feedback
        val again = TableFeedbackEffects.choiceOf(saved)
        assertEquals(TableSpeedFeel.FAST, again.speed)
        assertEquals(PocketFeel.TIGHT, again.pockets)
        assertEquals(RailFeel.LIVELY, again.rails)
        assertEquals(HardShotFeel.SOMETIMES_JUMP, again.hardShots)
        assertEquals(6.5, again.hardShotUnits)
        assertEquals("hello", again.note)
    }

    @Test
    fun aSampleTableIsNeverTheOneFeedbackChanges() {
        val samples = SampleCalibrationSessions.defaultSavedProfiles()
        val own = TableFeedbackEffects.profileFromTable("mine", "Mine", nineFoot, "2026-11-28")
        val all = samples + own
        val sampleIds = samples.map { it.id }.toSet()
        assertNull(TableFeedbackEffects.profileInUse(all, samples.first().id, sampleIds))
        assertEquals(own, TableFeedbackEffects.profileInUse(all, "mine", sampleIds))
        assertNull(TableFeedbackEffects.profileInUse(all, null, sampleIds))
        // A sample the player saved for themselves (it is no longer a sample) is theirs to change.
        assertEquals(samples.first(), TableFeedbackEffects.profileInUse(all, samples.first().id, emptySet()))
    }

    // ---- date and engine mapping ------------------------------------------------------------------------------

    @Test
    fun isoDatesAreFormattedInUtc() {
        assertEquals("1970-01-01", TableFeedbackEffects.isoDateOf(0L))
        assertEquals("1969-12-31", TableFeedbackEffects.isoDateOf(-1_000L))
        assertEquals("2000-02-29", TableFeedbackEffects.isoDateOf(951_868_799_000L))
        assertEquals("2026-11-28", TableFeedbackEffects.isoDateOf(1_795_867_200_000L))
    }

    @Test
    fun everyStoredSpeedFeelMapsToTheEngineWordOfTheSameName() {
        assertEquals(EngineTableSpeedFeel.SLOW, TableSpeedFeel.SLOW.toEngineSpeedFeel())
        assertEquals(EngineTableSpeedFeel.NORMAL, TableSpeedFeel.NORMAL.toEngineSpeedFeel())
        assertEquals(EngineTableSpeedFeel.FAST, TableSpeedFeel.FAST.toEngineSpeedFeel())
        assertEquals(TableSpeedFeel.entries.map { it.name }, EngineTableSpeedFeel.entries.map { it.name })
    }
}
