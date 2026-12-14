package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

private const val S = 32

private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

/** An S×S image: [inside] for pixels within [radius] of the centre, [outside] elsewhere. */
private fun disk(inside: Int, outside: Int, radius: Double = 8.0) = IntArray(S * S) { i ->
    val dx = i % S + 0.5 - S / 2.0
    val dy = i / S + 0.5 - S / 2.0
    if (dx * dx + dy * dy <= radius * radius) inside else outside
}

private fun ByteArray.at(x: Int, y: Int) = this[y * S + x].toInt() and 0xFF
private fun ByteArray.share(above: Int) = count { (it.toInt() and 0xFF) > above }.toDouble() / size

class IconMaskTest {
    private val black = argb(255, 0, 0, 0)
    private val white = argb(255, 255, 255, 255)
    private val navy = argb(255, 20, 30, 60)
    private val cream = argb(255, 240, 235, 220)

    private fun assertUsable(mask: ByteArray) {
        assertEquals(S * S, mask.size)
        assertTrue("empty", mask.share(128) >= 0.03)
        assertTrue("filled square", mask.share(200) <= 0.85)
    }

    @Test fun glyphOnTransparentLayerUsesItsAlpha() {
        val clear = argb(0, 0, 0, 0)
        val mask = iconMask(disk(argb(255, 250, 80, 10), clear), S, S, background = navy)
        assertEquals(255, mask.at(S / 2, S / 2))
        assertEquals(0, mask.at(0, 0))
        assertUsable(mask)
    }

    @Test fun sparseGlyphOnTransparentLayerKeepsItsAlpha() {
        // A tiny glyph: about 2 % visible, 98 % clear. Its alpha is the mask, not the placeholder.
        val clear = argb(0, 0, 0, 0)
        val mask = iconMask(disk(argb(255, 250, 80, 10), clear, radius = 2.5), S, S, background = navy)
        assertEquals(255, mask.at(S / 2, S / 2))
        assertEquals(0, mask.at(8, 8)) // the placeholder would fill this at 60 %
        assertEquals(0, mask.at(0, 0))
    }

    @Test fun glyphLayerDropsPixelsThatRepaintTheBackground() {
        // A glyph (orange disk) inside a ring painted in the background colour, the rest transparent.
        val clear = argb(0, 0, 0, 0)
        val pixels = disk(navy, clear, radius = 12.0)
        val glyph = disk(argb(255, 250, 80, 10), 0, radius = 6.0)
        for (i in pixels.indices) if (glyph[i] != 0) pixels[i] = glyph[i]
        val mask = iconMask(pixels, S, S, background = argb(255, 22, 28, 62))
        assertEquals(255, mask.at(S / 2, S / 2))
        assertEquals(0, mask.at(S / 2 + 9, S / 2)) // the navy ring
        assertUsable(mask)
    }

    @Test fun lightGlyphOnDarkOpaqueIcon() {
        val mask = iconMask(disk(white, navy), S, S)
        assertEquals(255, mask.at(S / 2, S / 2))
        assertEquals(0, mask.at(1, 1))
        assertUsable(mask)
    }

    @Test fun darkGlyphOnLightOpaqueIcon() {
        val mask = iconMask(disk(black, cream), S, S)
        assertEquals(255, mask.at(S / 2, S / 2))
        assertEquals(0, mask.at(S - 2, S - 2))
        assertUsable(mask)
    }

    @Test fun flatImageBecomesAPlaceholderSilhouette() {
        val mask = iconMask(IntArray(S * S) { cream }, S, S)
        assertEquals(153, mask.at(S / 2, S / 2)) // 60 %
        assertEquals(0, mask.at(0, 0))           // rounded, inset corners
        assertUsable(mask)
    }

