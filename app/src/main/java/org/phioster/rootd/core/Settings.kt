package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject

enum class TileId { CLOCK, DATE, WEATHER, BATTERY, RAM, STORAGE, CLAUDE }

const val MAX_DOCK = 5

/** The background under the palette's accent (spec 7.12a, as in Sanctumd); unknown ids read as [PRESET]. */
enum class BackgroundMode(val id: String) {
    PRESET("preset"), OLED("oled"), ANTHRACITE("anthracite");

    companion object {
        fun from(id: String?): BackgroundMode = values().firstOrNull { it.id == id } ?: PRESET
    }
}

data class RootdSettings(
    val paletteId: String = "matrix",
    val dock: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val tiles: List<TileId> = listOf(TileId.CLOCK, TileId.DATE, TileId.WEATHER, TileId.BATTERY, TileId.RAM, TileId.STORAGE, TileId.CLAUDE),
    val tileAlpha: Float = 0.86f,
    val drawerIcons: Boolean = true,
    /** The "not your home app" card on the home screen was put away with `later`. */
    val homeCardDismissed: Boolean = false,
    /** App icons with a monochrome layer are drawn in the palette accent; off = full-colour icons everywhere. */
    val tintIcons: Boolean = true,
    val backgroundMode: BackgroundMode = BackgroundMode.PRESET,
    /** Pinned entries of the claude list: their `key`s (`p:<folder>`, `s:<id>`), in pin order. Order only. */
    val claudePins: List<String> = DEFAULT_CLAUDE_PINS,
    /** The project folders the claude list shows a row for (absolute; the `list` arguments), pinned or not. */
    val claudeFolders: List<String> = DEFAULT_CLAUDE_FOLDERS,
    /** The `claude` tile was added once for installs that predate it; afterwards the owner's choice stands. */
    val claudeTileOffered: Boolean = true,
    /** The news page left of page 1 (spec 7.15); on after the update that brings it. */
    val newsEnabled: Boolean = true,
    /** The news sources in the owner's order: every default (on or off) and the owner's custom feeds. */
    val newsSources: List<NewsSource> = DEFAULT_NEWS_SOURCES,
    /** The chosen topic of the news page, `all` or a topic name. */
    val newsTopic: String = "all",
    /** A double tap on free space of a home page locks the phone ([doubleTapAction]); on unless switched off. */
    val doubleTapLocks: Boolean = true,
    /** `hide ads`: news items the publisher marks as advertising in the title are not shown ([isMarkedAd]). */
    val newsHideAds: Boolean = true,
)

private const val TERMUX_HOME = "/data/data/com.termux/files/home"
val DEFAULT_CLAUDE_FOLDERS: List<String> = listOf("sanctumd", "glyphsmith", "flaresmith").map { "$TERMUX_HOME/$it" }
val DEFAULT_CLAUDE_PINS: List<String> = DEFAULT_CLAUDE_FOLDERS.map { "p:$it" }

fun encodeSettings(s: RootdSettings): String = JSONObject().apply {
    put("paletteId", s.paletteId)
    put("dock", JSONArray(s.dock))
    put("hidden", JSONArray(s.hidden.toList()))
    put("tiles", JSONArray(s.tiles.map { it.name }))
    put("tileAlpha", s.tileAlpha.toDouble())
    put("drawerIcons", s.drawerIcons)
    put("homeCardDismissed", s.homeCardDismissed)
    put("tintIcons", s.tintIcons)
    put("backgroundMode", s.backgroundMode.id)
    put("claudePins", JSONArray(s.claudePins))
    put("claudeFolders", JSONArray(s.claudeFolders))
    put("claudeTileOffered", s.claudeTileOffered)
    put("newsEnabled", s.newsEnabled)
    put("newsSources", JSONArray().apply {
        for (n in s.newsSources) put(JSONObject().apply {
            put("id", n.id); put("name", n.name); put("topic", n.topic); put("url", n.url)
            put("enabled", n.enabled); put("custom", n.custom)
        })
    })
    put("newsTopic", s.newsTopic)
    put("doubleTapLocks", s.doubleTapLocks)
    put("newsHideAds", s.newsHideAds)
}.toString()

/**
 * The stored news sources: a default takes name, topic and address from the current table and only its switch
 * from storage; a custom one needs `custom: true`, a name and topic that survive [cleanSourceLabels] and an
 * `http`/`https` address; at most [MAX_CUSTOM_FEEDS] of them, the rest is ignored. Other entries and repeated
 * ids are dropped. Defaults missing from the stored list (new in this version) are appended; custom ones the
 * owner removed stay removed.
 */
