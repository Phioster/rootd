package org.phioster.rootd.core

/** What the prompt shows while its query starts with `:` (spec 7.17). */
sealed interface CommandPanel {
    /** The command rows: [CommandInput.hits], the first one marked. */
    data class Commands(val input: CommandInput) : CommandPanel
    /** `:call <name>`: the contacts that match, dialled directly (may be empty: no contact). */
    data class Calls(val input: CommandInput, val hits: List<CallHit>) : CommandPanel
    /** `:call <name>` without the contacts permission: the one row `allow contacts`. */
    data object AllowContacts : CommandPanel
    /** `:call <name>` with the permission but no finished read yet (or one running): a dim `loading contacts` row. */
    data class LoadingContacts(val input: CommandInput) : CommandPanel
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
    /** Wait (briefly) for the contacts read, then decide again from the loaded list, as the rows will show it. */
    data object WaitForContacts : PromptCommand
    data object Spike : PromptCommand
}

/**
 * The prompt's command mode for [query]; null when the query is no command. A `:call` argument that is neither
 * blank nor a number ([dialable]) is a name: the contacts that match it, `allow contacts` without [contactsGranted],
 * or `loading contacts` while no read has finished or one is running ([contactsReady] false).
 */
fun commandPanel(query: String, contacts: List<Contact>, contactsGranted: Boolean, contactsReady: Boolean = true): CommandPanel? {
    if (query.trim() == ":spike") return CommandPanel.Spike
    val input = commandInput(query) ?: return null
    if (input.resolved?.id == CommandId.CALL && input.arg.isNotBlank() && dialable(input.arg) == null) {
        return when {
            !contactsGranted -> CommandPanel.AllowContacts
            !contactsReady -> CommandPanel.LoadingContacts(input)
            else -> CommandPanel.Calls(input, callHits(input.arg, contacts))
        }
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
    is CommandPanel.LoadingContacts -> PromptCommand.WaitForContacts
    CommandPanel.Spike -> PromptCommand.Spike
}

/** A tap on a command row. */
fun commandRowTap(spec: CommandSpec): PromptCommand = PromptCommand.Step(commandTap(spec))

/** How long Enter is ignored after a crash command was only written into the field (a fast double Enter). */
const val FILL_ENTER_GUARD_MS = 400L

/** Whether filling the field with [text] arms the Enter guard: only for `:crash` / `:crashloop` (full-only commands). */
fun fillArmsEnterGuard(text: String): Boolean = COMMANDS.any { it.fullOnly && text == ":${it.name}" }

/** An Enter at [nowMs] within [FILL_ENTER_GUARD_MS] after the guard was armed at [armedAtMs] (null: not armed) is ignored. */
fun enterTooSoon(armedAtMs: Long?, nowMs: Long): Boolean =
    armedAtMs != null && nowMs >= armedAtMs && nowMs - armedAtMs < FILL_ENTER_GUARD_MS
