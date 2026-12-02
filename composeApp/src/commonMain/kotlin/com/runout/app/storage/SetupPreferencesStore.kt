package com.runout.app.storage

import androidx.compose.runtime.Composable
import com.runout.app.ui.AppDisplayMode
import com.runout.app.ui.PathChipPosition
import com.runout.app.ui.PlanningHorizonOption
import com.runout.app.ui.UnitSystem
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableSpec
import kotlin.math.abs

/**
 * Persisted table dimension preset matching the onboarding and game-setup options.
 */
enum class TableSizePreset(val storageKey: String) {
    SEVEN_FOOT("7ft"),
    EIGHT_FOOT("8ft"),
    NINE_FOOT("9ft"),
    SNOOKER_12FT("12ft_snooker"),
    ;

    fun toTableSpec(): TableSpec = when (this) {
        SEVEN_FOOT -> TableSpec.sevenFootPool()
        EIGHT_FOOT -> TableSpec.eightFootPool()
        NINE_FOOT -> TableSpec.nineFootPool()
        SNOOKER_12FT -> TableSpec.fullSizeSnooker()
    }

    companion object {
        /**
         * The preset closest to [spec]: of the same [TableSpec.kind], and of the nearest length. A calibrated or
         * renamed table is matched by what it is, not by what it is called.
         */
        fun fromTableSpec(spec: TableSpec): TableSizePreset =
            entries.filter { it.toTableSpec().kind == spec.kind }
                .minByOrNull { abs(it.toTableSpec().lengthMeters - spec.lengthMeters) }
                ?: NINE_FOOT

        fun fromStorageKey(key: String?): TableSizePreset =
            entries.firstOrNull { it.storageKey == key } ?: NINE_FOOT
    }
}

/**
 * The plan length a person can make their starting value in Defaults. `null` in [SavedSetupPreferences] means
 * "by skill level".
 */
enum class DefaultPlanLength(val storageKey: String, val option: PlanningHorizonOption) {
    ONE("1", PlanningHorizonOption.ONE_SHOT),
    TWO("2", PlanningHorizonOption.TWO_BALL),
    THREE("3", PlanningHorizonOption.THREE_BALL),
    FIVE("5", PlanningHorizonOption.FIVE_BALL),
    FULL("FULL", PlanningHorizonOption.FULL_RACK),
    ;

    companion object {
        fun fromStorageKey(key: String?): DefaultPlanLength? = entries.firstOrNull { it.storageKey == key }

        /** The default that starts a plan at [option], or `null` for an option Defaults does not offer. */
        fun fromOption(option: PlanningHorizonOption): DefaultPlanLength? = entries.firstOrNull { it.option == option }
    }
}

/** What the Plan screen's Next button does. */
enum class NextButtonMode {
    /** Accept the planned outcome and move on. */
    PREVIEW,

    /** Record what really happened. */
    RECORD,
}

/**
 * User selections collected across the 3-step onboarding setup and subsequent setting updates.
 */
