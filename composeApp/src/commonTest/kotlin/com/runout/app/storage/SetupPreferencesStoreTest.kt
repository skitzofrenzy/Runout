package com.runout.app.storage

import com.runout.app.ui.AppDisplayMode
import com.runout.app.ui.PlanningHorizonOption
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
        assertEquals(7.5, prefs.preferredSpeedUnits)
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
}
