package org.phioster.rootd.core

import org.json.JSONArray
import org.json.JSONObject

/** One tile of the status row: one of the fixed [TileId]s or a [TargetTile]. */
sealed interface Tile

enum class TileId : Tile { CLOCK, DATE, WEATHER, BATTERY, RAM, STORAGE, CLAUDE }

/** A tile that opens the owner's target [targetId]; stored in `tiles` as `t:<id>`. */
data class TargetTile(val targetId: String) : Tile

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
    val tiles: List<Tile> = listOf(TileId.CLOCK, TileId.DATE, TileId.WEATHER, TileId.BATTERY, TileId.RAM, TileId.STORAGE, TileId.CLAUDE),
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
    /** The owner's own targets (spec 7.17): named, tiled or added ones, links, files, folders. At most [MAX_TARGETS]. */
    val targets: List<Target> = emptyList(),
)

private const val TERMUX_HOME = "/data/data/com.termux/files/home"
val DEFAULT_CLAUDE_FOLDERS: List<String> = listOf("sanctumd", "glyphsmith", "flaresmith").map { "$TERMUX_HOME/$it" }
val DEFAULT_CLAUDE_PINS: List<String> = DEFAULT_CLAUDE_FOLDERS.map { "p:$it" }

fun encodeSettings(s: RootdSettings): String = JSONObject().apply {
    put("paletteId", s.paletteId)
    put("dock", JSONArray(s.dock))
    put("hidden", JSONArray(s.hidden.toList()))
    put("tiles", JSONArray(s.tiles.map { tileKey(it) }))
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
    if (s.targets.isNotEmpty()) put("targets", JSONArray().apply { for (t in s.targets) put(encodeTarget(t)) })
}.toString()

private fun tileKey(t: Tile): String = when (t) {
    is TileId -> t.name
    is TargetTile -> "t:" + t.targetId
}

private fun encodeTarget(t: Target) = JSONObject().apply {
    put("kind", t.kind.name)
    fun opt(k: String, v: String) { if (v.isNotEmpty()) put(k, v) }
    opt("name", t.name); opt("label", t.label); opt("pkg", t.pkg); opt("sid", t.shortcutId)
    opt("source", t.source); opt("word", t.word); opt("uri", t.uri); opt("mime", t.mime)
    if (t.added) put("added", true)
}

private fun JSONObject.str(name: String): String = opt(name) as? String ?: ""

/** One stored target, checked field by field; null when it is not a usable entry. The id is never read, only recomputed. */
private fun decodeTarget(o: JSONObject): Target? {
    val kind = TargetKind.values().firstOrNull { it.name == o.opt("kind") } ?: return null
    val name = cleanName(o.str("name"))
    val label = cleanLabel(o.str("label"))
    return when (kind) {
        TargetKind.SHORTCUT -> {
            val pkg = o.str("pkg"); val sid = o.str("sid")
            if (!validPackage(pkg) || sid.isEmpty() || sid.length > MAX_SHORTCUT_ID) null
            else Target(kind, name, label.ifEmpty { pkg.substringAfterLast('.') }, pkg = pkg, shortcutId = sid,
                source = cleanLabel(o.str("source"), MAX_SOURCE), word = cleanLabel(o.str("word"), MAX_SOURCE), added = o.opt("added") == true)
        }
        TargetKind.LINK -> {
            val link = (checkLink(o.str("uri")) as? LinkCheck.Ok)?.link
            if (link == null || name.isEmpty()) null else Target(kind, name, label.ifEmpty { linkLabel(link) }, uri = link)
        }
        TargetKind.FILE, TargetKind.FOLDER -> {
            val uri = o.str("uri")
            if (!uri.startsWith("content://") || uri.length > MAX_LINK || uri.any { it.code < 0x20 || it.code in 0x7F..0x9F } || name.isEmpty()) null
            else Target(kind, name, label.ifEmpty { if (kind == TargetKind.FILE) "file" else "folder" }, uri = uri,
                mime = if (kind == TargetKind.FILE) cleanLabel(o.str("mime"), 100).ifEmpty { "*/*" } else "")
        }
    }
}

/** The first [MAX_TARGETS] usable entries, repeated ids dropped. Unnamed, not-added shortcuts are kept only if [tileIds] holds them. */
private fun decodeTargets(arr: JSONArray, tileIds: Set<String>): List<Target> {
    val out = LinkedHashMap<String, Target>()
    for (i in 0 until arr.length()) {
        if (out.size >= MAX_TARGETS) break
        val t = runCatching { (arr.opt(i) as? JSONObject)?.let(::decodeTarget) }.getOrNull() ?: continue
        if (t.id in out) continue
        if (t.kind == TargetKind.SHORTCUT && t.name.isEmpty() && !t.added && t.id !in tileIds) continue
        out[t.id] = t
    }
    return out.values.toList()
}

