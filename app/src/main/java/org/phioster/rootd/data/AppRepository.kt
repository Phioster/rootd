package org.phioster.rootd.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.phioster.rootd.RootdApp
import org.phioster.rootd.core.AppEntry
import org.phioster.rootd.core.HomeLayout
import org.phioster.rootd.core.decodeApps
import org.phioster.rootd.core.encodeApps
import org.phioster.rootd.core.pruneApps
import org.phioster.rootd.core.prunePackages
import org.phioster.rootd.core.withDockPruned

/** Launchable apps of the main user: first from `apps.json`, then fresh from [LauncherApps]. */
class AppRepository(context: Context, private val scope: CoroutineScope) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val cacheFile = File(appContext.filesDir, "apps.json")
    private val user: UserHandle = Process.myUserHandle()
    private val loadLock = Mutex()

    private val state = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = state.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        // Not called for an update (that is onPackageChanged): the package is really gone.
        override fun onPackageRemoved(packageName: String?, user: UserHandle?) = refresh(packageName, removed = true)
        override fun onPackageAdded(packageName: String?, user: UserHandle?) = refresh(packageName)
        override fun onPackageChanged(packageName: String?, user: UserHandle?) = refresh(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) {
            markShortcutsStale()
            reload()
        }
        override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) {
            markShortcutsStale()
            reload()
        }
        // Fired often (WhatsApp on every message): only marks the list stale, the next prompt focus reloads it.
        override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) =
            markShortcutsStale()
    }

    private fun markShortcutsStale() {
        runCatching { (appContext as RootdApp).shortcutsDirty.set(true) }
    }

    init {
        scope.launch(Dispatchers.IO) {
            loadLock.withLock {
                val cached = decodeApps(runCatching { cacheFile.readText() }.getOrNull())
                if (state.value.isEmpty()) state.value = cached
            }
        }
        reload()
        runCatching { launcherApps.registerCallback(callback, Handler(Looper.getMainLooper())) }
            .onFailure { Log.e(TAG, "could not watch package changes", it) }
    }

    /** An installed, updated or removed package: its icons are rendered anew, the list reloads. */
    private fun refresh(packageName: String?, removed: Boolean = false) {
        markShortcutsStale()
        if (packageName != null) {
            runCatching { (appContext as RootdApp).iconCache.evict(packageName) }
                .onFailure { Log.w(TAG, "could not drop icons of $packageName", it) }
        }
        reload(removedPackage = if (removed) packageName else null)
    }

    /** Reloads the list; [removedPackage], if set, also leaves the home grid (its apps and widgets). */
    fun reload(removedPackage: String? = null) {
        scope.launch(Dispatchers.IO) {
            loadLock.withLock {
                val fresh = runCatching {
                    launcherApps.getActivityList(null, user)
                        .filter { it.componentName.packageName != appContext.packageName }
                        .map { AppEntry(it.label?.toString().orEmpty(), it.componentName.packageName, it.componentName.className) }
                        .distinctBy { it.key }
                }.onFailure { Log.e(TAG, "could not list apps", it) }.getOrNull() ?: return@withLock
                state.value = fresh
                writeCache(fresh)
                // An empty list is almost certainly a transient failure; never wipe the dock or grid over it.
                if (fresh.isNotEmpty()) {
                    val keys = fresh.mapTo(HashSet()) { it.key }
                    val root = appContext as RootdApp
                    root.settingsStore.update { it.withDockPruned(keys) }
                    pruneLayout(root.layoutStore, keys, removedPackage)
                }
            }
        }
    }

    /** Drops grid items of apps that are gone; written only when something changes. */
    private fun pruneLayout(store: LayoutStore, keys: Set<String>, removedPackage: String?) {
        fun pruned(l: HomeLayout): HomeLayout =
            l.pruneApps(keys).let { if (removedPackage != null) it.prunePackages(removedPackage) else it }
        val now = store.layout.value
        if (pruned(now) != now) store.update(::pruned)
    }

    private fun writeCache(list: List<AppEntry>) {
        runCatching {
            val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
            tmp.writeText(encodeApps(list))
            Files.move(tmp.toPath(), cacheFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }.onFailure { Log.e(TAG, "failed to write app cache", it) }
    }

    private fun component(app: AppEntry) = ComponentName(app.packageName, app.activityName)

    /** False instead of an exception when the app cannot be started; then the list is reloaded. */
    fun launch(app: AppEntry): Boolean {
        val ok = runCatching {
            check(launcherApps.isActivityEnabled(component(app), user))
            launcherApps.startMainActivity(component(app), user, null, null)
        }.isSuccess
        if (!ok) reload()
        return ok
    }

    fun openInfo(app: AppEntry) {
        runCatching { launcherApps.startAppDetailsActivity(component(app), user, null, null) }
            .onFailure { Log.e(TAG, "could not open app info", it) }
    }

    fun uninstall(app: AppEntry) {
        runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Log.e(TAG, "could not start uninstall", it) }
    }

    fun byKey(key: String): AppEntry? = state.value.firstOrNull { it.key == key }

    private companion object {
        const val TAG = "AppRepository"
    }
}