private fun decodeNewsSources(arr: JSONArray): List<NewsSource> {
    val defaults = DEFAULT_NEWS_SOURCES.associateBy { it.id }
    val out = LinkedHashMap<String, NewsSource>()
    var customs = 0
    for (i in 0 until arr.length()) {
        val o = arr.opt(i) as? JSONObject ?: continue
        val src = runCatching {
            val id = (o.opt("id") as? String)?.takeIf { it.isNotBlank() && it.length <= 100 } ?: return@runCatching null
            if (id in out) return@runCatching null
            val enabled = o.opt("enabled") as? Boolean ?: true
            val default = defaults[id]
            when {
                default != null -> default.copy(enabled = enabled)
                o.opt("custom") != true || customs >= MAX_CUSTOM_FEEDS -> null
                else -> {
                    val labels = cleanSourceLabels(o.opt("name") as? String ?: "", o.opt("topic") as? String ?: "")
                    val url = safeNewsUrl(o.opt("url") as? String)
                    if (labels == null || url == null) null
                    else NewsSource(id, labels.first, labels.second, url, enabled, custom = true).also { customs++ }
                }
            }
        }.getOrNull() ?: continue
        out[src.id] = src
    }
    for (d in DEFAULT_NEWS_SOURCES) if (d.id !in out) out[d.id] = d
    return out.values.toList()
}

private fun JSONObject.strings(name: String): List<String>? {
    val arr = opt(name) as? JSONArray ?: return null
    return (0 until arr.length()).mapNotNull { arr.opt(it) as? String }
}

