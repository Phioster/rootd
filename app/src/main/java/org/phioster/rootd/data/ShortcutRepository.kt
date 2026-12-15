package org.phioster.rootd.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.PinItemRequest
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.phioster.rootd.core.MAX_SHORTCUTS
import org.phioster.rootd.core.MAX_SHORTCUTS_PER_APP
import org.phioster.rootd.core.MAX_SHORTCUT_ID
import org.phioster.rootd.core.MAX_TARGETS
import org.phioster.rootd.core.OpenResult
import org.phioster.rootd.core.PinOutcome
import org.phioster.rootd.core.Published
import org.phioster.rootd.core.RawShortcut
import org.phioster.rootd.core.ShortcutLoad
import org.phioster.rootd.core.Target
import org.phioster.rootd.core.TargetKind
import org.phioster.rootd.core.addTarget
import org.phioster.rootd.core.cleanLabel
import org.phioster.rootd.core.dirtyAfterLoad
import org.phioster.rootd.core.pinnedShortcutIds
import org.phioster.rootd.core.publishedFrom
import org.phioster.rootd.core.shortcutWord
import org.phioster.rootd.core.shouldLoadShortcuts
import org.phioster.rootd.core.sourceLabel
import org.phioster.rootd.core.target
import org.phioster.rootd.core.validPackage

/**
 * The shortcuts other apps publish (spec 7.17): read in one bounded query, kept in memory only, opened and pinned
 * through [LauncherApps]. Nothing here runs by itself: the first load is the owner's prompt focus or the settings
 * section. Every [LauncherApps] call is off the main thread and inside a catch; logs carry class names and counts,
 * never labels or ids. No [ShortcutInfo] (and no icon) outlives the call that read it.
 */
class ShortcutRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    private val appLabels: () -> Map<String, String>,
    private val dirty: AtomicBoolean,
    private val paused: () -> Boolean,
) {
    private val appContext = context.applicationContext
    private val launcherApps: LauncherApps? = appContext.getSystemService(LauncherApps::class.java)
    private val user: UserHandle = Process.myUserHandle()

    private val publishedState = MutableStateFlow<List<Published>>(emptyList())
    private val hostState = MutableStateFlow<Boolean?>(null)
    private val loading = MutableStateFlow(false)

    /** The binder query itself: true from its start until it returns, also past a time-out (no second one meanwhile). */
    private val inFlight = AtomicBoolean(false)

    /** When the last load ended (elapsedRealtime), also a failed or timed-out one; 0 before the first. Main thread. */
    private var loadedAtMs = 0L
    private val pinLock = Mutex()

    /** Empty until the first load; memory only. */
    val published: StateFlow<List<Published>> = publishedState.asStateFlow()

    /** null = not asked in this process. */
    val hostPermission: StateFlow<Boolean?> = hostState.asStateFlow()

    /** The prompt got focus: loads when [shouldLoadShortcuts] says so, never during the safe-start pause. */
    fun promptFocused() = maybeLoad(paused = runCatching { paused() }.getOrDefault(true))

    /**
     * The owner opened the list: the same rule without the pause. Whether RootD is the home app is asked every
     * time (off the main thread), so `not the home app` shows even when the list is fresh and no load runs.
     */
    fun sectionOpened() {
        scope.launch(Dispatchers.IO) { hasHost() }
        maybeLoad(paused = false)
    }

    /** Call on the main thread (as the prompt and the settings section do). */
    private fun maybeLoad(paused: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val busy = loading.value || inFlight.get()
        if (!shouldLoadShortcuts(loadedAtMs, now, dirty.get(), busy, paused)) return
        if (!loading.compareAndSet(false, true)) return
        inFlight.set(true)
        scope.launch {
            try {
                // Not a child: a hung binder call cannot hold this coroutine past the time-out. The query
                // publishes its own result, so a late answer still arrives; inFlight keeps a second one out.
                val query = scope.async(Dispatchers.IO) { query() }
                if (withTimeoutOrNull(LOAD_TIMEOUT_MS) { query.await() } == null) {
                    dirty.set(true) // the next trigger after the stuck call returned loads again
                    Log.w(TAG, "shortcut query timed out")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "shortcut load failed: ${t.javaClass.name}")
            } finally {
                loadedAtMs = SystemClock.elapsedRealtime()
                loading.value = false
            }
        }
    }

    private sealed interface Load {
        data object NoHost : Load
        data object Failed : Load
        class Done(val list: List<Published>) : Load
    }

    /**
     * On IO; never throws; applies its own result (also when it comes after the time-out). Home -> not home: the
     * old list stays until the next load (stale or dirty); that load finds no host permission, empties the list and
     * leaves it dirty ([dirtyAfterLoad]), so the first focus after RootD is home again reads at once. Opening one of
     * the old shortcuts meanwhile says NOT_HOME ([open]'s SecurityException path).
     */
    private fun query(): Load = try {
        val apps = launcherApps ?: throw IllegalStateException("no launcher apps")
        if (!apps.hasShortcutHostPermission()) {
            hostState.value = false
            // Not the home app (any more): the apps' other shortcuts leave the hits at this reload (spec 7.17);
            // named and tiled ones stay, they are owner entries in the settings.
            publishedState.value = emptyList()
            dirty.set(dirtyAfterLoad(ShortcutLoad.NO_HOST, dirty.get()))
            Load.NoHost
        } else {
            dirty.set(false) // a change during the query makes the list stale again
            val t0 = SystemClock.elapsedRealtime()
            val raw = rawFrom(apps.getShortcuts(ShortcutQuery().setQueryFlags(QUERY_FLAGS), user).orEmpty())
            val list = publishedFrom(raw, runCatching { appLabels() }.getOrDefault(emptyMap()))
            Log.i(TAG, "shortcuts: ${list.size} of ${raw.size} in ${SystemClock.elapsedRealtime() - t0} ms")
            hostState.value = true
            publishedState.value = list
            Load.Done(list)
        }
    } catch (t: Throwable) {
        // SecurityException, IllegalStateException (user locked) and anything else: the old list stays, and the
        // next trigger tries again (the dirty flag was cleared when the query started).
        dirty.set(true)
        Log.w(TAG, "shortcut query failed: ${t.javaClass.name}")
        Load.Failed
    } finally {
        inFlight.set(false)
    }

    /** Only the fields [RawShortcut] names, each bounded; disabled entries and unusable ids are skipped here. */
    private fun rawFrom(all: List<ShortcutInfo>): List<RawShortcut> {
        val out = ArrayList<RawShortcut>(minOf(all.size, RAW_TOTAL))
        val perApp = HashMap<String, Int>()
        for (info in all) {
            if (out.size >= RAW_TOTAL) break
            try {
                if (!info.isEnabled) continue
                val pkg = info.`package`
                if (!validPackage(pkg)) continue
                val id = info.id
                if (id.isNullOrBlank() || id.length > MAX_SHORTCUT_ID) continue
                val n = perApp[pkg] ?: 0
                if (n >= RAW_PER_APP) continue
                perApp[pkg] = n + 1
                out.add(
                    RawShortcut(
                        pkg = pkg, id = id, shortLabel = bounded(info.shortLabel), longLabel = bounded(info.longLabel),
                        categories = categoriesOf(info), manifest = info.isDeclaredInManifest, cached = info.isCached,
                        enabled = true,
                    )
                )
            } catch (e: Exception) {
                continue // one odd entry costs only itself
            }
        }
        return out
    }

    /** Off the main thread; one result value for every way it can fail. */
    suspend fun open(pkg: String, shortcutId: String): OpenResult = withContext(Dispatchers.IO) {
        try {
            val apps = launcherApps ?: return@withContext OpenResult.FAILED
            if (!validPackage(pkg) || shortcutId.isBlank() || shortcutId.length > MAX_SHORTCUT_ID) return@withContext OpenResult.GONE
            if (!installed(apps, pkg)) return@withContext OpenResult.APP_MISSING
            apps.startShortcut(pkg, shortcutId, null, null, user)
            OpenResult.OK
        } catch (e: CancellationException) {
            throw e
        } catch (e: ActivityNotFoundException) {
            OpenResult.GONE
        } catch (e: IllegalStateException) {
            OpenResult.LOCKED
        } catch (e: SecurityException) {
            if (hasHost() == false) OpenResult.NOT_HOME else OpenResult.GONE
        } catch (t: Throwable) {
            Log.w(TAG, "could not open a shortcut: ${t.javaClass.name}")
            OpenResult.FAILED
        }
    }

    /**
     * For the settings rows: the state of every SHORTCUT entry (at most [MAX_TARGETS]), one query per package.
     * An entry whose package could not be asked has no state (the row shows none).
     */
    suspend fun states(targets: List<Target>): Map<String, OpenResult> = withContext(Dispatchers.IO) {
        val entries = targets.asSequence().filter { it.kind == TargetKind.SHORTCUT }.take(MAX_TARGETS).toList()
        if (entries.isEmpty()) return@withContext emptyMap()
        val apps = launcherApps ?: return@withContext emptyMap()
        val host = hasHost() ?: return@withContext emptyMap()
        if (!host) return@withContext entries.associate { it.id to OpenResult.NOT_HOME }
        val out = HashMap<String, OpenResult>()
        for ((pkg, group) in entries.groupBy { it.pkg }) {
            try {
                if (!validPackage(pkg)) {
                    group.forEach { out[it.id] = OpenResult.GONE }
                    continue
                }
                if (!installed(apps, pkg)) {
                    group.forEach { out[it.id] = OpenResult.APP_MISSING }
                    continue
                }
                val query = ShortcutQuery().setPackage(pkg).setShortcutIds(group.map { it.shortcutId }).setQueryFlags(QUERY_FLAGS)
                val enabled = HashSet<String>()
                for (info in apps.getShortcuts(query, user).orEmpty()) if (info.isEnabled) enabled.add(info.id)
                group.forEach { out[it.id] = if (it.shortcutId in enabled) OpenResult.OK else OpenResult.GONE }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "could not ask shortcuts: ${t.javaClass.name}")
            }
        }
        out
    }

    /**
     * Gives the system RootD's whole pinned set for [pkg] (from [pinnedShortcutIds]; empty unpins), off the main
     * thread, one at a time. Failures are logged by class and otherwise ignored.
     */
    fun syncPins(pkg: String) {
        if (!validPackage(pkg)) return
        scope.launch(Dispatchers.IO) {
            pinLock.withLock {
                try {
                    val ids = settings.settings.value.pinnedShortcutIds()[pkg].orEmpty()
                    launcherApps?.pinShortcuts(pkg, ids, user)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "could not pin shortcuts: ${t.javaClass.name}")
                }
            }
        }
    }

    /**
     * An "add to home screen" request: the outcome and the cleaned name for [org.phioster.rootd.core.pinLine].
     * Blocking (binder calls, the first read of the settings file in a process started for the request): call it
     * off the main thread. Never throws. Never calls [appLabels] (that would create the app list in a process
     * started only for the request).
     */
    fun accept(request: PinItemRequest): Pair<PinOutcome, String> {
        var name = FALLBACK_NAME
        return try {
            if (request.requestType != PinItemRequest.REQUEST_TYPE_SHORTCUT) return PinOutcome.WIDGET to name
            val info = request.shortcutInfo ?: return PinOutcome.INVALID to name
            name = cleanLabel(bounded(info.shortLabel)).ifEmpty { cleanLabel(bounded(info.longLabel)) }.ifEmpty { FALLBACK_NAME }
            if (!request.isValid) return PinOutcome.INVALID to name
            val pkg = info.`package`
            val id = info.id
            if (!validPackage(pkg) || id.isNullOrBlank() || id.length > MAX_SHORTCUT_ID) return PinOutcome.INVALID to name
            val published = Published(
                pkg, id, name, sourceLabel(appLabel(pkg), pkg),
                shortcutWord(pkg, id, categoriesOf(info), info.isDeclaredInManifest, info.isCached),
            )
            val now = settings.settings.value
            if (now.target(published.targetId) != null) {
                request.accept()
                return PinOutcome.ALREADY to name
            }
            if (now.targets.size >= MAX_TARGETS) return PinOutcome.FULL to name
            if (!request.accept()) return PinOutcome.INVALID to name
            // The request object comes from whoever started PinActivity (it is exported): only what the system
            // itself now lists as pinned by RootD is stored, with the system's package, id and label.
            val real = pinnedBySystem(pkg, id) ?: return (if (hasHost() == false) PinOutcome.NOT_HOME else PinOutcome.INVALID) to name
            name = cleanLabel(bounded(real.shortLabel)).ifEmpty { cleanLabel(bounded(real.longLabel)) }.ifEmpty { FALLBACK_NAME }
            val checked = Published(
                real.`package`, real.id, name, sourceLabel(appLabel(real.`package`), real.`package`),
                shortcutWord(real.`package`, real.id, categoriesOf(real), real.isDeclaredInManifest, real.isCached),
            )
            if (settings.settings.value.target(checked.targetId) != null) return PinOutcome.ALREADY to name
            settings.update { it.addTarget(checked.asTarget(added = true)) }
            // Filled in the meantime by another change: said as it is.
            if (settings.settings.value.target(checked.targetId) != null) PinOutcome.ADDED to name else PinOutcome.FULL to name
        } catch (t: Throwable) {
            Log.w(TAG, "pin request failed: ${t.javaClass.name}")
            PinOutcome.INVALID to name
        }
    }

    /**
     * The shortcut as the system lists it among RootD's pinned ones (one bounded query by package and id), null
     * when it is not there, the ids do not check out, or the query is refused (not the home app). Never throws.
     */
    private fun pinnedBySystem(pkg: String, id: String): ShortcutInfo? = try {
        val query = ShortcutQuery().setPackage(pkg).setShortcutIds(listOf(id)).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED)
        launcherApps?.getShortcuts(query, user).orEmpty().firstOrNull {
            it.`package` == pkg && it.id == id && it.isEnabled && validPackage(it.`package`) && it.id.length <= MAX_SHORTCUT_ID
        }
    } catch (t: Throwable) {
        Log.w(TAG, "pin check failed: ${t.javaClass.name}")
        null
    }

    /** null when even asking failed. Updates [hostPermission]. */
    private fun hasHost(): Boolean? = try {
        launcherApps?.hasShortcutHostPermission()?.also { hostState.value = it }
    } catch (t: Throwable) {
        null
    }

    /** False only when the system says the package is not installed. */
    private fun installed(apps: LauncherApps, pkg: String): Boolean = try {
        apps.getApplicationInfo(pkg, 0, user) != null
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** The app's own label, bounded; null when it cannot be read (the source then falls back to the package). */
    private fun appLabel(pkg: String): String? = try {
        bounded(launcherApps?.getApplicationInfo(pkg, 0, user)?.loadLabel(appContext.packageManager))
    } catch (t: Throwable) {
        null
    }

    private companion object {
        const val TAG = "ShortcutRepository"
        const val LOAD_TIMEOUT_MS = 5_000L
        const val QUERY_FLAGS = ShortcutQuery.FLAG_MATCH_DYNAMIC or ShortcutQuery.FLAG_MATCH_MANIFEST or
            ShortcutQuery.FLAG_MATCH_PINNED or ShortcutQuery.FLAG_MATCH_CACHED

        /** Raw entries read before [publishedFrom] (it keeps 40 per app and 600 in all; the rest is slack for blank labels). */
        const val RAW_PER_APP = 2 * MAX_SHORTCUTS_PER_APP
        const val RAW_TOTAL = 2 * MAX_SHORTCUTS
        const val MAX_RAW_LABEL = 2_000
        const val MAX_CATEGORIES = 8
        const val MAX_CATEGORY = 100
        const val CATEGORIES_SCANNED = 32
        const val FALLBACK_NAME = "shortcut"

        /** At most [MAX_RAW_LABEL] characters of another app's text, before cleaning. */
        fun bounded(s: CharSequence?): String? =
            if (s == null) null else if (s.length > MAX_RAW_LABEL) s.subSequence(0, MAX_RAW_LABEL).toString() else s.toString()

        /** At most 8 cleaned categories of at most 100 characters; conversation ones first, of the first 32 seen. */
        fun categoriesOf(info: ShortcutInfo): Set<String> {
            val seen = info.categories?.asSequence()?.take(CATEGORIES_SCANNED)?.map { cleanLabel(it, MAX_CATEGORY) }
                ?.filter { it.isNotEmpty() }?.toList() ?: return emptySet()
            val (conv, rest) = seen.partition { it.contains("conversation", ignoreCase = true) }
            return (conv + rest).asSequence().distinct().take(MAX_CATEGORIES).toSet()
        }
    }
}
