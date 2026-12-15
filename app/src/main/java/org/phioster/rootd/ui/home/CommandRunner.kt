package org.phioster.rootd.ui.home

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.phioster.rootd.LockService
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.CallHit
import org.phioster.rootd.core.CommandId
import org.phioster.rootd.core.Contact
import org.phioster.rootd.core.TermuxOutcome
import org.phioster.rootd.core.alarmLine
import org.phioster.rootd.core.TypedCall
import org.phioster.rootd.core.typedCall
import org.phioster.rootd.core.parseAlarmTime
import org.phioster.rootd.core.parseTimerMinutes
import org.phioster.rootd.core.wifiRestartLine
import org.phioster.rootd.data.TermuxBridge

private const val TAG = "CommandRunner"
private const val YT_PACKAGE = "app.morphe.android.youtube"
private const val SP_PACKAGE = "com.spotify.music"
private const val TERMUX_API_PACKAGE = "com.termux.api"
private const val SHOT_DELAY_MS = 450L
private const val WIFI_BRIDGE_TIMEOUT_MS = 20_000L
/** After the script: Android is asked every [WIFI_POLL_MS] until Wi-Fi is on, for at most [WIFI_POLL_TOTAL_MS]. */
private const val WIFI_POLL_MS = 500L
private const val WIFI_POLL_TOTAL_MS = 5_000L

/** One `:wifi restart` per process at a time (also across a recreated activity). */
private val wifiRestartRunning = AtomicBoolean(false)

/** Lines that confirm, drawn in the ink; every other line of `:wifi restart` is a refusal. */
private val WIFI_OK_LINES = setOf("wifi back on", "wifi is on", "wifi restart sent")

/**
 * Runs the prompt's commands (spec 7.17). Every branch is inside its own catch: [run] never throws and says one line
 * or nothing. [say]: the line and whether it confirms (ink) or refuses (red). [requestCall] asks Android for
 * CALL_PHONE; the answer comes back through [callAnswered]. Built by [rememberCommandRunner].
 */
