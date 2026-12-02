package com.runout.app.storage

import com.runout.app.planning.isDebugBuild
import com.runout.app.storage.db.dto.StoragePayloads
import com.runout.app.storage.db.dto.TableSpecDto
import com.runout.app.ui.PlanningHorizonOption
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * The table the person was working on when the app last closed: what the Plan screen shows and Home offers to pick
 * up again. It is kept on the device, in the preferences store, so that closing the app (or the system ending it) does
 * not lose it.
 *
 * It holds the balls, the table they are on (size, pocket cut, cloth, ball contact and hard-shot limit), the game and
 * 8-ball group, the saved table the table was set from, if any, and the plan length the person chose for this table.
 * It does not hold the rolling plan or the shots accepted in it: the plan is worked out again from the table.
 *
 * @property activeProfileId Id of the saved table profile the table was set from, or `null`. The profile itself is not
 * stored here; the caller checks that it still exists.
 * @property planLength The plan length set for this table when it differs from the one the person's defaults give,
 * or `null` to use the default.
 * @property rackId The random identifier of the rack under way (see [com.runout.app.planning.TableSession.rackId]), or
 * `null` when no shot has been recorded from this start yet. It is kept so a rack carries on after the app was closed.
 */
internal data class SavedWorkingTable(
    val layout: TableLayout,
    val rules: GameRulesState,
    val activeProfileId: String? = null,
    val planLength: PlanningHorizonOption? = null,
    val rackId: String? = null,
)

/** The version of the stored working table. A stored value of any other version is dropped, never half read. */
internal const val SAVED_WORKING_TABLE_VERSION: Int = 1

/**
 * One stored ball. [id] is the ball's [Ball.id], written only when it differs from [number] (a second ball of a number),
 * so a table where every number appears once is stored exactly as before ids existed; a payload without it reads with
 * the id equal to the number.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class WorkingBallDto(
    val number: Int,
    val x: Double,
    val y: Double,
    val radiusMeters: Double,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val id: Int? = null,
)

/**
 * The versioned JSON of a [SavedWorkingTable]. Only ball numbers, positions in metres, the table's physical
 * parameters, enum names and the id of a saved table are written: no photo, name of a person or free text beyond the
 * table's own display name. Enums travel by name, like every other stored payload. The `rackId` is written only when a
 * rack is under way, so a table stored before racks existed reads with none and the version stays 1.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class SavedWorkingTableDto(
    @EncodeDefault val v: Int = SAVED_WORKING_TABLE_VERSION,
    val table: TableSpecDto,
    val balls: List<WorkingBallDto>,
    val gameType: String,
    val eightBallGroup: String,
    val activeProfileId: String? = null,
    val planLength: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val rackId: String? = null,
) {
    /**
     * The working table this payload holds, or `null` when it is of another version, names a game, group or plan
     * length this build does not know, or holds a number that cannot describe a table: a ball number outside `0..15`,
     * two balls with one id, or two cue balls. Two object balls may share a printed number when their ids differ.
     */
    fun toDomainOrNull(): SavedWorkingTable? {
        if (v != SAVED_WORKING_TABLE_VERSION) return null
        val game = GameType.entries.firstOrNull { it.name == gameType } ?: return null
        val group = EightBallGroup.entries.firstOrNull { it.name == eightBallGroup } ?: return null
        val length = if (planLength == null) {
            null
        } else {
            PlanningHorizonOption.entries.firstOrNull { it.name == planLength } ?: return null
        }
        val spec = table.toDomain()
        if (!spec.hasUsableSize()) return null
        if (balls.map { it.id ?: it.number }.toSet().size != balls.size) return null
        if (balls.count { it.number == 0 } > 1) return null
        val restored = balls.map { ball ->
            if (ball.number !in BALL_NUMBERS) return null
            if (!ball.x.isFinite() || !ball.y.isFinite()) return null
            if (!ball.radiusMeters.isFinite() || ball.radiusMeters <= 0.0) return null
            Ball(ball.number, Vec2(ball.x, ball.y), radiusMeters = ball.radiusMeters, id = ball.id ?: ball.number)
        }
        return SavedWorkingTable(
            layout = TableLayout(spec, restored),
            rules = GameRulesState(game, group),
            activeProfileId = activeProfileId,
            planLength = length,
            rackId = rackId,
        )
    }

    companion object {
        private val BALL_NUMBERS = 0..15

        fun fromDomain(saved: SavedWorkingTable): SavedWorkingTableDto = SavedWorkingTableDto(
            v = SAVED_WORKING_TABLE_VERSION,
            table = TableSpecDto.fromDomain(saved.layout.table),
            balls = saved.layout.balls.map {
                WorkingBallDto(it.number, it.position.x, it.position.y, it.radiusMeters, id = it.id.takeIf { id -> id != it.number })
            },
            gameType = saved.rules.gameType.name,
            eightBallGroup = saved.rules.eightBallGroup.name,
            activeProfileId = saved.activeProfileId,
            planLength = saved.planLength?.name,
            rackId = saved.rackId,
        )
    }
}

private fun TableSpec.hasUsableSize(): Boolean =
    lengthMeters.isFinite() && lengthMeters > 0.0 &&
        widthMeters.isFinite() && widthMeters > 0.0 &&
        ballRadiusMeters.isFinite() && ballRadiusMeters > 0.0

/** Encoding of a [SavedWorkingTable] into the single stored string and back. */
internal object WorkingTablePayloads {
    /** The versioned JSON of [saved]; throws when a number in it cannot be written (a NaN, for one). */
    fun encode(saved: SavedWorkingTable): String =
        StoragePayloads.json.encodeToString(SavedWorkingTableDto.serializer(), SavedWorkingTableDto.fromDomain(saved))

    /** The working table in [payload], or `null` when it cannot be read: malformed, another version or not a table. */
    fun decodeOrNull(payload: String): SavedWorkingTable? =
        try {
            StoragePayloads.json.decodeFromString(SavedWorkingTableDto.serializer(), payload).toDomainOrNull()
        } catch (failure: Exception) {
            // Malformed JSON, a missing field, an unknown enum name or a table the model refuses all land here.
            if (isDebugBuild()) println("RunoutWorkingTable dropped a stored table: ${failure::class.simpleName}")
            null
        }
}

/**
 * The working table kept on the device, or `null` when there is none or the stored value cannot be read. A value that
 * cannot be read is removed, so it is not tried again at every start.
 */
internal fun SetupPreferencesStore.loadWorkingTable(): SavedWorkingTable? {
    val raw = loadWorkingTableJson() ?: return null
    val decoded = WorkingTablePayloads.decodeOrNull(raw)
    if (decoded == null) saveWorkingTableJson(null)
    return decoded
}

/**
 * Keeps [table] on the device as the working table, or removes the stored one when [table] is `null`. A table that
 * cannot be written is left unstored: losing the working table is better than failing the app.
 */
internal fun SetupPreferencesStore.saveWorkingTable(table: SavedWorkingTable?) {
    val json = if (table == null) {
        null
    } else {
        try {
            WorkingTablePayloads.encode(table)
        } catch (failure: IllegalArgumentException) {
            if (isDebugBuild()) println("RunoutWorkingTable could not write the table: ${failure::class.simpleName}")
            return
        }
    }
    saveWorkingTableJson(json)
}
