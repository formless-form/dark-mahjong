package com.vortessence.mahjong.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Polished jade worked out point by point ([TileKit.jadeStone]), matched to Gareth's photo of a
 * polished jade egg (2026-11-13; "get the jade just right", 2026-11-26). The photo only set the
 * target: none of it is used or shipped, only measurements of it (its colours by brightness, and
 * how much it varies at each scale, from a grain a pixel across to patches a quarter of a face).
 *
 * The stone: cloudy patches of deep and lighter green, a mosaic of small crystals in three sizes
 * through them, softened as polish and depth blur them, a fine sugary grain over it all, faint
 * white fibres in the paler stone, the deep patches a richer green and the whole drifting between
 * teal and yellow-green. [STONES] stones (Gareth's number, 2026-11-26), each made once and shown
 * in the four orientations of [TileWear.orientation], as the wear is. With each, a [glow] mask: where the stone
 * is pale enough to glow with light from within, for a lit glaze's translucency
 * ([GlazeLook.glow]).
 */
object JadeStone {
    // Near the photo's own detail (its egg is 475 pixels across), so each crystal, grain and fibre
    // is made at its size and shrinks onto the tile as in a photograph; made smaller, they blurred
    // away and the stone looked bare (Gareth, 2026-11-26)
    const val WIDTH = 384
    const val HEIGHT = 512
    const val STONES = 6
    // The stone's features on a tile against the stretch of photo measured (200 of the egg's 490
    // pixels across): at 0.41 the whole egg would be a tile; zoomed in from that, so a tile is a
    // smaller piece and looks it (Gareth, 2026-11-26)
    const val SCALE = 1.2f
    // Pixels here per pixel of the photo as measured
    private const val PIXEL = WIDTH * SCALE / 200f

    // The photo's colour at each brightness (luminance, then red, green, blue), from twelve
    // equal shares of its pixels
    private val TONES = arrayOf(
        floatArrayOf(0.282f, 0.105f, 0.349f, 0.138f),
        floatArrayOf(0.358f, 0.174f, 0.426f, 0.224f),
        floatArrayOf(0.399f, 0.207f, 0.470f, 0.267f),
        floatArrayOf(0.428f, 0.234f, 0.500f, 0.294f),
        floatArrayOf(0.453f, 0.258f, 0.525f, 0.316f),
        floatArrayOf(0.477f, 0.280f, 0.549f, 0.338f),
        floatArrayOf(0.499f, 0.303f, 0.571f, 0.358f),
        floatArrayOf(0.523f, 0.328f, 0.595f, 0.379f),
        floatArrayOf(0.548f, 0.355f, 0.620f, 0.404f),
        floatArrayOf(0.575f, 0.386f, 0.646f, 0.434f),
        floatArrayOf(0.610f, 0.429f, 0.676f, 0.480f),
        floatArrayOf(0.683f, 0.516f, 0.745f, 0.564f),
    )
    // Its brightness: mean and spread (the photo's mean 0.486, a little darker: Gareth, 2026-11-26)
    private const val MEAN = 0.44f
    private const val SPREAD = 0.109f

    private class Made(val faces: Array<ImageBitmap>, val glows: Array<ImageBitmap>)

    @Volatile
    private var made: Made? = null

    /** Tests only: each look's face from elsewhere (a reference photo, never shipped). */
    @Volatile
    internal var faceOverride: ((Int) -> ImageBitmap)? = null

    /** [look]'s stone, to be shown mirrored as [mirrorX] and [mirrorY] say. */
    fun face(look: Int): ImageBitmap = faceOverride?.invoke(look) ?: of().faces[look % STONES]

    /** [look]'s glow mask (white, as strong as the stone lets light in), mirrored as [face]. */
    fun glow(look: Int): ImageBitmap = of().glows[look % STONES]

    fun mirrorX(look: Int) = faceOverride == null && TileWear.orientation(look) % 2 == 1
    fun mirrorY(look: Int) = faceOverride == null && TileWear.orientation(look) >= 2

    @Synchronized
    private fun of(): Made {
        made?.let { return it }
        val faces = arrayOfNulls<ImageBitmap>(STONES)
        val glows = arrayOfNulls<ImageBitmap>(STONES)
        for (variant in 0 until STONES) {
            val (face, glow) = generate(variant)
            faces[variant] = face
            glows[variant] = glow
        }
        return Made(faces.requireNoNulls(), glows.requireNoNulls()).also { made = it }
    }

    private fun generate(variant: Int): Pair<ImageBitmap, ImageBitmap> {
        val n = WIDTH * HEIGHT
        val seed = variant * 7919 + 4421
        val big = FloatArray(n)
        val crystalsA = FloatArray(n)
        val crystalsB = FloatArray(n)
        val crystalsC = FloatArray(n)
        val grain = FloatArray(n)
        val drift = FloatArray(n)
        for (py in 0 until HEIGHT) for (px in 0 until WIDTH) {
            val i = py * WIDTH + px
            val u = (px + 0.5f) / WIDTH / SCALE
            val v = (py + 0.5f) / WIDTH / SCALE
            // Warped, so patches and crystals wander rather than sit on a grid
            val wu = u + 0.1f * (fbm(u, v, seed + 1, 3, 0.5f, 2f) - 0.5f)
            val wv = v + 0.1f * (fbm(u + 5.2f, v + 1.3f, seed + 2, 3, 0.5f, 2f) - 0.5f)
            big[i] = fbm(wu, wv, seed + 3, 4, 0.55f, 3.2f)
            crystalsA[i] = crystal(wu * 14f, wv * 14f, seed + 4)
            crystalsB[i] = crystal(wu * 30f, wv * 30f, seed + 5)
            crystalsC[i] = crystal(wu * 60f, wv * 60f, seed + 12)
            grain[i] = fbm(u, v, seed + 13, 2, 0.6f, 64f)
            drift[i] = fbm(wu + 9.1f, wv + 4.4f, seed + 6, 3, 0.5f, 2.5f)
        }
        // Crystal faces catching the light: the odd small crystal bright, its edges crisp
        val facets = FloatArray(n) { 0.12f * smooth(0.94f, 0.97f, crystalsB[it]) + 0.15f * smooth(0.95f, 0.98f, crystalsC[it]) }
        listOf(big, crystalsA, crystalsB, crystalsC, grain, drift).forEach(::standardise)
        // Patches with crystals through them, their edges softened a little, then the grain
        val stone = FloatArray(n) { 0.7f * big[it] + 0.45f * crystalsA[it] + 0.35f * crystalsB[it] + 0.25f * crystalsC[it] }
        standardise(stone)
        val soft = blur(stone, 0.5f * PIXEL)
        standardise(soft)
        for (i in 0 until n) soft[i] += 0.28f * grain[i]
        standardise(soft)
        val light = FloatArray(n) { MEAN + SPREAD * soft[it] }
        // Faint white fibres, short strokes in the paler stone
        val fibres = FloatArray(n)
        val random = kotlin.random.Random(seed)
        repeat((0.012f * n / 3.5f / PIXEL).toInt()) {
            val x0 = random.nextFloat() * WIDTH
            val y0 = random.nextFloat() * HEIGHT
            val angle = random.nextFloat() * Math.PI.toFloat()
            val length = (1.5f + random.nextFloat() * 3f) * PIXEL
            val strength = 0.05f + random.nextFloat() * 0.1f
            val steps = (length * 2f).toInt() + 1
            for (k in 0..steps) {
                val t = length * k / steps
                val x = (x0 + kotlin.math.cos(angle) * t).toInt()
                val y = (y0 + kotlin.math.sin(angle) * t).toInt()
                if (x in 0 until WIDTH && y in 0 until HEIGHT && light[y * WIDTH + x] > 0.47f) {
                    fibres[y * WIDTH + x] = maxOf(fibres[y * WIDTH + x], strength)
                }
            }
        }
        val softFibres = blur(fibres, 0.5f * PIXEL)
        val pixels = IntArray(n)
        val glowPixels = IntArray(n)
        val c = FloatArray(3)
        for (i in 0 until n) {
            val l = light[i] + 1.6f * softFibres[i] + facets[i] * smooth(-0.6f, 0.8f, soft[i])
            tone(l, c)
            // Deep patches a richer green
            val grey = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
            val rich = 1f + 0.25f * (-big[i]).coerceIn(0f, 1.5f)
            for (k in 0..2) c[k] = grey + (c[k] - grey) * rich
            // Teal in places, yellow-green in others
            val d = 0.02f * drift[i]
            c[0] -= 0.6f * d
            c[2] += 0.5f * d
            pixels[i] = argb(c[0], c[1], c[2])
            // Pale stone lets light in
            val glow = (0.12f + 0.75f * smooth(0.3f, 1.6f, soft[i]) + 3f * softFibres[i] + 2f * facets[i]).coerceIn(0f, 1f)
            glowPixels[i] = ((glow * 255f).toInt() shl 24) or 0xFFFFFF
        }
        fun image(p: IntArray) = Bitmap.createBitmap(p, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).asImageBitmap()
        return image(pixels) to image(glowPixels)
    }

    // The photo's colour at brightness [l], run on towards whitish green past its brightest
    private fun tone(l: Float, out: FloatArray) {
        val last = TONES.last()
        if (l >= last[0]) {
            val over = l - last[0]
            out[0] = last[1] + 1.2f * over
            out[1] = last[2] + 0.9f * over
            out[2] = last[3] + 1.1f * over
            return
        }
        if (l <= TONES[0][0]) {
            out[0] = TONES[0][1]; out[1] = TONES[0][2]; out[2] = TONES[0][3]
            return
        }
        for (k in 1 until TONES.size) {
            if (l <= TONES[k][0]) {
                val a = TONES[k - 1]
                val b = TONES[k]
                val t = (l - a[0]) / (b[0] - a[0])
                for (j in 0..2) out[j] = a[j + 1] + (b[j + 1] - a[j + 1]) * t
                return
            }
        }
    }

    private fun argb(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or ((r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or ((g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255f).toInt()

    // To mean 0, spread 1
    private fun standardise(a: FloatArray) {
        var sum = 0.0
        for (x in a) sum += x
        val mean = (sum / a.size).toFloat()
        var sq = 0.0
        for (x in a) sq += ((x - mean) * (x - mean)).toDouble()
        val sd = sqrt(sq / a.size).toFloat().coerceAtLeast(1e-6f)
        for (i in a.indices) a[i] = (a[i] - mean) / sd
    }

    // Gaussian, across then down, edges held
    private fun blur(a: FloatArray, sigma: Float): FloatArray {
        val r = maxOf(1, (sigma * 3f + 0.5f).toInt())
        val kernel = FloatArray(2 * r + 1) { exp(-((it - r) * (it - r)) / (2f * sigma * sigma)) }
        val total = kernel.sum()
        for (k in kernel.indices) kernel[k] /= total
        val across = FloatArray(a.size)
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            var s = 0f
            for (k in kernel.indices) s += kernel[k] * a[y * WIDTH + (x + k - r).coerceIn(0, WIDTH - 1)]
            across[y * WIDTH + x] = s
        }
        val out = FloatArray(a.size)
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            var s = 0f
            for (k in kernel.indices) s += kernel[k] * across[(y + k - r).coerceIn(0, HEIGHT - 1) * WIDTH + x]
            out[y * WIDTH + x] = s
        }
        return out
    }

    // A mosaic of crystals: the nearest jittered point's own shade
    private fun crystal(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        var best = 9f
        var shade = 0f
        for (j in -1..1) for (i in -1..1) {
            val cx = ix + i
            val cy = iy + j
            val dx = cx + hash(cx, cy, seed) - x
            val dy = cy + hash(cx, cy, seed + 11) - y
            val d = dx * dx + dy * dy
            if (d < best) {
                best = d
                shade = hash(cx, cy, seed + 23)
            }
        }
        return shade
    }

    private fun fbm(x: Float, y: Float, seed: Int, octaves: Int, persistence: Float, base: Float): Float {
        var sum = 0f
        var amp = 1f
        var f = base
        var norm = 0f
        for (o in 0 until octaves) {
            sum += amp * noise(x * f, y * f, seed + o * 101)
            norm += amp
            amp *= persistence
            f *= 2f
        }
        return sum / norm
    }

    private fun noise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val a = hash(ix, iy, seed)
        val b = hash(ix + 1, iy, seed)
        val c = hash(ix, iy + 1, seed)
        val d = hash(ix + 1, iy + 1, seed)
        val top = a + (b - a) * sx
        return top + ((c + (d - c) * sx) - top) * sy
    }

    // 0 to 1, from the point and seed
    private fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1274126177
        h = (h xor (h ushr 13)) * 1103515245
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777216f
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
