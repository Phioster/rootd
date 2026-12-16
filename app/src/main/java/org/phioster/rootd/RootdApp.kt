package org.phioster.rootd

import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.phioster.rootd.data.AppRepository
import org.phioster.rootd.data.BackupStore
import org.phioster.rootd.data.Backups
import org.phioster.rootd.data.ClaudeRepository
import org.phioster.rootd.data.ContactsSource
import org.phioster.rootd.data.IconCache
import org.phioster.rootd.data.LayoutStore
import org.phioster.rootd.data.NewsImages
import org.phioster.rootd.data.NewsRepository
import org.phioster.rootd.data.SettingsStore
import org.phioster.rootd.data.ShortcutRepository
import org.phioster.rootd.data.StatusSource
import org.phioster.rootd.data.TargetOpener
import org.phioster.rootd.data.TermuxBridge
import org.phioster.rootd.data.TermuxResults
import org.phioster.rootd.data.Torch
import org.phioster.rootd.data.WeatherRepository
import org.phioster.rootd.data.HostBinder
import org.phioster.rootd.data.WidgetHost
import org.phioster.rootd.core.PictureVisits
import org.phioster.rootd.core.QUICK_CRASH_WINDOW_MS
import org.phioster.rootd.core.afterHealthyRun
import org.phioster.rootd.core.healthyRunDue
import org.phioster.rootd.core.newsPausedAt
import org.phioster.rootd.core.picturePauseLeftMs
import org.phioster.rootd.core.pruneWidgets
import org.phioster.rootd.core.rankApps
import org.phioster.rootd.core.uninstalledWidgetIds
import org.phioster.rootd.core.releasedWidgetIds
import org.phioster.rootd.core.widgetIds
import org.phioster.rootd.crash.CrashHandler
import org.phioster.rootd.crash.readCrashState
import org.phioster.rootd.crash.saveCrashState

class RootdApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Lazy, so that a start forwarded to the fallback launcher touches nothing but the crash prefs.
    val settingsStore by lazy { SettingsStore(File(filesDir, "settings.json"), appScope) }
    val layoutStore by lazy { LayoutStore(File(filesDir, "layout.json"), appScope) }
    val appRepository by lazy { AppRepository(this, appScope) }
    val iconCache by lazy { IconCache(this) }
    val weatherRepository by lazy { WeatherRepository(this, appScope) }
    val statusSource by lazy { StatusSource(this, weatherRepository) }
    val widgetHost by lazy { WidgetHost(this) }
    val termuxBridge by lazy { TermuxBridge(this, appScope) }
    /** Created only by a refresh (claude tile on) or the panel; never on the crash-forward path. */
    val claudeRepository by lazy {
        ClaudeRepository(File(filesDir, "claude.json"), termuxBridge, settingsStore, appScope)
    }

    /**
     * Created only by the news page, its settings section or `:news`; never on the crash-forward path or at
     * start. Reads `news.json` at its first use; loads nothing by itself.
     */
    val newsRepository by lazy { NewsRepository(this, appScope) { settingsStore.settings.value } }

    /** Set by the app list's package and shortcut callbacks; the shortcut load clears it when its query starts. */
    val shortcutsDirty = AtomicBoolean(true)

    /**
     * The shortcuts other apps publish: created by the owner's action only (prompt focus, the settings section,
     * a pin request, a hit or tile tap), never at start or on the crash-forward path; loads nothing by itself.
     */
    val shortcutRepository by lazy {
        ShortcutRepository(
            this, appScope, settingsStore,
            appLabels = { appRepository.apps.value.associate { it.packageName to it.label } },
            dirty = shortcutsDirty,
            // The safe-start pause, lifted here by the same rule as for the news pictures (no paused widget and the
            // quick-crash window over): without widgets there is no `[load widgets]` to end it.
            paused = { liftPicturePauseIfDue(); picturesPaused.value },
        )
    }

    /**
     * Opens own targets and shortcuts and holds the read grants on picked files and folders: created by the
     * owner's action only (the settings section, a hit or tile tap), never at start.
     */
    val targetOpener by lazy { TargetOpener(this, shortcutRepository) }

    /**
     * The address book for `:call` and the prompt's call hits: created by the owner's action only (prompt focus
     * with the permission granted, the grant itself), never at start; memory only, loads nothing by itself.
     */
    val contactsSource by lazy { ContactsSource(this, appScope, paused = { liftPicturePauseIfDue(); picturesPaused.value }) }

    /** `:torch`: created by the first `:torch`, never at start. */
    val torch by lazy { Torch(this) }

    /**
     * Saved states (spec 7.18): created by [decideSafeStart] (its hooks), the settings or the home screen (the
     * restore's note), never on the crash-forward path; touches no file until a change, a refresh or a save.
     */
    val backups by lazy {
        val info = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        Backups(
            BackupStore(File(filesDir, "backups")), settingsStore, layoutStore,
            binder = { HostBinder(widgetHost) },
            isInstalled = ::isInstalled,
            installedAppKeys = { appRepository.apps.value.takeIf { it.isNotEmpty() }?.mapTo(HashSet()) { it.key } },
            safeStart = { liftPicturePauseIfDue(); picturesPaused.value },
            versionName = info?.versionName ?: "?",
            versionCode = info?.longVersionCode ?: 0L,
            scope = appScope,
            main = Dispatchers.Main,
        )
    }

    /** The news pictures' visits, misses and last row results: for the process; pure memory, loads nothing. */
    val newsVisits = PictureVisits()

    private val newsImagesLazy = lazy { NewsImages(this, appScope, newsVisits.misses) }

    /** The news page's pictures: created by the first picture a visible news row asks for, never before. */
    val newsImages: NewsImages by newsImagesLazy

    /** Whether [newsImages] exists; asking this never creates it. */
    val newsImagesCreated: Boolean get() = newsImagesLazy.isInitialized()

    private val picturesPausedFlow = MutableStateFlow(false)

    /**
     * A safe start happened in this process: the news pause, for the pictures (text rows only) and the feeds (a
     * page show refreshes nothing, [newsPausedNow]), until `[load widgets]` ([loadWidgets]: the owner trusts
     * RootD again), or, with no widget paused, until the run passed the crash window ([liftPicturePauseIfDue]),
     * or a restart.
     */
    val picturesPaused: StateFlow<Boolean> = picturesPausedFlow.asStateFlow()

    private val widgetReleaseStarted = AtomicBoolean(false)
    private val orphansReleased = AtomicBoolean(false)
    private val safeStartDecided = AtomicBoolean(false)
    private val pausedIds = MutableStateFlow<Set<Int>>(emptySet())

    /**
     * Safe start: the widget ids that get no view in this process (their cells show `widget paused`), set
     * once per process by [decideSafeStart]; empty on a normal start and after `[load widgets]`
     * ([loadWidgets]). A widget added after the start is not in it: the owner chose to add it.
     */
    val pausedWidgetIds: StateFlow<Set<Int>> = pausedIds.asStateFlow()

    // Activities between onStart and onStop, plus those inside onCreate (a start that crashes there is
    // still a start in front of the user). Read by the crash handler from any thread.
    private val startedActivities = AtomicInteger(0)
    private val creatingActivities = AtomicInteger(0)

    /**
     * When this process created its first activity (elapsedRealtime), [NO_ACTIVITY] until then. The crash guard
     * measures from it, not from process start: a process Android started only for Termux's late answer (the
     * receiver) does no guard bookkeeping until an activity of its own is created (C1).
     */
    private val firstActivityAt = AtomicLong(NO_ACTIVITY)

    override fun onCreate() {
        super.onCreate()
        // First, so that any failure after this still reaches the crash fallback.
        CrashHandler.install(
            this,
            firstActivityAtMs = { firstActivityAt.get().takeIf { it != NO_ACTIVITY } },
            inForeground = { startedActivities.get() > 0 || creatingActivities.get() > 0 },
            cancelPending = { TermuxResults.cancelPending() },
        )
        registerActivityLifecycleCallbacks(ForegroundTracker())
    }

    /** Low memory or RootD out of sight: the decoded news pictures go (never creates the loader). */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW && newsImagesLazy.isInitialized()) runCatching { newsImages.trim() }
    }

    /**
     * After a safe start with no widget paused (so no `[load widgets]` to tap): how long until the news pictures
     * may come back, 0 when now; null when only `[load widgets]` lifts the pause.
     */
    fun picturePauseRemainingMs(): Long? {
        // As the home screen decides whether `[load widgets]` shows: a paused widget still in the layout.
        val paused = pausedIds.value
        val widgetsPaused = paused.isNotEmpty() && widgetIds(layoutStore.layout.value).any { it in paused }
        return picturePauseLeftMs(firstActivityAt.get().takeIf { it != NO_ACTIVITY }, SystemClock.elapsedRealtime(), widgetsPaused)
    }

    /** Lifts the picture pause once [picturePauseRemainingMs] says so (the news page asks while it is shown). */
    fun liftPicturePauseIfDue() {
        if (picturePauseRemainingMs() == 0L) picturesPausedFlow.value = false
    }

    /** At a news page show: the pause lifted first if it is due, then whether it still holds ([newsPausedAt]). */
    fun newsPausedNow(): Boolean {
        val paused = newsPausedAt(picturesPausedFlow.value) { picturePauseRemainingMs() }
        if (!paused) picturesPausedFlow.value = false
        return paused
    }

    /** At the first activity creation of this process: the healthy-run reset, a quick-crash window later. */
    private fun firstActivityCreated() {
        val at = SystemClock.elapsedRealtime()
        if (!firstActivityAt.compareAndSet(NO_ACTIVITY, at)) return
        Handler(mainLooper).postDelayed({
            runCatching {
                if (!healthyRunDue(at, SystemClock.elapsedRealtime())) return@runCatching
                val state = readCrashState(this)
                if (state.quickCrashes != 0) saveCrashState(this, afterHealthyRun(state))
            }
        }, QUICK_CRASH_WINDOW_MS)
    }

    /** Starts loading settings and the app list; called on a normal start only, before the first frame. */
    fun warmUp() {
        // First: the app list's first load may already drop widgets of removed apps from the layout.
        releaseRemovedWidgets()
        settingsStore.settings
        appRepository.apps
        warmDrawerIcons()
    }

    /**
     * Once per process, at the first normal start of the activity: with [paused] ([widgetsPausedAtStart]),
     * every widget of the stored layout is held back from view creation until [loadWidgets]. A later
     * activity of the same process (recreated, or after `[load widgets]`) changes nothing. In both cases it
     * then installs the backups' store hooks ([Backups.watch]).
     */
    fun decideSafeStart(paused: Boolean) {
        if (!safeStartDecided.compareAndSet(false, true)) return
        if (paused) {
            picturesPausedFlow.value = true
            pausedIds.value = widgetIds(layoutStore.layout.value)
            Log.w("RootdApp", "safe start after a crash: widgets paused ${pausedIds.value}")
        }
        // Only now, after the decision: the automatic save must see a safe start (and never runs on the
        // crash-forward path, which never gets here).
        backups.watch()
    }

    /** `[load widgets]`: the paused widgets get their views now, and the news page its pictures, for this process. */
    fun loadWidgets() {
        pausedIds.value = emptySet()
        picturesPausedFlow.value = false
    }

    /**
     * The one place where widget ids are given back: every change of the stored layout that drops widget
     * items (the edit mode's `remove`, the `remove` of `widget unavailable` and `widget paused`, an uninstalled
     * app, a repair written with an edit) deletes their ids from the widget host. A widget only moved or
     * clamped in the shown layout is never released. Subscribed before this returns, so no removal is missed;
     * normal start only.
     */
    private fun releaseRemovedWidgets() {
        if (!widgetReleaseStarted.compareAndSet(false, true)) return
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            layoutStore.removed.collect { gone ->
                val ids = releasedWidgetIds(gone, layoutStore.layout.value)
                if (ids.isNotEmpty()) launch(Dispatchers.IO) { ids.forEach(widgetHost::delete) }
            }
        }
    }

    /**
     * Once per process, after the layout was loaded and the widget host listens, off the main thread: first
     * drops the widgets whose app was uninstalled while RootD was not running (no info for the id AND the
     * provider's package not installed; [uninstalledWidgetIds]), so they leave no `widget unavailable` cell;
     * then deletes the host's widget ids that the layout does not hold (left behind by a crash or a lost
     * write), sparing [WidgetHost.pendingIds]. Never on a layout file that could not be read
     * ([LayoutStore.loaded]): it would delete every widget.
     */
    fun releaseWidgetOrphansOnce() {
        if (!widgetHost.isListening || !orphansReleased.compareAndSet(false, true)) return
        if (!layoutStore.loaded) {
            Log.w("RootdApp", "layout file could not be read: no widget orphan release in this process")
            return
        }
        appScope.launch(Dispatchers.IO) {
            val gone = layoutStore.layout.value.uninstalledWidgetIds(
                // A placeholder (negative id) has no widget to ask about: it goes only with its app.
                hasInfo = { it >= 0 && widgetHost.info(it) != null },
                isInstalled = ::isInstalled,
            )
            if (gone.isNotEmpty()) {
                Log.i("RootdApp", "dropping widgets of uninstalled apps: $gone")
                // Back on the main thread for the change (LayoutStore.update is atomic from any thread; the
                // app list's prune runs on IO); its removal gives the ids back.
                withContext(Dispatchers.Main) { layoutStore.update { it.pruneWidgets(gone) } }
            }
            widgetHost.releaseOrphans(widgetIds(layoutStore.layout.value))
        }
    }

    /** False only when the package manager says the package does not exist (disabled apps count as installed). */
    internal fun isInstalled(pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(
            pkg, PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS,
        )
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    } catch (e: Exception) {
        Log.w("RootdApp", "could not look up $pkg", e)
        true
    }

    /**
     * Renders the drawer's icons in the background, in drawer order, one at a time at the lowest thread
     * priority, so the first open of the drawer shows them at once. Skipped with the drawer's icons off;
     * stops when the icon cache is nearly full, so it never pushes out icons already shown.
     */
    private fun warmDrawerIcons() {
        appScope.launch(Dispatchers.IO) {
            val apps = appRepository.apps.first { it.isNotEmpty() }
            val settings = settingsStore.settings.value
            if (!settings.drawerIcons) return@launch
            for (app in rankApps("", apps, settings.hidden)) {
                if (!iconCache.hasRoom()) break
                // icon() stays on this IO thread (same dispatcher), so the priority covers its rendering;
                // the thread goes back to the pool with its old priority.
                val tid = Process.myTid()
                val before = Process.getThreadPriority(tid)
                Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST)
                try {
                    iconCache.icon(app, settings.tintIcons)
                } finally {
                    Process.setThreadPriority(before)
                }
                yield()
            }
        }
    }

    private inner class ForegroundTracker : ActivityLifecycleCallbacks {
        // The pin window (PinActivity) is no launcher start: it stamps no first-activity clock (so a process
        // started for a pin request does no guard bookkeeping and no healthy-run reset) and never counts as in
        // front (a crash there never opens the fallback launcher over the app the owner is in).
        override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is PinActivity) return
            creatingActivities.incrementAndGet()
            firstActivityCreated()
        }
        override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is PinActivity) return
            creatingActivities.decrementAndGet()
        }
        override fun onActivityStarted(activity: Activity) {
            if (activity is PinActivity) return
            startedActivities.incrementAndGet()
        }
        override fun onActivityStopped(activity: Activity) {
            if (activity is PinActivity) return
            startedActivities.decrementAndGet()
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private companion object {
        const val NO_ACTIVITY = -1L
    }
}
