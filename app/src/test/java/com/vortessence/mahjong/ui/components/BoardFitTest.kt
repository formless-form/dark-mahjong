package com.vortessence.mahjong.ui.components

import com.vortessence.mahjong.data.model.BoardTile
import com.vortessence.mahjong.data.model.Tile
import com.vortessence.mahjong.data.model.TileSuit
import com.vortessence.mahjong.data.repository.ConstellationRepository
import com.vortessence.mahjong.engine.MahjongGameEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every layout, fitted and projected through the tilted camera, keeps every tile corner on screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BoardFitTest {
    // Pixel 9 Pro's board area, plus a squatter and a taller screen
    private val canvases = listOf(1280f to 2240f, 1080f to 1500f, 1080f to 2400f)
    private val padding = 48f

    // On a Pixel 9 Pro's board area, tiles are at least 30 dp upright (no constant zooming), and
    // 26.5 dp on its side (Mah's boards since 1.4.16, as tools/import-mah-layouts.py kept, at 27.5
    // until the camera came closer, 2026-11-26: Goldfish fell to 26.8, which Gareth accepted)
    @Test
    fun everyLevelHasPhoneSizedTiles() {
        for (level in ConstellationRepository.levelConstellations) {
            val tiles = level.positions.map { BoardTile(0, Tile(TileSuit.DRAGON, 1), it) }
            val t = if (level.onSide) computeBoardTransform(tiles, 830f, 410f, 16f) else computeBoardTransform(tiles, 427f, 792f, 16f)
            val least = if (level.onSide) 26.5f else 30f
            assertTrue("${level.name}: tiles are ${t.tileWidth} dp wide", t.tileWidth >= least)
        }
    }

    @Test
    fun everyLayoutFitsOnScreen() {
        val layouts = (ConstellationRepository.constellations + ConstellationRepository.levelConstellations)
            .distinctBy { it.id }
        for ((w, h) in canvases) {
            val camera = TableCamera.planeMatrix(w, h)
            for (layout in layouts) {
                val tiles = MahjongGameEngine.startNewGame(layout).tiles
                val t = computeBoardTransform(tiles, w, h, padding)
                for (tile in tiles) {
                    val x = t.tilePixelX(tile.x, tile.z)
                    val y = t.tilePixelY(tile.y, tile.z)
                    val corners = floatArrayOf(
                        x, y,
                        x + t.tileWidth + t.depthX, y,
                        x + t.tileWidth + t.depthX, y + t.tileHeight + t.depthY,
                        x, y + t.tileHeight + t.depthY,
                    )
                    camera.mapPoints(corners)
                    for (i in 0 until 4) {
                        val cx = corners[i * 2]
                        val cy = corners[i * 2 + 1]
                        assertTrue(
                            "${layout.name} on ${w.toInt()}x${h.toInt()}: tile ${tile.id} reaches ($cx, $cy)",
                            cx in 0f..w && cy in 0f..h,
                        )
                    }
                }
            }
        }
    }
}
