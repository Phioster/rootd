package org.phioster.rootd.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.phioster.rootd.R
import org.phioster.rootd.core.BackgroundMode

val Mono: FontFamily = FontFamily(
    Font(R.font.dejavu_mono, FontWeight.Normal),
    Font(R.font.dejavu_mono_bold, FontWeight.Bold),
)

private val LocalPalette = staticCompositionLocalOf { paletteById(DEFAULT_PALETTE_ID) }
private val LocalTileAlpha = staticCompositionLocalOf { 0.86f }
private val LocalPanel = staticCompositionLocalOf { paletteById(DEFAULT_PALETTE_ID).surface }

/** Reads the active palette; only usable inside composables. */
object Term {
    val Ink: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent
    val InkDim: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent.copy(alpha = 0.60f)
    val InkFaint: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent.copy(alpha = 0.28f)
    val Background: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface
    val SurfaceHi: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surfaceHi

    /**
     * The home screen's panels over the wallpaper (status tiles, dock, prompt, app tiles, edit panel, cards,
     * home menu), drawn at [TileAlpha]: the surface, but true black with `OLED black`, so that they match
     * black widgets. Rows and cards on the full-screen layers (drawer, settings, pickers) keep [Surface].
     */
    val Panel: Color @Composable @ReadOnlyComposable get() = LocalPanel.current
    val Danger: Color = Color(0xFFFF5555)
    val TileAlpha: Float @Composable @ReadOnlyComposable get() = LocalTileAlpha.current
}

private fun monoTypography(): Typography {
    val base = Typography()
    fun TextStyle.mono() = copy(fontFamily = Mono)
    return Typography(
        displayLarge = base.displayLarge.mono(),
        displayMedium = base.displayMedium.mono(),
        displaySmall = base.displaySmall.mono(),
        headlineLarge = base.headlineLarge.mono(),
        headlineMedium = base.headlineMedium.mono(),
        headlineSmall = base.headlineSmall.mono(),
        titleLarge = base.titleLarge.mono(),
        titleMedium = base.titleMedium.mono().copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.mono(),
        bodyLarge = base.bodyLarge.mono(),
        bodyMedium = base.bodyMedium.mono().copy(fontSize = 14.sp),
        bodySmall = base.bodySmall.mono().copy(fontSize = 12.sp),
        labelLarge = base.labelLarge.mono(),
        labelMedium = base.labelMedium.mono(),
        labelSmall = base.labelSmall.mono().copy(fontSize = 11.sp, letterSpacing = 1.sp),
    )
}

private val SquareShape = RoundedCornerShape(0.dp)

private val SquareShapes = Shapes(
    extraSmall = SquareShape,
    small = SquareShape,
    medium = SquareShape,
    large = SquareShape,
    extraLarge = SquareShape,
)

/** [background] is applied on top of [palette] here, so every `Term.*` reader follows the choice. */
@Composable
fun RootdTheme(palette: Palette, background: BackgroundMode, tileAlpha: Float, content: @Composable () -> Unit) {
    val applied = remember(palette, background) { palette.withBackground(background) }
    val panel = remember(palette, background) { palette.panelColor(background) }
    val colors = darkColorScheme(
        primary = applied.accent,
        onPrimary = applied.background,
        background = applied.background,
        onBackground = applied.accent,
        surface = applied.surface,
        onSurface = applied.accent,
        surfaceVariant = applied.surfaceHi,
        onSurfaceVariant = applied.accent,
        outline = applied.accent.copy(alpha = 0.4f),
    )
    CompositionLocalProvider(
        LocalPalette provides applied,
        LocalTileAlpha provides tileAlpha,
        LocalPanel provides panel,
    ) {
        MaterialTheme(colorScheme = colors, typography = monoTypography(), shapes = SquareShapes, content = content)
    }
}
