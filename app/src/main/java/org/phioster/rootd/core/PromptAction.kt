package org.phioster.rootd.core

sealed interface PromptAction {
    data class Launch(val app: AppEntry) : PromptAction
    data class WebSearch(val query: String) : PromptAction
    data class Open(val hit: Hit) : PromptAction
    data object None : PromptAction
}

fun resolvePrompt(query: String, ranked: List<AppEntry>): PromptAction {
    val q = query.trim()
    if (q.isEmpty()) return PromptAction.None
    return ranked.firstOrNull()?.let { PromptAction.Launch(it) } ?: PromptAction.WebSearch(q)
}

/** ":crash" -> "crash" (lowercase); null when there is no leading colon or no name after it. */
fun parseCommand(query: String): String? {
    val q = query.trim()
    if (!q.startsWith(":")) return null
    return q.substring(1).trim().lowercase(java.util.Locale.ROOT).ifEmpty { null }
}

/** Enter on the mixed hits: an app launches as before, anything else opens; no hit searches the web; blank does nothing. */
fun resolveHits(query: String, hits: List<Hit>): PromptAction {
    val q = query.trim()
    if (q.isEmpty()) return PromptAction.None
    return when (val top = hits.firstOrNull()) {
        null -> PromptAction.WebSearch(q)
        is AppHit -> PromptAction.Launch(top.app)
        else -> PromptAction.Open(top)
    }
}

/**
 * Whether the long-pressed [held] hit still exists (by key) among the owner's [targets] or the apps' [published]
 * shortcuts: the whole lists, not the four shown rows, so a hit pushed down by new ones keeps the hold panel. A reload
 * that drops it closes the panel.
 */
fun heldStillThere(held: Hit, targets: List<Target>, published: List<Published>): Boolean =
    targets.any { it.id == held.key } || published.any { it.targetId == held.key }

/**
 * The caller's [message] drawn over the command rows: only while the field holds exactly the text it held when the
 * message came ([typedWhenSaid]). Once the owner types on, a stale line is not drawn there (it times out by itself).
 */
fun callerLineOverRows(message: String?, typedWhenSaid: String?, query: String): String? =
    message?.takeIf { query.isNotEmpty() && query == typedWhenSaid }
