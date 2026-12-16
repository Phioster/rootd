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

/** The step for each widget of [state], by the state's item id (app items have no entry). */
fun widgetRestorePlan(state: HomeLayout, current: HomeLayout, isInstalled: (pkg: String) -> Boolean): Map<Long, WidgetStep> {
    val seen = HashSet<Int>()
    val plan = LinkedHashMap<Long, WidgetStep>()
    for (item in state.items) {
        if (item !is WidgetItem) continue
        val first = seen.add(item.widgetId)
        val stillThere = item.widgetId >= 0 && first && current.items.any {
            it is WidgetItem && it.widgetId == item.widgetId && it.provider == item.provider
        }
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
