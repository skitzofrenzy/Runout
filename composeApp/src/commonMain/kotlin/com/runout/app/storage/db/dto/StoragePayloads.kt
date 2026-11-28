package com.runout.app.storage.db.dto

import com.runout.app.storage.StoredShotAttempt
import com.runout.engine.calibration.CalibratedTableParams
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.calibration.SlopeCell
import com.runout.engine.calibration.TableSlopeMap
import com.runout.engine.math.Vec2
import com.runout.engine.model.BallContactParams
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableKind
import com.runout.engine.model.TableSpec
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val PAYLOAD_SCHEMA_VERSION: Int = 1

@Serializable
data class Vec2Dto(
    val x: Double,
    val y: Double,
) {
    fun toDomain(): Vec2 = Vec2(x = x, y = y)

    companion object {
        fun fromDomain(v: Vec2): Vec2Dto = Vec2Dto(x = v.x, y = v.y)
    }
}

@Serializable
data class PocketSpecDto(
    val id: String,
    val jawTipA: Vec2Dto,
    val jawTipB: Vec2Dto,
    val axisIntoPocket: Vec2Dto,
    val facingAngleRad: Double,
    val shelfDepthMeters: Double,
    val holeRadiusMeters: Double,
    val jawToleranceSlow: Double,
    val jawToleranceFast: Double,
) {
    fun toDomain(): PocketSpec = PocketSpec(
        id = PocketId.valueOf(id),
        jawTipA = jawTipA.toDomain(),
        jawTipB = jawTipB.toDomain(),
        axisIntoPocket = axisIntoPocket.toDomain(),
        facingAngleRad = facingAngleRad,
        shelfDepthMeters = shelfDepthMeters,
        holeRadiusMeters = holeRadiusMeters,
        jawToleranceSlow = jawToleranceSlow,
        jawToleranceFast = jawToleranceFast,
    )

    companion object {
        fun fromDomain(p: PocketSpec): PocketSpecDto = PocketSpecDto(
            id = p.id.name,
            jawTipA = Vec2Dto.fromDomain(p.jawTipA),
            jawTipB = Vec2Dto.fromDomain(p.jawTipB),
            axisIntoPocket = Vec2Dto.fromDomain(p.axisIntoPocket),
            facingAngleRad = p.facingAngleRad,
            shelfDepthMeters = p.shelfDepthMeters,
            holeRadiusMeters = p.holeRadiusMeters,
            jawToleranceSlow = p.jawToleranceSlow,
            jawToleranceFast = p.jawToleranceFast,
        )
    }
}

@Serializable
data class ClothParamsDto(
    val rollingResistanceMuR: Double,
    val slidingFrictionMuS: Double,
    val cushionRestitutionEc: Double,
    val cushionFrictionFc: Double,
    val cushionNoseHeightRatio: Double,
    val spinningFrictionMuSp: Double,
) {
    fun toDomain(): ClothParams = ClothParams(
        rollingResistanceMuR = rollingResistanceMuR,
        slidingFrictionMuS = slidingFrictionMuS,
        cushionRestitutionEc = cushionRestitutionEc,
        cushionFrictionFc = cushionFrictionFc,
        cushionNoseHeightRatio = cushionNoseHeightRatio,
        spinningFrictionMuSp = spinningFrictionMuSp,
    )

    companion object {
        fun fromDomain(c: ClothParams): ClothParamsDto = ClothParamsDto(
            rollingResistanceMuR = c.rollingResistanceMuR,
            slidingFrictionMuS = c.slidingFrictionMuS,
            cushionRestitutionEc = c.cushionRestitutionEc,
            cushionFrictionFc = c.cushionFrictionFc,
            cushionNoseHeightRatio = c.cushionNoseHeightRatio,
            spinningFrictionMuSp = c.spinningFrictionMuSp,
        )
    }
}

@Serializable
data class BallContactParamsDto(
    val frictionMu: Double,
    val restitution: Double,
) {
    fun toDomain(): BallContactParams = BallContactParams(
        frictionMu = frictionMu,
        restitution = restitution,
    )

    companion object {
        fun fromDomain(b: BallContactParams): BallContactParamsDto = BallContactParamsDto(
            frictionMu = b.frictionMu,
            restitution = b.restitution,
        )
    }
}

@Serializable
data class TableSpecDto(
    val lengthMeters: Double,
    val widthMeters: Double,
    val ballRadiusMeters: Double,
    val pockets: List<PocketSpecDto>,
    val cloth: ClothParamsDto,
    val name: String,
    val kind: String,
    val pocketPreset: String? = null,
    val ballContact: BallContactParamsDto,
    val hardShotLimitMps: Double? = null,
) {
    fun toDomain(): TableSpec = TableSpec(
        lengthMeters = lengthMeters,
        widthMeters = widthMeters,
        ballRadiusMeters = ballRadiusMeters,
        pockets = pockets.map { it.toDomain() },
        cloth = cloth.toDomain(),
        name = name,
        kind = TableKind.valueOf(kind),
        pocketPreset = pocketPreset?.let { raw -> PocketPreset.entries.firstOrNull { it.name == raw } },
        ballContact = ballContact.toDomain(),
        hardShotLimitMps = hardShotLimitMps,
    )

    companion object {
        fun fromDomain(t: TableSpec): TableSpecDto = TableSpecDto(
            lengthMeters = t.lengthMeters,
            widthMeters = t.widthMeters,
            ballRadiusMeters = t.ballRadiusMeters,
            pockets = t.pockets.map { PocketSpecDto.fromDomain(it) },
            cloth = ClothParamsDto.fromDomain(t.cloth),
            name = t.name,
            kind = t.kind.name,
            pocketPreset = t.pocketPreset?.name,
            ballContact = BallContactParamsDto.fromDomain(t.ballContact),
            hardShotLimitMps = t.hardShotLimitMps,
        )
    }
}

