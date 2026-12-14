package org.phioster.rootd.core

/** The settings screen's sections, top to bottom (spec 7.12). */
enum class SettingsSection { THEME, TILES, DOCK, DRAWER, HOME, CLAUDE, SYSTEM }

/** The short state shown on the right of a closed section's row (`japan neon`, `6 shown`, `4 apps`, …). */
fun sectionSummary(
    section: SettingsSection,
    settings: RootdSettings,
    paletteLabel: String,
    layout: HomeLayout,
    isHomeApp: Boolean,
    version: String,
): String = when (section) {
    SettingsSection.THEME -> paletteLabel.lowercase() +
        if (settings.backgroundMode == BackgroundMode.PRESET) "" else ", ${settings.backgroundMode.id}"
    SettingsSection.TILES -> if (settings.tiles.isEmpty()) "none" else "${settings.tiles.size} shown"
    SettingsSection.DOCK -> when (settings.dock.size) {
        0 -> "empty"
        1 -> "1 app"
        else -> "${settings.dock.size} apps"
    }
    SettingsSection.DRAWER -> when {
        !settings.drawerIcons -> "list"
        settings.tintIcons -> "icons, tinted"
        else -> "icons"
    }
    SettingsSection.HOME -> plural(layout.pageCount, "page") + ", " + plural(layout.items.size, "item")
    SettingsSection.CLAUDE -> if (settings.claudePins.isEmpty()) "none pinned" else "${settings.claudePins.size} pinned"
    SettingsSection.SYSTEM -> (if (isHomeApp) "home app" else "not home app") + ", v$version"
}

private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
