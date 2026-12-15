package org.phioster.rootd.core

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

data class AppEntry(val label: String, val packageName: String, val activityName: String) {
    val key: String get() = "$packageName/$activityName"
    val displayName: String get() = label.trim().ifEmpty { packageName }
}

private val wordSeparators = charArrayOf(' ', '-', '_', '.')

/** 0 = Präfix, 1 = Wortanfang, 2 = enthält, 3 = Buchstabenfolge, null = kein Treffer. */
internal fun matchTier(name: String, q: String): Int? {
    if (name.startsWith(q)) return 0
    var i = name.indexOf(q)
    while (i > 0) {
        if (name[i - 1] in wordSeparators) return 1
        i = name.indexOf(q, i + 1)
    }
    if (name.contains(q)) return 2
    var from = 0
    for (c in q) {
        val at = name.indexOf(c, from)
        if (at < 0) return null
        from = at + 1
    }
    return 3
}

/**
 * The apps for [query], best match first. A [hidden] app is never in the result, blank query or not (owner
 * decision 2026-12-15; 0.4.1 found hidden apps by search): drawer, prompt and pickers never offer it; only
 * `settings → drawer → hidden apps` lists it, with `show`.
 */
fun rankApps(query: String, apps: List<AppEntry>, hidden: Set<String> = emptySet()): List<AppEntry> {
    val q = query.trim().lowercase(Locale.ROOT)
    val byName = compareBy<AppEntry>({ it.displayName.lowercase(Locale.ROOT) }, { it.key })
    if (q.isEmpty()) return apps.filter { it.key !in hidden }.sortedWith(byName)
    return apps
        .filter { it.key !in hidden }
        .mapNotNull { app -> matchTier(app.displayName.lowercase(Locale.ROOT), q)?.let { it to app } }
        .sortedWith(compareBy<Pair<Int, AppEntry>> { it.first }.thenBy(byName) { it.second })
        .map { it.second }
}

fun encodeApps(apps: List<AppEntry>): String = JSONArray().apply {
    apps.forEach { a ->
        put(JSONObject().put("label", a.label).put("package", a.packageName).put("activity", a.activityName))
    }
}.toString()

/** Tolerant like [decodeSettings]: anything unreadable yields an empty list or is skipped; a repeated key keeps the first. */
fun decodeApps(text: String?): List<AppEntry> {
    if (text.isNullOrBlank()) return emptyList()
    val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        runCatching {
            val o = arr.opt(i) as? JSONObject ?: return@runCatching null
            val label = o.opt("label") as? String ?: return@runCatching null
            val pkg = (o.opt("package") as? String)?.takeIf { it.isNotBlank() } ?: return@runCatching null
            val activity = (o.opt("activity") as? String)?.takeIf { it.isNotBlank() } ?: return@runCatching null
            AppEntry(label, pkg, activity)
        }.getOrNull()
    }.distinctBy { it.key }
}
