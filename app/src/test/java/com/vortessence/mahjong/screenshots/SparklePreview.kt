package com.vortessence.mahjong.screenshots

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.vortessence.mahjong.data.model.Tile
import com.vortessence.mahjong.data.model.TileSuit
import com.vortessence.mahjong.ui.components.PerfSwitches
import com.vortessence.mahjong.ui.components.fireworksSnapshot
import com.vortessence.mahjong.ui.components.matchBurstSnapshot
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * More sparkle (Gareth, 2026-11-26): a match's burst and the win's fireworks, as they were
 * (perfOff=sparkle) and with the show's glitter on a match's burst, and on more shells. Frames:
 * build/sparkle/<what>-<old|new>-<frame>.png. Run: ./gradlew testFossDebugUnitTest --tests '*SparklePreview*'
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SparklePreview {
    @After
    fun back() {
        PerfSwitches.off = emptySet()
    }

    private fun frame(w: Int, h: Int, file: String, draw: (androidx.compose.ui.graphics.drawscope.DrawScope) -> Unit) {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
            drawRect(Color(0xFF1C130C))
            draw(this)
        }
        File(file).parentFile!!.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun each(block: (String) -> Unit) {
        for (mode in listOf("old", "new")) {
            PerfSwitches.off = if (mode == "old") setOf("sparkle") else emptySet()
            block(mode)
        }
    }

    // A bamboo pair's burst on a phone-tall screen (a 400 px patch of it), 0.9 s at 30 fps
    @Test
    fun matchBurst() = each { mode ->
        for (i in 0 until 27) {
            val draw = matchBurstSnapshot(seed = 11L, seconds = i / 30f, x = 200f, y = 200f, reach = 130f, canvasHeight = 2142f, tile = Tile(TileSuit.BAMBOO, 3))
            frame(400, 400, "$OUT/match-$mode-${i.toString().padStart(2, '0')}.png", draw)
        }
    }

    // The win's show, 4 s at 15 fps, at half a phone's size
    @Test
    fun winShow() = each { mode ->
        for (i in 0 until 60) {
            val draw = fireworksSnapshot(seed = 7L, seconds = 0.2f + i / 15f)
            frame(480, 1071, "$OUT/win-$mode-${i.toString().padStart(2, '0')}.png", draw)
        }
    }

    private companion object {
        const val OUT = "build/sparkle"
    }
}
