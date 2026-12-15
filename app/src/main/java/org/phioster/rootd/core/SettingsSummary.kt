package org.phioster.rootd.core

/** The settings screen's sections, top to bottom (spec 7.12). */
enum class SettingsSection { THEME, TILES, DOCK, DRAWER, HOME, CLAUDE, NEWS, SYSTEM }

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
    SettingsSection.NEWS -> if (!settings.newsEnabled) "off" else plural(settings.newsSources.count { it.enabled }, "source")
    SettingsSection.SYSTEM -> (if (isHomeApp) "home app" else "not home app") + ", v$version"
}

private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

/** A row of the settings section `claude`: a pinned entry and its name. */
data class ClaudePinRow(val key: String, val label: String)

/**
 * The pinned entries in pin order, named by their title, else their folder's name; a pin the list does not
 * know (yet) by the folder in its key (`p:<folder>`) or the id (`s:<id>`).
 */
fun claudePinRows(pins: List<String>, entries: List<ClaudeEntry>): List<ClaudePinRow> = pins.distinct().map { key ->
    val entry = entries.firstOrNull { it.key == key }
    val label = when {
        entry != null && entry.title.isNotBlank() -> entry.title
        entry != null && entry.dir.isNotBlank() -> entry.dir.trimEnd('/').substringAfterLast('/')
        key.startsWith("p:") -> key.removePrefix("p:").trimEnd('/').substringAfterLast('/')
        else -> key.removePrefix("s:")
    }
    ClaudePinRow(key, label)
}

/** The Termux state line of the settings section `claude`: `ready` only on a list received in this process. */
fun claudeTermuxLine(problem: ClaudeProblem?, loading: Boolean, fresh: Boolean): String = when {
    loading -> "checking…"
    problem != null -> problem.line
    fresh -> "ready"
    else -> "not checked"
}