data class SavedSetupPreferences(
    val hasCompletedSetup: Boolean = false,
    val experienceLevel: ExperienceLevel = ExperienceLevel.INTERMEDIATE,
    val shaftType: ShaftType = ShaftType.STANDARD,
    val gameType: GameType = GameType.EIGHT_BALL,
    val useUkBlackball: Boolean = false,
    val tableSizePreset: TableSizePreset = TableSizePreset.NINE_FOOT,
    val displayMode: AppDisplayMode = AppDisplayMode.SIMPLE,
    val preferredSpeedUnits: Double? = null,
    val speedScaleVersion: Int = SPEED_SCALE_VERSION_GEOMETRIC,
    /** The plan length a new plan starts with; `null` picks one by skill level. */
    val defaultPlanLength: DefaultPlanLength? = null,
    val nextButtonMode: NextButtonMode = NextButtonMode.PREVIEW,
    val showRunoutChance: Boolean = true,
    val showSafetyChance: Boolean = true,
    val useMyStats: Boolean = false,
    val speedAdvice: Boolean = true,
    /** Whether lengths and speeds are shown in feet, inches and mph, or in metres, centimetres and km/h. */
    val unitSystem: UnitSystem = UnitSystem.DEFAULT,
    /** True once the one-line tip under the step bar ("Played records what really happened...") has been shown. */
    val playedTipSeen: Boolean = false,
    /** True once the player has dragged a ball or tapped the cue ball or a pocket: the hint line under the table goes. */
    val tableHintSeen: Boolean = false,
) {
    fun toKeyValueMap(): Map<String, String> = buildMap {
        put(KEY_SETUP_COMPLETED, hasCompletedSetup.toString())
        put(KEY_EXPERIENCE_LEVEL, experienceLevel.name)
        put(KEY_SHAFT_TYPE, shaftType.name)
        put(KEY_GAME_TYPE, gameType.name)
        put(KEY_USE_UK_BLACKBALL, useUkBlackball.toString())
        put(KEY_TABLE_SIZE, tableSizePreset.storageKey)
        put(KEY_DISPLAY_MODE, displayMode.name)
        put(KEY_SPEED_SCALE_VERSION, speedScaleVersion.toString())
        preferredSpeedUnits?.let { units ->
            put(KEY_PREFERRED_SPEED_UNITS, PlayerProfile.formatSpeedUnits(units))
        }
        defaultPlanLength?.let { put(KEY_DEFAULT_PLAN_LENGTH, it.storageKey) }
        put(KEY_NEXT_BUTTON_MODE, nextButtonMode.name)
        put(KEY_SHOW_RUNOUT_CHANCE, showRunoutChance.toString())
        put(KEY_SHOW_SAFETY_CHANCE, showSafetyChance.toString())
        put(KEY_USE_MY_STATS, useMyStats.toString())
        put(KEY_SPEED_ADVICE, speedAdvice.toString())
        put(KEY_UNIT_SYSTEM, unitSystem.storageKey)
        put(KEY_PLAYED_TIP_SEEN, playedTipSeen.toString())
        put(KEY_TABLE_HINT_SEEN, tableHintSeen.toString())
    }

    /**
     * Builds the player profile on the shared geometric rolling-distance speed scale.
     * Skill level sets the highest suggested speed unit directly; no personal speed-scale shift is applied.
     */
    fun toPlayerProfile(): PlayerProfile = PlayerProfile.fromQuestionnaire(
        experience = experienceLevel,
        shaft = shaftType,
        speedControlRating = NEUTRAL_SPEED_CONTROL_RATING,
        spinRating = if (experienceLevel == ExperienceLevel.ADVANCED) 8 else 5,
    )

    fun toBallSetProfile(): BallSetProfile = if (useUkBlackball) {
        BallSetProfile.ukBlackballPool()
    } else {
        BallSetProfile.standardPool()
    }

    fun toRulesState(): GameRulesState = if (gameType == GameType.EIGHT_BALL) {
        GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
    } else {
        GameRulesState(gameType)
    }

    /** The plan length a new plan starts with: the stored default, or else one chosen by skill level. */
    fun toPlanningHorizon(): PlanningHorizonOption = defaultPlanLength?.option ?: skillPlanningHorizon(experienceLevel)

    companion object {
        /** The plan length used when none is stored: shorter for beginners. */
        fun skillPlanningHorizon(level: ExperienceLevel): PlanningHorizonOption =
            if (level == ExperienceLevel.BEGINNER) PlanningHorizonOption.TWO_BALL else PlanningHorizonOption.THREE_BALL

        const val KEY_SETUP_COMPLETED: String = "setup_completed"
        const val KEY_EXPERIENCE_LEVEL: String = "experience_level"
        const val KEY_SHAFT_TYPE: String = "shaft_type"
        const val KEY_GAME_TYPE: String = "game_type"
        const val KEY_USE_UK_BLACKBALL: String = "use_uk_blackball"
        const val KEY_TABLE_SIZE: String = "table_size"
        const val KEY_DISPLAY_MODE: String = "display_mode"
        const val KEY_SPEED_SCALE_VERSION: String = "speed_scale_version"
        const val KEY_PREFERRED_SPEED_UNITS: String = "preferred_speed_units"
        const val KEY_DEFAULT_PLAN_LENGTH: String = "default_plan_length"
        const val KEY_NEXT_BUTTON_MODE: String = "next_button_mode"
        const val KEY_SHOW_RUNOUT_CHANCE: String = "show_runout_chance"
        const val KEY_SHOW_SAFETY_CHANCE: String = "show_safety_chance"
        const val KEY_USE_MY_STATS: String = "use_my_stats"
        const val KEY_SPEED_ADVICE: String = "speed_advice"
        const val KEY_UNIT_SYSTEM: String = "unit_system"
        const val KEY_PLAYED_TIP_SEEN: String = "played_tip_seen"
        const val KEY_TABLE_HINT_SEEN: String = "table_hint_seen"

        /** Legacy key from the previous per-player linear speed scale; read once during migration and then dropped. */
        const val KEY_SPEED_CONTROL_RATING: String = "speed_control_rating"

        /** Previous per-player linear speed scale (pre-geometric). */
        const val SPEED_SCALE_VERSION_LINEAR_LEGACY: Int = 1

        /** Shared geometric rolling-distance speed scale (0..10 in quarter-unit steps, unit 5 = lag). */
        const val SPEED_SCALE_VERSION_GEOMETRIC: Int = 2

        /** Neutral questionnaire speed-control rating so [ExperienceLevel] alone sets [PlayerProfile.maxSuggestedSpeedUnits]. */
        const val NEUTRAL_SPEED_CONTROL_RATING: Int = 3

        val ALL_KEYS: List<String> = listOf(
            KEY_SETUP_COMPLETED,
            KEY_EXPERIENCE_LEVEL,
            KEY_SHAFT_TYPE,
            KEY_GAME_TYPE,
            KEY_USE_UK_BLACKBALL,
            KEY_TABLE_SIZE,
            KEY_DISPLAY_MODE,
            KEY_SPEED_SCALE_VERSION,
            KEY_PREFERRED_SPEED_UNITS,
            KEY_DEFAULT_PLAN_LENGTH,
            KEY_NEXT_BUTTON_MODE,
            KEY_SHOW_RUNOUT_CHANCE,
            KEY_SHOW_SAFETY_CHANCE,
            KEY_USE_MY_STATS,
            KEY_SPEED_ADVICE,
            KEY_UNIT_SYSTEM,
            KEY_PLAYED_TIP_SEEN,
            KEY_TABLE_HINT_SEEN,
        )

        val LEGACY_KEYS: List<String> = listOf(
            KEY_SPEED_CONTROL_RATING,
        )

        /**
         * Evaluates a speed unit under the previous per-player linear scale (`1..10` between skill/rating min and max,
         * `0.5` below `1.0`) so stored values can be converted by physical speed in m/s.
         */
        fun legacyLinearSpeedMps(
            oldUnits: Double,
            experience: ExperienceLevel,
            legacySpeedControlRating: Int,
        ): Double {
            val clampedSpeed = legacySpeedControlRating.coerceIn(1, 5)
            val (minBase, maxBase) = when (experience) {
                ExperienceLevel.BEGINNER -> 0.80 to 3.60
                ExperienceLevel.INTERMEDIATE -> 0.65 to 4.10
                ExperienceLevel.ADVANCED -> 0.50 to 4.60
            }
            val speedMin = (minBase - (clampedSpeed - 3) * 0.05).coerceAtLeast(0.35)
            val speedMax = (maxBase + (clampedSpeed - 3) * 0.20).coerceAtLeast(speedMin + 1.0)
            val clamped = oldUnits.coerceIn(0.5, 10.0)
            val stepMps = (speedMax - speedMin) / 9.0
            return if (clamped >= 1.0) {
                speedMin + (clamped - 1.0) * stepMps
            } else {
                (speedMin - (1.0 - clamped) * stepMps).coerceAtLeast(speedMin * 0.60)
            }
        }

        /**
         * Converts a speed unit stored under the old linear per-player scale to the equivalent quarter-unit
         * mark on the shared geometric rolling-distance scale via SI speed in m/s.
         */
        fun migrateLegacySpeedUnits(
            oldUnits: Double,
            experience: ExperienceLevel,
            legacySpeedControlRating: Int,
        ): Double = PlayerProfile.unitsForSpeed(
            legacyLinearSpeedMps(oldUnits, experience, legacySpeedControlRating),
        )

        /**
         * Decodes stored setup preferences and migrates any legacy linear-scale speed unit or
         * `speed_control_rating` once to [SPEED_SCALE_VERSION_GEOMETRIC].
         *
         * Returns the migrated preferences paired with `true` when the store should rewrite the
         * migrated map (and drop legacy keys) so migration runs only once.
         */
        fun migrateIfNeeded(map: Map<String, String>): Pair<SavedSetupPreferences, Boolean>? {
            val completedRaw = map[KEY_SETUP_COMPLETED] ?: return null
            val hasCompleted = completedRaw.toBooleanStrictOrNull() ?: false
            val level = ExperienceLevel.entries.firstOrNull { it.name == map[KEY_EXPERIENCE_LEVEL] }
                ?: ExperienceLevel.INTERMEDIATE
            val shaft = ShaftType.entries.firstOrNull { it.name == map[KEY_SHAFT_TYPE] }
                ?: ShaftType.STANDARD
            val game = GameType.entries.firstOrNull { it.name == map[KEY_GAME_TYPE] }
                ?: GameType.EIGHT_BALL
            val ukBlackball = map[KEY_USE_UK_BLACKBALL]?.toBooleanStrictOrNull() ?: false
            val tablePreset = TableSizePreset.fromStorageKey(map[KEY_TABLE_SIZE])
            val mode = AppDisplayMode.entries.firstOrNull { it.name == map[KEY_DISPLAY_MODE] }
                ?: AppDisplayMode.SIMPLE

            val storedVersion = map[KEY_SPEED_SCALE_VERSION]?.toIntOrNull() ?: SPEED_SCALE_VERSION_LINEAR_LEGACY
            val hasLegacyRatingKey = map.containsKey(KEY_SPEED_CONTROL_RATING)
            val needsMigration = storedVersion < SPEED_SCALE_VERSION_GEOMETRIC || hasLegacyRatingKey

            val rawSpeedUnits = map[KEY_PREFERRED_SPEED_UNITS]?.toDoubleOrNull()?.takeIf { it.isFinite() }
            val resolvedSpeedUnits = rawSpeedUnits?.let { stored ->
                if (storedVersion < SPEED_SCALE_VERSION_GEOMETRIC) {
                    val legacyRating = map[KEY_SPEED_CONTROL_RATING]?.toIntOrNull()
                        ?: if (level == ExperienceLevel.BEGINNER) 4 else 6
                    migrateLegacySpeedUnits(stored, level, legacyRating)
                } else {
                    PlayerProfile.snapSpeedUnits(stored)
                }
            }

            val prefs = SavedSetupPreferences(
                hasCompletedSetup = hasCompleted,
                experienceLevel = level,
                shaftType = shaft,
                gameType = game,
                useUkBlackball = ukBlackball,
                tableSizePreset = tablePreset,
                displayMode = mode,
                preferredSpeedUnits = resolvedSpeedUnits,
                speedScaleVersion = SPEED_SCALE_VERSION_GEOMETRIC,
                defaultPlanLength = DefaultPlanLength.fromStorageKey(map[KEY_DEFAULT_PLAN_LENGTH]),
                nextButtonMode = NextButtonMode.entries.firstOrNull { it.name == map[KEY_NEXT_BUTTON_MODE] }
                    ?: NextButtonMode.PREVIEW,
                showRunoutChance = map[KEY_SHOW_RUNOUT_CHANCE]?.toBooleanStrictOrNull() ?: true,
                showSafetyChance = map[KEY_SHOW_SAFETY_CHANCE]?.toBooleanStrictOrNull() ?: true,
                useMyStats = map[KEY_USE_MY_STATS]?.toBooleanStrictOrNull() ?: false,
                speedAdvice = map[KEY_SPEED_ADVICE]?.toBooleanStrictOrNull() ?: true,
                // A device that stored no choice (an install from before the setting) reads the default.
                unitSystem = UnitSystem.fromStorageKey(map[KEY_UNIT_SYSTEM]),
                playedTipSeen = map[KEY_PLAYED_TIP_SEEN]?.toBooleanStrictOrNull() ?: false,
                tableHintSeen = map[KEY_TABLE_HINT_SEEN]?.toBooleanStrictOrNull() ?: false,
            )
            return prefs to needsMigration
        }

        fun fromKeyValueMap(map: Map<String, String>): SavedSetupPreferences? =
            migrateIfNeeded(map)?.first
    }
}