    @Test fun photoLikeNoiseIsNeitherEmptyNorFull() {
        val rnd = Random(7)
        val pixels = IntArray(S * S) { argb(255, rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256)) }
        assertUsable(iconMask(pixels, S, S))
    }

    @Test fun glyphLayerThatFillsAlmostEverythingFallsBackToContrast() {
        // Foreground = a big orange disk (only the corners transparent) with a white glyph in it, no background:
        // its alpha alone would be a filled blob, so the glyph is found by contrast instead.
        val clear = argb(0, 0, 0, 0)
        val pixels = disk(argb(255, 250, 80, 10), clear, radius = 17.0)
        val glyph = disk(white, 0, radius = 6.0)
        for (i in pixels.indices) if (glyph[i] != 0) pixels[i] = glyph[i]
        val mask = iconMask(pixels, S, S)
        assertEquals(255, mask.at(S / 2, S / 2))
        assertEquals(0, mask.at(S / 2, 3)) // orange
        assertEquals(0, mask.at(0, 0))     // transparent corner
        assertUsable(mask)
    }

    @Test fun almostFullContrastResultIsInvertedAgainstTheBorder() {
        // Black left, white right, a grey band between: the border's median is the grey, so nearly every
        // pixel differs from it; inverted, the band is what shows.
        val grey = argb(255, 128, 128, 128)
        val pixels = IntArray(S * S) { i ->
            when (i % S) {
                in 0..14 -> black
                15, 16 -> grey
                else -> white
            }
        }
        val mask = iconMask(pixels, S, S)
        assertEquals(255, mask.at(15, S / 2))
        assertEquals(0, mask.at(3, S / 2))
        assertUsable(mask)
    }

    @Test fun discWithAnInnerGlyphShowsTheGlyph() {
        // The TeleClinic case: a cyan disc on a transparent layer with a white cross in it. Its alpha alone is a
        // flat disc; the cross must stand out, the disc still read as a shape.
        val clear = argb(0, 0, 0, 0)
        val pixels = disk(argb(255, 0, 200, 230), clear, radius = 12.0)
        for (y in 0 until S) for (x in 0 until S) {
            val dx = abs(x - S / 2)
            val dy = abs(y - S / 2)
            if ((dx <= 1 && dy <= 6) || (dy <= 1 && dx <= 6)) pixels[y * S + x] = white
        }
        val mask = iconMask(pixels, S, S)
        val glyph = mask.at(S / 2, S / 2)
        val disc = mask.at(S / 2 + 9, S / 2) // inside the disc, outside the cross
        assertTrue("glyph $glyph", glyph >= 200)
        assertTrue("disc $disc", disc in 32..96)
        assertTrue("glyph not distinguishable", glyph - disc >= 128)
        assertEquals(0, mask.at(0, 0))
        assertUsable(mask)
    }

    @Test fun multiColourSilhouetteShowsItsInnerLines() {
        // A character: a head of skin, hair over its top, two dark eye lines; transparent around it.
        val clear = argb(0, 0, 0, 0)
        val skin = argb(255, 240, 190, 160)
        val hair = argb(255, 90, 50, 20)
        val ink = argb(255, 20, 20, 20)
        val pixels = disk(skin, clear, radius = 13.0)
        for (i in pixels.indices) if (pixels[i] == skin && i / S < 9) pixels[i] = hair
        for (x in (10..13) + (19..22)) pixels[17 * S + x] = ink
        val mask = iconMask(pixels, S, S)
        val eye = mask.at(11, 17)
        val face = mask.at(S / 2, 24)
        val top = mask.at(S / 2, 5)
        assertTrue("eye $eye", eye >= 200)
        assertTrue("face $face", face in 32..96)
        assertTrue("hair $top", top >= 200)
        assertEquals(0, mask.at(0, 0))
        assertUsable(mask)
    }

    @Test fun singleColourGlyphKeepsItsExactAlpha() {
        // A white logo with soft edges and a little colour noise: the mask is exactly its alpha, as before.
        val pixels = IntArray(S * S) { i ->
            val dx = i % S + 0.5 - S / 2.0
            val dy = i / S + 0.5 - S / 2.0
            val d = Math.sqrt(dx * dx + dy * dy)
            val a = when {
                d <= 8.0 -> 255
                d <= 10.0 -> ((10.0 - d) / 2.0 * 255).toInt()
                else -> 0
            }
            val v = 245 + i % 11
            argb(a, v, v, v)
        }
        val mask = iconMask(pixels, S, S)
        for (i in pixels.indices) assertEquals("pixel $i", pixels[i] ushr 24, mask[i].toInt() and 0xFF)
    }

    @Test fun silhouetteMostlyOfOtherColoursIsInverted() {
        // A disc in three stripes of about equal size: the most frequent colour covers about a third. Shown the
        // plain way, two thirds would be at full alpha, a nearly full blob; inverted, the dominant stripe shows.
        val clear = argb(0, 0, 0, 0)
        val red = argb(255, 220, 30, 30)
        val green = argb(255, 30, 200, 60)
        val blue = argb(255, 40, 60, 220)
        val pixels = disk(red, clear, radius = 12.0)
        for (i in pixels.indices) if (pixels[i] == red) {
            pixels[i] = when (i % S) {
                in 0..12 -> red
                in 13..18 -> green
                else -> blue
            }
        }
        val mask = iconMask(pixels, S, S)
        val visible = pixels.indices.filter { (pixels[it] ushr 24) >= 128 }
        val strong = visible.count { (mask[it].toInt() and 0xFF) >= 200 }
        val low = visible.count { (mask[it].toInt() and 0xFF) in 32..96 }
        assertTrue("strong $strong of ${visible.size}", strong in 1 until visible.size / 2)
        assertTrue("low $low", low > 0)
        assertTrue("a visible pixel was dropped", visible.all { (mask[it].toInt() and 0xFF) > 0 })
        assertUsable(mask)
    }

    @Test fun averageColourIgnoresTransparentPixels() {
        val pixels = intArrayOf(argb(255, 200, 100, 0), argb(255, 0, 100, 200), argb(0, 255, 255, 255))
        assertEquals(argb(255, 100, 100, 100), averageColor(pixels))
        assertNull(averageColor(intArrayOf(argb(0, 1, 2, 3))))
    }
}
