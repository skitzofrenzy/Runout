package com.runout.app.planning

import com.runout.app.storage.HardShotFeel
import com.runout.app.storage.PocketFeel
import com.runout.app.storage.RailFeel
import com.runout.app.storage.TableFeedback
import com.runout.app.storage.TableSpeedFeel
import com.runout.engine.calibration.CalibratedTableParams
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.calibration.TableSlopeMap
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketKind
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableKind
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.profile.TableSpeedFeel as EngineTableSpeedFeel

/**
 * What the player said about how a table plays, as the feedback sheet holds it before it is saved.
 *
 * @property speed How fast the cloth rolls; `null` or [TableSpeedFeel.NORMAL] changes nothing.
 * @property pockets How tight the pockets are; `null` or [PocketFeel.NORMAL] changes nothing.
 * @property rails How lively the cushions are; `null` or [RailFeel.NORMAL] changes nothing.
 * @property hardShots Whether the balls stay on the table on hard shots; `null` is not answered and keeps the table's limit.
 * @property hardShotUnits The speed, on the `0..10` speed scale, from which a hard shot sometimes jumps. Used only for
 *   [HardShotFeel.SOMETIMES_JUMP].
 * @property note What the player typed about the table, at most [TableFeedbackEffects.NOTE_MAX_LENGTH] characters.
 */
internal data class TableFeedbackChoice(
    val speed: TableSpeedFeel? = null,
    val pockets: PocketFeel? = null,
    val rails: RailFeel? = null,
    val hardShots: HardShotFeel? = null,
    val hardShotUnits: Double = TableFeedbackEffects.DEFAULT_HARD_SHOT_UNITS,
    val note: String = "",
)

/**
 * The values a feedback is applied to: the table as it was before any feedback, so that a later feedback replaces the
 * effect of an earlier one instead of adding to it.
 *
 * @property measured True when the table's speed and rails were measured with the calibration drills; feedback does not
 *   change measured values, only the pockets and the hard-shot limit.
 */
internal data class TableFeedbackBase(
    val cloth: ClothParams,
    val pocketPreset: PocketPreset?,
    val kind: TableKind,
    val hardShotLimitMps: Double?,
    val measured: Boolean,
)

/** The table values a feedback leads to. [pocketPreset] is `null` when the pockets stay as they are. */
internal data class TableFeedbackResult(
    val cloth: ClothParams,
    val pocketPreset: PocketPreset?,
    val hardShotLimitMps: Double?,
)

/** What one save of the feedback sheet changes: the saved table, the record to keep and the table values to use now. */
internal data class TableFeedbackSave(
    val profile: SavedTableProfile,
    val feedback: TableFeedback,
    val result: TableFeedbackResult,
)

/**
 * How the player's description of a table changes the table's numbers, and the saved table that keeps them.
 *
 * Feedback is a prior, not a measurement: the factors below are estimates, not measured values. Measured values (the
 * calibration drills) win over them, so a table calibrated with the drills only takes the pockets and the hard-shot limit.
 * Every effect is computed from the table as it was before any feedback ([TableFeedbackBase]), never from the last result.
 */
internal object TableFeedbackEffects {
    /** Rolling resistance of a table that rolls fast, as a share of the normal value. An estimate. */
    const val FAST_ROLL_FACTOR: Double = 0.80

    /** Rolling resistance of a table that rolls slow, as a share of the normal value. An estimate. */
    const val SLOW_ROLL_FACTOR: Double = 1.25

    /** Added to the cushion restitution of lively rails. An estimate. */
    const val LIVELY_RAIL_DELTA: Double = 0.05

    /** Added (it is negative) to the cushion restitution of dead rails. An estimate. */
    const val DEAD_RAIL_DELTA: Double = -0.07

    /** The speed (on the `0..10` scale) the hard-shot slider starts at. */
    const val DEFAULT_HARD_SHOT_UNITS: Double = 8.0

    /** The lowest speed the hard-shot slider offers. */
    const val MIN_HARD_SHOT_UNITS: Double = 3.0

    /** The most characters a note can hold. */
    const val NOTE_MAX_LENGTH: Int = 200

    /** The most characters a table name can hold. */
    const val NAME_MAX_LENGTH: Int = 40

    /**
     * The pool cuts from the tightest to the loosest pockets, by the width of their corner throat (the gap between the
     * facings at the back of the cushion): pro-cut shares the tournament mouth but its steeper facings close it in more.
     * Snooker has one cut.
     */
    val poolPocketsTightToLoose: List<PocketPreset> =
        PocketPreset.entries.filter { it != PocketPreset.SNOOKER }.sortedBy { cornerThroatMeters(it) }

    /** Width of the corner throat of a pool table cut as [preset] ([PocketGeometry.throatWidth]). */
    fun cornerThroatMeters(preset: PocketPreset): Double =
        PocketGeometry.throatWidth(TableSpec.defaultPockets(2.54, 1.27, preset = preset).first { it.kind == PocketKind.CORNER })

