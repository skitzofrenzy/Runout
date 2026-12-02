package com.runout.app.storage.db.dto

import com.runout.app.storage.StoredShotAttempt
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketPreset
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.PlannedShotSnapshot
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotOutcome
import com.runout.engine.profile.UpdateSource
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * The version [ShotAttemptDto] is written as. Version 2 adds the outcome's `foul`; the change is additive, so a version 1
 * payload (no `foul` key) still decodes, as a shot with no foul, and an older build reading a version 2 payload ignores
 * the key. The payload is JSON in an existing column, so no database migration goes with it.
 *
 * `cueBallPlaced` and `rackId` ([ShotAttemptDto]) are written only when the record has them, so a record written before
 * they existed is unchanged and reads with both unknown (`null`). Neither changes how an older field is read, so they
 * need no version of their own.
 *
 * A ball's `id` ([BallSpotDto.id]) and the planned target's `targetBallId` ([PlannedShotDto.targetBallId]) tell two balls
 * of one printed number apart. They are written only where they differ from the number, so a record of a table where
 * every number appears once is the same as before, and a record without them reads with ids equal to numbers. No
 * reader gates on the version, so they need none of their own.
 */
internal const val SHOT_ATTEMPT_SCHEMA_VERSION: Int = 2

/**
 * The versioned JSON of one shot record, the `payload` column of `shot_attempt`. Only positions in metres, ball numbers,
 * probabilities and enum names are written: no identifier of a person, image or free text. Enums travel by name so a
 * reader built later can still decode a record written by an earlier build.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ShotAttemptDto(
    @EncodeDefault val v: Int = SHOT_ATTEMPT_SCHEMA_VERSION,
    val id: String,
    val recordedAtEpochMs: Long,
    val tableProfileId: String? = null,
    val gameType: String,
    val tableLengthMeters: Double,
    val tableWidthMeters: Double,
    val pocketPreset: String,
    val layoutBefore: LayoutSnapshotDto,
    val planned: PlannedShotDto,
    val outcome: ShotOutcomeDto,
    val source: String,
    val aimErrorStdRadAtTime: Double,
    val speedAccuracySlopeAtTime: Double,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val cueBallPlaced: Boolean? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val rackId: String? = null,
) {
    /** The record this payload holds; throws when the game, pocket preset or source is not one this build knows. */
    fun toDomain(): ShotAttemptRecord = ShotAttemptRecord(
        id = id,
        recordedAtEpochMs = recordedAtEpochMs,
        tableProfileId = tableProfileId,
        gameType = GameType.valueOf(gameType),
        tableLengthMeters = tableLengthMeters,
        tableWidthMeters = tableWidthMeters,
        pocketPreset = PocketPreset.valueOf(pocketPreset),
        layoutBefore = layoutBefore.toDomain(),
        planned = planned.toDomain(),
        outcome = outcome.toDomain(),
        source = UpdateSource.valueOf(source),
        aimErrorStdRadAtTime = aimErrorStdRadAtTime,
        speedAccuracySlopeAtTime = speedAccuracySlopeAtTime,
        cueBallPlaced = cueBallPlaced,
        rackId = rackId,
    )

    companion object {
        fun fromDomain(r: ShotAttemptRecord): ShotAttemptDto = ShotAttemptDto(
            v = SHOT_ATTEMPT_SCHEMA_VERSION,
            id = r.id,
            recordedAtEpochMs = r.recordedAtEpochMs,
            tableProfileId = r.tableProfileId,
            gameType = r.gameType.name,
            tableLengthMeters = r.tableLengthMeters,
            tableWidthMeters = r.tableWidthMeters,
            pocketPreset = r.pocketPreset.name,
            layoutBefore = LayoutSnapshotDto.fromDomain(r.layoutBefore),
            planned = PlannedShotDto.fromDomain(r.planned),
            outcome = ShotOutcomeDto.fromDomain(r.outcome),
            source = r.source.name,
            aimErrorStdRadAtTime = r.aimErrorStdRadAtTime,
            speedAccuracySlopeAtTime = r.speedAccuracySlopeAtTime,
            cueBallPlaced = r.cueBallPlaced,
            rackId = r.rackId,
        )
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BallSpotDto(
    val number: Int,
    val x: Double,
    val y: Double,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val id: Int? = null,
) {
    fun toDomain(): BallSpot = BallSpot(number = number, x = x, y = y, id = id ?: number)

    companion object {
        fun fromDomain(s: BallSpot): BallSpotDto =
            BallSpotDto(number = s.number, x = s.x, y = s.y, id = s.id.takeIf { it != s.number })
    }
}

@Serializable
data class LayoutSnapshotDto(
    val balls: List<BallSpotDto>,
) {
    /** The snapshot; a record that holds one number twice without ids reads with distinct ids (the first keeps it). */
    fun toDomain(): LayoutSnapshot = LayoutSnapshot(balls.map { it.toDomain() }).withDistinctIds()

    companion object {
        fun fromDomain(l: LayoutSnapshot): LayoutSnapshotDto = LayoutSnapshotDto(l.balls.map { BallSpotDto.fromDomain(it) })
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PlannedShotDto(
    val targetBall: Int,
    val pocketIndex: Int,
    val cueSpeedMps: Double,
    val tipSide: Double,
    val tipVertical: Double,
    val cutAngleRad: Double,
    val cueToObjectMeters: Double,
    val objectToPocketMeters: Double,
    val plannedMakeProbability: Double,
    val plannedPositionProbability: Double? = null,
    val plannedCueRest: BallSpotDto? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val targetBallId: Int? = null,
) {
    fun toDomain(): PlannedShotSnapshot = PlannedShotSnapshot(
        targetBall = targetBall,
        pocketIndex = pocketIndex,
        cueSpeedMps = cueSpeedMps,
        tipSide = tipSide,
        tipVertical = tipVertical,
        cutAngleRad = cutAngleRad,
        cueToObjectMeters = cueToObjectMeters,
        objectToPocketMeters = objectToPocketMeters,
        plannedMakeProbability = plannedMakeProbability,
        plannedPositionProbability = plannedPositionProbability,
        plannedCueRest = plannedCueRest?.toDomain(),
        targetBallId = targetBallId ?: targetBall,
    )

    companion object {
        fun fromDomain(p: PlannedShotSnapshot): PlannedShotDto = PlannedShotDto(
            targetBall = p.targetBall,
            pocketIndex = p.pocketIndex,
            cueSpeedMps = p.cueSpeedMps,
            tipSide = p.tipSide,
            tipVertical = p.tipVertical,
            cutAngleRad = p.cutAngleRad,
            cueToObjectMeters = p.cueToObjectMeters,
            objectToPocketMeters = p.objectToPocketMeters,
            plannedMakeProbability = p.plannedMakeProbability,
            plannedPositionProbability = p.plannedPositionProbability,
            plannedCueRest = p.plannedCueRest?.let { BallSpotDto.fromDomain(it) },
            targetBallId = p.targetBallId.takeIf { it != p.targetBall },
        )
    }
}

@Serializable
data class ShotOutcomeDto(
    val made: Boolean? = null,
    val missReason: String? = null,
    val actualCueRest: BallSpotDto? = null,
    val layoutAfter: LayoutSnapshotDto? = null,
    val foul: String? = null,
) {
    /**
     * A miss reason this build does not know reads as no reason given. A foul this build does not know (a later build
     * may add kinds) still reads as a foul, [FoulKind.OTHER], because the shot was one; an absent `foul` is a legal shot.
     */
    fun toDomain(): ShotOutcome = ShotOutcome(
        made = made,
        missReason = missReason?.let { name -> MissReason.entries.firstOrNull { it.name == name } },
        actualCueRest = actualCueRest?.toDomain(),
        layoutAfter = layoutAfter?.toDomain(),
        foul = foul?.let { name -> FoulKind.entries.firstOrNull { it.name == name } ?: FoulKind.OTHER },
    )

    companion object {
        fun fromDomain(o: ShotOutcome): ShotOutcomeDto = ShotOutcomeDto(
            made = o.made,
            missReason = o.missReason?.name,
            actualCueRest = o.actualCueRest?.let { BallSpotDto.fromDomain(it) },
            layoutAfter = o.layoutAfter?.let { LayoutSnapshotDto.fromDomain(it) },
            foul = o.foul?.name,
        )
    }
}

/** Encoding of a [ShotAttemptRecord] into the `payload` of a [StoredShotAttempt] and back. */
object ShotAttemptPayloads {
    /** The versioned JSON of [record]. */
    fun encode(record: ShotAttemptRecord): String =
        StoragePayloads.json.encodeToString(ShotAttemptDto.serializer(), ShotAttemptDto.fromDomain(record))

    /** The record in [payload]; throws when the JSON is malformed or names a value this build does not know. */
    fun decode(payload: String): ShotAttemptRecord =
        StoragePayloads.json.decodeFromString(ShotAttemptDto.serializer(), payload).toDomain()

    /** The record in [payload], or `null` when it cannot be read. */
    fun decodeOrNull(payload: String): ShotAttemptRecord? =
        try {
            decode(payload)
        } catch (_: IllegalArgumentException) {
            // Malformed JSON and unknown enum names both surface as IllegalArgumentException subclasses.
            null
        }

    /** [record] as a database row: the columns the table indexes, and the payload. */
    fun toStored(record: ShotAttemptRecord): StoredShotAttempt = StoredShotAttempt(
        id = record.id,
        recordedAtEpochMs = record.recordedAtEpochMs,
        tableProfileId = record.tableProfileId,
        gameType = record.gameType.name,
        made = record.made,
        source = record.source.name,
        payloadJson = encode(record),
    )
}
