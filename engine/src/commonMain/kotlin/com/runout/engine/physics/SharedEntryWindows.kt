package com.runout.engine.physics

import com.runout.engine.model.TableSpec
import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex

/**
 * A map that several threads can read and fill at once, holding at most about [capacity] entries, for values that
 * never change once worked out (a value stored under a key is the only value that key can have).
 *
 * How it stays safe without platform code (common Kotlin has no atomic reference or lock of its own in the Kotlin
 * version this project builds with, and `java.util.concurrent` is not available outside the JVM):
 *
 * - The entries are split over [shardCount] shards by the key's hash. Each shard holds an immutable map behind a
 *   [Volatile] field. A map is never changed after it has been written to that field, and a volatile write publishes
 *   everything written before it, so a reader sees either the old map or the new one, complete: no torn entries.
 *   Reads take no lock.
 * - A writer copies its shard's map with the new entry added and writes the copy back. Writers to the same shard are
 *   kept apart by the shard's [Mutex] (from kotlinx.coroutines, already a dependency of the engine), taken with its
 *   non-suspending [Mutex.tryLock] in a short spin: the lock is held only while one small map is copied, and
 *   [shardCount] shards make two writers on the same shard rare. Without the lock two writers could each copy the
 *   same map and the second write would drop the first one's entry; with it no entry is lost.
 * - A shard holds at most `capacity / shardCount` entries (rounded up); when it is full, adding an entry drops the
 *   one added to it longest ago. That bounds the memory, and since values never change, dropping one only means it
 *   is worked out again when next asked for.
 *
 * Copying a shard on every write costs a little more than writing to a mutable map, which suits a cache whose
 * values are far dearer to work out than a copy of a few hundred entries.
 */
internal class ConcurrentBoundedMap<K : Any, V : Any>(
    val capacity: Int,
    val shardCount: Int = DEFAULT_SHARD_COUNT,
) {
    init {
        require(capacity >= 1) { "capacity must be at least 1, was $capacity." }
        require(shardCount >= 1) { "shardCount must be at least 1, was $shardCount." }
    }

    private class Shard<K : Any, V : Any> {
        /** Never changed after it is written here; replaced whole by a writer holding [writer]. */
        @Volatile
        var entries: Map<K, V> = emptyMap()

        val writer = Mutex()
    }

    /** Entries one shard keeps at most. */
    val shardCapacity: Int = (capacity + shardCount - 1) / shardCount

    private val shards: Array<Shard<K, V>> = Array(shardCount) { Shard() }

    private fun shardOf(key: K): Shard<K, V> {
        val h = key.hashCode()
        val spread = h xor (h ushr 16)
        return shards[(spread and Int.MAX_VALUE) % shardCount]
    }

    /** The value stored under [key], or `null`. */
    operator fun get(key: K): V? = shardOf(key).entries[key]

    /**
     * Stores [value] under [key] unless a value is already stored there, and returns the value now stored: the one
     * already there, or [value].
     */
    fun putIfAbsent(key: K, value: V): V {
        val shard = shardOf(key)
        shard.entries[key]?.let { return it }
        while (!shard.writer.tryLock()) {
            // Another writer is copying this shard; it holds the lock only for that copy.
        }
        try {
            val current = shard.entries
            current[key]?.let { return it }
            val next = LinkedHashMap<K, V>(mapCapacityFor(minOf(current.size + 1, shardCapacity)))
            val iterator = current.entries.iterator()
            if (current.size >= shardCapacity) iterator.next() // the oldest entry makes room
            while (iterator.hasNext()) {
                val entry = iterator.next()
                next[entry.key] = entry.value
            }
            next[key] = value
            shard.entries = next
            return value
        } finally {
            shard.writer.unlock()
        }
    }

    /** Number of entries stored (a snapshot: other threads may be adding entries meanwhile). */
    val size: Int get() = shards.sumOf { it.entries.size }

    /** Drops every entry. */
    fun clear() {
        for (shard in shards) {
            while (!shard.writer.tryLock()) {
                // As in putIfAbsent.
            }
            try {
                shard.entries = emptyMap()
            } finally {
                shard.writer.unlock()
            }
        }
    }

    private fun mapCapacityFor(entries: Int): Int = entries + entries / 3 + 1

    companion object {
        /** Shards of a map: enough that writers seldom meet, few enough that an empty map costs little. */
        const val DEFAULT_SHARD_COUNT: Int = 64
    }
}

/**
 * The entry windows ([PocketEntry.window]) and their openness ([PocketEntry.isOpen]) worked out on one [table], kept
 * across plans, rankings and maps: a window depends only on the table, the ball's centre, the pocket, the ball's
 * radius and the arrival speed, so every plan on an equal table can use it. Safe to use from several threads at once
 * ([ConcurrentBoundedMap]).
 */
internal class TableEntryWindows(val table: TableSpec, windowCapacity: Int, opennessCapacity: Int) {
    val windows = ConcurrentBoundedMap<PocketEntry.WindowKey, EntryWindow>(windowCapacity)
    val openness = ConcurrentBoundedMap<PocketEntry.WindowKey, Boolean>(opennessCapacity)
}

/**
 * The [TableEntryWindows] of the last few tables planned on, for [PocketEntry.Cache.shared]. Tables are matched by
 * equality ([TableSpec] is a data class of immutable values, so equal tables give equal windows); when a new table
 * arrives and [MAX_TABLES] are kept, the one used longest ago is dropped. Safe to use from several threads at once,
 * by the same means as [ConcurrentBoundedMap]: an immutable list behind a [Volatile] field, replaced by writers that
 * hold a [Mutex].
 */
internal object SharedEntryWindows {
    /** Tables whose windows are kept: the table in play, and a few recent ones (another cloth, size or pocket cut). */
    const val MAX_TABLES: Int = 4

    /**
     * Windows kept per table. A 3-shot plan works out about 200 (a spread ten-ball rack) to 800 (an open 15-ball
     * table) and deep analysis up to about 1,800, and a rolling plan adds 50-300 for each edit or accepted shot, so
     * this holds the windows of many re-plans. A window takes roughly 250 bytes with its key, so a full table holds
     * about 2 MB.
     */
    const val WINDOWS_PER_TABLE: Int = 8_192

    /** Openness answers kept per table: fewer are worked out than windows, and each is smaller. */
    const val OPENNESS_PER_TABLE: Int = 4_096

    @Volatile
    private var tables: List<TableEntryWindows> = emptyList()

    private val writer = Mutex()

    /** The windows kept for [table], made empty the first time it (or an equal table) is asked for. */
    fun forTable(table: TableSpec): TableEntryWindows {
        val front = tables.firstOrNull()
        if (front != null && (front.table === table || front.table == table)) return front
        while (!writer.tryLock()) {
            // Another thread is replacing the list; it holds the lock only for that.
        }
        try {
            val latest = tables
            val found = latest.firstOrNull { it.table === table } ?: latest.firstOrNull { it.table == table }
            val entry = found ?: TableEntryWindows(table, WINDOWS_PER_TABLE, OPENNESS_PER_TABLE)
            if (latest.firstOrNull() !== entry) {
                tables = listOf(entry) + latest.filter { it !== entry }.take(MAX_TABLES - 1)
            }
            return entry
        } finally {
            writer.unlock()
        }
    }

    /** Drops every kept window, of every table. */
    fun clear() {
        while (!writer.tryLock()) {
            // As in forTable.
        }
        try {
            tables = emptyList()
        } finally {
            writer.unlock()
        }
    }

    /** Tables whose windows are kept now (most recently used first). */
    internal val tableCount: Int get() = tables.size
}
