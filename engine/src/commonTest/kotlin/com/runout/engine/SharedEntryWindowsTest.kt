package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.ConcurrentBoundedMap
import com.runout.engine.physics.EntryWindow
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.SharedEntryWindows
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The entry windows kept for a table across caches ([PocketEntry.Cache.shared], [SharedEntryWindows]) and the bounded
 * map that holds them ([ConcurrentBoundedMap]): a kept window is exactly the one [PocketEntry.window] works out, and
 * the store stays within its bounds. Use from several threads at once is tested on the JVM.
 */
class SharedEntryWindowsTest {
    private val table = TableSpec.nineFootPool()

    /** One query of a window: a ball's centre, a pocket and an arrival-speed knot. */
    data class Query(val center: Vec2, val pocket: PocketSpec, val knot: Int)

    /** Ball centres within 0.7 m of each pocket of [table], where most windows are open and many meet the jaws. */
    private fun queries(table: TableSpec, perPocket: Int, seed: Int): List<Query> {
        val random = Random(seed)
        val r = table.ballRadiusMeters
        val out = ArrayList<Query>()
        for (pocket in table.pockets) {
            var made = 0
            while (made < perPocket) {
                val c = pocket.mouthCenter - pocket.axisIntoPocket * random.nextDouble(0.03, 0.7) +
                    Vec2(random.nextDouble(-0.3, 0.3), random.nextDouble(-0.3, 0.3))
                if (!table.isWithinPlayableBounds(c, r)) continue
                out += Query(c, pocket, random.nextInt(PocketEntry.ARRIVAL_SPEED_KNOTS_MPS.size))
                made++
            }
        }
        return out
    }

    private fun fresh(table: TableSpec, q: Query): EntryWindow =
        PocketEntry.window(table, q.center, q.pocket, table.ballRadiusMeters, PocketEntry.ARRIVAL_SPEED_KNOTS_MPS[q.knot])

    @Test
    fun aKeptWindowIsBitForBitTheWindowWorkedOutAfresh() {
        SharedEntryWindows.clear()
        val r = table.ballRadiusMeters
        val all = queries(table, perPocket = 6, seed = 11)
        // The first cache works every window out and leaves it in the store; the second finds each one there.
        val first = PocketEntry.Cache.shared(table)
        for (q in all) first.at(q.center, q.pocket, r, q.knot)
        val store = SharedEntryWindows.forTable(table)
        assertEquals(all.toSet().size, store.windows.size, "Every window worked out is kept")
        val second = PocketEntry.Cache.shared(table.copy())
        var open = 0
        var arcs = 0
        for (q in all) {
            val kept = second.at(q.center, q.pocket, r, q.knot)
            val expected = fresh(table, q)
            assertEquals(expected.base.x.toRawBits(), kept.base.x.toRawBits(), "base x of $q")
            assertEquals(expected.base.y.toRawBits(), kept.base.y.toRawBits(), "base y of $q")
            assertEquals(expected.arcs.size, kept.arcs.size, "arcs of $q")
            for ((e, k) in expected.arcs.zip(kept.arcs)) {
                assertEquals(e.lo.toRawBits(), k.lo.toRawBits(), "arc start of $q")
                assertEquals(e.hi.toRawBits(), k.hi.toRawBits(), "arc end of $q")
            }
            if (kept.isOpen) open++
            arcs += kept.arcs.size
        }
        assertTrue(open > all.size / 2 && arcs >= open, "The sample holds open windows ($open of ${all.size})")
    }

    @Test
    fun aKeptOpennessIsTheOpennessWorkedOutAfresh() {
        SharedEntryWindows.clear()
        val r = table.ballRadiusMeters
        val all = queries(table, perPocket = 8, seed = 23)
        val first = PocketEntry.Cache.shared(table)
        for (q in all) first.isOpenAt(q.center, q.pocket, r, q.knot)
        val second = PocketEntry.Cache.shared(table)
        var open = 0
        for (q in all) {
            val expected = PocketEntry.isOpen(table, q.center, q.pocket, r, PocketEntry.ARRIVAL_SPEED_KNOTS_MPS[q.knot])
            assertEquals(expected, second.isOpenAt(q.center, q.pocket, r, q.knot), "openness of $q")
            if (expected) open++
        }
        assertTrue(open in 1 until all.size, "The sample holds open and closed windows ($open of ${all.size})")
    }

    @Test
    fun aSharedCacheAnswersAsAnIsolatedOne() {
        SharedEntryWindows.clear()
        val r = table.ballRadiusMeters
        val all = queries(table, perPocket = 5, seed = 37)
        val isolated = PocketEntry.Cache(table)
        PocketEntry.Cache.shared(table).let { warm -> for (q in all.take(all.size / 2)) warm.at(q.center, q.pocket, r, q.knot) }
        val shared = PocketEntry.Cache.shared(table)
        for (q in all) {
            val a = isolated.at(q.center, q.pocket, r, q.knot)
            val b = shared.at(q.center, q.pocket, r, q.knot)
            assertEquals(a.base, b.base)
            assertEquals(a.arcs, b.arcs)
            assertEquals(isolated.isOpenAt(q.center, q.pocket, r, q.knot), shared.isOpenAt(q.center, q.pocket, r, q.knot))
        }
        assertEquals(
            all.toSet().size,
            SharedEntryWindows.forTable(table).windows.size,
            "The shared caches leave every window they were asked for in the store; the isolated one leaves none",
        )
    }