    /** The factor [speed] applies to the rolling resistance. */
    fun rollFactor(speed: TableSpeedFeel?): Double = when (speed) {
        TableSpeedFeel.FAST -> FAST_ROLL_FACTOR
        TableSpeedFeel.SLOW -> SLOW_ROLL_FACTOR
        TableSpeedFeel.NORMAL, null -> 1.0
    }

    /** What [rails] adds to the cushion restitution. */
    fun railDelta(rails: RailFeel?): Double = when (rails) {
        RailFeel.LIVELY -> LIVELY_RAIL_DELTA
        RailFeel.DEAD -> DEAD_RAIL_DELTA
        RailFeel.NORMAL, null -> 0.0
    }

    /** [base] with the speed and rails of [choice] applied, clamped as [ClothParams.withAdjustedRollAndRail] does. */
    fun cloth(base: ClothParams, choice: TableFeedbackChoice): ClothParams {
        val factor = rollFactor(choice.speed)
        val delta = railDelta(choice.rails)
        if (factor == 1.0 && delta == 0.0) return base
        return base.withAdjustedRollAndRail(
            rollingResistanceMuR = base.rollingResistanceMuR * factor,
            cushionRestitutionEc = base.cushionRestitutionEc + delta,
        )
    }

    /**
     * The pocket cut [pockets] leads to from [base]: one step tighter or looser among the pool cuts, and no change past
     * either end, on a snooker table (one cut) or when the pockets are not mentioned. A table with custom pockets
     * ([base] `null`) steps from the default cut of its [kind].
     */
    fun pocketPreset(base: PocketPreset?, kind: TableKind, pockets: PocketFeel?): PocketPreset? {
        if (pockets == null || pockets == PocketFeel.NORMAL || kind == TableKind.SNOOKER) return base
        val order = poolPocketsTightToLoose
        val from = order.indexOf(base ?: kind.defaultPocketPreset)
        if (from < 0) return base
        val step = if (pockets == PocketFeel.TIGHT) -1 else 1
        return order[(from + step).coerceIn(0, order.lastIndex)]
    }

    /** The hard-shot limit in m/s that [choice] sets: none for "stay on", the picked speed for "sometimes jump", else [current]. */
    fun hardShotLimitMps(current: Double?, choice: TableFeedbackChoice): Double? = when (choice.hardShots) {
        HardShotFeel.STAY_ON -> null
        HardShotFeel.SOMETIMES_JUMP ->
            PlayerProfile.speedForUnits(choice.hardShotUnits.coerceIn(MIN_HARD_SHOT_UNITS, PlayerProfile.MAX_SPEED_UNITS))
        null -> current
    }

    /** What [choice] makes of the table described by [base]. */
    fun apply(base: TableFeedbackBase, choice: TableFeedbackChoice): TableFeedbackResult = TableFeedbackResult(
        cloth = if (base.measured) base.cloth else cloth(base.cloth, choice),
        pocketPreset = pocketPreset(base.pocketPreset, base.kind, choice.pockets),
        hardShotLimitMps = hardShotLimitMps(base.hardShotLimitMps, choice),
    )

    /**
     * True when [profile] holds values measured with the calibration drills. The drills leave a level map of the table;
     * a table that is only described by feedback has none.
     */
    fun isMeasured(profile: SavedTableProfile): Boolean = profile.slopeMap.cells.isNotEmpty()

    /**
     * The values feedback on [profile] is applied to. A table described by feedback keeps its cloth before feedback in
     * [SavedTableProfile.baseTableSpec], and the pocket cut and hard-shot limit it had at the first feedback; a measured
     * table keeps its measured cloth. [sessionTable] is the table in use when [profile] is the active one: before a first
     * feedback ([previous] is `null`) its pockets and limit are the ones to start from.
     */
    fun baseOf(profile: SavedTableProfile, previous: TableFeedback?, sessionTable: TableSpec? = null): TableFeedbackBase {
        val measured = isMeasured(profile)
        val stored = profile.baseTableSpec
        val firstFeedback = previous == null && sessionTable != null
        return TableFeedbackBase(
            cloth = if (measured) profile.calibratedParams.cloth else stored.cloth,
            pocketPreset = if (firstFeedback) sessionTable?.pocketPreset ?: stored.pocketPreset else stored.pocketPreset,
            kind = stored.kind,
            hardShotLimitMps = stored.hardShotLimitMps ?: sessionTable?.hardShotLimitMps,
            measured = measured,
        )
    }

    /**
     * The saved table that feedback changes: the active one, unless it is a sample ([sampleIds]), which is never
     * changed. `null` means the table in use has no saved table of its own yet.
     */
    fun profileInUse(profiles: List<SavedTableProfile>, activeId: String?, sampleIds: Set<String>): SavedTableProfile? =
        profiles.firstOrNull { it.id == activeId && it.id !in sampleIds }

