package org.phioster.rootd.core

/** What the prompt shows while its query starts with `:` (spec 7.17). */
sealed interface CommandPanel {
    /** The command rows: [CommandInput.hits], the first one marked. */
    data class Commands(val input: CommandInput) : CommandPanel
    /** `:call <name>`: the contacts that match, dialled directly (may be empty: no contact). */
    data class Calls(val input: CommandInput, val hits: List<CallHit>) : CommandPanel
    /** `:call <name>` without the contacts permission: the one row `allow contacts`. */
    data object AllowContacts : CommandPanel
    /** The 0.5.0 device spike's panel, for the exact text `:spike` only; not a command of the table (Task 9 removes it). */
    data object Spike : CommandPanel
}

/** What Enter or a tap on a row does in command mode. */
sealed interface PromptCommand {
    data class Step(val step: CommandStep) : PromptCommand
    /** Dial this contact's number directly (`:call` only). */
    data class Call(val hit: CallHit) : PromptCommand
    /** Ask for the contacts permission (or open RootD's app page when Android will not ask). */
    data object AskContacts : PromptCommand
    data object Spike : PromptCommand
}

/**
 * The prompt's command mode for [query]; null when the query is no command. A `:call` argument that is neither
 * blank nor a number ([dialable]) is a name: the contacts that match it, or `allow contacts` without [contactsGranted].
 */
fun commandPanel(query: String, contacts: List<Contact>, contactsGranted: Boolean): CommandPanel? {
    if (query.trim() == ":spike") return CommandPanel.Spike
    val input = commandInput(query) ?: return null
    if (input.resolved?.id == CommandId.CALL && input.arg.isNotBlank() && dialable(input.arg) == null) {
        return if (contactsGranted) CommandPanel.Calls(input, callHits(input.arg, contacts)) else CommandPanel.AllowContacts
    }
    return CommandPanel.Commands(input)
}

/**
 * Enter: the top contact of `:call <name>` is dialled; with none, `:call` runs with the name (and says `no contact:`);
 * every other case is [commandEnter].
 */
fun commandSubmit(panel: CommandPanel): PromptCommand = when (panel) {
    is CommandPanel.Commands -> PromptCommand.Step(commandEnter(panel.input))
    is CommandPanel.Calls -> panel.hits.firstOrNull()?.let { PromptCommand.Call(it) } ?: PromptCommand.Step(commandEnter(panel.input))
    CommandPanel.AllowContacts -> PromptCommand.AskContacts
    CommandPanel.Spike -> PromptCommand.Spike
}

/** A tap on a command row. */
fun commandRowTap(spec: CommandSpec): PromptCommand = PromptCommand.Step(commandTap(spec))