internal class CommandRunner(
    private val context: Context,
    private val app: RootdApp,
    private val say: (String, Boolean) -> Unit,
    private val openSettings: () -> Unit,
    private val openClaude: () -> Unit,
    private val openNews: () -> Unit,
    private val requestCall: (String) -> Boolean,
) {
    fun run(id: CommandId, arg: String) {
        try {
            when (id) {
                CommandId.WIFI -> wifiPanel()
                CommandId.WIFI_RESTART -> wifiRestart()
                CommandId.BT -> bluetooth()
                CommandId.TORCH -> torch()
                CommandId.LOCK -> lock()
                CommandId.SHOT -> shot()
                CommandId.POWER -> power()
                CommandId.TIMER -> timer(arg)
                CommandId.ALARM -> alarm(arg)
                // Typed text never dials: a number only opens the dial pad with exactly it (owner's decision 2026-12-15).
                CommandId.CALL -> when (val t = typedCall(arg)) {
                    is TypedCall.OpenDialer -> dial(t.number)
                    is TypedCall.NoContact -> say(t.line, false)
                }
                CommandId.MAPS -> maps(arg)
                CommandId.YT -> firstThatStarts(youtubeForms(arg), "nothing opens youtube")
                CommandId.SP -> firstThatStarts(spotifyForms(arg), "nothing opens spotify")
                CommandId.WEB -> webSearch(context, arg)
                CommandId.CLAUDE -> openClaude()
                CommandId.NEWS -> openNews()
                CommandId.SETTINGS -> openSettings()
                // The prompt throws these itself, a moment after closing the keyboard (PromptLine); never here.
                CommandId.CRASH, CommandId.CRASHLOOP -> Unit
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "command $id failed: ${t.javaClass.name}")
        }
    }

    /**
     * A contact chosen behind `:call` (its written-out name + Enter, or a tap on its row): dialled directly. A hit
     * not made for dialling ([CallHit.direct] false: the plain search's) only ever opens the dial pad.
     */
    fun directCall(hit: CallHit) {
        try {
            if (hit.direct) callContact(hit.number.number) else dial(hit.number.number)
        } catch (t: Throwable) {
            Log.w(TAG, "call failed: ${t.javaClass.name}")
        }
    }

    /** Android's answer to the CALL_PHONE question for [number]: the call goes out now, or the dialler opens with it. */
    fun callAnswered(number: String, granted: Boolean) {
        try {
            if (granted) startCall(number) else dial(number)
        } catch (t: Throwable) {
            Log.w(TAG, "call failed: ${t.javaClass.name}")
        }
    }

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: RuntimeException) {
        // SecurityException, a broken receiving app: the next form is tried, the owner gets the failure line.
        Log.w(TAG, "refused: ${intent.action} ${e.javaClass.name}")
        false
    }

    private fun startOrSay(intent: Intent, failure: String) {
        if (!start(intent)) say(failure, false)
    }

    private fun wifiPanel() {
        if (!start(Intent(Settings.Panel.ACTION_WIFI))) startOrSay(Intent(Settings.ACTION_WIFI_SETTINGS), "no wifi settings")
    }

    private fun bluetooth() = startOrSay(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "no bluetooth settings")

    private fun wifiRestart() {
        if (!wifiRestartRunning.compareAndSet(false, true)) {
            say("wifi restart is running", false)
            return
        }
        // From here on the guard is released on every path: by the coroutine's finally once it runs, or below when
        // the line or the launch itself failed.
        var handedOver = false
        try {
            say("wifi restarting…", true)
            app.appScope.launch { wifiRestartRun() }
            handedOver = true
        } finally {
            if (!handedOver) wifiRestartRunning.set(false)
        }
    }

    private suspend fun wifiRestartRun() {
        try {
            val bridge = app.termuxBridge
            val installed = withContext(Dispatchers.IO) { bridge.installed }
            val permission = withContext(Dispatchers.IO) { bridge.permissionGranted }
            val api = withContext(Dispatchers.IO) { packageInstalled(TERMUX_API_PACKAGE) }
            var outcome: TermuxOutcome? = null
            var wifiOn: Boolean? = null
            if (installed && permission && api) {
                outcome = withContext(Dispatchers.IO) {
                    bridge.run(listOf("wifi-restart"), WIFI_BRIDGE_TIMEOUT_MS, TermuxBridge.SYS_SCRIPT)
                }
                // Android has the last word: the script's answer only says a command was sent.
                wifiOn = wifiOnAfterRestart()
            }
            val line = wifiRestartLine(installed, permission, api, outcome, wifiOn)
            say(line, line in WIFI_OK_LINES)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "wifi restart failed: ${t.javaClass.name}")
            say("wifi restart failed", false)
        } finally {
            wifiRestartRunning.set(false)
        }
    }

    /**
     * Asks Android every 500 ms, for up to 5 s, until Wi-Fi is on. At the end `ENABLING` counts as on (it is coming
     * back), `DISABLED`/`DISABLING` as off; a state that cannot be read is null (`wifi restart sent`).
     */
    private suspend fun wifiOnAfterRestart(): Boolean? {
        val wifi = runCatching { context.getSystemService(WifiManager::class.java) }.getOrNull() ?: return null
        fun state(): Int? = runCatching { wifi.wifiState }.getOrNull()
        var waited = 0L
        while (true) {
            val now = withContext(Dispatchers.IO) { state() }
            if (now == WifiManager.WIFI_STATE_ENABLED) return true
            if (waited >= WIFI_POLL_TOTAL_MS) {
                return when (now) {
                    WifiManager.WIFI_STATE_ENABLING -> true
                    WifiManager.WIFI_STATE_DISABLED, WifiManager.WIFI_STATE_DISABLING -> false
                    else -> null
                }
            }
            delay(WIFI_POLL_MS)
            waited += WIFI_POLL_MS
        }
    }

    private fun packageInstalled(pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun torch() {
        app.appScope.launch {
            val line = try {
                withContext(Dispatchers.IO) { app.torch.toggle() }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "torch failed: ${t.javaClass.name}")
                "flashlight busy"
            }
            line?.let { say(it, false) }
        }
    }

    /** As the double tap does when the service is off: Android's accessibility settings, no question. */
    private fun accessibilitySettings(failure: String) =
        startOrSay(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), failure)

    private fun lock() {
        if (!LockService.isConnected) accessibilitySettings("lock failed")
        else if (!LockService.lock()) say("lock failed", false)
    }

    /** The prompt clears and closes the keyboard right after this; the picture is taken once that is gone. */
    private fun shot() {
        if (!LockService.isConnected) {
            accessibilitySettings("screenshot failed")
            return
        }
        app.appScope.launch {
            delay(SHOT_DELAY_MS)
            if (!LockService.screenshot()) say("screenshot failed", false)
        }
    }

    private fun power() {
        if (!LockService.isConnected) accessibilitySettings("power menu failed")
        else if (!LockService.powerMenu()) say("power menu failed", false)
    }

    private fun timer(arg: String) {
        val minutes = parseTimerMinutes(arg) ?: return say("usage: :timer 1-1440", false)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (start(intent)) say("timer: $minutes min", true) else say("no clock app", false)
    }

    private fun alarm(arg: String) {
        val (hour, minute) = parseAlarmTime(arg) ?: return say("usage: :alarm 7:30", false)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (start(intent)) say(alarmLine(hour, minute), true) else say("no clock app", false)
    }

    /** `tel:` built with [Uri.fromParts], so a `#` stays part of the number (an MMI code) and is no fragment. */
    private fun tel(number: String): Uri = Uri.fromParts("tel", number, null)

    private fun callGranted() =
        context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /**
     * A chosen contact's stored number (the only way to [Intent.ACTION_CALL]): dials directly with CALL_PHONE; without it
     * Android is asked first ([callAnswered]), never a dead end. Typed digits never get here.
     */
    private fun callContact(number: String) {
        if (callGranted()) startCall(number)
        else if (!requestCall(number)) dial(number)
    }

    private fun startCall(number: String) {
        // Refused (an emergency number, a permission taken back meanwhile): the dialler with the number instead.
        val sent = try {
            context.startActivity(Intent(Intent.ACTION_CALL, tel(number)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: RuntimeException) {
            false
        }
        if (!sent) dial(number)
    }

    private fun dial(number: String) = startOrSay(Intent(Intent.ACTION_DIAL, tel(number)), "no phone app")

    private fun maps(arg: String) {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(arg)))
        if (start(geo)) return
        val web = Uri.parse("https://www.google.com/maps/search/").buildUpon()
            .appendQueryParameter("api", "1").appendQueryParameter("query", arg).build()
        startOrSay(Intent(Intent.ACTION_VIEW, web), "no maps app")
    }

    /** Spike result G4: the search address in YouTube Morphe, then the same address in whatever takes it. */
    private fun youtubeForms(arg: String): List<Intent> {
        val uri = Uri.parse("https://www.youtube.com/results").buildUpon().appendQueryParameter("search_query", arg).build()
        return listOf(Intent(Intent.ACTION_VIEW, uri).setPackage(YT_PACKAGE), Intent(Intent.ACTION_VIEW, uri))
    }

    /** Spike result G4: `spotify:search:` in Spotify, then the web player's search address. */
    private fun spotifyForms(arg: String): List<Intent> = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(arg))).setPackage(SP_PACKAGE),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/" + Uri.encode(arg))),
    )

    private fun firstThatStarts(forms: List<Intent>, failure: String) {
        if (forms.none { start(it) }) say(failure, false)
    }
}

