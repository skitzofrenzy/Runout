package com.runout.app.storage

import com.runout.app.profile.SyntheticShotRecords
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.storage.db.dto.ShotAttemptDto
import com.runout.app.storage.db.dto.StoragePayloads
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * What a recorded shot and the stored working table gained for the practice stages: whether the cue ball was placed, the
 * rack id and the planned position chance. Records and tables written before them must still read.
 */
class StageFieldsStorageTest {
    private fun record() = SyntheticShotRecords.record(index = 1, made = true, tableId = "table-a")

    @Test
    fun cueBallPlacedAndTheRackIdRoundTripWithTheShot() {
        for (placed in listOf(true, false)) {
            val shot = record().copy(cueBallPlaced = placed, rackId = "rack-7")
            val decoded = ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(shot))
            assertEquals(shot, decoded)
            assertEquals(placed, decoded.cueBallPlaced)
            assertEquals("rack-7", decoded.rackId)
        }
    }

    @Test
    fun aShotWrittenBeforeTheFieldsExistReadsWithBothUnknown() {
        val shot = record().copy(cueBallPlaced = true, rackId = "rack-7")
        val oldPayload = Json.parseToJsonElement(ShotAttemptPayloads.encode(shot)).jsonObject
            .let { root -> JsonObject(root.filterKeys { it != "cueBallPlaced" && it != "rackId" }) }
            .toString()

        val decoded = ShotAttemptPayloads.decode(oldPayload)

        assertNull(decoded.cueBallPlaced, "an older shot is unknown, never placed")
        assertNull(decoded.rackId)
        assertEquals(shot.copy(cueBallPlaced = null, rackId = null), decoded)
    }

    @Test
    fun aRecordWithoutTheFieldsIsWrittenExactlyAsBeforeThem() {
        val payload = ShotAttemptPayloads.encode(record())
        assertFalse(payload.contains("cueBallPlaced"), payload)
        assertFalse(payload.contains("rackId"), payload)
        assertTrue(payload.contains("\"v\":2"), "the schema version is unchanged")
    }

    @Test
    fun aKnownFalseIsWrittenSoItIsNotMistakenForUnknown() {
        val payload = ShotAttemptPayloads.encode(record().copy(cueBallPlaced = false))
        val root = Json.parseToJsonElement(payload).jsonObject
        assertEquals(false, root.getValue("cueBallPlaced").jsonPrimitive.boolean)
        assertFalse(root.containsKey("rackId"))
    }

    @Test
    fun theRackIdIsARandomIdentifierNotText() {
        // The payload still holds identifiers and enum names only.
        val payload = ShotAttemptPayloads.encode(record().copy(cueBallPlaced = true, rackId = "9f1c2e5a-0d3b-4a77-8f10-2f6d1c9b7e42"))
        val root = Json.parseToJsonElement(payload).jsonObject
        assertEquals(JsonPrimitive("9f1c2e5a-0d3b-4a77-8f10-2f6d1c9b7e42"), root.getValue("rackId"))
    }

    @Test
    fun thePlannedPositionChanceIsStoredWithEachShot() {
        val withChance = record().let { it.copy(planned = it.planned.copy(plannedPositionProbability = 0.64)) }
        val decoded = ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(withChance))
        assertEquals(0.64, decoded.planned.plannedPositionProbability)
        assertNull(ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(record())).planned.plannedPositionProbability)
    }

    // The stored working table keeps the rack under way.

    private fun table(rackId: String?): SavedWorkingTable {
        val spec = TableSpec.eightFootPool()
        return SavedWorkingTable(
            layout = TableLayout(spec, listOf(Ball(0, Vec2(0.6, 0.5)), Ball(3, Vec2(1.5, 0.3)), Ball(8, Vec2(1.8, 0.56)))),
            rules = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS),
            rackId = rackId,
        )
    }

    @Test
    fun theRackUnderWayRoundTripsWithTheWorkingTable() {
        val saved = table("rack-7")
        val restored = assertNotNull(WorkingTablePayloads.decodeOrNull(WorkingTablePayloads.encode(saved)))
        assertEquals(saved, restored)
        assertEquals("rack-7", restored.rackId)
    }

    @Test
    fun aWorkingTableStoredBeforeRacksReadsWithNoRackAndIsWrittenWithoutTheKey() {
        val payload = WorkingTablePayloads.encode(table(rackId = null))
        assertFalse(payload.contains("rackId"), payload)
        assertTrue(payload.contains("\"v\":1"), "the version is unchanged")

        val restored = assertNotNull(WorkingTablePayloads.decodeOrNull(payload))
        assertNull(restored.rackId)

        val withRack = Json.parseToJsonElement(WorkingTablePayloads.encode(table("rack-7"))).jsonObject
        val old = JsonObject(withRack.filterKeys { it != "rackId" }).toString()
        assertNull(assertNotNull(WorkingTablePayloads.decodeOrNull(old)).rackId)
        assertEquals(setOf("v", "table", "balls", "gameType", "eightBallGroup", "rackId"), withRack.keys - setOf("activeProfileId", "planLength"))
    }

    @Test
    fun theJsonConfigStillIgnoresKeysABuildDoesNotKnow() {
        // An older build reading a newer payload ignores the two keys instead of failing on them.
        val payload = ShotAttemptPayloads.encode(record().copy(cueBallPlaced = true, rackId = "rack-7"))
        val withExtra = payload.dropLast(1) + ",\"somethingNew\":1}"
        assertNotNull(StoragePayloads.json.decodeFromString(ShotAttemptDto.serializer(), withExtra))
    }
}
