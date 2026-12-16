package org.phioster.rootd.core

/** The settings screen's sections, top to bottom (spec 7.12). */
enum class SettingsSection { THEME, TILES, DOCK, SHORTCUTS, DRAWER, HOME, CLAUDE, NEWS, BACKUP, SYSTEM }

/** The section's row title: `CLAUDE` is shown as `glenn` (7.19), every other as its name in lowercase. */
val SettingsSection.label: String
    get() = if (this == SettingsSection.CLAUDE) "glenn" else name.lowercase()

/** The short state shown on the right of a closed section's row (`japan neon`, `6 shown`, `4 apps`, …). */
fun sectionSummary(
    section: SettingsSection,
    settings: RootdSettings,
    paletteLabel: String,
    layout: HomeLayout,
    isHomeApp: Boolean,
    version: String,
    stateCount: Int = 0,
): String = when (section) {
    SettingsSection.THEME -> paletteLabel.lowercase() +
        if (settings.backgroundMode == BackgroundMode.PRESET) "" else ", ${settings.backgroundMode.id}"
    SettingsSection.TILES -> if (settings.tiles.isEmpty()) "none" else "${settings.tiles.size} shown"
    SettingsSection.DOCK -> when (settings.dock.size) {
        0 -> "empty"
        1 -> "1 app"
        else -> "${settings.dock.size} apps"
    }
    SettingsSection.SHORTCUTS -> if (settings.targets.isEmpty()) "none" else "${settings.targets.size} own"
    SettingsSection.DRAWER -> when {
        !settings.drawerIcons -> "list"
        settings.tintIcons -> "icons, tinted"
        else -> "icons"
    }
    SettingsSection.HOME -> plural(layout.pageCount, "page") + ", " + plural(layout.items.size, "item")
    SettingsSection.CLAUDE -> if (settings.claudePins.isEmpty()) "none pinned" else "${settings.claudePins.size} pinned"
    SettingsSection.NEWS -> if (!settings.newsEnabled) "off" else plural(settings.newsSources.count { it.enabled }, "source")
    SettingsSection.BACKUP -> backupSummary(stateCount)
    SettingsSection.SYSTEM -> (if (isHomeApp) "home app" else "not home app") + ", v$version"
}

private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

/** A row of the settings section `glenn`: a pinned entry and its name. */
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

/** The Termux state line of the settings section `glenn`: `ready` only on a list received in this process. */
fun claudeTermuxLine(problem: ClaudeProblem?, loading: Boolean, fresh: Boolean): String = when {
    loading -> "checking…"
    problem != null -> problem.line
    fresh -> "ready"
    else -> "not checked"
}

// --- the settings section `news` (spec 7.15, plan 4 task 6)

/** One topic of the settings section `news`: a dim topic line and its sources, on or off. */
data class NewsSourceGroup(val topic: String, val sources: List<NewsSource>)

/** Every topic of [sources] (on or off): [NEWS_TOPICS] order first, other topics in order of appearance. */
fun newsTopicChoices(sources: List<NewsSource>): List<String> =
    NEWS_TOPICS + sources.map { it.topic }.distinct().filter { it !in NEWS_TOPICS }

/**
 * All sources grouped by topic in [newsTopicChoices] order, each group in the sources' order. Switching a
 * source off moves nothing: the list keeps its shape while the owner toggles.
 */
fun newsSourceGroups(sources: List<NewsSource>): List<NewsSourceGroup> {
    val byTopic = sources.groupBy { it.topic }
    return newsTopicChoices(sources).mapNotNull { t -> byTopic[t]?.let { NewsSourceGroup(t, it) } }
}

/** `[reset sources]` is shown only when it would change something: a custom feed, a default off or missing. */
fun newsResetAvailable(sources: List<NewsSource>): Boolean =
    sources.any { it.custom || !it.enabled } || DEFAULT_NEWS_SOURCES.any { d -> sources.none { it.id == d.id } }

/** How long `[tap again to reset]` waits for its second tap. */
const val NEWS_RESET_ARMED_MS = 3_000L

enum class NewsResetPress { ARM, RESET }

/** A tap on the reset button: [RESET] within 3 s of the tap that armed it ([armedAtMs], 0 = not armed). */
fun newsResetPress(armedAtMs: Long, nowMs: Long): NewsResetPress =
    if (armedAtMs > 0L && nowMs >= armedAtMs && nowMs - armedAtMs < NEWS_RESET_ARMED_MS) NewsResetPress.RESET
    else NewsResetPress.ARM

fun newsResetLabel(armed: Boolean): String = if (armed) "tap again to reset" else "reset sources"

const val FEED_CHECKING_LINE = "checking…"
private const val FEED_NEEDED = "name, topic and address needed"
private const val FEED_BAD_ADDRESS = "address must start with https://"

private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

/** The address field as used: trimmed, `https://` put in front when no scheme was typed. */
fun feedAddress(raw: String): String {
    val a = raw.trim()
    return if (a.isEmpty() || SCHEME.containsMatchIn(a)) a else "https://$a"
}

/** What `[add]` of `[+ feed]` does. */
sealed interface FeedFormPress {
    /** A check is running: a second tap does nothing. */
    data object Ignore : FeedFormPress
    /** Refused before any network call; [line] is shown in the form. */
    data class Refused(val line: String) : FeedFormPress
    /** Fetch [Check.source]'s address once; on `OK` it is added. */
    data class Check(val source: NewsSource) : FeedFormPress
}

/** Decides `[add]` from the three fields against the [existing] sources (also used again right before adding). */
fun feedFormPress(name: String, topic: String, address: String, existing: List<NewsSource>, checking: Boolean): FeedFormPress {
    if (checking) return FeedFormPress.Ignore
    val url = feedAddress(address)
    if (name.isBlank() || topic.isBlank() || url.isEmpty()) return FeedFormPress.Refused(FEED_NEEDED)
    if (cleanSourceTopic(topic) == "all") return FeedFormPress.Refused("topic all is taken")
    return when (val r = newSource(name, topic, url, existing)) {
        is NewSourceResult.Added -> FeedFormPress.Check(r.source)
        NewSourceResult.Invalid ->
            FeedFormPress.Refused(if (cleanSourceLabels(name, topic) == null) FEED_NEEDED else FEED_BAD_ADDRESS)
        NewSourceResult.Duplicate -> FeedFormPress.Refused("already in the list")
        NewSourceResult.TooMany -> FeedFormPress.Refused("too many feeds")
    }
}

/** The form's line after the check; null for `OK` (the source is added and the form closes). */
fun feedCheckLine(check: FeedCheck): String? = when (check) {
    FeedCheck.OK -> null
    FeedCheck.NOT_A_FEED -> "not a feed"
    FeedCheck.UNREACHABLE -> "not reachable"
    FeedCheck.BAD_ADDRESS -> FEED_BAD_ADDRESS
}