    /** The choice that shows [feedback] again: what the sheet starts with for a table that was described before. */
    fun choiceOf(feedback: TableFeedback?): TableFeedbackChoice = TableFeedbackChoice(
        speed = feedback?.speed ?: TableSpeedFeel.NORMAL,
        pockets = feedback?.pockets ?: PocketFeel.NORMAL,
        rails = feedback?.rails ?: RailFeel.NORMAL,
        hardShots = feedback?.hardShots,
        hardShotUnits = feedback?.hardShotLimitMps
            ?.let { PlayerProfile.unitsForSpeed(it) }
            ?.coerceAtLeast(MIN_HARD_SHOT_UNITS) ?: DEFAULT_HARD_SHOT_UNITS,
        note = feedback?.note.orEmpty(),
    )

    /**
     * A saved table made from [table] as it is now: its cloth and ball contact are the table's own, and it is dated
     * [dateIso]. It holds no measurement, so it has no level map ([isMeasured] is false).
     */
    fun profileFromTable(id: String, name: String, table: TableSpec, dateIso: String): SavedTableProfile = SavedTableProfile(
        id = id,
        profileName = name,
        baseTableSpec = table,
        calibratedParams = CalibratedTableParams(cloth = table.cloth, ballBallFrictionMuB = table.ballContact.frictionMu),
        slopeMap = TableSlopeMap(cells = emptyList()),
        calibratedDateIso = dateIso,
    )

    /**
     * What saving [choice] for [profile] changes. [profile] is the saved table the feedback is about, or `null` for a
     * table with no saved table yet, which is saved as [newTableName] from [sessionTable] (the table in use). [previous]
     * is the feedback saved before for [profile], if any. A feedback replaces the effect of the one before it.
     */
    fun prepareSave(
        profile: SavedTableProfile?,
        previous: TableFeedback?,
        choice: TableFeedbackChoice,
        sessionTable: TableSpec?,
        newTableName: String,
        newProfileId: String,
        feedbackId: String,
        nowEpochMs: Long,
    ): TableFeedbackSave {
        val target = profile ?: profileFromTable(
            id = newProfileId,
            name = newTableName.trim().take(NAME_MAX_LENGTH),
            table = requireNotNull(sessionTable) { "A table with no saved table needs the table in use." },
            dateIso = isoDateOf(nowEpochMs),
        )
        val base = baseOf(target, previous, sessionTable)
        val result = apply(base, choice)
        val stored = target.baseTableSpec
        val storedPockets = base.pocketPreset
        val storedBase = (if (storedPockets != null && storedPockets != stored.pocketPreset) stored.withPocketPreset(storedPockets) else stored)
            .withHardShotLimit(result.hardShotLimitMps)
        val updated = target.copy(
            baseTableSpec = storedBase,
            calibratedParams = if (base.measured) target.calibratedParams else target.calibratedParams.copy(cloth = result.cloth),
        )
        val feedback = TableFeedback(
            id = feedbackId,
            tableProfileId = updated.id,
            recordedAtEpochMs = nowEpochMs,
            speed = choice.speed,
            pockets = choice.pockets,
            rails = choice.rails,
            hardShots = choice.hardShots,
            hardShotLimitMps = if (choice.hardShots == HardShotFeel.SOMETIMES_JUMP) result.hardShotLimitMps else null,
            note = choice.note.trim().take(NOTE_MAX_LENGTH).ifBlank { null },
        )
        return TableFeedbackSave(profile = updated, feedback = feedback, result = result)
    }

    /** `yyyy-mm-dd` of the day (UTC) that [epochMs] falls on. */
    fun isoDateOf(epochMs: Long): String {
        // Days since 1970-01-01 to a civil date (Howard Hinnant's algorithm).
        val days = epochMs.floorDiv(MILLIS_PER_DAY) + DAYS_FROM_CIVIL_ZERO_TO_EPOCH
        val era = days.floorDiv(DAYS_PER_ERA)
        val dayOfEra = days - era * DAYS_PER_ERA
        val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36524 - dayOfEra / 146096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val monthPart = (5 * dayOfYear + 2) / 153
        val day = dayOfYear - (153 * monthPart + 2) / 5 + 1
        val month = if (monthPart < 10) monthPart + 3 else monthPart - 9
        val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
        return "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }

    private const val MILLIS_PER_DAY: Long = 86_400_000L
    private const val DAYS_PER_ERA: Long = 146_097L
    private const val DAYS_FROM_CIVIL_ZERO_TO_EPOCH: Long = 719_468L
}

/**
 * The engine's word for how fast the player says this table rolls, for the shot statistics that read a table's speed
 * tendency. One mapping, used wherever the stored feeling meets the engine.
 */
internal fun TableSpeedFeel.toEngineSpeedFeel(): EngineTableSpeedFeel = when (this) {
    TableSpeedFeel.SLOW -> EngineTableSpeedFeel.SLOW
    TableSpeedFeel.NORMAL -> EngineTableSpeedFeel.NORMAL
    TableSpeedFeel.FAST -> EngineTableSpeedFeel.FAST
}
