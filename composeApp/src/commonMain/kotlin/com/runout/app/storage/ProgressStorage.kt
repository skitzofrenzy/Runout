package com.runout.app.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/*
 * What the practice stages and the Runout Rating keep on the device, besides the shots themselves: an activity log, the
 * running XP total with its per-day log, the rating history and two small counters. Everything here stays on the phone.
 * Only the activity log, the rating history and the counters go with "Delete my shot history"
 * ([RunoutStorage.deleteShotHistory]); the XP total does not, so deleting the history never lowers a practice stage.
 */

/** What the player did that the activity log notes. It never holds a skill figure, a name or free text. */
enum class ActivityKind {
    /** A photo scan was confirmed as a new table (a photo shared to Runout included). */
    PHOTO_SCAN,

    /** A rack was added on the scorekeeper. */
    SCOREKEEPER_RACK,

    /** A rack was taken back on the scorekeeper with the `-1` correction. */
    SCOREKEEPER_TAKE_BACK,

    /** A walkthrough or tutorial was played to its last step. */
    LESSON_FINISHED,

    /** The calibration drills were saved for a table. */
    CALIBRATION,
}

/**
 * One line of the activity log: the [kind] of action and [atEpochMs], when it happened. [subject] names what a kind needs
 * to be told apart by: the built-in lesson for [ActivityKind.LESSON_FINISHED] and the saved table for
 * [ActivityKind.CALIBRATION] (each is allowed once, or once in a while, and the log has to say which). Both are
 * identifiers, never a name the player typed; every other kind has no subject.
 */
data class ActivityEntry(
    val kind: ActivityKind,
    val atEpochMs: Long,
    val subject: String? = null,
)

interface ActivityLogRepository {
    /** Notes [entry]. */
    suspend fun add(entry: ActivityEntry)

    /** Every entry, oldest first; an entry of a kind this build does not know is left out. */
    suspend fun all(): List<ActivityEntry>

    /** Every entry, oldest first, again after each change. */
    fun observeAll(): Flow<List<ActivityEntry>>

    /** Removes every entry. */
    suspend fun deleteAll()
}

/**
 * XP earned on one local day from one source. [day] is the local calendar day as the number of days since 1970-01-01
 * (see [localDayNumber]), [source] the name of the source as the practice stages name it, [xp] the XP of that source
 * that day (a scorekeeper take-back can make a day's figure smaller).
 */
data class XpLedgerEntry(val day: Long, val source: String, val xp: Int)

/**
 * The player's XP: a per-day, per-source log and, from it, the running total that sets the practice stage.
 *
 * It is kept by "Delete my shot history", and so has no way to be emptied: it goes only with the app's own data. That is
 * what lets a player delete their history without losing the stage they reached.
 */
interface XpLedgerRepository {
    /**
     * Adds each entry's XP to what is stored for its day and source, together (all of them or none). An entry with 0 XP
     * is ignored.
     */
    suspend fun add(entries: List<XpLedgerEntry>)

    /** Every stored day and source, oldest day first. */
    suspend fun all(): List<XpLedgerEntry>

    /** The total XP: the sum of the log. */
    suspend fun total(): Int

    /** The total XP again after each change. */
    fun observeTotal(): Flow<Int>
}

/**
 * The Runout Rating as it stood at the end of one session. [rating] is the figure on the scale to one decimal,
 * [plusMinus] the whole-number plus or minus, [shotsUsed] the shots the fit used and [physicsVersion] the shot model the
 * figure was worked out under.
 */
data class RatingSnapshot(
    val sessionEndEpochMs: Long,
    val rating: Double,
    val plusMinus: Int,
    val shotsUsed: Int,
    val physicsVersion: Int,
)

interface RatingHistoryRepository {
    /**
     * Keeps [snapshot] as the rating at the end of its session. A session that goes on is saved again with its new end:
     * [replacingSessionEnd] is the end time the earlier snapshot of the same session was saved under, which is removed
     * first. A snapshot already stored under the same end time is replaced.
     */
    suspend fun record(snapshot: RatingSnapshot, replacingSessionEnd: Long? = null)

    /** Every snapshot, oldest session first. */
    suspend fun all(): List<RatingSnapshot>

    /** Every snapshot, oldest session first, again after each change. */
    fun observeAll(): Flow<List<RatingSnapshot>>

    /** Removes every snapshot. */
    suspend fun deleteAll()
}

/**
 * Two small facts the rating page needs: how many times the player chose *Skip, don't record* on the Played sheet (a
 * count and nothing else about those shots), and the physics version the rating was last shown under.
 */
interface RatingStateRepository {
    /** How many shots were skipped. */
    suspend fun skippedShots(): Int

    /** The skipped-shot count again after each change. */
    fun observeSkippedShots(): Flow<Int>

    /** Counts one more skipped shot. */
    suspend fun addSkippedShot()

    /** The physics version the rating was last shown under, or `null` when no rating was shown yet. */
    suspend fun lastShownPhysicsVersion(): Int?

    /** Keeps [version] as the physics version the rating was last shown under. */
    suspend fun setLastShownPhysicsVersion(version: Int)

    /** Forgets both facts. */
    suspend fun deleteAll()
}

/** The number of the local calendar day [epochMs] falls on, counted from 1970-01-01, in the phone's time zone. */
fun localDayNumber(epochMs: Long): Long = (epochMs + localUtcOffsetMillis(epochMs)).floorDiv(MILLIS_PER_DAY)

