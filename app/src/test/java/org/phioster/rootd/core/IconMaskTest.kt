package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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

    @Test fun averageColourIgnoresTransparentPixels() {
        val pixels = intArrayOf(argb(255, 200, 100, 0), argb(255, 0, 100, 200), argb(0, 255, 255, 255))
        assertEquals(argb(255, 100, 100, 100), averageColor(pixels))
        assertNull(averageColor(intArrayOf(argb(0, 1, 2, 3))))
    }
}
