package com.vortessence.mahjong.screenshots

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.captureRoboImage
import com.vortessence.mahjong.data.model.GameSettings
import com.vortessence.mahjong.data.model.TableSurface
import com.vortessence.mahjong.data.model.Tile
import com.vortessence.mahjong.data.model.TileSuit
import com.vortessence.mahjong.data.model.WideBoards
import com.vortessence.mahjong.data.repository.ConstellationRepository
import com.vortessence.mahjong.engine.BoardSolvabilityGenerator
import com.vortessence.mahjong.engine.MahjongGameEngine
import com.vortessence.mahjong.ui.components.GlazeLook
import com.vortessence.mahjong.ui.components.LampColour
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
import java.io.File
import java.io.FileOutputStream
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

    // Jade: the mottled set as it shipped up to 1.4.21, and TileKits.JADE (the stone worked out
    // from Gareth's photo, 2026-11-26); next, B and C add a lit glaze and the glow within
    private val jadeMottled = TileKits.JADE.copy(jadeStone = false, wear = 0.4f, shine = 1f, art = Color(0xFFF4ECD6))
    private val jadeB = TileKits.JADE.copy(
        glaze = GlazeLook(base = 0.2f, broad = 0.8f, fireSheen = 0.5f, underArt = true, glow = 0.6f, glowTint = Color(0xFF8CF0A6)),
    )
    private val jadeC = jadeB.copy(neutralLight = 0.3f, glaze = jadeB.glaze!!.copy(glow = 0.9f))
    @Test fun jadeOld() = compare(jadeMottled, "jade", lit = false)
    @Test fun jadeA() = compare(TileKits.JADE, "jade", lit = true, mode = "a")
    @Test fun jadeB() = compare(jadeB, "jade", lit = true, mode = "b")
    @Test fun jadeC() = compare(jadeC, "jade", lit = true, mode = "c")

    // Eight large faces each, current and refined, to set beside the photo
    @Test fun jadeFaces() {
        TileWear.prepareNow()
        val faces = listOf(
            Tile(TileSuit.BAMBOO, 6), Tile(TileSuit.CIRCLE, 9), Tile(TileSuit.CHARACTER, 5), Tile(TileSuit.WIND, 1),
            Tile(TileSuit.DRAGON, 1), Tile(TileSuit.SEASON, 1), Tile(TileSuit.CIRCLE, 1), Tile(TileSuit.BAMBOO, 9),
        )
        // The target: a stretch of Gareth's reference photo on the faces (build/jade-ref/patch.png,
        // local only, never committed), each look flipped its own way
        val patch = File("build/jade-ref/patch.png").takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
        val kits = listOf("old" to jadeMottled, "a" to TileKits.JADE) + (if (patch != null) listOf("photo" to TileKits.JADE) else emptyList())
        for ((name, kit) in kits) {
            com.vortessence.mahjong.ui.components.JadeStone.faceOverride = if (name == "photo") { look ->
                val m = android.graphics.Matrix().apply { setScale(if (look % 2 == 1) -1f else 1f, if (look % 4 >= 2) -1f else 1f) }
                Bitmap.createBitmap(patch!!, 0, 0, patch.width, patch.height, m, true).asImageBitmap()
            } else null
            val tileW = 220f
            val tileH = tileW * 1.33f
            val gap = tileW * 0.15f
            val across = 4
            val w = (across * (tileW + gap) + gap).toInt()
            val h = ((faces.size / across) * (tileH + gap) + gap).toInt()
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val lamp = LampColour.tiles().let { Color(it[0], it[1], it[2]) }
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
                drawRect(Color(0xFF3A2416))
                faces.forEachIndexed { i, tile ->
                    TileRenderer.drawSample(this, tile, gap + (i % across) * (tileW + gap), gap + (i / across) * (tileH + gap), tileW, tileH, kit, look = i)
                }
                drawRect(lamp, blendMode = BlendMode.Modulate)
            }
            File(OUT).mkdirs()
            FileOutputStream("$OUT/jade-faces-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        com.vortessence.mahjong.ui.components.JadeStone.faceOverride = null
    }

    private companion object {
        const val OUT = "build/tile-surface"
        // 1.2 s of fire
        const val FRAMES = 24
    }
}