/**
 * Persistent storage contract for saving and restoring the user's onboarding setup preferences.
 */
interface SetupPreferencesStore {
    fun load(): SavedSetupPreferences?
    fun save(preferences: SavedSetupPreferences)

    /** The terms version the person last accepted on this device, or null when they have not accepted any. */
    fun loadAcceptedTermsVersion(): String?

    /** Records that the person accepted the terms at [version]. */
    fun saveAcceptedTermsVersion(version: String)

    /**
     * The stored working table as the JSON [saveWorkingTableJson] was given, or `null` when there is none. Read it
     * through [loadWorkingTable]. A store that keeps no working table (a test double) returns `null`.
     */
    fun loadWorkingTableJson(): String? = null

    /** Stores [json], the encoded working table, under one key, or removes the stored value when it is `null`. */
    fun saveWorkingTableJson(json: String?) = Unit

    /**
     * The stored position of the path-physics chip as the text [savePathChipPositionText] was given, or `null` when
     * the person never moved it. Read it through [loadPathChipPosition]. A store that keeps none returns `null`.
     */
    fun loadPathChipPositionText(): String? = null

    /** Stores [text], the encoded chip position, under one key, or removes the stored value when it is `null`. */
    fun savePathChipPositionText(text: String?) = Unit

    /**
     * The practice stage the app last recorded for the player, as the text [savePracticeStageText] was given, or `null`
     * before the first one. Read it through the practice progress state. A store that keeps none returns `null`.
     */
    fun loadPracticeStageText(): String? = null

