package org.phioster.rootd.core

import java.util.Locale

data class AppEntry(val label: String, val packageName: String, val activityName: String) {
    val key: String get() = "$packageName/$activityName"
    val displayName: String get() = label.trim().ifEmpty { packageName }
}

private val wordSeparators = charArrayOf(' ', '-', '_', '.')

/** 0 = Präfix, 1 = Wortanfang, 2 = enthält, 3 = Buchstabenfolge, null = kein Treffer. */
private fun matchTier(name: String, q: String): Int? {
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

fun rankApps(query: String, apps: List<AppEntry>, hidden: Set<String> = emptySet()): List<AppEntry> {
    val q = query.trim().lowercase(Locale.ROOT)
    val byName = compareBy<AppEntry>({ it.displayName.lowercase(Locale.ROOT) }, { it.key })
    if (q.isEmpty()) return apps.filter { it.key !in hidden }.sortedWith(byName)
    return apps
        .mapNotNull { app -> matchTier(app.displayName.lowercase(Locale.ROOT), q)?.let { it to app } }
        .sortedWith(compareBy<Pair<Int, AppEntry>> { it.first }.thenBy(byName) { it.second })
        .map { it.second }
}