    @Test
    fun aPocketThatIsNotTheTablesOwnIsWorkedOutAfresh() {
        SharedEntryWindows.clear()
        val r = table.ballRadiusMeters
        val q = queries(table, perPocket = 1, seed = 5).first()
        PocketEntry.Cache.shared(table).at(q.center, q.pocket, r, q.knot)
        // The same pocket id, moved 2 cm along its axis: not this table's pocket, so the kept window must not answer.
        val moved = q.pocket.copy(
            jawTipA = q.pocket.jawTipA + q.pocket.axisIntoPocket * 0.02,
            jawTipB = q.pocket.jawTipB + q.pocket.axisIntoPocket * 0.02,
        )
        val answer = PocketEntry.Cache.shared(table).at(q.center, moved, r, q.knot)
        val expected = PocketEntry.window(table, q.center, moved, r, PocketEntry.ARRIVAL_SPEED_KNOTS_MPS[q.knot])
        assertEquals(expected.base, answer.base)
        assertEquals(expected.arcs, answer.arcs)
        assertEquals(1, SharedEntryWindows.forTable(table).windows.size, "Only the table's own pocket is kept")
    }

    @Test
    fun equalTablesShareTheirWindowsAndOtherTablesDoNot() {
        SharedEntryWindows.clear()
        val store = SharedEntryWindows.forTable(table)
        assertSame(store, SharedEntryWindows.forTable(table.copy()), "An equal table finds the same windows")
        val otherCloth = table.withClothParams(table.cloth.copy(rollingResistanceMuR = 0.012))
        assertNotSame(store, SharedEntryWindows.forTable(otherCloth), "Another cloth has windows of its own")
        assertNotSame(store, SharedEntryWindows.forTable(TableSpec.sevenFootPool()), "Another table has windows of its own")
    }

    @Test
    fun theStoreKeepsAtMostItsNumberOfTables() {
        SharedEntryWindows.clear()
        val tables = (0..SharedEntryWindows.MAX_TABLES + 1).map { i ->
            table.withClothParams(table.cloth.copy(rollingResistanceMuR = 0.008 + 0.001 * i))
        }
        val stores = tables.map { SharedEntryWindows.forTable(it) }
        assertEquals(SharedEntryWindows.MAX_TABLES, SharedEntryWindows.tableCount)
        // The latest tables are kept; the first ones were dropped and start afresh.
        assertSame(stores.last(), SharedEntryWindows.forTable(tables.last()))
        assertNotSame(stores.first(), SharedEntryWindows.forTable(tables.first()))
        // Using a table keeps it: the table used longest ago is the one dropped.
        SharedEntryWindows.clear()
        val kept = tables.take(SharedEntryWindows.MAX_TABLES).map { SharedEntryWindows.forTable(it) }
        assertSame(kept[0], SharedEntryWindows.forTable(tables[0]))
        SharedEntryWindows.forTable(tables[SharedEntryWindows.MAX_TABLES])
        assertSame(kept[0], SharedEntryWindows.forTable(tables[0]), "The table used just before was kept")
        assertSame(kept[2], SharedEntryWindows.forTable(tables[2]))
        assertNotSame(kept[1], SharedEntryWindows.forTable(tables[1]), "The table used longest ago was dropped")
    }

    @Test
    fun theMapHoldsAtMostItsCapacityAndDropsTheOldestEntryFirst() {
        val single = ConcurrentBoundedMap<Int, String>(capacity = 50, shardCount = 1)
        for (k in 0 until 200) single.putIfAbsent(k, "v$k")
        assertEquals(50, single.size)
        for (k in 0 until 150) assertNull(single[k], "entry $k was dropped")
        for (k in 150 until 200) assertEquals("v$k", single[k])

        val sharded = ConcurrentBoundedMap<Int, Int>(capacity = 100, shardCount = 8)
        for (k in 0 until 10_000) sharded.putIfAbsent(k, k * 3)
        assertEquals(13, sharded.shardCapacity)
        assertEquals(13 * 8, sharded.size, "Every shard is full and none holds more than its share")
        for (k in 0 until 10_000) sharded[k]?.let { assertEquals(k * 3, it) }
        assertEquals(9_999 * 3, sharded[9_999], "The entry added last is there")
    }

    @Test
    fun theFirstValueStoredUnderAKeyStays() {
        val map = ConcurrentBoundedMap<String, Int>(capacity = 10)
        assertEquals(1, map.putIfAbsent("a", 1))
        assertEquals(1, map.putIfAbsent("a", 2))
        assertEquals(1, map["a"])
        map.clear()
        assertNull(map["a"])
        assertEquals(0, map.size)
    }
}