    /** Stores [text], the encoded stage, under one key, or removes the stored value when it is `null`. */
    fun savePracticeStageText(text: String?) = Unit
}

/**
 * Keys used to remember the Terms of Use acceptance. They sit beside the setup keys in the same private storage.
 */
object TermsAcceptanceKeys {
    const val KEY_TERMS_ACCEPTED: String = "terms_accepted"
    const val KEY_TERMS_VERSION: String = "terms_accepted_version"
}

/**
 * The key the working table is stored under, beside the setup keys in the same private storage. It is not one of
 * [SavedSetupPreferences.ALL_KEYS]: saving the setup preferences leaves it alone.
 */
object WorkingTableKeys {
    const val KEY_WORKING_TABLE: String = "working_table"
}

/**
 * The key the path-physics chip position is stored under, beside the setup keys in the same private storage. Like
 * [WorkingTableKeys.KEY_WORKING_TABLE] it is not one of [SavedSetupPreferences.ALL_KEYS], so saving the setup
 * preferences leaves it alone.
 */
object PathChipKeys {
    const val KEY_PATH_CHIP_POSITION: String = "path_chip_position"
}

/**
 * The key the practice stage is stored under, beside the setup keys in the same private storage. Like the working table
 * it is not one of [SavedSetupPreferences.ALL_KEYS], so saving the setup preferences leaves it alone.
 */
