package com.runout.app.storage

import com.runout.app.ui.AppDisplayMode
import com.runout.app.ui.PlanningHorizonOption
import com.runout.app.ui.UnitSystem
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameType
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SetupPreferencesStoreTest {

    @Test
    fun roundTripSerializationPreservesAllSetupFields() {
        val cases = listOf(
            SavedSetupPreferences(
                hasCompletedSetup = true,
                experienceLevel = ExperienceLevel.BEGINNER,
                shaftType = ShaftType.STANDARD,
                gameType = GameType.EIGHT_BALL,
                useUkBlackball = true,
                tableSizePreset = TableSizePreset.SEVEN_FOOT,
                displayMode = AppDisplayMode.SIMPLE,
            ),
            SavedSetupPreferences(
                hasCompletedSetup = true,
                experienceLevel = ExperienceLevel.INTERMEDIATE,
                shaftType = ShaftType.LOW_DEFLECTION,
                gameType = GameType.NINE_BALL,
                useUkBlackball = false,
                tableSizePreset = TableSizePreset.EIGHT_FOOT,
                displayMode = AppDisplayMode.SIMPLE,
            ),
            SavedSetupPreferences(
                hasCompletedSetup = true,
                experienceLevel = ExperienceLevel.ADVANCED,
                shaftType = ShaftType.LOW_DEFLECTION,
                gameType = GameType.TEN_BALL,
                useUkBlackball = false,
                tableSizePreset = TableSizePreset.NINE_FOOT,
                displayMode = AppDisplayMode.PRO,
            ),
            SavedSetupPreferences(
                hasCompletedSetup = false,
                experienceLevel = ExperienceLevel.ADVANCED,
                shaftType = ShaftType.STANDARD,
                gameType = GameType.TEN_BALL,
                useUkBlackball = false,
                tableSizePreset = TableSizePreset.SNOOKER_12FT,
                displayMode = AppDisplayMode.PRO,
            ),
        )

        for (expected in cases) {
            val encoded = expected.toKeyValueMap()
            val decoded = SavedSetupPreferences.fromKeyValueMap(encoded)
            assertEquals(expected, decoded)
        }
    }

    @Test
    fun theDefaultsViewKeysRoundTripAndDefaultToTheDocumentedValues() {
        val fresh = SavedSetupPreferences(hasCompletedSetup = true)
        assertNull(fresh.defaultPlanLength)
        assertEquals(NextButtonMode.PREVIEW, fresh.nextButtonMode)
        assertTrue(fresh.showRunoutChance)
        assertTrue(fresh.showSafetyChance)
        assertFalse(fresh.useMyStats)
        assertTrue(fresh.speedAdvice)

        for (length in DefaultPlanLength.entries) {
            val changed = SavedSetupPreferences(
                hasCompletedSetup = true,
                defaultPlanLength = length,
                nextButtonMode = NextButtonMode.RECORD,
                showRunoutChance = false,
                showSafetyChance = false,
                useMyStats = true,
                speedAdvice = false,
            )
            val encoded = changed.toKeyValueMap()
            assertEquals(length.storageKey, encoded[SavedSetupPreferences.KEY_DEFAULT_PLAN_LENGTH])
            assertEquals(changed, SavedSetupPreferences.fromKeyValueMap(encoded), length.name)
        }
    }

    @Test
    fun theDefaultsKeysAreTheDocumentedStringsAndAreAllStored() {
        assertEquals(
            listOf("1", "2", "3", "5", "FULL"),
            DefaultPlanLength.entries.map { it.storageKey },
        )
        val keys = listOf(
            SavedSetupPreferences.KEY_DEFAULT_PLAN_LENGTH,
            SavedSetupPreferences.KEY_NEXT_BUTTON_MODE,
            SavedSetupPreferences.KEY_SHOW_RUNOUT_CHANCE,
            SavedSetupPreferences.KEY_SHOW_SAFETY_CHANCE,
            SavedSetupPreferences.KEY_USE_MY_STATS,
            SavedSetupPreferences.KEY_SPEED_ADVICE,
        )
        assertEquals(
            listOf(
                "default_plan_length", "next_button_mode", "show_runout_chance",
                "show_safety_chance", "use_my_stats", "speed_advice",
            ),
            keys,
        )
        // The platform stores read and clear exactly ALL_KEYS, so every key a save writes must be listed.
        assertTrue(SavedSetupPreferences.ALL_KEYS.containsAll(keys))
        val everything = SavedSetupPreferences(defaultPlanLength = DefaultPlanLength.FIVE, preferredSpeedUnits = 5.0)
        assertTrue(SavedSetupPreferences.ALL_KEYS.containsAll(everything.toKeyValueMap().keys))
    }

    @Test
    fun storedDataWithoutTheDefaultsKeysLoadsWithTheirDefaultsAndKeepsTheOtherValues() {
        val old = mapOf(
            SavedSetupPreferences.KEY_SETUP_COMPLETED to "true",
            SavedSetupPreferences.KEY_EXPERIENCE_LEVEL to ExperienceLevel.ADVANCED.name,
            SavedSetupPreferences.KEY_GAME_TYPE to GameType.NINE_BALL.name,
            SavedSetupPreferences.KEY_SPEED_SCALE_VERSION to SavedSetupPreferences.SPEED_SCALE_VERSION_GEOMETRIC.toString(),
            SavedSetupPreferences.KEY_PREFERRED_SPEED_UNITS to "6.5",
        )
        val (loaded, didMigrate) = assertNotNull(SavedSetupPreferences.migrateIfNeeded(old))
        assertFalse(didMigrate, "missing optional keys need no rewrite")
        assertEquals(ExperienceLevel.ADVANCED, loaded.experienceLevel)
        assertEquals(GameType.NINE_BALL, loaded.gameType)
        assertEquals(6.5, loaded.preferredSpeedUnits)
        assertNull(loaded.defaultPlanLength)
        assertEquals(NextButtonMode.PREVIEW, loaded.nextButtonMode)
        assertTrue(loaded.showRunoutChance)
        assertTrue(loaded.showSafetyChance)
        assertFalse(loaded.useMyStats)
        assertTrue(loaded.speedAdvice)
    }

    @Test
    fun unreadableDefaultsValuesFallBackToTheirDefaults() {
        val map = mapOf(
            SavedSetupPreferences.KEY_SETUP_COMPLETED to "true",
            SavedSetupPreferences.KEY_SPEED_SCALE_VERSION to SavedSetupPreferences.SPEED_SCALE_VERSION_GEOMETRIC.toString(),
            SavedSetupPreferences.KEY_DEFAULT_PLAN_LENGTH to "4",
            SavedSetupPreferences.KEY_NEXT_BUTTON_MODE to "SOMETIMES",
            SavedSetupPreferences.KEY_SHOW_RUNOUT_CHANCE to "maybe",
            SavedSetupPreferences.KEY_SHOW_SAFETY_CHANCE to "",
            SavedSetupPreferences.KEY_USE_MY_STATS to "yes",
            SavedSetupPreferences.KEY_SPEED_ADVICE to "1",
        )
        val loaded = assertNotNull(SavedSetupPreferences.fromKeyValueMap(map))
        assertEquals(SavedSetupPreferences(hasCompletedSetup = true), loaded)
    }

    @Test
    fun migrationOfTheLegacySpeedScaleKeepsTheDefaultsKeys() {
        val map = legacyMap(ExperienceLevel.INTERMEDIATE, speedUnits = "5") + mapOf(
            SavedSetupPreferences.KEY_DEFAULT_PLAN_LENGTH to "FULL",
            SavedSetupPreferences.KEY_USE_MY_STATS to "true",
        )
        val (prefs, didMigrate) = assertNotNull(SavedSetupPreferences.migrateIfNeeded(map))
        assertTrue(didMigrate)
        assertEquals(DefaultPlanLength.FULL, prefs.defaultPlanLength)
        assertTrue(prefs.useMyStats)
        assertEquals(SavedSetupPreferences.SPEED_SCALE_VERSION_GEOMETRIC, prefs.speedScaleVersion)
    }

    @Test
    fun theStartingPlanLengthIsTheStoredDefaultOrElseChosenBySkill() {
        val beginner = SavedSetupPreferences(experienceLevel = ExperienceLevel.BEGINNER)
        val advanced = SavedSetupPreferences(experienceLevel = ExperienceLevel.ADVANCED)
        assertEquals(PlanningHorizonOption.TWO_BALL, beginner.toPlanningHorizon())
        assertEquals(PlanningHorizonOption.THREE_BALL, advanced.toPlanningHorizon())
        assertEquals(
            PlanningHorizonOption.FULL_RACK,
            beginner.copy(defaultPlanLength = DefaultPlanLength.FULL).toPlanningHorizon(),
        )
        assertEquals(
            PlanningHorizonOption.ONE_SHOT,
            advanced.copy(defaultPlanLength = DefaultPlanLength.ONE).toPlanningHorizon(),
        )
        // Full rack is never the starting value unless the person chose it.
        for (level in ExperienceLevel.entries) {
            assertFalse(SavedSetupPreferences(experienceLevel = level).toPlanningHorizon().fullRack, level.name)
        }
    }

    @Test
    fun defaultPlanLengthMapsToAndFromTheHorizonOptions() {
        for (length in DefaultPlanLength.entries) {
            assertEquals(length, DefaultPlanLength.fromOption(length.option))
        }
        assertNull(DefaultPlanLength.fromOption(PlanningHorizonOption.FOUR_BALL))
        assertNull(DefaultPlanLength.fromOption(PlanningHorizonOption.DEEP_RUNOUT))
        assertNull(DefaultPlanLength.fromStorageKey("4"))
        assertNull(DefaultPlanLength.fromStorageKey(null))
        assertTrue(PlanningHorizonOption.FULL_RACK.fullRack)
        assertEquals(5, PlanningHorizonOption.FULL_RACK.horizonShots)
        assertEquals(
            PlanningHorizonOption.FIVE_BALL.ordinal + 1,
            PlanningHorizonOption.FULL_RACK.ordinal,
            "Full rack is listed straight after 5-Ball",
        )
    }

    @Test
    fun missingCompletedFlagReturnsNull() {
        assertNull(SavedSetupPreferences.fromKeyValueMap(emptyMap()))
        assertNull(
            SavedSetupPreferences.fromKeyValueMap(
                mapOf(
                    SavedSetupPreferences.KEY_EXPERIENCE_LEVEL to ExperienceLevel.ADVANCED.name,
                    SavedSetupPreferences.KEY_GAME_TYPE to GameType.NINE_BALL.name,
                ),
            ),
        )
    }

    @Test
    fun invalidOrPartialEntriesFallBackSafelyToDefaults() {
        val decoded = SavedSetupPreferences.fromKeyValueMap(
            mapOf(
                SavedSetupPreferences.KEY_SETUP_COMPLETED to "true",
                SavedSetupPreferences.KEY_EXPERIENCE_LEVEL to "GRANDMASTER",
                SavedSetupPreferences.KEY_SHAFT_TYPE to "UNKNOWN_SHAFT",
                SavedSetupPreferences.KEY_GAME_TYPE to "ONE_POCKET",
                SavedSetupPreferences.KEY_USE_UK_BLACKBALL to "not_a_boolean",
                SavedSetupPreferences.KEY_TABLE_SIZE to "10ft_custom",
                SavedSetupPreferences.KEY_DISPLAY_MODE to "EXPERT",
            ),
        )

        assertEquals(
            SavedSetupPreferences(
                hasCompletedSetup = true,
                experienceLevel = ExperienceLevel.INTERMEDIATE,
                shaftType = ShaftType.STANDARD,
                gameType = GameType.EIGHT_BALL,
                useUkBlackball = false,
                tableSizePreset = TableSizePreset.NINE_FOOT,
                displayMode = AppDisplayMode.SIMPLE,
            ),
            decoded,
        )
    }

    @Test
    fun tableSizePresetMapsAllStandardSpecsAndLengths() {
        assertEquals(TableSizePreset.SEVEN_FOOT, TableSizePreset.fromTableSpec(TableSpec.sevenFootPool()))
        assertEquals(TableSizePreset.EIGHT_FOOT, TableSizePreset.fromTableSpec(TableSpec.eightFootPool()))
        assertEquals(TableSizePreset.NINE_FOOT, TableSizePreset.fromTableSpec(TableSpec.nineFootPool()))
        assertEquals(TableSizePreset.SNOOKER_12FT, TableSizePreset.fromTableSpec(TableSpec.fullSizeSnooker()))

        // Custom-named spec still resolves by closest table length
        val customBarBox = TableSpec(lengthMeters = 1.99, widthMeters = 0.995, name = "Bar Table")
        assertEquals(TableSizePreset.SEVEN_FOOT, TableSizePreset.fromTableSpec(customBarBox))
    }

    @Test
    fun derivedHelpersMatchSetupConfiguration() {
        val ukBeginner = SavedSetupPreferences(
            hasCompletedSetup = true,
            experienceLevel = ExperienceLevel.BEGINNER,
            shaftType = ShaftType.STANDARD,
            gameType = GameType.EIGHT_BALL,
            useUkBlackball = true,
            tableSizePreset = TableSizePreset.SEVEN_FOOT,
            displayMode = AppDisplayMode.SIMPLE,
        )
        assertEquals(ExperienceLevel.BEGINNER, ukBeginner.toPlayerProfile().experienceLevel)
        assertTrue(ukBeginner.toBallSetProfile().isUkBlackball)
        assertEquals(GameType.EIGHT_BALL, ukBeginner.toRulesState().gameType)
        assertEquals(EightBallGroup.OPEN, ukBeginner.toRulesState().eightBallGroup)
        assertEquals(PlanningHorizonOption.TWO_BALL, ukBeginner.toPlanningHorizon())

        val proNineBall = SavedSetupPreferences(
            hasCompletedSetup = true,
            experienceLevel = ExperienceLevel.ADVANCED,
            shaftType = ShaftType.LOW_DEFLECTION,
            gameType = GameType.NINE_BALL,
            useUkBlackball = false,
            tableSizePreset = TableSizePreset.NINE_FOOT,
            displayMode = AppDisplayMode.PRO,
        )
        val profile = proNineBall.toPlayerProfile()
        assertEquals(ExperienceLevel.ADVANCED, profile.experienceLevel)
        assertEquals(ShaftType.LOW_DEFLECTION, profile.shaftType)
        assertFalse(proNineBall.toBallSetProfile().isUkBlackball)
        assertEquals(GameType.NINE_BALL, proNineBall.toRulesState().gameType)
        assertEquals(PlanningHorizonOption.THREE_BALL, proNineBall.toPlanningHorizon())
    }

    private fun legacyMap(
        level: ExperienceLevel,
        speedUnits: String? = null,
        speedControlRating: String? = null,
        version: String? = null,
    ): Map<String, String> = buildMap {
        put(SavedSetupPreferences.KEY_SETUP_COMPLETED, "true")
        put(SavedSetupPreferences.KEY_EXPERIENCE_LEVEL, level.name)
        put(SavedSetupPreferences.KEY_SHAFT_TYPE, ShaftType.STANDARD.name)
        put(SavedSetupPreferences.KEY_GAME_TYPE, GameType.NINE_BALL.name)
        put(SavedSetupPreferences.KEY_USE_UK_BLACKBALL, "false")
        put(SavedSetupPreferences.KEY_TABLE_SIZE, TableSizePreset.NINE_FOOT.storageKey)
        put(SavedSetupPreferences.KEY_DISPLAY_MODE, AppDisplayMode.SIMPLE.name)
        speedUnits?.let { put(SavedSetupPreferences.KEY_PREFERRED_SPEED_UNITS, it) }
        speedControlRating?.let { put(SavedSetupPreferences.KEY_SPEED_CONTROL_RATING, it) }
        version?.let { put(SavedSetupPreferences.KEY_SPEED_SCALE_VERSION, it) }
    }

    @Test
    fun setupWithoutScaleVersionIsMigratedOnceAndMarkedCurrent() {
        // What earlier releases stored: no speed keys, so no scale version.
        val (migrated, didMigrate) = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(legacyMap(ExperienceLevel.INTERMEDIATE)),
        )
        assertTrue(didMigrate)
        assertEquals(SavedSetupPreferences.SPEED_SCALE_VERSION_GEOMETRIC, migrated.speedScaleVersion)
        assertNull(migrated.preferredSpeedUnits)

        // The rewritten map is already current: loading it again migrates nothing.
        val (again, didMigrateAgain) = assertNotNull(SavedSetupPreferences.migrateIfNeeded(migrated.toKeyValueMap()))
        assertFalse(didMigrateAgain)
        assertEquals(migrated, again)
    }

    @Test
    fun aStoredSpeedOnTheCurrentScaleKeepsItsQuarterOrHalfMarkAndIsWrittenWithoutTrailingZeros() {
        fun loaded(text: String) = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.INTERMEDIATE, speedUnits = text, version = "2"),
            ),
        ).first.preferredSpeedUnits
        // A half mark written by an earlier release, and a quarter mark.
        assertEquals(7.5, loaded("7.5"))
        assertEquals(7.25, loaded("7.25"))

        fun written(units: Double) = SavedSetupPreferences(preferredSpeedUnits = units)
            .toKeyValueMap()[SavedSetupPreferences.KEY_PREFERRED_SPEED_UNITS]
        assertEquals("7.25", written(7.25))
        assertEquals("7.5", written(7.5))
        assertEquals("8", written(8.0))
    }

    @Test
    fun storedLegacySpeedUnitIsConvertedByMetresPerSecond() {
        // Old meaning: a beginner with speed control rating 4 had 0.75 m/s at unit 1 and 3.80 m/s at unit 10.
        // Unit 5 was 0.75 + 4 * (3.05 / 9) = 2.11 m/s, which is 7.5 on the shared scale.
        val beginner = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.BEGINNER, speedUnits = "5", speedControlRating = "4"),
            ),
        )
        assertEquals(7.5, beginner.first.preferredSpeedUnits)
        assertTrue(beginner.second)

        // Intermediate, rating 5: unit 1 was 0.55 m/s, which is 3 on the shared scale.
        val intermediate = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.INTERMEDIATE, speedUnits = "1", speedControlRating = "5"),
            ),
        )
        assertEquals(3.0, intermediate.first.preferredSpeedUnits)

        // Unit 10 for an advanced player with rating 5 was 5.0 m/s; the shared scale tops out at 10 (4.2 m/s).
        val advanced = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.ADVANCED, speedUnits = "10", speedControlRating = "5"),
            ),
        )
        assertEquals(10.0, advanced.first.preferredSpeedUnits)
    }

    @Test
    fun legacySpeedUnitWithoutRatingUsesTheDefaultRatingOfThatLevel() {
        // Earlier releases derived the rating from the level: 4 for a beginner, 6 (capped at 5) otherwise.
        val withDefault = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(legacyMap(ExperienceLevel.BEGINNER, speedUnits = "5")),
        )
        val withExplicit = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.BEGINNER, speedUnits = "5", speedControlRating = "4"),
            ),
        )
        assertEquals(withExplicit.first.preferredSpeedUnits, withDefault.first.preferredSpeedUnits)
    }

    @Test
    fun legacyRatingKeyAloneIsDroppedAndTriggersARewrite() {
        val (migrated, didMigrate) = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.ADVANCED, speedControlRating = "2", version = "2"),
            ),
        )
        assertTrue(didMigrate)
        assertNull(migrated.preferredSpeedUnits)
        assertFalse(SavedSetupPreferences.KEY_SPEED_CONTROL_RATING in migrated.toKeyValueMap())
        assertFalse(SavedSetupPreferences.KEY_SPEED_CONTROL_RATING in SavedSetupPreferences.ALL_KEYS)
        assertTrue(SavedSetupPreferences.KEY_SPEED_CONTROL_RATING in SavedSetupPreferences.LEGACY_KEYS)
    }

    @Test
    fun currentScaleSpeedUnitIsKeptAndSnappedNotConverted() {
        val (prefs, didMigrate) = assertNotNull(
            SavedSetupPreferences.migrateIfNeeded(
                legacyMap(ExperienceLevel.INTERMEDIATE, speedUnits = "7.3", version = "2"),
            ),
        )
        assertFalse(didMigrate)
        assertEquals(7.25, prefs.preferredSpeedUnits)
        assertEquals(prefs, SavedSetupPreferences.fromKeyValueMap(prefs.toKeyValueMap()))
    }

    @Test
    fun unreadableStoredSpeedUnitIsDiscarded() {
        for (raw in listOf("fast", "NaN", "")) {
            val (prefs, _) = assertNotNull(
                SavedSetupPreferences.migrateIfNeeded(legacyMap(ExperienceLevel.INTERMEDIATE, speedUnits = raw)),
            )
            assertNull(prefs.preferredSpeedUnits, "raw value '$raw'")
        }
    }

    @Test
    fun skillLevelAloneSetsTheHighestSuggestedSpeed() {
        val expected = mapOf(
            ExperienceLevel.BEGINNER to 8.0,
            ExperienceLevel.INTERMEDIATE to 9.5,
            ExperienceLevel.ADVANCED to 10.0,
        )
        for ((level, maxUnits) in expected) {
            val prefs = SavedSetupPreferences(hasCompletedSetup = true, experienceLevel = level)
            assertEquals(maxUnits, prefs.toPlayerProfile().maxSuggestedSpeedUnits, level.name)
        }
    }

    @Test
    fun thePlayedTipFlagDefaultsToNotSeenRoundTripsAndIsAStoredKey() {
        assertFalse(SavedSetupPreferences().playedTipSeen)
        assertEquals("played_tip_seen", SavedSetupPreferences.KEY_PLAYED_TIP_SEEN)
        assertTrue(SavedSetupPreferences.KEY_PLAYED_TIP_SEEN in SavedSetupPreferences.ALL_KEYS)

        val seen = SavedSetupPreferences(hasCompletedSetup = true, nextButtonMode = NextButtonMode.RECORD, playedTipSeen = true)
        val encoded = seen.toKeyValueMap()
        assertEquals("true", encoded[SavedSetupPreferences.KEY_PLAYED_TIP_SEEN])
        assertEquals(seen, SavedSetupPreferences.fromKeyValueMap(encoded))

        val without = encoded - SavedSetupPreferences.KEY_PLAYED_TIP_SEEN
        assertFalse(assertNotNull(SavedSetupPreferences.fromKeyValueMap(without)).playedTipSeen)
        val unreadable = encoded + (SavedSetupPreferences.KEY_PLAYED_TIP_SEEN to "yes")
        assertFalse(assertNotNull(SavedSetupPreferences.fromKeyValueMap(unreadable)).playedTipSeen)
    }

    @Test
    fun theUnitSystemDefaultsToImperialAndRoundTripsThroughTheStoredKey() {
        assertEquals(UnitSystem.IMPERIAL, SavedSetupPreferences().unitSystem)
        assertEquals("unit_system", SavedSetupPreferences.KEY_UNIT_SYSTEM)
        // The platform stores read and clear exactly ALL_KEYS, so the key a save writes must be listed.
        assertTrue(SavedSetupPreferences.KEY_UNIT_SYSTEM in SavedSetupPreferences.ALL_KEYS)
        for (system in UnitSystem.entries) {
            val changed = SavedSetupPreferences(hasCompletedSetup = true, unitSystem = system)
            val encoded = changed.toKeyValueMap()
            assertEquals(system.storageKey, encoded[SavedSetupPreferences.KEY_UNIT_SYSTEM])
            assertEquals(changed, SavedSetupPreferences.fromKeyValueMap(encoded), system.name)
        }
    }

    @Test
    fun storedDataFromBeforeTheUnitsSettingAndUnreadableValuesLoadAsImperial() {
        val old = mapOf(
            SavedSetupPreferences.KEY_SETUP_COMPLETED to "true",
            SavedSetupPreferences.KEY_SPEED_SCALE_VERSION to SavedSetupPreferences.SPEED_SCALE_VERSION_GEOMETRIC.toString(),
        )
        val (loaded, didMigrate) = assertNotNull(SavedSetupPreferences.migrateIfNeeded(old))
        assertFalse(didMigrate, "a missing optional key needs no rewrite")
        assertEquals(UnitSystem.IMPERIAL, loaded.unitSystem)

        val unreadable = old + (SavedSetupPreferences.KEY_UNIT_SYSTEM to "furlongs")
        assertEquals(UnitSystem.IMPERIAL, assertNotNull(SavedSetupPreferences.fromKeyValueMap(unreadable)).unitSystem)

        val metric = old + (SavedSetupPreferences.KEY_UNIT_SYSTEM to "metric")
        assertEquals(UnitSystem.METRIC, assertNotNull(SavedSetupPreferences.fromKeyValueMap(metric)).unitSystem)
    }
}
