package com.runout.app.profile

import com.runout.app.storage.ActivityEntry
import com.runout.app.storage.ActivityKind
import com.runout.app.storage.StoredShotAttempt
import com.runout.app.storage.TableFeedback
import com.runout.app.storage.dayNumberOfIsoDate
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.storage.localUtcOffsetMillis
import com.runout.app.tools.PracticeLogEntry
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.UpdateSource
import com.runout.engine.profile.XpEvent

/**
 * What the practice stages read of one stored shot: the facts that earn XP and nothing else (no ball positions, no
 * figure about how well it went beyond made or missed).
 *
 * [endedRack] is `true` when the shot ended its rack: a recorded foul, or the game ball (which was on the table before
 * the shot) potted.
 */
internal data class ShotFacts(
    val id: String,
    val atEpochMs: Long,
    val made: Boolean?,
    val updateSource: UpdateSource,
    val cueBallPlaced: Boolean?,
    val missReason: MissReason?,
    val rackId: String?,
    val endedRack: Boolean,
) {
    /** The table after the shot was entered, by hand or from a photo (not only the outcome). */
    val tableUpdated: Boolean get() = updateSource != UpdateSource.OUTCOME_ONLY

    /** A made shot whose cue ball was placed by hand or taken from a photo: what the cue-ball milestone counts. */
    val madeWithCueBallPlaced: Boolean
        get() = made == true && (cueBallPlaced == true || updateSource == UpdateSource.PHOTO)

    companion object {
        fun of(record: ShotAttemptRecord): ShotFacts {
            val endBall = record.gameType.requiredEndBallNumber
            val gameBallPotted = record.made == true &&
                record.layoutBefore.balls.any { it.number == endBall } &&
                record.outcome.layoutAfter?.balls?.none { it.number == endBall } == true
            return ShotFacts(
                id = record.id,
                atEpochMs = record.recordedAtEpochMs,
                made = record.made,
                updateSource = record.source,
                cueBallPlaced = record.cueBallPlaced,
                missReason = record.outcome.missReason,
                rackId = record.rackId,
                endedRack = record.outcome.foul != null || gameBallPotted,
            )
        }

        /** The facts of a stored shot, or `null` when its payload cannot be read. */
        fun ofStored(stored: StoredShotAttempt): ShotFacts? =
            ShotAttemptPayloads.decodeOrNull(stored.payloadJson)?.let(::of)
    }
}

/** Turns what the app stores into the plain events that [com.runout.engine.profile.PracticeStages.earn] works on. */
internal object XpEvents {
    /** The id of a practice-log entry saved once dates were stored: `log-<time>-<n>`. */
    private val LOG_ID = Regex("""log-(\d{9,})-\d+""")

    /**
     * The events of everything the player has done that can earn XP.
     *
     * - A recorded shot is one [XpEvent.ShotRecorded].
     * - A rack is the shots that share a rack id; it is [XpEvent.RackPlayed] at its last shot's time. It is `finished`
     *   when every shot of it has an outcome and an updated table and the last one ended it ([ShotFacts.endedRack]).
     * - A practice-log entry is a drill set unless its id is one of [sampleLogIds].
     * - A saved table is [XpEvent.TableSaved] at the time it was first saved; a note about a table is
     *   [XpEvent.TableDescribed].
     * - The activity log gives the photo scans, scorekeeper racks (and take-backs), finished lessons and calibrations.
     */
    fun build(
        shots: List<ShotFacts>,
        tableCreatedAt: Map<String, Long>,
        notes: List<TableFeedback>,
        practiceLog: List<PracticeLogEntry>,
        sampleLogIds: Set<String>,
        activity: List<ActivityEntry>,
    ): List<XpEvent> = buildList {
        shots.forEach { add(XpEvent.ShotRecorded(it.atEpochMs, it.made, it.updateSource, it.cueBallPlaced, it.missReason)) }
        shots.filter { it.rackId != null }.groupBy { it.rackId }.values.forEach { rack ->
            val ordered = rack.sortedBy { it.atEpochMs }
            val last = ordered.last()
            val whole = ordered.all { it.made != null && it.tableUpdated }
            add(XpEvent.RackPlayed(last.atEpochMs, ordered.size, finished = whole && last.endedRack))
        }
        practiceLog.forEach { entry ->
            add(XpEvent.DrillSetLogged(practiceLogTimeOf(entry), entry.drillId, builtInSample = entry.id in sampleLogIds))
        }
        tableCreatedAt.forEach { (tableId, at) -> add(XpEvent.TableSaved(at, tableId)) }
        notes.forEach { add(XpEvent.TableDescribed(it.recordedAtEpochMs, it.tableProfileId)) }
        activity.forEach { entry ->
            when (entry.kind) {
                ActivityKind.PHOTO_SCAN -> add(XpEvent.PhotoScanned(entry.atEpochMs))
                ActivityKind.SCOREKEEPER_RACK -> add(XpEvent.ScorekeeperRack(entry.atEpochMs))
                ActivityKind.SCOREKEEPER_TAKE_BACK -> add(XpEvent.ScorekeeperRack(entry.atEpochMs, takeBack = true))
                ActivityKind.LESSON_FINISHED -> add(XpEvent.LessonFinished(entry.atEpochMs, entry.subject ?: UNNAMED_LESSON))
                ActivityKind.CALIBRATION -> add(XpEvent.TableCalibrated(entry.atEpochMs, entry.subject ?: UNNAMED_TABLE))
            }
        }
    }

    /**
     * When [entry] was logged: the time in its id (`log-<time>-n`) when it has one, else local noon of its date, else `0`
     * (a date that cannot be read earns nothing the player could use; it lands on 1970 and stays out of every window).
     */
    fun practiceLogTimeOf(entry: PracticeLogEntry): Long {
        LOG_ID.matchEntire(entry.id)?.groupValues?.get(1)?.toLongOrNull()?.let { return it }
        val day = dayNumberOfIsoDate(entry.dateIso) ?: return 0L
        return localNoonOf(day)
    }

    /** A moment inside the local calendar day [dayNumber], at about noon, in the phone's time zone. */
    fun localNoonOf(dayNumber: Long): Long {
        val utcNoon = dayNumber * DAY_MS + DAY_MS / 2
        return utcNoon - localUtcOffsetMillis(utcNoon)
    }

    private const val DAY_MS: Long = 86_400_000L
    private const val UNNAMED_LESSON: String = "lesson"
    private const val UNNAMED_TABLE: String = "table"
}
