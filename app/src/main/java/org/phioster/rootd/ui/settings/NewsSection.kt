package org.phioster.rootd.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.FEED_CHECKING_LINE
import org.phioster.rootd.core.FeedFormPress
import org.phioster.rootd.core.NEWS_RESET_ARMED_MS
import org.phioster.rootd.core.NewsResetPress
import org.phioster.rootd.core.NewsSource
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.addNewsSource
import org.phioster.rootd.core.feedCheckLine
import org.phioster.rootd.core.feedFormPress
import org.phioster.rootd.core.newsResetAvailable
import org.phioster.rootd.core.newsResetLabel
import org.phioster.rootd.core.newsResetPress
import org.phioster.rootd.core.newsSourceGroups
import org.phioster.rootd.core.newsSourceHost
import org.phioster.rootd.core.newsTopicChoices
import org.phioster.rootd.core.removeNewsSource
import org.phioster.rootd.core.resetNewsSources
import org.phioster.rootd.core.toggleNewsSource
import org.phioster.rootd.ui.home.FormField
import org.phioster.rootd.ui.home.FormNote
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.term.TerminalToggle
import org.phioster.rootd.ui.theme.Term

private val NewsRowHeight = 48.dp

/**
 * The settings section `news` (spec 7.15): the switch `news page`, the sources under dim topic lines (each
 * row toggles its source at once; custom ones also have `[remove]`, at once), `[+ feed]` with its inline form,
 * and `[reset sources]` (only when there is something to reset; the one second tap of the app). Every change
 * calls `sourcesChanged()`. The repository is reached only from those actions, so opening the section loads
 * and fetches nothing; `[add]`'s check is the only request this section makes itself.
 */
@Composable
internal fun NewsSection(settings: RootdSettings, onChange: SettingsChange) {
    val app = LocalContext.current.applicationContext as RootdApp
    fun change(edit: (RootdSettings) -> RootdSettings) {
        onChange(edit)
        app.newsRepository.sourcesChanged()
    }
    var formOpen by remember { mutableStateOf(false) }

    TerminalToggle("news page", settings.newsEnabled, { v -> change { it.copy(newsEnabled = v) } })

    newsSourceGroups(settings.newsSources).forEach { group ->
        Text(
            group.topic,
            color = Term.InkDim,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        )
        group.sources.forEach { source ->
            SourceRow(
                source = source,
                onToggle = { change { it.toggleNewsSource(source.id) } },
                onRemove = { change { it.removeNewsSource(source.id) } },
            )
        }
    }

    if (formOpen) {
        FeedForm(
            settings = settings,
            onAdd = { source -> change { it.addNewsSource(source) } },
            onClose = { formOpen = false },
        )
    } else {
        TerminalButton(
            "+ feed",
            { formOpen = true },
            Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = NewsRowHeight),
        )
    }

    if (newsResetAvailable(settings.newsSources)) {
        var armedAt by remember { mutableLongStateOf(0L) }
        LaunchedEffect(armedAt) {
            if (armedAt > 0L) {
                delay(NEWS_RESET_ARMED_MS)
                armedAt = 0L
            }
        }
        val armed = armedAt > 0L
        TerminalButton(
            newsResetLabel(armed),
            {
                val now = System.currentTimeMillis()
                when (newsResetPress(armedAt, now)) {
                    NewsResetPress.ARM -> armedAt = now
                    NewsResetPress.RESET -> {
                        armedAt = 0L
                        change { it.resetNewsSources() }
                    }
                }
            },
            Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = NewsRowHeight),
            accent = if (armed) Term.Danger else Term.Ink,
        )
    }
}

/** One source: the whole row (≥ 48 dp) switches it; name, dim host, `[remove]` for a custom one, `[on]`/`[off]`. */
@Composable
private fun SourceRow(source: NewsSource, onToggle: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = NewsRowHeight).clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                source.name,
                color = if (source.enabled) Term.Ink else Term.InkDim,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                newsSourceHost(source.url),
                color = Term.InkDim,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (source.custom) {
            Spacer(Modifier.width(8.dp))
            TerminalButton("remove", onRemove, Modifier.heightIn(min = NewsRowHeight))
        }
        Spacer(Modifier.width(8.dp))
        // Same width for both labels, so nothing moves when the owner toggles.
        TerminalButton(
            if (source.enabled) "on" else "off",
            onToggle,
            Modifier.widthIn(min = 72.dp).heightIn(min = NewsRowHeight),
            accent = if (source.enabled) Term.Ink else Term.InkDim,
            filled = source.enabled,
        )
    }
}

