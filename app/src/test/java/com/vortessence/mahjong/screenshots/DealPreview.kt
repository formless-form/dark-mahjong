package com.vortessence.mahjong.screenshots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.vortessence.mahjong.data.model.GameSettings
import com.vortessence.mahjong.data.model.TableSurface
import com.vortessence.mahjong.data.model.WideBoards
import com.vortessence.mahjong.data.repository.ConstellationRepository
import com.vortessence.mahjong.engine.BoardSolvabilityGenerator
import com.vortessence.mahjong.engine.MahjongGameEngine
import com.vortessence.mahjong.ui.components.DealClack
import com.vortessence.mahjong.ui.components.DealDrop
import com.vortessence.mahjong.ui.components.DealLook
import com.vortessence.mahjong.ui.components.TileKits
import com.vortessence.mahjong.ui.components.TileRenderer
import com.vortessence.mahjong.ui.components.TileWear
import com.vortessence.mahjong.ui.screens.GameScreen
import com.vortessence.mahjong.ui.theme.MahjongTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

/**
 * The deal: a layout's tiles falling onto the board, frame by frame (40 ms, 25 fps, or 16 ms), with
 * the clacks it plays written beside them for the sound mock-up. The mock-ups render only with
 * DEAL_FRAMES set (hundreds of frames); [aDealPlaysThroughAndSettles] always runs.
 * build/deal-drop/<name>-<frame>.png and <name>-clacks.csv (ms from the first frame, volume, rate,
 * on tiles).
 * Run: DEAL_FRAMES=1 ./gradlew testFossDebugUnitTest --tests '*DealPreview*'
 */
@RunWith(RobolectricTestRunner::class)
// 240 dpi: the clips are shown about 520 px wide, and frames render faster
@Config(sdk = [36], qualifiers = "w427dp-h952dp-port-240dpi")
class DealPreview {
    @get:Rule
    val compose = createComposeRule()

    @After
    fun back() {
        DealDrop.preview = null
        TileKits.preview = null
    }

    // [frames] false: only the clacks, as a render with the same deal plays them
    private fun deal(
        name: String, layoutId: String, look: DealLook, surface: TableSurface, fire: Boolean, frameMs: Float = FRAME_MS,
        frames: Boolean = true,
    ) {
        assumeTrue("Set DEAL_FRAMES to render the mock-ups", System.getenv("DEAL_FRAMES") != null)
        TileWear.prepareNow()
        TileRenderer.TileAtlas.bakeInline = true
        DealDrop.preview = look
        val layout = ConstellationRepository.getById(layoutId)!!
        val tiles = MahjongGameEngine.recalculateFreedom(BoardSolvabilityGenerator.generateSolvableBoard(layout, Random(7)))
        val state = MahjongGameEngine.startNewGame(layout).copy(tiles = tiles)
        val clacks = ArrayList<DealClack>()
        var done = false
        compose.mainClock.autoAdvance = false
        val began = compose.mainClock.currentTime
        compose.setContent {
            MahjongTheme {
                GameScreen(
                    gameState = state, levelIndex = 3,
                    settings = GameSettings(tableSurface = surface, fireplaceLit = fire, wideBoards = WideBoards.PORTRAIT),
                    winMessage = null,
                    dealDrop = true,
                    // Timed by the screen's clock, as the frames are
                    onDealClack = { clacks += it.copy(atMs = (compose.mainClock.currentTime - began).toFloat()) },
                    onDealDone = { done = true },
                    onBack = {}, onTileClick = {}, onHint = {}, onUndo = {}, onRestart = {},
                    onReshuffle = {}, onNextLevel = {}, onMainMenu = {},
                )
            }
        }
        // Until every tile is down, and a little after
        var frame = 0
        var after = 0
        while (after * frameMs < TAIL_MS && frame < MAX_FRAMES) {
            if (frames) compose.onRoot().captureRoboImage("$OUT/$name-${frame.toString().padStart(3, '0')}.png")
            compose.mainClock.advanceTimeBy(frameMs.toLong())
            frame++
            if (done) after++
        }
        File(OUT).mkdirs()
        File("$OUT/$name-clacks.csv").writeText(
            clacks.joinToString("\n") { "${it.atMs},${it.volume},${it.rate},${it.onTiles}" } + "\n",
        )
        if (frames) File("$OUT/$name-info.txt").writeText("$frame frames of ${frameMs.toInt()} ms, ${clacks.size} clacks\n")
    }

