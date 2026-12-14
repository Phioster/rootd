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
