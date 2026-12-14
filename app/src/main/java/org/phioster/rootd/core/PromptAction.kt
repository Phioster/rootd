package org.phioster.rootd.core

sealed interface PromptAction {
    data class Launch(val app: AppEntry) : PromptAction
    data class WebSearch(val query: String) : PromptAction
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
