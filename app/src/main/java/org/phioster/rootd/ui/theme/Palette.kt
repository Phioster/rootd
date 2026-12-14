package org.phioster.rootd.ui.theme

import androidx.compose.ui.graphics.Color
import org.phioster.rootd.core.BackgroundMode

/** [accent] is all ink (text, borders, markers); the three other colours are the theme's base tint. */
data class Palette(
    val id: String,
    val label: String,
    val accent: Color,
    val background: Color,
    val surface: Color,
    val surfaceHi: Color,
)

val PALETTES: List<Palette> = listOf(
    Palette("matrix", "Matrix", Color(0xFF00FF41), Color(0xFF141619), Color(0xFF1E2126), Color(0xFF262A30)),
    Palette("ae86", "AE86 Panda", Color(0xFFEDEDED), Color(0xFF1C0507), Color(0xFF450A10), Color(0xFF570D15)),
    Palette("amber", "Amber CRT", Color(0xFFFFB000), Color(0xFF14100C), Color(0xFF1E1810), Color(0xFF282016)),
    Palette("ice", "Ice", Color(0xFF7DD3FC), Color(0xFF0B1220), Color(0xFF121C2E), Color(0xFF1A2740)),
    Palette(
        "synthwave", "Synthwave",
        accent = Color(0xFF39FF14), background = Color(0xFF1B0733),
        surface = Color(0xFF2A0F52), surfaceHi = Color(0xFF38156B),
    ),
    Palette(
        "neon", "Japan Neon",
        accent = Color(0xFF00D5FF), background = Color(0xFF2A0619),
        surface = Color(0xFF400C2C), surfaceHi = Color(0xFF4F1038),
    ),
    Palette(
        "tron", "Tron",
        accent = Color(0xFFFF7A1A), background = Color(0xFF04121F),
        surface = Color(0xFF0A2236), surfaceHi = Color(0xFF0F2F49),
    ),
    Palette(
        "toxic", "Toxic",
        accent = Color(0xFFBE8CFF), background = Color(0xFF10160A),
        surface = Color(0xFF1B2410), surfaceHi = Color(0xFF253116),
    ),
    Palette(
        "solarpunk", "Solarpunk",
        accent = Color(0xFFB4CC9C), background = Color(0xFF0A0D08),
        surface = Color(0xFF141A12), surfaceHi = Color(0xFF1E261B),
    ),
)

const val DEFAULT_PALETTE_ID = "matrix"

fun paletteById(id: String?): Palette = PALETTES.firstOrNull { it.id == id } ?: PALETTES.first()

private fun Color.mixWith(other: Color, fraction: Float): Color = Color(
    red = red + (other.red - red) * fraction,
    green = green + (other.green - green) * fraction,
    blue = blue + (other.blue - blue) * fraction,
    alpha = 1f,
)

/**
 * The background choice on top of a palette, its accent kept; values as in Sanctumd's `Theme.kt`.
 *
 * OLED: the large areas (drawer, settings, pickers, menu) true black; the surfaces, which the full-screen
 * layers' rows and fields use, a shade above it with a hint of the palette's tint, so a row stays visible on
 * black. The home screen's panels over the wallpaper (tiles, dock, prompt, card, edit panel) are true black
 * too, through [panelColor], not this surface. ANTHRACITE: the neutral dark grey set (Matrix's own).
 */
fun Palette.withBackground(mode: BackgroundMode): Palette = when (mode) {
    BackgroundMode.PRESET -> this
    BackgroundMode.OLED -> copy(
        background = Color(0xFF000000),
        surface = surface.mixWith(Color.Black, 0.60f),
        surfaceHi = surfaceHi.mixWith(Color.Black, 0.50f),
    )
    BackgroundMode.ANTHRACITE -> copy(
        background = Color(0xFF141619),
        surface = Color(0xFF1E2126),
        surfaceHi = Color(0xFF262A30),
    )
}

/**
 * The colour of the home screen's panels over the wallpaper ([Term.Panel]): the applied surface, except with
 * OLED, where they are true black like an AMOLED widget beside them (the full-screen layers' rows keep the
 * shade above black).
 */
fun Palette.panelColor(mode: BackgroundMode): Color =
    if (mode == BackgroundMode.OLED) Color(0xFF000000) else withBackground(mode).surface