object PracticeStageKeys {
    const val KEY_PRACTICE_STAGE: String = "practice_stage"
}

/** The chip position as `x,y` in fractions of the room it moves in (see [PathChipPosition]). */
internal fun PathChipPosition.encode(): String = with(clamped()) { "$fractionX,$fractionY" }

/** The chip position in [text], or `null` when it is not two numbers separated by a comma. */
internal fun decodePathChipPosition(text: String): PathChipPosition? {
    val parts = text.split(',')
    if (parts.size != 2) return null
    val x = parts[0].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
    val y = parts[1].trim().toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
    return PathChipPosition(x, y).clamped()
}

/** Where the person left the path-physics chip, or `null` when they never moved it or the stored value is unreadable. */
internal fun SetupPreferencesStore.loadPathChipPosition(): PathChipPosition? {
    val raw = loadPathChipPositionText() ?: return null
    val decoded = decodePathChipPosition(raw)
    if (decoded == null) savePathChipPositionText(null)
    return decoded
}

/** Keeps [position] on the device as the place of the path-physics chip. */
internal fun SetupPreferencesStore.savePathChipPosition(position: PathChipPosition) {
    savePathChipPositionText(position.encode())
}

/**
 * True when [storedVersion] is the current terms version, so the acknowledgement need not be shown again.
 */
fun isTermsAcceptanceCurrent(storedVersion: String?, currentVersion: String): Boolean =
    storedVersion != null && storedVersion == currentVersion

@Composable
expect fun rememberSetupPreferencesStore(): SetupPreferencesStore
