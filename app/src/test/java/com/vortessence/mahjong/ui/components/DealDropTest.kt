package com.vortessence.mahjong.ui.components

import com.vortessence.mahjong.data.model.BoardTile
import com.vortessence.mahjong.data.repository.ConstellationRepository
import com.vortessence.mahjong.engine.BoardSolvabilityGenerator
import com.vortessence.mahjong.engine.MahjongGameEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** The deal's drop: its order, length, clacks and poses, on every layout. */
class DealDropTest {
    private fun tiles(layoutId: String): List<BoardTile> {
        val layout = ConstellationRepository.getById(layoutId)!!
        return MahjongGameEngine.recalculateFreedom(BoardSolvabilityGenerator.generateSolvableBoard(layout, Random(7)))
    }

    // As the board has it: further down the board, further to fall
    private fun drop(tiles: List<BoardTile>) =
        DealDrop(tiles, DealDrop.seedOf(tiles), DealLook(), tileShare = 0.06f) { tile -> 4f + tile.y * 0.66f }

    private val layouts get() = ConstellationRepository.constellations.map { it.id }

    @Test
    fun nothingLandsBeforeWhatItRestsOn() {
        for (id in layouts) {
            val tiles = tiles(id)
            val landed = drop(tiles).landings.associate { (at, tile) -> tile.id to at }
            for (t in tiles) for (u in tiles) {
                if (u.z == t.z - 1 && abs(u.x - t.x) < 2f && abs(u.y - t.y) < 2f) {
                    assertTrue("$id: tile ${t.id} lands before ${u.id} beneath it", landed[t.id]!! >= landed[u.id]!! + DealLook().restGapMs - 0.01f)
                }
            }
        }
    }

    @Test
    fun roughlyLayerByLayerButNotASweep() {
        var overlapping = 0
        for (id in layouts) {
            val landings = drop(tiles(id)).landings
            val byLayer = landings.groupBy { it.second.z }.toSortedMap()
            val means = byLayer.values.map { layer -> layer.map { it.first }.average() }
            assertEquals("$id: layers land in order on the whole", means.sorted(), means)
            // Some of an upper layer lands before the last of the one below
            for ((z, layer) in byLayer) {
                val below = byLayer[z - 1] ?: continue
                if (layer.minOf { it.first } < below.maxOf { it.first }) overlapping++
            }
        }
        assertTrue("layers should overlap, not land one after another", overlapping > layouts.size / 2)
    }

    @Test
    fun aBoardDropsInAboutTwoSeconds() {
        for (id in layouts) {
            val total = drop(tiles(id)).totalMs + DealLook().delayMs
            assertTrue("$id: $total ms", total in 1000f..3000f)
        }
    }

    @Test
    fun aClackForEveryTileSofterWhenManyLandTogether() {
        for (id in listOf("mini_turtle", "classic_turtle")) {
            val tiles = tiles(id)
            val drop = drop(tiles)
            val clacks = drop.clacks(DealDrop.seedOf(tiles))
            assertEquals(drop.landings.map { it.first }, clacks.map { it.atMs })
            for (c in clacks) assertTrue(c.volume in 0.1f..0.48f && c.rate in 0.8f..1.2f)
            // Many together are no louder than a couple alone: the energy within any 120 ms is bounded
            for (c in clacks) {
                val energy = clacks.filter { abs(it.atMs - c.atMs) <= 60f }.sumOf { it.volume.toDouble() * it.volume }
                assertTrue("$id: $energy at ${c.atMs}", energy <= 2 * 0.48 * 0.48)
            }
        }
        val few = drop(tiles("mini_turtle")).clacks(1L).size
        assertEquals(tiles("mini_turtle").size, few)
    }

    @Test
    fun eachTileFallsFasterAndFasterThenRests() {
        val tiles = tiles("mini_turtle")
        val drop = drop(tiles)
        val pose = DealPose()
        for ((land, tile) in drop.landings) {
            assertTrue(drop.pose(tile.id, 0f, pose))
            var last = Float.MAX_VALUE
            var lastStep = 0f
            var ms = 0f
            while (ms < land) {
                drop.pose(tile.id, ms, pose)
                if (pose.shown) {
                    assertFalse(pose.landed)
                    assertTrue(pose.rise <= last && pose.scale >= 1f && pose.shadow in 0f..1f)
                    // Gravity: each step covers more than the last
                    if (last != Float.MAX_VALUE) {
                        assertTrue(last - pose.rise >= lastStep - 1e-3f)
                        lastStep = last - pose.rise
                    }
                    last = pose.rise
                }
                ms += 16f
            }
            drop.pose(tile.id, land + DealLook().rattleMs + 1f, pose)
            assertTrue(pose.shown && pose.landed && pose.rise == 0f && pose.scale == 1f)
        }
    }

    @Test
    fun theSameDealDropsTheSameWay() {
        val a = tiles("classic_turtle")
        val b = tiles("classic_turtle")
        assertEquals(DealDrop.seedOf(a), DealDrop.seedOf(b))
        assertEquals(drop(a).landings.map { it.first }, drop(b).landings.map { it.first })
    }

    @Test
    fun whatHasLandedIsAllThatStands() {
        val tiles = tiles("mini_turtle")
        val drop = drop(tiles)
        assertTrue(drop.landedBy(tiles, -1f).all { it.isRemoved })
        assertTrue(drop.landedBy(tiles, drop.totalMs).none { it.isRemoved })
        val (at, first) = drop.landings.first()
        assertEquals(listOf(first.id), drop.landedBy(tiles, at).filter { !it.isRemoved }.map { it.id })
    }
}