/** What the home screen needs for the prompt's commands; see [rememberCommandRunner]. */
internal class CommandActions(
    val runner: CommandRunner,
    /** The address book once used, else empty; a stable instance between reads. */
    val contacts: List<Contact>,
    val contactsGranted: Boolean,
    /** A contacts read has finished and none is running (else `:call <name>` shows `loading contacts`). */
    val contactsReady: Boolean,
    /** `:call <name>` is typed: the first read starts now if none was done (the owner's own action). */
    val needContacts: () -> Unit,
    /** Whether YouTube Morphe is installed (`:yt`'s hint); true until the prompt's first focus looked. */
    val morpheInstalled: Boolean,
    /** `allow contacts`: Android's question, or RootD's app page once Android will not ask any more. */
    val askContacts: () -> Unit,
    /** The prompt gained focus: contacts are read by their own rule (granted only). */
    val promptFocused: () -> Unit,
)

/**
 * The commands' runner with its two permission launchers (READ_CONTACTS for `allow contacts`, CALL_PHONE for the
 * first `:call`). Registers launchers, so call it unconditionally. Touches the contacts only after the owner's
 * action: the prompt's focus with the permission granted, or the grant itself.
 */
@Composable
internal fun rememberCommandRunner(
    app: RootdApp,
    say: (String, Boolean) -> Unit,
    openSettings: () -> Unit,
    openClaude: () -> Unit,
    openNews: () -> Unit,
): CommandActions {
    val context = LocalContext.current
    val latestSay by rememberUpdatedState(say)
    val latestSettings by rememberUpdatedState(openSettings)
    val latestClaude by rememberUpdatedState(openClaude)
    val latestNews by rememberUpdatedState(openNews)

    fun contactsAllowed() = runCatching {
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    var contactsGranted by remember { mutableStateOf(contactsAllowed()) }
    var contactsUsed by remember { mutableStateOf(false) }
    // Asked once and refused: when Android will not ask any more, the next tap opens RootD's app page.
    var contactsRefused by remember { mutableStateOf(false) }
    var morpheInstalled by remember { mutableStateOf(true) }
    // The number waiting for Android's answer to the CALL_PHONE question; kept across a recreated activity.
    var pendingCall by rememberSaveable { mutableStateOf<String?>(null) }

    fun grantedNow() {
        contactsUsed = true
        app.contactsSource.grantedNow()
    }

    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsGranted = granted
        if (granted) {
            grantedNow()
        } else {
            contactsRefused = true
            // Android will not ask again: say what the next tap does.
            val rationale = (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS) ?: false
            if (!rationale) latestSay("contacts denied: tap again for settings", false)
        }
    }

    /** The permission is gone (taken back in the settings): the read list goes too, so no call hit stays. */
    fun revoked() {
        contactsGranted = false
        if (contactsUsed) app.contactsSource.clear()
    }
    // The runner, for the call launcher's answer (the launcher is registered before the runner exists).
    val runnerBox = remember { arrayOfNulls<CommandRunner>(1) }
    val callLauncher: ManagedActivityResultLauncher<String, Boolean> =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val number = pendingCall
            pendingCall = null
            if (number != null) runnerBox[0]?.callAnswered(number, granted)
        }
    val runner = remember(context, app) {
        CommandRunner(
            context = context,
            app = app,
            say = { text, ok -> latestSay(text, ok) },
            openSettings = { latestSettings() },
            openClaude = { latestClaude() },
            openNews = { latestNews() },
            requestCall = { number ->
                pendingCall = number
                runCatching { callLauncher.launch(Manifest.permission.CALL_PHONE) }
                    .onFailure { pendingCall = null; Log.w(TAG, "could not ask for the call permission: ${it.javaClass.name}") }
                    .isSuccess
            },
        )
    }
    runnerBox[0] = runner

    // Back from RootD's app page (or anywhere): the permission may have changed meanwhile.
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = contactsAllowed()
                if (now && !contactsGranted && contactsRefused) grantedNow()
                if (now) contactsGranted = true else revoked()
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val contacts = if (contactsUsed) app.contactsSource.contacts.collectAsState().value else emptyList()
    val contactsReady = if (contactsUsed) app.contactsSource.ready.collectAsState().value else false
    return CommandActions(
        runner = runner,
        contacts = contacts,
        contactsGranted = contactsGranted,
        contactsReady = contactsReady,
        needContacts = {
            if (contactsAllowed()) {
                contactsUsed = true
                app.contactsSource.callUsed()
            } else {
                revoked()
            }
        },
        morpheInstalled = morpheInstalled,
        askContacts = {
            val activity = context as? Activity
            val rationale = activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS) ?: false
            if (contactsRefused && !rationale) {
                openAppDetails(context)
            } else {
                runCatching { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }
                    .onFailure { openAppDetails(context) }
            }
        },
        promptFocused = {
            if (contactsAllowed()) {
                contactsGranted = true
                contactsUsed = true
                app.contactsSource.promptFocused()
            } else {
                revoked()
            }
            app.appScope.launch {
                morpheInstalled = withContext(Dispatchers.IO) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageInfo(YT_PACKAGE, 0)
                        true
                    }.getOrDefault(false)
                }
            }
        },
    )
}
