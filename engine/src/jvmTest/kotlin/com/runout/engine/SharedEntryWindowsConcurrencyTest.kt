package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.ConcurrentBoundedMap
import com.runout.engine.physics.EntryWindow
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.SharedEntryWindows
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking

/**
 * The shared entry windows ([PocketEntry.Cache.shared]) and their map ([ConcurrentBoundedMap]) used from several
 * threads at once, as plans, odds and maps are in the app: every answer is the one serial use gives, no entry is lost
 * or torn, and the bound holds.
 */
class SharedEntryWindowsConcurrencyTest {
    private val threads = 8

    /** Runs [block] on [threads] threads released together, and rethrows the first failure. */
    private fun onThreads(block: (Int) -> Unit) {
        val start = CyclicBarrier(threads)
        val failures = ArrayList<Throwable>()
        val workers = (0 until threads).map { t ->
            Thread {
                try {
                    start.await()
                    block(t)
                } catch (e: Throwable) {
                    synchronized(failures) { failures += e }
                }
            }.also { it.start() }
        }
        workers.forEach { it.join() }
        failures.firstOrNull()?.let { throw it }
    }

    @Test
    fun noEntryIsLostOrTornWhenThreadsFillTheMapTogether() {
        val keys = 20_000
        val map = ConcurrentBoundedMap<Int, LongArray>(capacity = 4 * keys)
        val torn = AtomicInteger()
        onThreads { t ->
            // Each key is added by one thread only (a block of consecutive keys, which spread over every shard), so an
            // entry dropped by a race would stay lost; every thread reads back keys of the others as it goes.
            val block = keys / threads
            val order = (t * block until (t + 1) * block).shuffled(Random(t))
            for (k in order) {
                val stored = map.putIfAbsent(k, longArrayOf(k.toLong(), -k.toLong()))
                if (stored[0] != k.toLong() || stored[1] != -k.toLong()) torn.incrementAndGet()
                val other = (k * 7919) % keys
                map[other]?.let { if (it[0] != other.toLong() || it[1] != -other.toLong()) torn.incrementAndGet() }
            }
        }
        assertEquals(0, torn.get(), "Every value read is whole and belongs to its key")
        assertEquals(keys, map.size, "No entry was lost")
        for (k in 0 until keys) assertEquals(k.toLong(), map[k]?.get(0), "key $k")
    }

    @Test
    fun theBoundHoldsWhenThreadsFillTheMapTogether() {
        val map = ConcurrentBoundedMap<Int, Int>(capacity = 256, shardCount = 8)
        onThreads { t ->
            for (i in 0 until 50_000) {
                val k = t * 50_000 + i
                map.putIfAbsent(k, k * 2)
                map[k - 3]?.let { check(it == (k - 3) * 2) { "key ${k - 3} holds $it" } }
            }
        }
        assertEquals(map.shardCapacity * map.shardCount, map.size, "Full, and no shard holds more than its share")
        for (t in 0 until threads) {
            for (i in 0 until 50_000) {
                val k = t * 50_000 + i
                map[k]?.let { assertEquals(k * 2, it) }
            }
        }
    }

    @Test
    fun windowsWorkedOutFromSeveralCoroutinesAreThoseOfSerialUse() {
        val table = TableSpec.nineFootPool()
        val r = table.ballRadiusMeters
        val random = Random(3)
        data class Query(val center: Vec2, val pocketIndex: Int, val knot: Int)
        val queries = table.pockets.indices.flatMap { p ->
            val pocket = table.pockets[p]
            generateSequence {
                pocket.mouthCenter - pocket.axisIntoPocket * random.nextDouble(0.03, 0.6) +
                    Vec2(random.nextDouble(-0.25, 0.25), random.nextDouble(-0.25, 0.25))
            }.filter { table.isWithinPlayableBounds(it, r) }.take(25).map { Query(it, p, random.nextInt(6)) }.toList()
        }

        fun EntryWindow.bits(): List<Long> =
            listOf(base.x.toRawBits(), base.y.toRawBits()) + arcs.flatMap { listOf(it.lo.toRawBits(), it.hi.toRawBits()) }

        val serialCache = PocketEntry.Cache(table)
        val serial = queries.map { q ->
            serialCache.at(q.center, table.pockets[q.pocketIndex], r, q.knot).bits() to
                serialCache.isOpenAt(q.center, table.pockets[q.pocketIndex], r, (q.knot + 1) % 6)
        }

        repeat(3) { round ->
            SharedEntryWindows.clear()
            val answers = runBlocking(Dispatchers.Default) {
                (0 until threads).map { c ->
                    async {
                        // Each coroutine plans on its own cache, as a search does, in its own order.
                        val cache = PocketEntry.Cache.shared(table.copy())
                        val order = queries.indices.shuffled(Random(100 * round + c))
                        val out = arrayOfNulls<Pair<List<Long>, Boolean>>(queries.size)
                        for (i in order) {
                            val q = queries[i]
                            val pocket = table.pockets[q.pocketIndex]
                            out[i] = cache.at(q.center, pocket, r, q.knot).bits() to
                                cache.isOpenAt(q.center, pocket, r, (q.knot + 1) % 6)
                        }
                        out.toList()
                    }
                }.awaitAll()
            }
            for (list in answers) {
                for (i in queries.indices) assertEquals(serial[i], list[i], "round $round, query $i")
            }
            val store = SharedEntryWindows.forTable(table)
            assertEquals(queries.toSet().size, store.windows.size, "round $round: every window is kept once")
            assertTrue(store.openness.size <= queries.size, "round $round: openness kept at most once per query")
        }
    }
}
