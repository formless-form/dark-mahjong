package com.vortessence.mahjong.ui.components

import com.vortessence.mahjong.data.model.BoardTile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * How the deal drops its tiles. The defaults are Gareth's pick (2026-11-26, DealPreview round 3:
 * "sure that looks good"); previews try others. Heights and sizes are in table heights (the
 * board's area), so every layout falls alike whatever its tiles' size; the look was chosen on Mini
 * Turtle, whose tiles are about 0.082 of it tall.
 */
data class DealLook(
    // An empty table first, while the screen comes in
    val delayMs: Float = 250f,
    // Gravity: a fall of [fallRef] table heights takes [fallMs]; any other as the square root
    val fallMs: Float = 430f,
    val fallRef: Float = 0.5f,
    // Each starts above the top of the view, up to this much higher still
    val skyExtra: Float = 0.16f,
    // Each layer's landings are scattered over a window this long, plus a little per sqrt(tile)
    val windowMs: Float = 260f,
    val windowPerTileMs: Float = 70f,
    // The next layer starts landing once this share of the one below's window has passed
    val overlap: Float = 0.55f,
    // Shares of tiles held back or sent early, out of order (never before what they rest on)
    val late: Float = 0.08f,
    val lateMs: Float = 380f,
    val early: Float = 0.06f,
    val earlyMs: Float = 180f,
    // Landings drawn together into no longer than this, so a big board doesn't drag
    val landSpanMs: Float = 1600f,
    // Size gained per table height above its place (nearer the eye): high up, the camera's own
    // perspective would make it smaller, as if sliding down the table rather than falling
    val loom: Float = 1.83f,
    // Its shadow lies on its place all the way down: this strong (0..1) when it starts, faint, broad
    // and soft, darkening and sharpening as it nears
    val shadowFloor: Float = 0.3f,
    // Turned (degrees) and off to the side (tile widths) when it starts, both gone by the landing
    val spin: Float = 4f,
    val drift: Float = 0f,
    // The rattle on landing: a hop (layers), a wobble (degrees) and a shiver (tile widths)
    val rattleMs: Float = 240f,
    val hop: Float = 0.18f,
    val wobble: Float = 2.6f,
    val shiver: Float = 0.012f,
    // A tile lands at least this long after the tiles it rests on
    val restGapMs: Float = 90f,
)

/**
 * One tile's look at a moment of the deal: [rise] above its place (tile heights, up the screen),
 * [shiftX] (tile widths), [rotation] (degrees), [scale].
 */
internal class DealPose {
    var shown = false
    var rise = 0f
    var rotation = 0f
    var shiftX = 0f
    var scale = 1f
    // How near its shadows are to landing with it, 0..1
    var shadow = 0f
    var landed = false
}

/** A clack as a tile lands: when, how loud (0..1 of a tap), how fast (pitch). */
data class DealClack(val atMs: Float, val volume: Float, val rate: Float, val onTiles: Boolean)

/**
 * The deal: every tile falls from above the view onto its place, faster and faster, landing
 * roughly layer by layer, but scattered, overlapping and a few out of order. Nothing lands before
 * the tiles it rests on. Each settles with a small rattle. Times in ms from the deal's start.
 *
 * [sky]: how far above its place (tile heights) a tile must start to be out of view; [tileShare]:
 * a tile's height as a share of the table's.
 */
internal class DealDrop(
    tiles: List<BoardTile>,
    seed: Long,
    val look: DealLook = DealLook(),
    private val tileShare: Float,
    sky: (BoardTile) -> Float,
) {
    private val ids = IntArray(tiles.size) { tiles[it].id }
    private val index = HashMap<Int, Int>(tiles.size * 2).also { m -> ids.forEachIndexed { i, id -> m[id] = i } }
    private val start = FloatArray(tiles.size)
    private val land = FloatArray(tiles.size)
    private val high = FloatArray(tiles.size)
    private val spin = FloatArray(tiles.size)
    private val drift = FloatArray(tiles.size)
    private val wobble = FloatArray(tiles.size)
    private val phase = FloatArray(tiles.size)

    /** When the last tile has come to rest. */
    val totalMs: Float

    /** Landing times, in order. */
    val landings: List<Pair<Float, BoardTile>>

    init {
        val random = Random(seed)
        val standing = tiles.indices.filter { !tiles[it].isRemoved }
        val byLayer = standing.groupBy { tiles[it].z }.toSortedMap()
        var layerStart = 0f
        for ((_, layer) in byLayer) {
            val window = look.windowMs + look.windowPerTileMs * sqrt(layer.size.toFloat())
            for (i in layer) {
                var at = layerStart + window * random.nextFloat()
                val roll = random.nextFloat()
                if (roll < look.late) at += look.lateMs * (0.5f + random.nextFloat())
                else if (roll < look.late + look.early) at -= look.earlyMs * (0.5f + random.nextFloat())
                land[i] = at
                high[i] = sky(tiles[i]) + look.skyExtra / tileShare * random.nextFloat()
                spin[i] = look.spin * (random.nextFloat() * 2f - 1f)
                drift[i] = look.drift * (random.nextFloat() * 2f - 1f)
                wobble[i] = look.wobble * (0.6f + 0.4f * random.nextFloat()) * if (random.nextBoolean()) 1f else -1f
                phase[i] = random.nextFloat() * 2f * PI.toFloat()
            }
            layerStart += window * look.overlap
        }
        val firstLand = standing.minOfOrNull { land[it] } ?: 0f
        val span = (standing.maxOfOrNull { land[it] } ?: 0f) - firstLand
        if (span > look.landSpanMs) for (i in standing) land[i] = firstLand + (land[i] - firstLand) * look.landSpanMs / span
        // Lower layers first, so each tile's supports are settled before it is placed
        for ((z, layer) in byLayer) {
            if (z == 0) continue
            for (i in layer) {
                val t = tiles[i]
                for (j in byLayer[z - 1].orEmpty()) {
                    val u = tiles[j]
                    if (abs(u.x - t.x) < 2f && abs(u.y - t.y) < 2f) land[i] = max(land[i], land[j] + look.restGapMs)
                }
            }
        }
        // Falling from rest under one gravity: further takes longer
        for (i in standing) start[i] = land[i] - look.fallMs * sqrt(high[i] * tileShare / look.fallRef)
        val first = standing.minOfOrNull { start[it] } ?: 0f
        for (i in standing) {
            start[i] -= first
            land[i] -= first
        }
        landings = standing.map { land[it] to tiles[it] }.sortedBy { it.first }
        totalMs = (landings.lastOrNull()?.first ?: 0f) + look.rattleMs
    }

    /** [tiles] with those yet to land by [ms] taken off, for the shadow map and covering. */
    fun landedBy(tiles: List<BoardTile>, ms: Float): List<BoardTile> = tiles.map { tile ->
        val i = index[tile.id]
        if (i != null && !tile.isRemoved && high[i] > 0f && land[i] > ms) tile.copy(isRemoved = true) else tile
    }

    /** [tileId]'s pose at [ms] into [pose]; false if it isn't part of the deal. */
    fun pose(tileId: Int, ms: Float, pose: DealPose): Boolean {
        val i = index[tileId]
        pose.shown = (i == null) || (ms >= start[i])
        pose.landed = (i == null) || (high[i] <= 0f)
        pose.rotation = 0f
        pose.shiftX = 0f
        pose.rise = 0f
        pose.shadow = 1f
        pose.scale = 1f
        if (i == null) return false
        if (!pose.shown || pose.landed) return true
        if (ms < land[i]) {
            // From rest, faster and faster: the distance fallen grows as time squared
            val s = (ms - start[i]) / (land[i] - start[i])
            val left = 1f - s * s
            pose.rise = high[i] * left
            pose.rotation = spin[i] * (1f - s)
            pose.shiftX = drift[i] * (1f - s)
            // Sharper and darker as it nears
            pose.shadow = look.shadowFloor + (1f - look.shadowFloor) * (1f - left) * (1f - left)
        } else {
            val r = (ms - land[i]) / look.rattleMs
            if (r >= 1f) {
                pose.landed = true
            } else {
                // A small hop off the impact, then a wobble and shiver dying away
                if (r < HOP_SHARE) {
                    val q = r / HOP_SHARE
                    pose.rise = look.hop * 4f * q * (1f - q) * BoardTransform.LAYER_SHIFT_FACTOR_Y
                }
                pose.rotation = wobble[i] * exp(-4.5f * r) * sin(2f * PI.toFloat() * 2.5f * r)
                pose.shiftX = look.shiver * exp(-6f * r) * sin(2f * PI.toFloat() * 3.5f * r + phase[i])
            }
        }
        pose.scale = 1f + look.loom * pose.rise * tileShare
        return true
    }

    /**
     * A clack for every tile as it lands. Tiles landing together share the loudness, each the
     * softer the more there are, so a big board pours down like a cascade rather than a machine-gun;
     * pitch and volume vary, a little higher on tiles than on the table.
     */
    fun clacks(seed: Long): List<DealClack> {
        val random = Random(seed xor 0x5DEECE66DL)
        val times = landings.map { it.first }
        var from = 0
        var to = 0
        return landings.map { (at, tile) ->
            // Landings within TOGETHER_MS either side
            while (times[from] < at - TOGETHER_MS) from++
            while (to < times.size && times[to] <= at + TOGETHER_MS) to++
            val together = (to - from).coerceAtLeast(1)
            val onTiles = tile.z > 0
            val volume = (0.32f + 0.16f * random.nextFloat()) / sqrt(together.toFloat())
            val rate = (if (onTiles) 1.04f else 0.94f) + 0.10f * (random.nextFloat() * 2f - 1f)
            DealClack(at, volume.coerceAtLeast(MIN_CLACK), rate, onTiles)
        }
    }

    companion object {
        /** Previews try other looks here. */
        @Volatile
        var preview: DealLook? = null

        private const val HOP_SHARE = 0.38f
        // Clacks this close (ms) count as landing together, and the softest one
        private const val TOGETHER_MS = 60f
        private const val MIN_CLACK = 0.1f

        /** The same for the same deal, run to run (enums' hash codes aren't). */
        fun seedOf(tiles: List<BoardTile>): Long = tiles.fold(17L) { h, t ->
            h * 31 + t.id * 7 + t.tile.suit.ordinal * 13 + t.tile.value
        }
    }
}
