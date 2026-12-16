package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSummaryTest {
    private fun app(id: Long, page: Int) = AppItem(id, page, 0, id.toInt(), "a/A$id")

    private fun summary(
        section: SettingsSection,
        settings: RootdSettings = RootdSettings(),
        paletteLabel: String = "Japan Neon",
        layout: HomeLayout = HomeLayout(),
        isHomeApp: Boolean = true,
        version: String = "0.2.0",
    ) = sectionSummary(section, settings, paletteLabel, layout, isHomeApp, version)

    @Test fun themeIsThePaletteLabelLowercase() {
        assertEquals("japan neon", summary(SettingsSection.THEME))
    }

    @Test fun themeNamesTheBackgroundWhenNotPreset() {
        assertEquals("japan neon, oled", summary(SettingsSection.THEME, RootdSettings(backgroundMode = BackgroundMode.OLED)))
        assertEquals(
            "japan neon, anthracite",
            summary(SettingsSection.THEME, RootdSettings(backgroundMode = BackgroundMode.ANTHRACITE)),
        )
    }

    @Test fun tilesCountsShownTiles() {
        assertEquals("7 shown", summary(SettingsSection.TILES))
        assertEquals("1 shown", summary(SettingsSection.TILES, RootdSettings(tiles = listOf(TileId.RAM))))
        assertEquals("none", summary(SettingsSection.TILES, RootdSettings(tiles = emptyList())))
    }

    @Test fun dockCountsApps() {
        assertEquals("4 apps", summary(SettingsSection.DOCK, RootdSettings(dock = listOf("a", "b", "c", "d"))))
        assertEquals("1 app", summary(SettingsSection.DOCK, RootdSettings(dock = listOf("a"))))
        assertEquals("empty", summary(SettingsSection.DOCK, RootdSettings(dock = emptyList())))
    }

    @Test fun drawerShowsIconsAndTint() {
        assertEquals("icons, tinted", summary(SettingsSection.DRAWER, RootdSettings(drawerIcons = true, tintIcons = true)))
        assertEquals("icons", summary(SettingsSection.DRAWER, RootdSettings(drawerIcons = true, tintIcons = false)))
        assertEquals("list", summary(SettingsSection.DRAWER, RootdSettings(drawerIcons = false, tintIcons = true)))
        assertEquals("list", summary(SettingsSection.DRAWER, RootdSettings(drawerIcons = false, tintIcons = false)))
    }

    @Test fun homeCountsPagesAndItems() {
        val seven = HomeLayout((0L until 7L).map { app(it, if (it < 4) 0 else 1) })
        assertEquals("2 pages, 7 items", summary(SettingsSection.HOME, layout = seven))
        assertEquals("1 page, 0 items", summary(SettingsSection.HOME, layout = HomeLayout()))
        assertEquals("1 page, 1 item", summary(SettingsSection.HOME, layout = HomeLayout(listOf(app(0, 0)))))
    }

    @Test fun claudeCountsPins() {
        assertEquals("3 pinned", summary(SettingsSection.CLAUDE))
        assertEquals("1 pinned", summary(SettingsSection.CLAUDE, RootdSettings(claudePins = listOf("p:/a"))))
        assertEquals("none pinned", summary(SettingsSection.CLAUDE, RootdSettings(claudePins = emptyList())))
    }

    @Test fun newsIsOffOrCountsEnabledSources() {
        assertEquals("21 sources", summary(SettingsSection.NEWS))
        val oneOff = DEFAULT_NEWS_SOURCES.map { if (it.id == "golem") it.copy(enabled = false) else it }
        assertEquals("20 sources", summary(SettingsSection.NEWS, RootdSettings(newsSources = oneOff)))
        assertEquals("off", summary(SettingsSection.NEWS, RootdSettings(newsEnabled = false)))
    }

    @Test fun systemTellsHomeAppAndVersion() {
        assertEquals("home app, v0.2.0", summary(SettingsSection.SYSTEM, isHomeApp = true))
        assertEquals("not home app, v0.2.0", summary(SettingsSection.SYSTEM, isHomeApp = false))
    }

    @Test fun sectionsAreInSettingsOrder() {
        assertEquals(
            listOf("THEME", "TILES", "DOCK", "SHORTCUTS", "DRAWER", "HOME", "CLAUDE", "NEWS", "BACKUP", "SYSTEM"),
            SettingsSection.values().map { it.name },
        )
    }
}