fun decodeSettings(text: String?): RootdSettings {
    val d = RootdSettings()
    if (text.isNullOrBlank()) return d
    val o = runCatching { JSONObject(text) }.getOrNull() ?: return d
    val offered = runCatching { o.opt("claudeTileOffered") as? Boolean }.getOrNull() ?: false
    val pins = runCatching { o.strings("claudePins")?.distinct() }.getOrNull() ?: d.claudePins
    // Before 0.3.0's folders a project row existed only while pinned: every pinned folder becomes a folder.
    val folders = runCatching { o.strings("claudeFolders")?.filter(::isClaudeFolder)?.distinct() }.getOrNull()
        ?: (DEFAULT_CLAUDE_FOLDERS + pinnedFolders(pins)).distinct()
    val tiles = runCatching {
        o.strings("tiles")?.mapNotNull { n -> TileId.values().firstOrNull { it.name == n } }?.distinct()
    }.getOrNull() ?: d.tiles
    return RootdSettings(
        paletteId = runCatching { (o.opt("paletteId") as? String)?.takeIf { it.isNotBlank() } }.getOrNull() ?: d.paletteId,
        dock = runCatching { o.strings("dock")?.distinct()?.take(MAX_DOCK) }.getOrNull() ?: d.dock,
        hidden = runCatching { o.strings("hidden")?.toSet() }.getOrNull() ?: d.hidden,
        tiles = if (offered || TileId.CLAUDE in tiles) tiles else tiles + TileId.CLAUDE,
        tileAlpha = runCatching {
            (o.opt("tileAlpha") as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
        }.getOrNull() ?: d.tileAlpha,
        drawerIcons = runCatching { o.opt("drawerIcons") as? Boolean }.getOrNull() ?: d.drawerIcons,
        homeCardDismissed = runCatching { o.opt("homeCardDismissed") as? Boolean }.getOrNull() ?: d.homeCardDismissed,
        tintIcons = runCatching { o.opt("tintIcons") as? Boolean }.getOrNull() ?: d.tintIcons,
        backgroundMode = BackgroundMode.from(o.opt("backgroundMode") as? String),
        claudePins = pins,
        claudeFolders = folders,
        claudeTileOffered = true,
        newsEnabled = runCatching { o.opt("newsEnabled") as? Boolean }.getOrNull() ?: d.newsEnabled,
        newsSources = runCatching { (o.opt("newsSources") as? JSONArray)?.let(::decodeNewsSources) }.getOrNull() ?: d.newsSources,
        newsTopic = runCatching { (o.opt("newsTopic") as? String)?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull() ?: d.newsTopic,
        doubleTapLocks = runCatching { o.opt("doubleTapLocks") as? Boolean }.getOrNull() ?: d.doubleTapLocks,
        newsHideAds = runCatching { o.opt("newsHideAds") as? Boolean }.getOrNull() ?: d.newsHideAds,
    )
}

fun RootdSettings.withDockPruned(installed: Set<String>): RootdSettings =
    copy(dock = dock.filter { it in installed }, hidden = hidden.filter { it in installed }.toSet())

fun RootdSettings.toggleDock(key: String): RootdSettings = when {
    key in dock -> copy(dock = dock - key)
    dock.size < MAX_DOCK -> copy(dock = dock + key)
    else -> this
}

private fun <T> List<T>.moved(item: T, delta: Int): List<T> {
    val i = indexOf(item)
    val j = i + delta
    if (i < 0 || j !in indices) return this
    return toMutableList().also { it[i] = it[j]; it[j] = item }
}

/** Moves a dock entry by [delta] places (-1 = up); stays put at either end or when [key] is not in the dock. */
fun RootdSettings.moveDock(key: String, delta: Int): RootdSettings = copy(dock = dock.moved(key, delta))

/** Takes the dock entry [key] out and puts it back at [index] (clamped), as dropped there by a drag. */
fun RootdSettings.moveDockTo(key: String, index: Int): RootdSettings {
    if (key !in dock) return this
    val rest = dock - key
    val at = index.coerceIn(0, rest.size)
    return copy(dock = rest.subList(0, at) + key + rest.subList(at, rest.size))
}

fun RootdSettings.moveTile(tile: TileId, delta: Int): RootdSettings = copy(tiles = tiles.moved(tile, delta))

/** Shown tiles lose [tile]; a hidden one is appended at the end. */
fun RootdSettings.toggleTile(tile: TileId): RootdSettings =
    copy(tiles = if (tile in tiles) tiles - tile else tiles + tile)

fun RootdSettings.unhide(key: String): RootdSettings = copy(hidden = hidden - key)

/** Unpins [key] when pinned, else pins it at the end. */
fun RootdSettings.toggleClaudePin(key: String): RootdSettings =
    copy(claudePins = if (key in claudePins) claudePins - key else claudePins + key)

/** The folders of the pinned `p:` entries (the prefix removed). */
fun RootdSettings.pinnedFolders(): List<String> = pinnedFolders(claudePins)

private fun pinnedFolders(pins: List<String>): List<String> = pins.filter { it.startsWith("p:") }.map { it.removePrefix("p:") }

private fun isClaudeFolder(dir: String) = dir.startsWith("/")

/** The arguments of `rootd-claude list`: the folders, pinned or not (pins only order the rows). */
fun RootdSettings.claudeListArgs(): List<String> = claudeFolders

/** Drops [dir] from the folders, and its pin with it (a pin without a row would only linger). */
fun RootdSettings.removeClaudeFolder(dir: String): RootdSettings =
    copy(claudeFolders = claudeFolders - dir, claudePins = claudePins - "p:$dir")

/** Adds a new project's folder at the end, once; nothing for a blank or relative path. */
fun RootdSettings.addClaudeFolder(dir: String): RootdSettings =
    if (!isClaudeFolder(dir) || dir in claudeFolders) this else copy(claudeFolders = claudeFolders + dir)

/** Switches the news source [id] on or off, in its place; nothing for an unknown id. */
fun RootdSettings.toggleNewsSource(id: String): RootdSettings =
    if (newsSources.none { it.id == id }) this
    else copy(newsSources = newsSources.map { if (it.id == id) it.copy(enabled = !it.enabled) else it })

/** Drops the custom source [id]; a default source cannot be removed (only switched off). */
fun RootdSettings.removeNewsSource(id: String): RootdSettings =
    if (newsSources.none { it.id == id && it.custom }) this
    else copy(newsSources = newsSources.filterNot { it.id == id && it.custom })

/** Appends [source] at the end, unless its id or its address ([normalizeLink]) is already there. */
fun RootdSettings.addNewsSource(source: NewsSource): RootdSettings {
    val key = normalizeLink(source.url)
    if (newsSources.any { it.id == source.id || normalizeLink(it.url) == key }) return this
    return copy(newsSources = newsSources + source)
}

/** `[reset sources]`: the start list, every source on, no custom feed. */
fun RootdSettings.resetNewsSources(): RootdSettings = copy(newsSources = DEFAULT_NEWS_SOURCES)

/** A folder as the settings show it: the Termux home as `~`. */
fun claudeFolderLabel(dir: String): String = when {
    dir == TERMUX_HOME -> "~"
    dir.startsWith("$TERMUX_HOME/") -> "~" + dir.removePrefix(TERMUX_HOME)
    else -> dir
}
