package com.runout.app.storage

import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.storage.db.dto.StoragePayloads
import com.runout.app.tools.PracticeLogEntry
import com.runout.engine.calibration.CalibratedTableParams
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.calibration.SlopeCell
import com.runout.engine.calibration.TableSlopeMap
import com.runout.engine.math.Vec2
import com.runout.engine.model.BallContactParams
import com.runout.engine.model.ClothParams
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class StoragePayloadsAndFakesTest {

    @Test
    fun savedTableProfileDtoRoundTripsEveryFieldIncludingSlopeMapAndCustomPockets() {
        val sampleProfiles = SampleCalibrationSessions.defaultSavedProfiles()
        for (sample in sampleProfiles) {
            val encoded = StoragePayloads.encodeSavedTableProfile(sample)
            assertTrue(encoded.contains("\"v\":1"), "Encoded profile payload must carry version 1: $encoded")
            val decoded = StoragePayloads.decodeSavedTableProfile(encoded)
            assertEquals(sample, decoded)
        }

        val customTable = TableSpec.fullSizeSnooker(
            cloth = ClothParams(
                rollingResistanceMuR = 0.0079,
                slidingFrictionMuS = 0.178,
                cushionRestitutionEc = 0.81,
                cushionFrictionFc = 0.23,
                cushionNoseHeightRatio = 0.642,
                spinningFrictionMuSp = 0.0114,
            ),
            pocketPreset = PocketPreset.SNOOKER,
        ).let { base ->
            // Custom pockets (pocketPreset = null) + custom ballContact
            base.copy(
                pockets = base.pockets.mapIndexed { idx, p ->
                    if (idx == 0) p.copy(shelfDepthMeters = 0.033, holeRadiusMeters = 0.051) else p
                },
                pocketPreset = null,
                ballContact = BallContactParams(frictionMu = 0.055, restitution = 0.945),
                name = "Club Snooker Table 1",
            )
        }
        val richProfile = SavedTableProfile(
            id = "profile-snooker-1",
            profileName = "Club Snooker #1",
            baseTableSpec = customTable,
            calibratedParams = CalibratedTableParams(
                cloth = customTable.cloth.copy(rollingResistanceMuR = 0.0074),
                ballBallFrictionMuB = 0.052,
            ),
            slopeMap = TableSlopeMap(
                cols = 3,
                rows = 3,
                cells = listOf(
                    SlopeCell(col = 0, row = 0, centerMeters = Vec2(0.59, 0.29), slopeXRad = -0.0004, slopeYRad = 0.0012),
                    SlopeCell(col = 1, row = 1, centerMeters = Vec2(1.78, 0.89), slopeXRad = 0.0001, slopeYRad = 0.0021),
                    SlopeCell(col = 2, row = 2, centerMeters = Vec2(2.97, 1.48), slopeXRad = 0.0005, slopeYRad = -0.0018),
                ),
            ),
            calibratedDateIso = "2026-11-26",
            applySlopeInPhysics = true,
        )

        val encoded = StoragePayloads.encodeSavedTableProfile(richProfile)
        assertTrue(encoded.contains("\"v\":1"), "Encoded profile payload must carry version 1")
        val decoded = StoragePayloads.decodeSavedTableProfile(encoded)
        assertEquals(richProfile, decoded)
    }

    @Test
    fun storedShotAttemptDtoRoundTripsAllFieldsIncludingNullables() {
        val fullAttempt = StoredShotAttempt(
            id = "shot-1",
            recordedAtEpochMs = 1_795_720_000_123L,
            tableProfileId = "table-club-3",
            gameType = "EIGHT_BALL",
            made = true,
            source = "DRAG",
            payloadJson = """{"v":1,"targetBall":3}""",
        )
        val encodedFull = StoragePayloads.encodeStoredShotAttempt(fullAttempt)
        assertTrue(encodedFull.contains("\"v\":1"), "Encoded shot attempt DTO must carry version 1")
        assertEquals(fullAttempt, StoragePayloads.decodeStoredShotAttempt(encodedFull))

        val minimalAttempt = StoredShotAttempt(
            id = "shot-2",
            recordedAtEpochMs = 1_795_720_005_000L,
            tableProfileId = null,
            gameType = "NINE_BALL",
            made = null,
            source = "OUTCOME_ONLY",
            payloadJson = """{"v":1,"skipped":true}""",
        )
        val encodedMin = StoragePayloads.encodeStoredShotAttempt(minimalAttempt)
        assertTrue(encodedMin.contains("\"v\":1"))
        assertEquals(minimalAttempt, StoragePayloads.decodeStoredShotAttempt(encodedMin))
    }

    @Test
    fun inMemoryShotHistoryMatchesDaoSemantics() = runTest {
        val repo = InMemoryShotHistoryRepository()
        assertEquals(0, repo.count())
        assertEquals(emptyList(), repo.all())

        val older = StoredShotAttempt("s1", 1000L, "t1", "EIGHT_BALL", true, "DRAG", """{"v":1}""")
        val middle = StoredShotAttempt("s2", 2000L, null, "NINE_BALL", false, "PHOTO", """{"v":1}""")
        val newest = StoredShotAttempt("s3", 3000L, "t1", "TEN_BALL", null, "OUTCOME_ONLY", """{"v":1}""")

        repo.add(older)
        repo.add(newest)
        repo.add(middle)

        assertEquals(3, repo.count())
        assertEquals(listOf(newest, middle, older), repo.all())
        assertEquals(listOf(newest, middle), repo.observeRecent(2).first())

        val updatedOlder = older.copy(made = false, recordedAtEpochMs = 4000L)
        repo.add(updatedOlder)
        assertEquals(3, repo.count())
        assertEquals(listOf(updatedOlder, newest), repo.observeRecent(2).first())

        repo.deleteAll()
        assertEquals(0, repo.count())
        assertEquals(emptyList(), repo.observeRecent(10).first())
    }

    @Test
    fun inMemoryTableProfilesMatchDaoSemantics() = runTest {
        var now = 1000L
        val repo = InMemoryTableProfileRepository(clockEpochMs = { now })
        val samples = SampleCalibrationSessions.defaultSavedProfiles()
        val p1 = samples[0]
        val p2 = samples[1]

        repo.upsert(p1)
        now = 2000L
        repo.upsert(p2)
        assertEquals(listOf(p2, p1), repo.observeAll().first())

        now = 3000L
        val renamedP1 = p1.copy(profileName = "Club Table 3")
        repo.upsert(renamedP1)
        assertEquals(listOf(renamedP1, p2), repo.observeAll().first())

        repo.delete(p2.id)
        assertEquals(listOf(renamedP1), repo.observeAll().first())
    }

    @Test
    fun inMemoryTableFeedbackMatchesDaoSemantics() = runTest {
        val repo = InMemoryTableFeedbackRepository()
        assertNull(repo.latestFor("t1"))

        val f1 = TableFeedback(
            id = "fb-1",
            tableProfileId = "t1",
            recordedAtEpochMs = 1000L,
            speed = TableSpeedFeel.FAST,
            pockets = PocketFeel.TIGHT,
            rails = RailFeel.LIVELY,
            hardShots = HardShotFeel.SOMETIMES_JUMP,
            hardShotLimitMps = 3.4,
            note = "Table 3 jumps on power draw",
        )
        val f2 = TableFeedback(
            id = "fb-2",
            tableProfileId = "t1",
            recordedAtEpochMs = 2000L,
            speed = TableSpeedFeel.NORMAL,
            pockets = null,
            rails = RailFeel.NORMAL,
            hardShots = HardShotFeel.STAY_ON,
            hardShotLimitMps = null,
            note = null,
        )
        val otherTable = TableFeedback(
            id = "fb-3",
            tableProfileId = "t2",
            recordedAtEpochMs = 3000L,
            speed = TableSpeedFeel.SLOW,
            pockets = PocketFeel.GENEROUS,
            rails = RailFeel.DEAD,
            hardShots = null,
            hardShotLimitMps = null,
            note = "Bar box",
        )

        repo.add(f1)
        repo.add(f2)
        repo.add(otherTable)

        assertEquals(f2, repo.latestFor("t1"))
        assertEquals(listOf(f2, f1), repo.observeFor("t1").first())
        assertEquals(otherTable, repo.latestFor("t2"))

        repo.deleteAll()
        assertNull(repo.latestFor("t1"))
        assertEquals(emptyList(), repo.observeFor("t2").first())
    }

    @Test
    fun inMemoryPracticeLogMatchesDaoSemantics() = runTest {
        val repo = InMemoryPracticeLogRepository()
        assertEquals(emptyList(), repo.observeAll().first())

        val e1 = PracticeLogEntry("log-a", "drill-1", "Stop-Shot Precision", "2026-11-26", 8, 10, "Steady")
        val e2 = PracticeLogEntry("log-b", "drill-2", "Lag Speed Control", "2026-11-26", 7, 10, "")
        repo.add(e1)
        repo.add(e2)
        assertEquals(listOf(e2, e1), repo.observeAll().first())

        val e1Updated = e1.copy(successes = 9)
        repo.add(e1Updated)
        assertEquals(listOf(e1Updated, e2), repo.observeAll().first())

        repo.deleteAll()
        assertEquals(emptyList(), repo.observeAll().first())
    }
}