    // Round 1 (2026-11-26), faded in from a few layers up: "they need to be physically falling from
    // the sky, not just fading in". Round 2: from above the view, under gravity. 4 straight down,
    // half as large again up high; 5 the same from nearer the eye (about twice the size); 6 as 4,
    // tossed, turning and drifting as they come (then in tile heights: loom 0.08, 0.15, and 0.08 with
    // spin 30 and drift 0.6). Gareth: "all three look the same to me. can you draw shadows as they're
    // falling". Round 3:
    // 5 (now DealLook()) with each tile's shadows all the way down, cast from where the lights are
    // ("will the shadows suggest the position of the actual light sources"): the lamp's leaning away
    // from it, the fire's thrown from the hearth once below the flames. 7 felt by the lamp, 8 elm by
    // the fire
    @Test fun mini7() = deal("mini-7", "mini_turtle", DealLook(), TableSurface.GREEN_MAT, fire = false)
    @Test fun mini8() = deal("mini-8", "mini_turtle", DealLook(), TableSurface.ELM_WOOD, fire = true)

    // The look chosen (round 3), on a whole board by the fire at 60 fps: "maybe draw it at a high
    // frames rate (more frames) so it looks smoother?"
    @Test fun turtle60() = deal("turtle-60", "classic_turtle", DealLook(), TableSurface.ELM_WOOD, fire = true, frameMs = 16f)
    // Its clacks again, after a change to them
    @Test fun turtle60Clacks() = deal("turtle-60", "classic_turtle", DealLook(), TableSurface.ELM_WOOD, fire = true, frameMs = 16f, frames = false)

    // In the suite: a deal on the real board draws, clacks in order after the pause and a fall, and
    // ends settled, reporting it
    @Test fun aDealPlaysThroughAndSettles() {
        TileWear.prepareNow()
        TileRenderer.TileAtlas.bakeInline = true
        val layout = ConstellationRepository.getById("mini_turtle")!!
        val tiles = MahjongGameEngine.recalculateFreedom(BoardSolvabilityGenerator.generateSolvableBoard(layout, Random(7)))
        val state = MahjongGameEngine.startNewGame(layout).copy(tiles = tiles)
        val clacks = ArrayList<Long>()
        var doneAt = -1L
        compose.mainClock.autoAdvance = false
        val began = compose.mainClock.currentTime
        compose.setContent {
            MahjongTheme {
                GameScreen(
                    gameState = state, levelIndex = 3,
                    settings = GameSettings(wideBoards = WideBoards.PORTRAIT),
                    winMessage = null, dealDrop = true,
                    onDealClack = { clacks += compose.mainClock.currentTime - began },
                    onDealDone = { doneAt = compose.mainClock.currentTime - began },
                    onBack = {}, onTileClick = {}, onHint = {}, onUndo = {}, onRestart = {},
                    onReshuffle = {}, onNextLevel = {}, onMainMenu = {},
                )
            }
        }
        repeat(25) { compose.mainClock.advanceTimeBy(FRAME_MS.toLong()) }
        compose.onRoot().captureRoboImage("$OUT/mid-deal.png")
        repeat(75) { compose.mainClock.advanceTimeBy(FRAME_MS.toLong()) }
        assertTrue(clacks.isNotEmpty() && clacks == clacks.sorted())
        assertTrue("first clack at ${clacks.first()} ms", clacks.first() >= DealLook().delayMs + 250)
        assertTrue("settled at $doneAt ms", doneAt in 1000L..3000L)
    }

    private companion object {
        const val OUT = "build/deal-drop"
        const val FRAME_MS = 40f
        const val TAIL_MS = 300f
        const val MAX_FRAMES = 400
    }
}