/** `yyyy-mm-dd` of the local calendar day [epochMs] falls on, in the phone's time zone. */
fun localIsoDate(epochMs: Long): String = isoDateOfDayNumber(localDayNumber(epochMs))

/** `yyyy-mm-dd` of [dayNumber], a count of days since 1970-01-01 (Howard Hinnant's civil-from-days algorithm). */
internal fun isoDateOfDayNumber(dayNumber: Long): String {
    val days = dayNumber + DAYS_FROM_CIVIL_ZERO_TO_EPOCH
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

/**
 * The number of days since 1970-01-01 of the calendar day [iso] (`yyyy-mm-dd`), or `null` when it is not a valid date
 * (the inverse of [isoDateOfDayNumber]).
 */
internal fun dayNumberOfIsoDate(iso: String): Long? {
    val match = ISO_DATE.matchEntire(iso.trim()) ?: return null
    val year = match.groupValues[1].toLong()
    val month = match.groupValues[2].toInt()
    val day = match.groupValues[3].toInt()
    if (month !in 1..12 || day !in 1..31) return null
    val shiftedYear = if (month <= 2) year - 1 else year
    val era = shiftedYear.floorDiv(400L)
    val yearOfEra = shiftedYear - era * 400
    val monthPart = if (month > 2) month - 3 else month + 9
    val dayOfYear = (153 * monthPart + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    val dayNumber = era * DAYS_PER_ERA + dayOfEra - DAYS_FROM_CIVIL_ZERO_TO_EPOCH
    // A date that does not exist (the 31st of April) does not come back as itself.
    return dayNumber.takeIf { isoDateOfDayNumber(it) == iso.trim() }
}

private val ISO_DATE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

private const val MILLIS_PER_DAY: Long = 86_400_000L
private const val DAYS_PER_ERA: Long = 146_097L
private const val DAYS_FROM_CIVIL_ZERO_TO_EPOCH: Long = 719_468L

class InMemoryActivityLogRepository(
    initial: List<ActivityEntry> = emptyList(),
) : ActivityLogRepository {
    private val items = MutableStateFlow(initial)

    override suspend fun add(entry: ActivityEntry) {
        items.update { it + entry }
    }

    override suspend fun all(): List<ActivityEntry> = items.value.sortedBy { it.atEpochMs }

    override fun observeAll(): Flow<List<ActivityEntry>> = items.map { list -> list.sortedBy { it.atEpochMs } }

    override suspend fun deleteAll() {
        items.value = emptyList()
    }
}

class InMemoryXpLedgerRepository(
    initial: List<XpLedgerEntry> = emptyList(),
) : XpLedgerRepository {
    private val items = MutableStateFlow(initial.fold(emptyMap<Pair<Long, String>, Int>()) { map, e -> map.merged(e) })

    override suspend fun add(entries: List<XpLedgerEntry>) {
        items.update { current -> entries.fold(current) { map, e -> map.merged(e) } }
    }

    override suspend fun all(): List<XpLedgerEntry> = sorted(items.value)

    override suspend fun total(): Int = items.value.values.sum()

    override fun observeTotal(): Flow<Int> = items.map { it.values.sum() }

    private fun sorted(map: Map<Pair<Long, String>, Int>): List<XpLedgerEntry> =
        map.map { (key, xp) -> XpLedgerEntry(key.first, key.second, xp) }
            .sortedWith(compareBy<XpLedgerEntry> { it.day }.thenBy { it.source })

    private fun Map<Pair<Long, String>, Int>.merged(e: XpLedgerEntry): Map<Pair<Long, String>, Int> {
        if (e.xp == 0) return this
        val key = e.day to e.source
        return this + (key to ((this[key] ?: 0) + e.xp))
    }
}

class InMemoryRatingHistoryRepository(
    initial: List<RatingSnapshot> = emptyList(),
) : RatingHistoryRepository {
    private val items = MutableStateFlow(initial.associateBy { it.sessionEndEpochMs })

    override suspend fun record(snapshot: RatingSnapshot, replacingSessionEnd: Long?) {
        items.update { current ->
            val without = if (replacingSessionEnd != null) current - replacingSessionEnd else current
            without + (snapshot.sessionEndEpochMs to snapshot)
        }
    }

    override suspend fun all(): List<RatingSnapshot> = items.value.values.sortedBy { it.sessionEndEpochMs }

    override fun observeAll(): Flow<List<RatingSnapshot>> = items.map { map -> map.values.sortedBy { it.sessionEndEpochMs } }

    override suspend fun deleteAll() {
        items.value = emptyMap()
    }
}

class InMemoryRatingStateRepository : RatingStateRepository {
    private val skipped = MutableStateFlow(0)
    private val shownVersion = MutableStateFlow<Int?>(null)

    override suspend fun skippedShots(): Int = skipped.value

    override fun observeSkippedShots(): Flow<Int> = skipped

    override suspend fun addSkippedShot() {
        skipped.update { it + 1 }
    }

    override suspend fun lastShownPhysicsVersion(): Int? = shownVersion.value

    override suspend fun setLastShownPhysicsVersion(version: Int) {
        shownVersion.value = version
    }

    override suspend fun deleteAll() {
        skipped.value = 0
        shownVersion.value = null
    }
}
