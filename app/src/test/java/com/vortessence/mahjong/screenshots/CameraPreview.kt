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
import com.vortessence.mahjong.ui.components.PerfSwitches
import com.vortessence.mahjong.ui.components.TableCamera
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
 * The camera's perspective (Gareth, 2026-11-26: the table's texture should be larger near the
 * player and finer far off, the planks converging): the Quad board on elm by the lamp, at the
 * tilt and distance as they were and three stronger ones; Gareth chose A (20 degrees, 1.5).
 * build/camera/<name>.png.
 * Run: ./gradlew testFossDebugUnitTest --tests '*CameraPreview*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w427dp-h952dp-port-360dpi")
class CameraPreview {
    @get:Rule
    val compose = createComposeRule()

    private data class View(val tilt: Float, val distance: Float, val name: String)

    private val tilt = TableCamera.TILT_DEGREES
    private val distance = TableCamera.DISTANCE

    @After
    fun back() {
        TableCamera.TILT_DEGREES = tilt
        TableCamera.DISTANCE = distance
    }

    @Test
    fun views() {
        PerfSwitches.off = emptySet()
        TileWear.prepareNow()
        TileRenderer.TileAtlas.bakeInline = true
        val layout = ConstellationRepository.getById("mah_773823936")!!
        val tiles = MahjongGameEngine.recalculateFreedom(BoardSolvabilityGenerator.generateSolvableBoard(layout, Random(7)))
        val state = MahjongGameEngine.startNewGame(layout).copy(tiles = tiles)
        val views = listOf(
            View(20f, 2.2f, "was-20deg-2.2"),
            View(20f, 1.5f, "a-20deg-1.5"),
            View(25f, 1.3f, "b-25deg-1.3"),
            View(30f, 1.15f, "c-30deg-1.15"),
        )
        var view by mutableStateOf(views.first())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val v = view
            key(v) {
                MahjongTheme {
                    GameScreen(
                        gameState = state, levelIndex = null,
                        settings = GameSettings(tableSurface = TableSurface.ELM_WOOD, fireplaceLit = false, wideBoards = WideBoards.PORTRAIT),
                        winMessage = null,
                        onBack = {}, onTileClick = {}, onHint = {}, onUndo = {}, onRestart = {},
                        onReshuffle = {}, onNextLevel = {}, onMainMenu = {},
                    )
                }
            }
        }
        for (v in views) {
            TableCamera.TILT_DEGREES = v.tilt
            TableCamera.DISTANCE = v.distance
            Snapshot.withMutableSnapshot { view = v }
            compose.mainClock.advanceTimeBy(1500)
            compose.onRoot().captureRoboImage("build/camera/${v.name}.png")
        }
    }
}
