package org.phioster.rootd.core

import kotlin.math.abs
import kotlin.math.roundToInt

private const val CLEAR_MIN = 0.08      // a: share of pixels with alpha < 128 that makes a "glyph on a transparent layer"
private const val CLEAR_MAX = 0.92
private const val NEAR_BG = 40          // a: RGB distance under which a pixel counts as the background repainted
private const val RING = 0.08           // b: the border ring is the outer 8 % of the image
private const val MIN_CONTRAST = 16     // b: the stretch never amplifies differences smaller than this to full alpha
private const val MIN_VISIBLE = 0.03    // fewer pixels above alpha 128 than this: nothing to show
private const val MAX_FULL = 0.85       // c: more pixels above alpha 200 than this: a filled square
private const val PLACEHOLDER_ALPHA = 153 // 60 %
private const val PLACEHOLDER_INSET = 0.08
private const val PLACEHOLDER_RADIUS = 0.2

/**
 * An alpha mask (one byte per pixel, row by row) for an icon that has no monochrome layer, to be tinted
 * like a real one. [pixels] are unpremultiplied ARGB, [background] the average colour of the icon's
 * background layer (null: none).
 *
 * a. Glyph on a transparent layer (8–92 % of the pixels have alpha < 128, or more but some visible: a
 *    sparse glyph): the mask is the alpha, minus pixels that repaint the background colour.
 * b. Otherwise: luminance difference to the median luminance of the border ring, stretched so the
 *    95th percentile is full alpha, times the pixel alpha. Too little shows: a rounded-square placeholder.
 * c. Never a filled square: a glyph mask that would be one is redone as in b; a b mask that would be one
 *    is inverted against the border estimate. Never empty: a glyph mask is kept while any pixel shows,
 *    a b mask needs 3 % of the pixels, else the placeholder.
 */
fun iconMask(pixels: IntArray, width: Int, height: Int, background: Int? = null): ByteArray {
    require(width > 0 && height > 0 && pixels.size == width * height) { "pixels do not match $width×$height" }
    val clearCount = pixels.count { alphaOf(it) < 128 }
    val clear = clearCount.toDouble() / pixels.size
    val glyphLayer = clear in CLEAR_MIN..CLEAR_MAX || (clear > CLEAR_MAX && clearCount < pixels.size)
    val glyph = if (glyphLayer) glyphMask(pixels, background) else null
    if (glyph != null && glyph.share(200) <= MAX_FULL && glyph.share(128) > 0.0) return glyph
    var mask = contrastMask(pixels, width, height, background)
    if (mask.share(200) > MAX_FULL) mask = invert(mask, pixels)
    if (mask.share(128) < MIN_VISIBLE) mask = placeholder(width, height)
    return mask
}

/** The average colour of the visible pixels (weighted by alpha), opaque; null when nothing is visible. */
fun averageColor(pixels: IntArray): Int? {
    var weight = 0L
    var r = 0L
    var g = 0L
    var b = 0L
    for (p in pixels) {
        val a = alphaOf(p)
        weight += a
        r += ((p shr 16) and 0xFF).toLong() * a
        g += ((p shr 8) and 0xFF).toLong() * a
        b += (p and 0xFF).toLong() * a
    }
    if (weight == 0L) return null
    fun avg(sum: Long) = ((sum + weight / 2) / weight).toInt()
    return (0xFF shl 24) or (avg(r) shl 16) or (avg(g) shl 8) or avg(b)
}

private fun alphaOf(p: Int) = p ushr 24

/** Rec. 601 luminance, 0..255. */
private fun lumOf(p: Int) = (299 * ((p shr 16) and 0xFF) + 587 * ((p shr 8) and 0xFF) + 114 * (p and 0xFF)) / 1000

private fun ByteArray.share(above: Int) = count { (it.toInt() and 0xFF) > above }.toDouble() / size

private fun near(p: Int, q: Int): Boolean {
    val dr = ((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)
    val dg = ((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)
    val db = (p and 0xFF) - (q and 0xFF)
    return dr * dr + dg * dg + db * db <= NEAR_BG * NEAR_BG
}

/** a: the alpha, minus pixels close to [background]; if that drops everything, the plain alpha. */
private fun glyphMask(pixels: IntArray, background: Int?): ByteArray {
    val alpha = ByteArray(pixels.size) { alphaOf(pixels[it]).toByte() }
    if (background == null) return alpha
    val dropped = ByteArray(pixels.size) { if (near(pixels[it], background)) 0 else alpha[it] }
    return if (dropped.share(128) > 0.0) dropped else alpha
}

/** b: luminance difference to the border ring's median, stretched, times alpha. */
private fun contrastMask(pixels: IntArray, width: Int, height: Int, background: Int?): ByteArray {
    // Translucent pixels are seen over the background (or black without one), as on screen.
    val bgLum = background?.let { lumOf(it) } ?: 0
    val lum = IntArray(pixels.size) { i ->
        val a = alphaOf(pixels[i])
        (lumOf(pixels[i]) * a + bgLum * (255 - a)) / 255
    }
    val ring = (minOf(width, height) * RING).roundToInt().coerceAtLeast(1)
    val ringHist = IntArray(256)
    var ringCount = 0
    for (y in 0 until height) for (x in 0 until width) {
        if (x < ring || y < ring || x >= width - ring || y >= height - ring) {
            ringHist[lum[y * width + x]]++
            ringCount++
        }
    }
    val border = percentile(ringHist, ringCount, 0.5)
    val diff = IntArray(lum.size) { abs(lum[it] - border) }
    val diffHist = IntArray(256).also { h -> diff.forEach { h[it]++ } }
    val scale = percentile(diffHist, diff.size, 0.95).coerceAtLeast(MIN_CONTRAST)
    return ByteArray(pixels.size) { i ->
        val stretched = minOf(255, diff[i] * 255 / scale)
        (stretched * alphaOf(pixels[i]) / 255).toByte()
    }
}

/** The smallest value whose cumulative count reaches [q] of [count]. */
private fun percentile(hist: IntArray, count: Int, q: Double): Int {
    var seen = 0
    for (v in hist.indices) {
        seen += hist[v]
        if (seen >= count * q) return v
    }
    return hist.lastIndex
}

/** c: 255 minus the mask, still times the pixel alpha. */
private fun invert(mask: ByteArray, pixels: IntArray) =
    ByteArray(mask.size) { i -> ((255 - (mask[i].toInt() and 0xFF)) * alphaOf(pixels[i]) / 255).toByte() }

/** A filled rounded square at 60 % alpha, inset a little: an app without anything to show still has a tile. */
private fun placeholder(width: Int, height: Int): ByteArray {
    val side = minOf(width, height)
    val inset = side * PLACEHOLDER_INSET
    val radius = side * PLACEHOLDER_RADIUS
    val left = inset
    val top = inset
    val right = width - inset
    val bottom = height - inset
    return ByteArray(width * height) { i ->
        val px = i % width + 0.5
        val py = i / width + 0.5
        // Distance outside the rectangle shrunk by the radius; inside when it is within the radius.
        val dx = maxOf(left + radius - px, 0.0, px - (right - radius))
        val dy = maxOf(top + radius - py, 0.0, py - (bottom - radius))
        if (px in left..right && py in top..bottom && dx * dx + dy * dy <= radius * radius) PLACEHOLDER_ALPHA.toByte() else 0
    }
}