/**
 * `[+ feed]` unfolded in place: `name`, the existing topics as chips (one tap fills the field), `topic` (free
 * text), `address` (`https://` is put in front when no scheme is typed), `[add]` `[cancel]`. The keyboard
 * opens only on a tap into a field; the field with the focus is kept above the keyboard. `[add]` refuses bad
 * input without a request, else closes the keyboard, shows `checking…` (fields read-only, a second tap does
 * nothing) and fetches the address once: `OK` adds the source and closes the form; anything else shows its
 * line and keeps the text. Back closes the form first; leaving it drops a running check.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FeedForm(settings: RootdSettings, onAdd: (NewsSource) -> Unit, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as RootdApp
    val current by rememberUpdatedState(settings)
    var name by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var line by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    fun close() {
        keyboard?.hide()
        focus.clearFocus()
        onClose()
    }
    BackHandler { close() }

    fun add() {
        when (val press = feedFormPress(name, topic, address, current.newsSources, checking)) {
            FeedFormPress.Ignore -> Unit
            is FeedFormPress.Refused -> line = press.line
            is FeedFormPress.Check -> {
                checking = true
                line = null
                keyboard?.hide()
                focus.clearFocus()
                scope.launch {
                    val result = try {
                        app.newsRepository.check(press.source.url)
                    } finally {
                        checking = false
                    }
                    val problem = feedCheckLine(result)
                    if (problem != null) {
                        line = problem
                        return@launch
                    }
                    // Decided again against the list as it is now (it may have changed during the check).
                    when (val again = feedFormPress(name, topic, address, current.newsSources, checking = false)) {
                        is FeedFormPress.Check -> {
                            onAdd(again.source)
                            onClose()
                        }
                        is FeedFormPress.Refused -> line = again.line
                        FeedFormPress.Ignore -> Unit
                    }
                }
            }
        }
    }

    // The form came in at the end of a long list: it scrolls into view.
    val formView = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        formView.bringIntoView()
    }

    Column(
        Modifier.fillMaxWidth().padding(top = 12.dp).bringIntoViewRequester(formView),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("add a feed", color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
        KeptInView {
            FormField(
                value = name,
                onValueChange = { name = it; line = null },
                placeholder = "name",
                lines = 1,
                danger = false,
                readOnly = checking,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            newsTopicChoices(settings.newsSources).forEach { t ->
                TerminalButton(
                    t,
                    { if (!checking) { topic = t; line = null } },
                    Modifier.heightIn(min = NewsRowHeight),
                    filled = topic.trim().lowercase() == t,
                )
            }
        }
        KeptInView {
            FormField(
                value = topic,
                onValueChange = { topic = it; line = null },
                placeholder = "topic",
                lines = 1,
                danger = false,
                readOnly = checking,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    imeAction = ImeAction.Next,
                ),
            )
        }
        KeptInView {
            FormField(
                value = address,
                onValueChange = { address = it; line = null },
                placeholder = "address",
                lines = 1,
                danger = false,
                readOnly = checking,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { add() }),
            )
        }
        when {
            checking -> Text(FEED_CHECKING_LINE, color = Term.InkDim, style = MaterialTheme.typography.bodySmall)
            else -> line?.let { FormNote(it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TerminalButton("add", { add() }, Modifier.heightIn(min = NewsRowHeight))
            TerminalButton("cancel", { close() }, Modifier.heightIn(min = NewsRowHeight))
        }
    }
}

/**
 * Keeps a field above the keyboard: while it has the focus it is brought into view again whenever the
 * keyboard's height changes (the settings list is padded by it), so the field is never hidden behind it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeptInView(content: @Composable () -> Unit) {
    val view = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, imeBottom) {
        if (focused) {
            withFrameNanos { } // laid out with the new padding by then
            view.bringIntoView()
        }
    }
    Box(Modifier.fillMaxWidth().bringIntoViewRequester(view).onFocusChanged { focused = it.hasFocus }) {
        content()
    }
}