@Serializable
data class CalibratedTableParamsDto(
    val cloth: ClothParamsDto,
    val ballBallFrictionMuB: Double,
) {
    fun toDomain(): CalibratedTableParams = CalibratedTableParams(
        cloth = cloth.toDomain(),
        ballBallFrictionMuB = ballBallFrictionMuB,
    )

    companion object {
        fun fromDomain(c: CalibratedTableParams): CalibratedTableParamsDto = CalibratedTableParamsDto(
            cloth = ClothParamsDto.fromDomain(c.cloth),
            ballBallFrictionMuB = c.ballBallFrictionMuB,
        )
    }
}

@Serializable
data class SlopeCellDto(
    val col: Int,
    val row: Int,
    val centerMeters: Vec2Dto,
    val slopeXRad: Double,
    val slopeYRad: Double,
) {
    fun toDomain(): SlopeCell = SlopeCell(
        col = col,
        row = row,
        centerMeters = centerMeters.toDomain(),
        slopeXRad = slopeXRad,
        slopeYRad = slopeYRad,
    )

    companion object {
        fun fromDomain(s: SlopeCell): SlopeCellDto = SlopeCellDto(
            col = s.col,
            row = s.row,
            centerMeters = Vec2Dto.fromDomain(s.centerMeters),
            slopeXRad = s.slopeXRad,
            slopeYRad = s.slopeYRad,
        )
    }
}

@Serializable
data class TableSlopeMapDto(
    val cols: Int,
    val rows: Int,
    val cells: List<SlopeCellDto>,
) {
    fun toDomain(): TableSlopeMap = TableSlopeMap(
        cols = cols,
        rows = rows,
        cells = cells.map { it.toDomain() },
    )

    companion object {
        fun fromDomain(m: TableSlopeMap): TableSlopeMapDto = TableSlopeMapDto(
            cols = m.cols,
            rows = m.rows,
            cells = m.cells.map { SlopeCellDto.fromDomain(it) },
        )
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class SavedTableProfileDto(
    @EncodeDefault val v: Int = PAYLOAD_SCHEMA_VERSION,
    val id: String,
    val profileName: String,
    val baseTableSpec: TableSpecDto,
    val calibratedParams: CalibratedTableParamsDto,
    val slopeMap: TableSlopeMapDto,
    val calibratedDateIso: String,
    val applySlopeInPhysics: Boolean,
) {
    fun toDomain(): SavedTableProfile = SavedTableProfile(
        id = id,
        profileName = profileName,
        baseTableSpec = baseTableSpec.toDomain(),
        calibratedParams = calibratedParams.toDomain(),
        slopeMap = slopeMap.toDomain(),
        calibratedDateIso = calibratedDateIso,
        applySlopeInPhysics = applySlopeInPhysics,
    )

    companion object {
        fun fromDomain(p: SavedTableProfile): SavedTableProfileDto = SavedTableProfileDto(
            v = PAYLOAD_SCHEMA_VERSION,
            id = p.id,
            profileName = p.profileName,
            baseTableSpec = TableSpecDto.fromDomain(p.baseTableSpec),
            calibratedParams = CalibratedTableParamsDto.fromDomain(p.calibratedParams),
            slopeMap = TableSlopeMapDto.fromDomain(p.slopeMap),
            calibratedDateIso = p.calibratedDateIso,
            applySlopeInPhysics = p.applySlopeInPhysics,
        )
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class StoredShotAttemptDto(
    @EncodeDefault val v: Int = PAYLOAD_SCHEMA_VERSION,
    val id: String,
    val recordedAtEpochMs: Long,
    val tableProfileId: String? = null,
    val gameType: String,
    val made: Boolean? = null,
    val source: String,
    val payloadJson: String,
) {
    fun toDomain(): StoredShotAttempt = StoredShotAttempt(
        id = id,
        recordedAtEpochMs = recordedAtEpochMs,
        tableProfileId = tableProfileId,
        gameType = gameType,
        made = made,
        source = source,
        payloadJson = payloadJson,
    )

    companion object {
        fun fromDomain(a: StoredShotAttempt): StoredShotAttemptDto = StoredShotAttemptDto(
            v = PAYLOAD_SCHEMA_VERSION,
            id = a.id,
            recordedAtEpochMs = a.recordedAtEpochMs,
            tableProfileId = a.tableProfileId,
            gameType = a.gameType,
            made = a.made,
            source = a.source,
            payloadJson = a.payloadJson,
        )
    }
}

object StoragePayloads {
    val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encodeSavedTableProfile(profile: SavedTableProfile): String =
        json.encodeToString(SavedTableProfileDto.serializer(), SavedTableProfileDto.fromDomain(profile))

    fun decodeSavedTableProfile(payload: String): SavedTableProfile =
        json.decodeFromString(SavedTableProfileDto.serializer(), payload).toDomain()

    fun encodeStoredShotAttempt(attempt: StoredShotAttempt): String =
        json.encodeToString(StoredShotAttemptDto.serializer(), StoredShotAttemptDto.fromDomain(attempt))

    fun decodeStoredShotAttempt(payload: String): StoredShotAttempt =
        json.decodeFromString(StoredShotAttemptDto.serializer(), payload).toDomain()
}
