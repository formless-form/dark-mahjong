package com.vortessence.mahjong.ui.components

import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.vortessence.mahjong.data.model.BoardTile
import com.vortessence.mahjong.data.model.TilePosition

/**
 * Whether a layout's tiles come out [WIDE_GAIN] times larger in landscape, fitted to a typical
 * 412 x 915 dp phone less its header and toolbar (upright) or side rail (on its side).
 */
fun isWideBoard(tiles: List<BoardTile>, onSide: Boolean = false): Boolean {
    // Constellation.onSide layouts always are
    if (onSide) return true
    if (tiles.isEmpty()) return false
    val bounds = BoardBounds.of(tiles.map { it.position })
    val upright = shapeUnit(bounds, 412f, 740f)
    val onItsSide = shapeUnit(bounds, 753f, 388f)
    return onItsSide >= upright * WIDE_GAIN
}

// The layout's unit fitted [w] x [h] as the camera stood until 2026-11-26 (its near edge widened
// by [SHAPE_WIDENING] whatever the board's size): which boards play on their side, and their
// shape labels, are the layouts' own and stay as they were when the camera came closer (Gareth)
private fun shapeUnit(bounds: BoardBounds, w: Float, h: Float): Float =
    kotlin.math.min(maxOf(10f, (w - PADDING * 2f) / SHAPE_WIDENING) / bounds.width, maxOf(10f, h - PADDING * 2f) / bounds.height)

// TableCamera.nearEdgeScale() at its old distance, 2.2 screen heights, tilted 20 degrees
private const val SHAPE_WIDENING = 1.08428f

// Only Nine Dragon Pagoda (x1.9) today; Classic Turtle (x1.6) and Mini Turtle (x1.5) play fine upright
const val WIDE_GAIN = 1.75f

private const val PADDING = 16f

/** For a layout's label in Layouts; none when about even. */
enum class LayoutShape(val label: String?) {
    TALL("Tall"),
    EVEN(null),
    WIDE("Wide"),
}

fun layoutShape(positions: List<TilePosition>): LayoutShape {
    val bounds = BoardBounds.of(positions)
    val aspect = bounds.width * SHAPE_WIDENING / bounds.height
    return when {
        aspect >= WIDE_ASPECT -> LayoutShape.WIDE
        aspect <= TALL_ASPECT -> LayoutShape.TALL
        else -> LayoutShape.EVEN
    }
}

// Width/height as drawn, in the clear gaps between wide (3.1 to 1.6), even (1.2 to 0.74) and tall
// (Cactus 0.61, phone levels 0.48 down)
private const val WIDE_ASPECT = 1.4f
private const val TALL_ASPECT = 0.65f

/** Landscape (either way round) while [landscape]; portrait otherwise and on leaving. */
@Composable
fun HoldOrientation(landscape: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity, landscape) {
        activity.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
    }
}
