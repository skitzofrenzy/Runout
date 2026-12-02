package com.runout.app.storage

import com.runout.app.storage.db.dto.ShotAttemptDto
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.storage.db.dto.StoragePayloads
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ShotAttemptDtoTest {

    private fun fullRecord(): ShotAttemptRecord = ShotAttemptRecord(
        id = "shot-1",
        recordedAtEpochMs = 1_700_000_123_456L,
        tableProfileId = "table-7",
        gameType = GameType.EIGHT_BALL,
        tableLengthMeters = 2.54,
        tableWidthMeters = 1.27,
        pocketPreset = PocketPreset.PRO_CUT,
        layoutBefore = LayoutSnapshot(
            listOf(BallSpot(0, 0.71, 0.62), BallSpot(3, 1.5, 0.31), BallSpot(8, 2.3, 0.6)),
        ),
        planned = PlannedShotSnapshot(
            targetBall = 3,
            pocketIndex = 4,
            cueSpeedMps = 1.85,
            tipSide = -0.18,
            tipVertical = 0.22,
            cutAngleRad = 0.4321,
            cueToObjectMeters = 0.97,
            objectToPocketMeters = 1.22,
            plannedMakeProbability = 0.83,
            plannedPositionProbability = 0.61,
            plannedCueRest = BallSpot(0, 1.2, 0.4),
        ),
        outcome = ShotOutcome(
            made = false,
            missReason = MissReason.TOO_SOFT,
            actualCueRest = BallSpot(0, 1.25, 0.43),
            layoutAfter = LayoutSnapshot(listOf(BallSpot(0, 1.25, 0.43), BallSpot(3, 1.5, 0.31), BallSpot(8, 2.3, 0.6))),
        ),
        source = UpdateSource.DRAG,
        aimErrorStdRadAtTime = 0.011,
        speedAccuracySlopeAtTime = 0.07,
    )

    private fun sparseRecord(): ShotAttemptRecord = fullRecord().let { full ->
        full.copy(
            tableProfileId = null,
            planned = full.planned.copy(plannedPositionProbability = null, plannedCueRest = null),
            outcome = ShotOutcome(made = null, missReason = null, actualCueRest = null, layoutAfter = null),
            source = UpdateSource.OUTCOME_ONLY,
        )
    }

    @Test
    fun aFullRecordRoundTripsThroughItsPayloadWithEveryField() {
        val record = fullRecord()
        val payload = ShotAttemptPayloads.encode(record)
        assertTrue(payload.contains("\"v\":2"), "the payload carries its version: $payload")
        assertEquals(record, ShotAttemptPayloads.decode(payload))
    }

    @Test
    fun aRecordWithNothingOptionalRoundTrips() {
        val record = sparseRecord()
        val decoded = ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(record))
        assertEquals(record, decoded)
        assertNull(decoded.made)
        assertNull(decoded.outcome.actualCueRest)
        assertNull(decoded.planned.plannedCueRest)
    }

    @Test
    fun everyGameSourceAndMissReasonRoundTrips() {
        for (game in GameType.entries) {
            for (source in UpdateSource.entries) {
                val record = fullRecord().copy(gameType = game, source = source)
                assertEquals(record, ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(record)), "$game $source")
            }
        }
        for (reason in MissReason.entries) {
            val record = fullRecord().let { it.copy(outcome = it.outcome.copy(missReason = reason)) }
            assertEquals(record, ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(record)), reason.name)
        }
    }

    @Test
    fun thePayloadHoldsPositionsAndNumbersOnly() {
        val root = Json.parseToJsonElement(ShotAttemptPayloads.encode(fullRecord())).jsonObject
        assertEquals(
            setOf(
                "v", "id", "recordedAtEpochMs", "tableProfileId", "gameType", "tableLengthMeters", "tableWidthMeters",
                "pocketPreset", "layoutBefore", "planned", "outcome", "source", "aimErrorStdRadAtTime",
                "speedAccuracySlopeAtTime",
            ),
            root.keys,
        )
        // Every string in the payload is an identifier or an enum name: no free text field exists.
        val strings = mutableSetOf<String>()
        fun walk(element: JsonElement) {
            when (element) {
                is JsonObject -> element.values.forEach { walk(it) }
                is JsonArray -> element.forEach { walk(it) }
                else -> if (element.jsonPrimitive.isString) strings += element.jsonPrimitive.content
            }
        }
        walk(root)
        assertEquals(setOf("shot-1", "table-7", "EIGHT_BALL", "PRO_CUT", "DRAG", "TOO_SOFT"), strings)
    }

    @Test
    fun theStoredRowCarriesTheIndexedColumnsAndTheSamePayload() {
        val record = fullRecord()
        val stored = ShotAttemptPayloads.toStored(record)
        assertEquals(record.id, stored.id)
        assertEquals(record.recordedAtEpochMs, stored.recordedAtEpochMs)
        assertEquals("table-7", stored.tableProfileId)
        assertEquals("EIGHT_BALL", stored.gameType)
        assertEquals(false, stored.made)
        assertEquals("DRAG", stored.source)
        assertEquals(record, ShotAttemptPayloads.decode(stored.payloadJson))
        assertNull(ShotAttemptPayloads.toStored(sparseRecord()).made)
    }

    @Test
    fun aStoredRecordComesBackFromTheRepositoryEqualToTheOneThatWasAdded() = runTest {
        val repository = InMemoryShotHistoryRepository()
        val record = fullRecord()
        repository.add(ShotAttemptPayloads.toStored(record))
        assertEquals(1, repository.count())
        val back = repository.all().single()
        assertEquals(record, ShotAttemptPayloads.decode(back.payloadJson))
        repository.deleteAll()
        assertEquals(0, repository.count())
    }

    @Test
    fun unreadablePayloadsDecodeToNullAndUnknownKeysAreIgnored() {
        assertNull(ShotAttemptPayloads.decodeOrNull("not json"))
        assertNull(ShotAttemptPayloads.decodeOrNull("{}"))
        val unknownGame = ShotAttemptPayloads.encode(fullRecord()).replace("EIGHT_BALL", "CRICKET")
        assertNull(ShotAttemptPayloads.decodeOrNull(unknownGame))

        // A later build may add keys and miss reasons; this build keeps reading the record.
        val extended = ShotAttemptPayloads.encode(fullRecord())
            .replace("\"v\":2", "\"v\":2,\"extra\":{\"a\":1}")
            .replace("TOO_SOFT", "SOMETHING_NEW")
        val decoded = assertNotNull(ShotAttemptPayloads.decodeOrNull(extended))
        assertNull(decoded.outcome.missReason)
        assertEquals(fullRecord().planned, decoded.planned)
    }

    @Test
    fun theDtoIsWrittenWithTheSharedPayloadJsonSettings() {
        val dto = ShotAttemptDto.fromDomain(fullRecord())
        assertEquals(2, dto.v)
        val text = StoragePayloads.json.encodeToString(ShotAttemptDto.serializer(), dto)
        assertEquals("2", Json.parseToJsonElement(text).jsonObject.getValue("v").jsonPrimitive.content)
    }

    // ---- fouls (version 2) ------------------------------------------------------------------------------------------

    private fun withFoul(foul: FoulKind?): ShotAttemptRecord =
        fullRecord().let { it.copy(outcome = it.outcome.copy(foul = foul)) }

    @Test
    fun aConfirmedFoulIsStoredWithTheShotAndReadBack() {
        for (foul in FoulKind.entries) {
            val record = withFoul(foul)
            val payload = ShotAttemptPayloads.encode(record)
            assertTrue(payload.contains("\"foul\":\"${foul.name}\""), "the foul is written by name: $payload")
            assertEquals(foul, ShotAttemptPayloads.decode(payload).outcome.foul)
            assertEquals(record, ShotAttemptPayloads.decode(payload))
        }
    }

    @Test
    fun aRecordWithNoFoulReadsBackWithNone() {
        assertNull(ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(withFoul(null))).outcome.foul)
    }

    @Test
    fun aVersionOnePayloadStillDecodesAsAShotWithNoFoul() {
        // A payload as the first version wrote it: no `foul` key anywhere.
        val versionOne = """
            {"v":1,"id":"old-1","recordedAtEpochMs":1700000000000,"tableProfileId":null,"gameType":"NINE_BALL",
             "tableLengthMeters":2.54,"tableWidthMeters":1.27,"pocketPreset":"TOURNAMENT",
             "layoutBefore":{"balls":[{"number":0,"x":0.7,"y":0.6},{"number":1,"x":1.5,"y":0.4}]},
             "planned":{"targetBall":1,"pocketIndex":4,"cueSpeedMps":1.8,"tipSide":0.0,"tipVertical":0.0,
               "cutAngleRad":0.2,"cueToObjectMeters":0.9,"objectToPocketMeters":1.1,"plannedMakeProbability":0.7,
               "plannedPositionProbability":null,"plannedCueRest":null},
             "outcome":{"made":true,"missReason":null,"actualCueRest":{"number":0,"x":1.4,"y":0.5},"layoutAfter":null},
             "source":"DRAG","aimErrorStdRadAtTime":0.01,"speedAccuracySlopeAtTime":0.07}
        """.trimIndent()

        val record = assertNotNull(ShotAttemptPayloads.decodeOrNull(versionOne))

        assertEquals("old-1", record.id)
        assertEquals(true, record.made)
        assertNull(record.outcome.foul)
        // Written again, it is a version 2 payload with the same shot.
        assertEquals(record, ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(record)))
        assertTrue(ShotAttemptPayloads.encode(record).contains("\"v\":2"))
    }

    @Test
    fun aFoulKindThisBuildDoesNotKnowStillReadsAsAFoul() {
        val payload = ShotAttemptPayloads.encode(withFoul(FoulKind.SCRATCH)).replace("SCRATCH", "SOMETHING_NEW")
        assertEquals(FoulKind.OTHER, assertNotNull(ShotAttemptPayloads.decodeOrNull(payload)).outcome.foul)
    }

    @Test
    fun theFoulIsOneMoreEnumNameAndNothingElseIsAdded() {
        val root = Json.parseToJsonElement(ShotAttemptPayloads.encode(withFoul(FoulKind.NO_CUSHION))).jsonObject
        assertEquals("NO_CUSHION", root.getValue("outcome").jsonObject.getValue("foul").jsonPrimitive.content)
        assertEquals(
            setOf("made", "missReason", "actualCueRest", "layoutAfter", "foul"),
            root.getValue("outcome").jsonObject.keys,
        )
    }
}
