package org.phioster.rootd.core

/** A `tap to restore` cell: a widget item with a negative widget id (never handed out by Android), no widget behind it. */
val WidgetItem.awaitingRestore: Boolean get() = widgetId < 0

/** What restoring a state does to one of its widgets. */
sealed interface WidgetStep {
    /** The widget is still on the home screen as it was: its id stays. */
    data object Keep : WidgetStep

    /** The widget needs a new bind (or a placeholder when the bind is not possible without the owner). */
    data object Rebind : WidgetStep

    /** The widget cannot come back (bad provider, app not installed). */
    data object Drop : WidgetStep
}

/** "pkg/cls" -> pkg, when pkg is a valid package name and cls is not empty; else null. */
fun providerPackage(provider: String): String? {
    val slash = provider.indexOf('/')
    if (slash < 0 || slash == provider.length - 1) return null
    return provider.substring(0, slash).takeIf { validPackage(it) }
}

/**
 * The step for each widget of [state], by the state's item id (app items have no entry). Kept only when the id
 * is on the home screen now with the same provider AND the widget service still has it bound to that provider
 * ([alive]; asked only for such a candidate): a dead id in the layout (`widget unavailable`, or a restore whose
 * write never landed) is bound anew instead.
 */
fun widgetRestorePlan(
    state: HomeLayout,
    current: HomeLayout,
    isInstalled: (pkg: String) -> Boolean,
    alive: (widgetId: Int, provider: String) -> Boolean,
): Map<Long, WidgetStep> {
    val seen = HashSet<Int>()
    val plan = LinkedHashMap<Long, WidgetStep>()
    for (item in state.items) {
        if (item !is WidgetItem) continue
        val first = seen.add(item.widgetId)
        val stillThere = item.widgetId >= 0 && first && current.items.any {
            it is WidgetItem && it.widgetId == item.widgetId && it.provider == item.provider
        } && alive(item.widgetId, item.provider)
        val pkg = providerPackage(item.provider)
        plan[item.id] = when {
            stillThere -> WidgetStep.Keep
            pkg == null || !isInstalled(pkg) -> WidgetStep.Drop
            else -> WidgetStep.Rebind
        }
    }
    return plan
}

/**
 * The state as it is put on the phone: kept widgets as they were, rebound ones with their new id ([bound], by
 * item id) or a placeholder id -1, -2, ... in item order, dropped ones removed, pages compacted. With
 * [installedAppKeys] known, apps that are not installed are pruned from the layout, the dock and hidden.
 */
fun restoredBody(state: StateBody, plan: Map<Long, WidgetStep>, bound: Map<Long, Int>, installedAppKeys: Set<String>?): StateBody {
    var placeholder = 0
    val items = ArrayList<GridItem>()
    for (item in state.layout.items) {
        if (item !is WidgetItem) { items.add(item); continue }
        when (plan[item.id] ?: WidgetStep.Drop) {
            WidgetStep.Keep -> items.add(item)
            WidgetStep.Rebind -> items.add(item.copy(widgetId = bound[item.id] ?: -(++placeholder)))
            WidgetStep.Drop -> {}
        }
    }
    var layout = state.layout.copy(items = items).compact()
    var settings = state.settings
    if (installedAppKeys != null) {
        layout = layout.pruneApps(installedAppKeys)
        settings = settings.withDockPruned(installedAppKeys)
    }
    return StateBody(settings, layout)
}

/** The widgets of [old] (real ids only) whose id [next] no longer uses: to be released. */
fun replacedWidgets(old: HomeLayout, next: HomeLayout): List<WidgetItem> {
    val used = widgetIds(next)
    return old.items.filterIsInstance<WidgetItem>().filter { it.widgetId >= 0 && it.widgetId !in used }
}

/** The awaiting item [itemId] now holds [widgetId]; null when it is no awaiting item, [widgetId] is not positive or already used. */
fun HomeLayout.boundAt(itemId: Long, widgetId: Int): HomeLayout? {
    if (widgetId <= 0 || widgetId in widgetIds(this)) return null
    val item = items.firstOrNull { it.id == itemId } as? WidgetItem ?: return null
    if (!item.awaitingRestore) return null
    return copy(items = items.map { if (it.id == itemId) item.copy(widgetId = widgetId) else it })
}

/**
 * What a tap on `tap to restore` adds: the provider of placeholder [item], or null (`widget not added`, the cell
 * stays for `remove`) when [item] is a real widget, its provider is malformed, or no longer [offered] (its app
 * is gone or does not offer that widget any more).
 */
fun restoreTarget(item: WidgetItem, offered: (provider: String) -> Boolean): String? {
    if (!item.awaitingRestore || providerPackage(item.provider) == null) return null
    return item.provider.takeIf(offered)
}

/**
 * [item], as a `tap to restore` cell showed it, is still waiting in this layout: same item id, same provider, no
 * widget yet. False for a quick second tap on a cell the first tap already restored (its cell has not been
 * drawn again yet), or when the item went or the layout was replaced meanwhile.
 */
fun HomeLayout.stillAwaiting(item: WidgetItem): Boolean = items.any {
    it is WidgetItem && it.id == item.id && it.awaitingRestore && it.provider == item.provider
}

/** A `tap to restore` flow's widget in place: the layout with it, and the page it is on. */
class RestoredAt(val layout: HomeLayout, val page: Int)

/**
 * [boundAt] with the item's page; null (the flow fails and gives its id back) when [boundAt] refuses or the
 * item's provider is not the flow's ([sameProvider] false: the layout was replaced meanwhile, item ids of
 * another layout mean other widgets).
 */
fun HomeLayout.restoredAt(itemId: Long, widgetId: Int, sameProvider: (provider: String) -> Boolean = { true }): RestoredAt? {
    val item = items.firstOrNull { it.id == itemId } as? WidgetItem ?: return null
    if (!sameProvider(item.provider)) return null
    val next = boundAt(itemId, widgetId) ?: return null
    return RestoredAt(next, next.items.first { it.id == itemId }.page)
}

/** The name a `tap to restore` cell shows until (or when never) the provider's own label is known: the package's last segment. */
fun restoreFallbackLabel(provider: String): String =
    cleanLabel(provider.substringBefore('/').substringAfterLast('.'), MAX_PROVIDER_LABEL)

/** Longest widget name a `tap to restore` cell shows (code points). */
const val MAX_PROVIDER_LABEL = 60
