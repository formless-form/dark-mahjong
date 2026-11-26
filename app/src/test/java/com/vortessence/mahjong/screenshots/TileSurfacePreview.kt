package com.vortessence.mahjong.screenshots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.vortessence.mahjong.data.model.GameSettings
import com.vortessence.mahjong.data.model.TableSurface
import com.vortessence.mahjong.data.model.WideBoards
import com.vortessence.mahjong.data.repository.ConstellationRepository
import com.vortessence.mahjong.engine.BoardSolvabilityGenerator
import com.vortessence.mahjong.engine.MahjongGameEngine
import com.vortessence.mahjong.ui.components.GlazeLook
import com.vortessence.mahjong.ui.components.PerfSwitches
import com.vortessence.mahjong.ui.components.TileKit
import com.vortessence.mahjong.ui.components.TileKits
import com.vortessence.mahjong.ui.components.TileRenderer
import com.vortessence.mahjong.ui.components.TileWear
import com.vortessence.mahjong.ui.screens.GameScreen
import com.vortessence.mahjong.ui.theme.MahjongTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/**
 * A lit glaze (TileKit.glaze) against the old glare, faded per tile: the Quad board by the lamp on
 * felt and by the fire on elm, then the fire as it moves (50 ms frames, the game's 20 fps), old
 * and new. build/tile-surface/<set>-<scene>-<old|new>.png and <set>-seq-<old|new>-<frame>.png.
 * Run: ./gradlew testFossDebugUnitTest --tests '*TileSurfacePreview*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w427dp-h952dp-port-360dpi")
class TileSurfacePreview {
    @get:Rule
    val compose = createComposeRule()

    private data class Scene(val surface: TableSurface, val fire: Boolean, val lit: Boolean)

    @After
    fun back() {
        PerfSwitches.off = emptySet()
        TileKits.preview = null
    }

    // Old and new each in a test of their own, so both replay the same fire from the same start;
    // [mode] names the new look ("old" for the glare faded per tile)
    private fun compare(kit: TileKit, name: String, lit: Boolean, mode: String = if (lit) "new" else "old") {
        TileWear.prepareNow()
        TileRenderer.TileAtlas.bakeInline = true
        TileKits.preview = kit
        // Quad, as the perf scene deals it
        val layout = ConstellationRepository.getById("mah_773823936")!!
        val tiles = MahjongGameEngine.recalculateFreedom(BoardSolvabilityGenerator.generateSolvableBoard(layout, Random(7)))
        val state = MahjongGameEngine.startNewGame(layout).copy(tiles = tiles)
        PerfSwitches.off = if (lit) emptySet() else setOf("litglaze")
        var scene by mutableStateOf(Scene(TableSurface.GREEN_MAT, fire = false, lit = lit))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val s = scene
            // Remade whole for each scene, so the atlas is re-baked for the glaze shown
            key(s) {
                MahjongTheme {
                    GameScreen(
                        gameState = state, levelIndex = null,
                        settings = GameSettings(tableSurface = s.surface, fireplaceLit = s.fire, wideBoards = WideBoards.PORTRAIT),
                        winMessage = null,
                        onBack = {}, onTileClick = {}, onHint = {}, onUndo = {}, onRestart = {},
                        onReshuffle = {}, onNextLevel = {}, onMainMenu = {},
                    )
                }
            }
        }
        fun show(next: Scene) {
            Snapshot.withMutableSnapshot { scene = next }
            compose.mainClock.advanceTimeBy(1500)
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("$OUT/$name-felt-lamp-$mode.png")
        show(Scene(TableSurface.ELM_WOOD, fire = true, lit = lit))
        compose.onRoot().captureRoboImage("$OUT/$name-elm-fire-$mode.png")
        for (frame in 0 until FRAMES) {
            compose.mainClock.advanceTimeBy(50)
            compose.onRoot().captureRoboImage("$OUT/$name-seq-$mode-${frame.toString().padStart(2, '0')}.png")
        }
    }

    @Test fun ivoryOld() = compare(TileKits.IVORY, "ivory", lit = false)
    @Test fun ivoryNew() = compare(TileKits.IVORY, "ivory", lit = true)

    // Terrazzo, round 1: the polished face's reflections under the pictures, mica flashing in the
    // firelight; A subtle, B middling (TileKits.CHARCOAL's), C strong. All that moves is the fire's
    private fun terrazzo(look: GlazeLook) = TileKits.CHARCOAL.copy(glaze = look)
    @Test fun terrazzoOld() = compare(TileKits.CHARCOAL, "terrazzo", lit = false)
    @Test fun terrazzoA() = compare(terrazzo(GlazeLook(base = 0.15f, broad = 0.6f, fireSheen = 0.4f, twinkle = 2f, micaSize = 1.8f, underArt = true)), "terrazzo", lit = true, mode = "a")
    @Test fun terrazzoB() = compare(TileKits.CHARCOAL, "terrazzo", lit = true, mode = "b")
    @Test fun terrazzoC() = compare(terrazzo(GlazeLook(base = 0.35f, broad = 1f, fireSheen = 0.9f, twinkle = 4f, micaSize = 3f, underArt = true)), "terrazzo", lit = true, mode = "c")

    private companion object {
        const val OUT = "build/tile-surface"
        // 1.2 s of fire
        const val FRAMES = 24
    }
}