private const val TARGET_TILE_PREFIX = "t:"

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
    val tileKeys = runCatching { o.strings("tiles") }.getOrNull()
    val decoded = runCatching {
        (o.opt("targets") as? JSONArray)?.let { decodeTargets(it, tileKeys.orEmpty().filter { k -> k.startsWith(TARGET_TILE_PREFIX) }.map { k -> k.removePrefix(TARGET_TILE_PREFIX) }.toSet()) }
    }.getOrNull() ?: d.targets
    val tiles: List<Tile> = runCatching {
        val known = decoded.mapTo(HashSet()) { it.id }
        var targetTiles = 0
        tileKeys?.mapNotNull { n ->
            if (n.startsWith(TARGET_TILE_PREFIX)) n.removePrefix(TARGET_TILE_PREFIX).takeIf { it in known }?.let(::TargetTile)
            else TileId.values().firstOrNull { it.name == n }
        }?.distinct()?.filter { it !is TargetTile || ++targetTiles <= MAX_TARGET_TILES }
    }.getOrNull() ?: d.tiles
    // An unnamed, not-added shortcut stays only while a kept tile holds it.
    val targets = decoded.filterNot { it.isIdle(tiles) }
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
        targets = targets,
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

fun RootdSettings.moveTile(tile: Tile, delta: Int): RootdSettings = copy(tiles = tiles.moved(tile, delta))

/** Shown tiles lose [tile]; a hidden one is appended at the end. */
fun RootdSettings.toggleTile(tile: Tile): RootdSettings = when {
    tile is TargetTile && tile in tiles -> copy(tiles = tiles - tile).withoutIdle()
    tile is TargetTile ->
        if (tiles.count { it is TargetTile } >= MAX_TARGET_TILES || target(tile.targetId) == null) this else copy(tiles = tiles + tile)
    else -> copy(tiles = if (tile in tiles) tiles - tile else tiles + tile)
}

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

// --- the owner's targets (spec 7.17)

fun RootdSettings.target(id: String): Target? = targets.firstOrNull { it.id == id }

fun RootdSettings.isTargetTiled(id: String): Boolean = tiles.any { it is TargetTile && it.targetId == id }

/** An unnamed shortcut that was not added by a request and has no tile holds nothing: its entry is dropped. */
private fun Target.isIdle(tiles: List<Tile>) =
    kind == TargetKind.SHORTCUT && name.isEmpty() && !added && tiles.none { it is TargetTile && it.targetId == id }

private fun RootdSettings.withoutIdle(): RootdSettings = copy(targets = targets.filterNot { it.isIdle(tiles) })

/** Appends [t]; unchanged when its id is there, the list is full, or it is an unnamed, not-added shortcut (nothing holds it). */
fun RootdSettings.addTarget(t: Target): RootdSettings =
    if (t.isIdle(tiles)) this else appendTarget(t)

private fun RootdSettings.appendTarget(t: Target): RootdSettings =
    if (targets.size >= MAX_TARGETS || targets.any { it.id == t.id }) this else copy(targets = targets + t)

/**
 * Gives [t] the owner's [name] (cut to 24); an unknown target gets its entry. A blank name takes the name away
 * from a shortcut (its entry goes if nothing else holds it) and changes nothing for a link, file or folder.
 */
fun RootdSettings.nameTarget(t: Target, name: String): RootdSettings {
    val n = cleanName(name)
    val old = target(t.id)
    if (old == null) return if (n.isEmpty()) this else addTarget(t.copy(name = n))
    if (n.isEmpty() && old.kind != TargetKind.SHORTCUT) return this
    return copy(targets = targets.map { if (it.id == t.id) it.copy(name = n) else it }).withoutIdle()
}

/** Puts [t] on a tile at the end, or takes its tile away; unchanged for a 7th target tile or a full list. */
fun RootdSettings.toggleTargetTile(t: Target): RootdSettings {
    val tile = TargetTile(t.id)
    if (tile in tiles) return copy(tiles = tiles - tile).withoutIdle()
    if (tiles.count { it is TargetTile } >= MAX_TARGET_TILES) return this
    val withEntry = if (target(t.id) == null) appendTarget(t) else this
    if (withEntry.target(t.id) == null) return this
    return withEntry.copy(tiles = withEntry.tiles + tile)
}

/** Drops the entry and its tile. */
fun RootdSettings.removeTarget(id: String): RootdSettings =
    copy(targets = targets.filterNot { it.id == id }, tiles = tiles.filterNot { it is TargetTile && it.targetId == id })

/** Package to the ids of the entries that are published shortcuts, for `LauncherApps.pinShortcuts`. */
fun RootdSettings.pinnedShortcutIds(): Map<String, List<String>> =
    targets.filter { it.kind == TargetKind.SHORTCUT }.groupBy({ it.pkg }, { it.shortcutId })
