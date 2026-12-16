package org.phioster.rootd.ui.settings

import android.app.role.RoleManager
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.RootdSettings
import org.phioster.rootd.core.SettingsSection
import org.phioster.rootd.core.label
import org.phioster.rootd.core.sectionSummary
import org.phioster.rootd.ui.term.AccordionBody
import org.phioster.rootd.ui.term.AccordionGap
import org.phioster.rootd.ui.term.AccordionRow
import org.phioster.rootd.ui.term.TerminalButton
import org.phioster.rootd.ui.term.scrollOpenedToTop
import org.phioster.rootd.ui.theme.Term
import org.phioster.rootd.ui.theme.paletteById

/** Whether RootD currently is the home app, and how to ask for it. Re-checked whenever the activity resumes. */
class HomeRole(val held: Boolean, val request: () -> Unit)

private fun isHomeRoleHeld(context: Context): Boolean = runCatching {
    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
}.getOrDefault(true) // when the question cannot be asked, do not nag

@Composable
fun rememberHomeRole(): HomeRole {
    val context = LocalContext.current
    var held by remember { mutableStateOf(isHomeRoleHeld(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        held = isHomeRoleHeld(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) held = isHomeRoleHeld(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return remember(held) {
        HomeRole(held) {
            runCatching {
                val intent = context.getSystemService(RoleManager::class.java)
                    .createRequestRoleIntent(RoleManager.ROLE_HOME)
                launcher.launch(intent)
            }.onFailure { Log.w("SettingsScreen", "could not request the home role", it) }
        }
    }
}

/** How long `[really reset?]` waits for its second tap. */
private const val RESET_ARMED_MS = 4_000L

/**
 * Settings as an accordion (spec 7.12): the title with `close`, then one filled row per [SettingsSection]
 * (drawn chevron, name, its summary dimmed on the right while closed). A tap on a row opens it, its content
 * in a filled block right under it, and closes the one open before; a tap on the open row closes it. All
 * closed whenever settings open (nothing kept); changing a setting leaves the open section open. The opened
 * row scrolls to the top. Back closes settings at once, whatever is open (spec 7.13).
 *
 * `[really reset?]` goes back to `[reset home layout]` after [RESET_ARMED_MS], when its section closes, and
 * on any touch in settings that is not on that button; `news`'s `[tap again to reset]` the same way (3 s).
 */
@Composable
fun SettingsScreen(
    settings: RootdSettings,
    apps: List<AppEntry>,
    layout: HomeLayout,
    onChange: ((RootdSettings) -> RootdSettings) -> Unit,
    onResetLayout: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val homeRole = rememberHomeRole()
    fun nameOf(key: String) = apps.firstOrNull { it.key == key }?.displayName ?: key
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val paletteLabel = paletteById(settings.paletteId).label
    val app = context.applicationContext as RootdApp
    LaunchedEffect(Unit) {
        app.liftPicturePauseIfDue()
        app.backups.refresh()
    }
    val states by app.backups.states.collectAsState()
    val safeStart = app.picturesPaused.collectAsState().value

    var open by remember { mutableStateOf<SettingsSection?>(null) }
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            delay(RESET_ARMED_MS)
            armed = false
        }
    }
    LaunchedEffect(open) { if (open != SettingsSection.HOME) armed = false }
    // `[tap again to reset]` of `news`: when it was armed (0 = not); its 3 s run out in NewsSection.
    var newsArmedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(open) { if (open != SettingsSection.NEWS) newsArmedAt = 0L }
    // Where this screen and the reset buttons are, for telling a touch on such a button from any other.
    val screenAt = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val resetAt = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val newsResetAt = remember { arrayOfNulls<LayoutCoordinates>(1) }

    val listState = rememberLazyListState()
    LaunchedEffect(open) {
        val section = open ?: return@LaunchedEffect
        listState.scrollOpenedToTop(section.ordinal + 1) // after the title item
    }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { screenAt[0] = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val screen = screenAt[0]
                    fun on(button: LayoutCoordinates?): Boolean {
                        val b = button?.takeIf { it.isAttached } ?: return false
                        return screen != null && screen.localBoundingBoxOf(b).contains(down.position)
                    }
                    if (!on(resetAt[0])) armed = false
                    if (!on(newsResetAt[0])) newsArmedAt = 0L
                }
            }
            .background(Term.Background)
            .pointerInput(Unit) { detectTapGestures { } } // nothing below this screen may react
            .systemBarsPadding()
            .imePadding(), // a field of `[+ feed]` stays above the keyboard
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(AccordionGap),
        ) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "> settings",
                        color = Term.Ink,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TerminalButton("close", onClose)
                }
            }
            items(SettingsSection.values().toList(), key = { it.name }) { section ->
                val isOpen = open == section
                Column {
                    AccordionRow(
                        chevron = isOpen,
                        fill = if (isOpen) Term.SurfaceHi else Term.Surface,
                        onTap = { open = if (isOpen) null else section },
                    ) {
                        Text(
                            section.label,
                            color = Term.Ink,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (!isOpen) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                sectionSummary(section, settings, paletteLabel, layout, homeRole.held, version, stateCount = states.size),
                                color = Term.InkDim,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    AccordionBody(visible = isOpen) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(Term.Surface, RectangleShape)
                                .padding(12.dp),
                        ) {
                            when (section) {
                                SettingsSection.THEME -> ThemeSection(settings, onChange)
                                SettingsSection.TILES -> TilesSection(settings, onChange)
                                SettingsSection.DOCK -> DockSection(settings, ::nameOf, onChange)
                                SettingsSection.SHORTCUTS -> ShortcutsSection(settings, onChange, homeRole)
                                SettingsSection.DRAWER -> DrawerSection(settings, ::nameOf, onChange)
                                SettingsSection.HOME -> HomeSection(
                                    settings = settings,
                                    onChange = onChange,
                                    layout = layout,
                                    armed = armed,
                                    onArmedChange = { armed = it },
                                    onReset = onResetLayout,
                                    buttonModifier = Modifier.onGloballyPositioned { resetAt[0] = it },
                                )
                                SettingsSection.CLAUDE -> ClaudeSection(settings, onChange)
                                SettingsSection.NEWS -> NewsSection(
                                    settings = settings,
                                    onChange = onChange,
                                    resetArmedAt = newsArmedAt,
                                    onResetArmedAt = { newsArmedAt = it },
                                    resetModifier = Modifier.onGloballyPositioned { newsResetAt[0] = it },
                                )
                                SettingsSection.BACKUP -> BackupSection(app.backups, safeStart, onClose)
                                SettingsSection.SYSTEM -> SystemSection(homeRole, version)
                            }
                        }
                    }
                }
            }
        }
    }
}
