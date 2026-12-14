# RootD Pages, Widgets and Apps on the Home Grid — Implementation Plan (Plan 2 of 3)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** RootD 0.2.0 — horizontal pages with a 4-column grid on which the owner places foreign Android widgets and single apps, with an edit mode, without touching what works in 0.1.1.

**Architecture:** A pure-Kotlin layout model (`core/HomeLayout.kt`: items with page/cell/span, placement rules, JSON) stored in its own file by `data/LayoutStore.kt`. The home screen becomes a `HorizontalPager`; each page draws the model's items on a fixed cell grid. Widgets come from Android's `AppWidgetHost`, wrapped by `data/WidgetHost.kt` and shown through `AndroidView`. Dock, prompt and the position-driven drawer stay as they are, outside the pager.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2024.12.01, foundation `HorizontalPager`), `android.appwidget.*`, org.json, JUnit 4 via `tools/ktest.sh`; APK built only by GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` — section **7.11** is binding for this plan (it replaces the sketch in 7.1 and extends 7.3); 7.7, 7.8 and 7.10 give look and stability rules. Mockup: `.superpowers/sdd/2026-12-14-rootd-widgets/mockup-widgets.png` (left: widget page, right: edit mode — but WITHOUT the two page marks and WITHOUT the chevron, and with a full 1×1 cell grid in edit mode, not only column lines).

## Global Constraints

- Package `org.phioster.rootd`; `minSdk 31`, `targetSdk 35`; DejaVu Sans Mono; colours only from `Term.*`; square corners; UI text in English, lowercase like the existing screens.
- `core/` has no `android.*` / `androidx.*` imports and is unit-tested first (TDD) with `nice -n 19 tools/ktest.sh` (71 tests before this plan). New test files are registered the way the existing ones are (`tools/ktest-src.txt`).
- This is a phone: never run `gradle`, never run anything heavy; CI compiles. Every task ends with a push to `main` and a green CI run (pushing to `main` to get a CI build is this repo's established way of working, as in plan 1 and 0.1.1; if a push is blocked, stop and report — never work around it). No tag, no release.
- Nobody but the owner drives the phone. Each task appends its device checks in German to `docs/device-checks.md` under `## 0.2.0`.
- Must keep working exactly as in 0.1.1: crash guard and fallback (no widget host is created or listening on the crash-forward path — `RootdApp` properties stay lazy), the position-driven drawer (swipe up follows the finger, pull-down closes, Home/Back close), swipe down for notifications, dock tap/long-press/drag-reorder, the prompt, the home-app card, keyboard never opening by itself (root `.focusable()` in `HomeScreen`), settings.
- Grid: 4 columns. Horizontal grid margin 20 dp; cell width = (screen width − 40 dp) / 4 (95 dp on this phone); cell height = cell width; a widget is inset 11 dp on every side inside its span (so a 2×3 widget shows as 168×263 dp, the size measured in the Nothing launcher); an app item is centred in its cell. Rows per page = floor(free height / cell height); page 0's free height starts below the status tiles, other pages' below the status bar; the bottom limit on every page is the top of the dock (or of the prompt when the dock is empty).
- Layout file `layout.json` in `filesDir`, written atomically like `settings.json`, decoded tolerantly (a broken entry is dropped, never the whole file).
- Items never overlap. Every mutation of the layout goes through the pure functions of Task 1.

## Review Focus

1. **A widget whose app is gone or whose provider throws**: the page shows a `widget unavailable` cell with `remove`; RootD keeps running. Uninstalling the app removes its widgets and app items.
2. **Layout file from an older/broken state**: items outside the grid (rows shrank because status tiles were added, font scale, another device size), overlapping items, duplicate ids — decode repairs by moving or dropping, never crashes, never overlaps.
3. **Gesture conflicts**: horizontal page swipe vs. dock drag-reorder vs. drawer swipe-up vs. a scrollable widget vs. long press (home menu / select item). None may swallow another's gesture permanently.
4. **Process death with a bound widget**: after a restart the widget is shown again with the same id; allocated-but-never-placed widget ids are released (no id leak after a cancelled configure).
5. **Empty and full**: a page with no free cell → the new item goes to a new page; removing the last item of the last page removes that page; page 0 always exists; the pager index is clamped when a page disappears under the user.

---

### Task 1: Layout model and grid rules (pure Kotlin) + store

**Files:**
- Create: `app/src/main/java/org/phioster/rootd/core/HomeLayout.kt`
- Create: `app/src/test/java/org/phioster/rootd/core/HomeLayoutTest.kt`
- Create: `app/src/main/java/org/phioster/rootd/data/LayoutStore.kt`
- Modify: `app/src/main/java/org/phioster/rootd/RootdApp.kt` (lazy `layoutStore`), `tools/ktest-src.txt`

**Interfaces:**
- Consumes: `core/AppSearch.kt` `AppEntry.key` (`"pkg/activity"`); `data/SettingsStore.kt` as the pattern for the store.
- Produces (exact):

```kotlin
const val GRID_COLUMNS = 4

sealed interface GridItem { val id: Long; val page: Int; val col: Int; val row: Int; val spanX: Int; val spanY: Int }
data class AppItem(override val id: Long, override val page: Int, override val col: Int, override val row: Int,
    val appKey: String) : GridItem { override val spanX get() = 1; override val spanY get() = 1 }
data class WidgetItem(override val id: Long, override val page: Int, override val col: Int, override val row: Int,
    override val spanX: Int, override val spanY: Int, val widgetId: Int, val provider: String) : GridItem

data class HomeLayout(val items: List<GridItem> = emptyList(), val nextId: Long = 1)

/** rows(page) = how many rows that page has right now. */
typealias Rows = (page: Int) -> Int

val HomeLayout.pageCount: Int                                   // max page + 1, at least 1
fun HomeLayout.itemsOn(page: Int): List<GridItem>
fun HomeLayout.isFree(page: Int, col: Int, row: Int, spanX: Int, spanY: Int, rows: Rows, ignoreId: Long? = null): Boolean
fun HomeLayout.firstFree(fromPage: Int, spanX: Int, spanY: Int, rows: Rows): Triple<Int, Int, Int>   // page, col, row; may be pageCount (new page)
fun HomeLayout.addApp(appKey: String, fromPage: Int, rows: Rows): HomeLayout
fun HomeLayout.addWidget(widgetId: Int, provider: String, spanX: Int, spanY: Int, fromPage: Int, rows: Rows): HomeLayout
fun HomeLayout.move(id: Long, page: Int, col: Int, row: Int, rows: Rows): HomeLayout?        // null = not allowed; on success drops empty pages after page 0 and renumbers, like remove
fun HomeLayout.resize(id: Long, col: Int, row: Int, spanX: Int, spanY: Int, rows: Rows): HomeLayout?
fun HomeLayout.remove(id: Long): HomeLayout                      // then drops empty pages after page 0 and renumbers
fun HomeLayout.pruneApps(installedKeys: Set<String>): HomeLayout
fun HomeLayout.prunePackages(removedPackage: String): HomeLayout // app items and widgets (provider starts with "pkg/")
fun HomeLayout.repaired(rows: Rows): HomeLayout                  // Review Focus 2
fun encodeLayout(l: HomeLayout): String
fun decodeLayout(text: String?): HomeLayout
fun spanFor(minDp: Int, cellDp: Int, insetDp: Int): Int          // smallest n ≥ 1 with n*cell − 2*inset ≥ minDp, capped at GRID_COLUMNS by callers
```
- `LayoutStore(file: File, scope: CoroutineScope)`: `val layout: StateFlow<HomeLayout>`, `fun update(change: (HomeLayout) -> HomeLayout)`; same atomic write and failure logging as `SettingsStore`; reads synchronously in the constructor.

- [ ] **Step 1: Write the failing tests** in `HomeLayoutTest.kt` (rows = `{ 5 }` unless stated):
  - `firstFreeOnEmptyLayoutIsOrigin`: `HomeLayout().firstFree(0,1,1,rows) == Triple(0,0,0)`.
  - `firstFreeSkipsOccupiedCellsRowByRow`: after `addApp` ×5 the items sit at (0,0),(1,0),(2,0),(3,0),(0,1).
  - `wideItemNeverCrossesTheRightEdge`: `addWidget(…, spanX=3, spanY=1)` after one app at (2,0) lands at (0,1).
  - `fullPageOpensANewPage`: rows = `{ 1 }`, 5 apps → fifth is on page 1 at (0,0); `pageCount == 2`.
  - `spanLargerThanPageRowsGoesNowhereOnThatPage`: rows = `{ if (it == 0) 1 else 5 }`, widget 2×3 → page 1.
  - `moveOntoOccupiedCellIsRefused`, `moveOutsideGridIsRefused` (col+spanX > 4, row+spanY > rows(page), negative) → `null`; `moveOntoItselfOverlapIsAllowed` (a 2×2 moved by one cell).
  - `moveToPageBeyondLastCreatesIt` only for `page == pageCount`; `page > pageCount` → `null`.
  - `resizeRefusedWhenItWouldOverlapOrLeaveGrid`, `resizeAcceptedOtherwise`.
  - `removeDropsEmptyPagesAndRenumbers`: items on pages 0,1,2; remove the only item of page 1 → former page 2 items are on page 1. Page 0 stays even when empty.
  - `prunePackagesRemovesAppsAndWidgetsOfThatPackageOnly` (`"a.b/.Main"`, provider `"a.b/a.b.W"`; `"a.bc/.Main"` stays).
  - `repairedMovesItemsThatNoLongerFit`: item at row 4 with rows = `{ 3 }` is moved to the first free cell (same page first), nothing overlaps afterwards, ids unchanged; two items on the same cell → one is moved.
  - `decodeDropsBrokenEntriesAndKeepsTheRest` (missing field, wrong type, unknown `type`, span 0, duplicate id → later one dropped); `decodeOfNullEmptyOrGarbageIsEmptyLayout`; `encodeDecodeRoundTrip`; `nextId` after decode is greater than every id.
  - `spanForCoversMinimum`: `spanFor(73,95,11)==1`, `spanFor(74,95,11)==2`, `spanFor(0,95,11)==1`, `spanFor(168,95,11)==2`.
- [ ] **Step 2:** Run `nice -n 19 tools/ktest.sh` — expected: compile failure (unresolved references).
- [ ] **Step 3:** Implement `core/HomeLayout.kt`. JSON: `{"nextId":n,"items":[{"type":"app","id":..,"page":..,"col":..,"row":..,"app":".."},{"type":"widget",...,"sx":..,"sy":..,"wid":..,"provider":".."}]}`.
- [ ] **Step 4:** Run the tests — expected: all pass; report the new total.
- [ ] **Step 5:** Implement `LayoutStore` and the lazy `RootdApp.layoutStore` (file `layout.json`); not touched in `warmUp()` beyond what a normal start needs, never on the forward path.
- [ ] **Step 6:** Commit `feat: home layout model, grid rules and store`, push, green CI.

### Task 2: Pages, the grid, and apps on the grid

**Files:**
- Create: `ui/home/HomeGrid.kt` (grid metrics + one page's items), `ui/home/AppPicker.kt` (list for `[+ app]`)
- Modify: `ui/home/HomeScreen.kt`, `ui/home/HomeMenu.kt`, `ui/drawer/AppDrawer.kt`, `MainActivity.kt`, `data/AppRepository.kt`

**Interfaces:**
- Consumes: Task 1 API; `AppIconImage(app, icons, tint, size)`; `AppRepository.byKey/launch`; `DrawerMotion`.
- Produces: `data class GridMetrics(val cellPx: Float, val marginPx: Float, val insetPx: Float, val topPx: (page: Int) -> Float, val rows: Rows)` and `@Composable fun rememberGridMetrics(statusBottomPx: Float, bottomLimitPx: Float): GridMetrics`; `@Composable fun HomeGridPage(page: Int, layout: HomeLayout, metrics: GridMetrics, …)` drawing items at their cells (widgets are drawn by a slot parameter `widget: @Composable (WidgetItem) -> Unit` that Task 4 fills; until then it shows a filled cell with the text `widget`).

- [ ] **Step 1:** `HomeScreen`: wrap the area between status bar and dock in a `HorizontalPager` with `pageCount = layout.pageCount` (key by page index; `beyondViewportPageCount = 1`). Status tiles are part of page 0 only and scroll away with it. Dock, prompt and the home-app card stay fixed outside the pager. Remove the chevron (`DrawerHandle`) and its space; the drawer opens only by swipe up. Clamp the current page when `pageCount` shrinks.
- [ ] **Step 2:** Gestures: the existing vertical detector (drawer / notification shade) and the long-press detector stay on the root and must keep working on every page; horizontal drags go to the pager. A drag is horizontal or vertical by its first dominant axis past the touch slop — state in the report how the two detectors share the pointer stream.
- [ ] **Step 3:** `HomeGridPage`: app items — 60 dp filled tile (same style as the dock), tinted icon 38 dp, name below (11 sp, one line, ellipsis), centred in the cell; tap launches through `AppRepository.launch` (failure shows `app not found` in the prompt panel as the dock does); an item whose app is unknown while the app list is still loading renders an empty tile (no jump), and `AppRepository`'s package callbacks call `layoutStore.update { it.prunePackages(pkg) }` / `pruneApps` only with a non-empty fresh list (same guard as the dock pruning).
- [ ] **Step 4:** Home menu (long press on free space): entries become `[+ widget]` (Task 5; until then omitted), `[+ app]`, `[wallpaper]`, `[settings]`. `[+ app]` opens `AppPicker` — the drawer's grid look, search at the bottom, tap adds the app to the current page via `addApp(key, currentPage, rows)` and closes. Drawer action panel gets `[to home]` (adds to the page the user was on, closes panel and drawer).
- [ ] **Step 5:** On every metrics change (rows changed) run `layoutStore.update { it.repaired(rows) }` once the metrics are known (not with zero sizes).
- [ ] **Step 6:** Device checks (German), commit `feat: pages and apps on the home grid`, push, green CI.

### Task 3: Edit mode — select, drag, cell grid, remove

**Files:**
- Create: `ui/home/EditMode.kt` (state holder + overlay + bottom panel)
- Modify: `ui/home/HomeGrid.kt`, `ui/home/HomeScreen.kt`, `MainActivity.kt` (Back/Home leave edit mode)

**Interfaces:**
- Consumes: Task 1 `move`, `remove`, `isFree`; Task 2 `GridMetrics`, `HomeGridPage`.
- Produces: `class EditState { var selectedId: Long?; var dragging: Boolean; … }`, `@Composable fun rememberEditState()`, `@Composable fun EditPanel(onAddWidget, onRemove, onDone)`, and a `resizeHandles: @Composable (WidgetItem) -> Unit` slot that Task 5 fills.

- [ ] **Step 1:** Long press on an item enters edit mode with that item selected (haptic `LongPress`); long press on free space still opens the home menu. In edit mode: the wallpaper is dimmed slightly (black, 25 % alpha, under the items), the whole grid is drawn as 1×1 cells — every row and column line, accent at ~18 % alpha, 1 dp — on the current page; the selected item has a 2 dp accent outline. Dock and prompt are replaced by the bottom panel from the mockup: title `edit page N`, buttons `+ widget` (disabled look until Task 5), `remove`, `done` (filled).
- [ ] **Step 2:** Drag: the selected item follows the finger (no further long press needed in edit mode; a drag may also continue straight from the long press that selected it). The cell(s) under it are highlighted: accent fill ~30 % when `isFree(…, ignoreId = id)`, red (`Term.Danger` or the existing error colour) when not. Release on a free target → `move`; on a refused target → the item animates back. Holding the item within 24 dp of the left/right screen edge for 600 ms switches to the neighbouring page (to `pageCount`, a new empty page, at most one beyond the last); the pager must not scroll by itself otherwise while dragging.
- [ ] **Step 3:** Tap on another item selects it; tap on free space deselects (panel stays, `remove` disabled); `remove` deletes the selected item via `remove(id)` (Task 4 hooks the widget id release in); `done`, Back, Home, opening the drawer or leaving the app end edit mode. Horizontal swipes on free space still change pages in edit mode.
- [ ] **Step 4:** While edit mode is on, taps do not launch apps and the drawer's swipe-up does not open; swipe down for notifications stays.
- [ ] **Step 5:** Device checks (German), commit `feat: edit mode for the home grid`, push, green CI.

### Task 4: Widget host — bind, show, survive

**Files:**
- Create: `data/WidgetHost.kt`, `ui/home/WidgetCell.kt`
- Modify: `RootdApp.kt` (lazy `widgetHost`), `MainActivity.kt` (start/stop listening with the activity's start/stop, only after the crash guard passed), `ui/home/HomeGrid.kt` (fill the widget slot), `ui/home/EditMode.kt` (`remove` releases the id), `data/AppRepository.kt` (package removal), `AndroidManifest.xml` if needed

**Interfaces:**
- Consumes: Task 1 `WidgetItem`, `prunePackages`; Task 2 widget slot; Task 3 remove hook.
- Produces:

```kotlin
class WidgetHost(context: Context) {            // HOST_ID = 1
    fun startListening(); fun stopListening()
    fun allocateId(): Int
    fun delete(widgetId: Int)
    fun info(widgetId: Int): AppWidgetProviderInfo?
    fun providers(): List<AppWidgetProviderInfo>                  // installed, for this user
    fun bindIfAllowed(widgetId: Int, provider: ComponentName): Boolean
    fun bindIntent(widgetId: Int, provider: ComponentName): Intent // ACTION_APPWIDGET_BIND
    fun needsConfigure(widgetId: Int): Boolean
    fun startConfigure(activity: Activity, widgetId: Int, requestCode: Int)   // AppWidgetHost.startAppWidgetConfigureActivityForResult
    fun createView(context: Context, widgetId: Int): AppWidgetHostView?        // null when the provider is gone
    fun releaseOrphans(keep: Set<Int>)                            // delete host ids not in the layout
}
```

- [ ] **Step 1:** `WidgetHost` as above; every call into `AppWidgetManager`/`AppWidgetHost` is wrapped (`runCatching` + `Log.w`) — providers throw `TransactionTooLargeException`, `SecurityException`, `IllegalArgumentException` in the wild.
- [ ] **Step 2:** `WidgetCell`: `AndroidView` holding one `AppWidgetHostView` per `WidgetItem.id` (kept across recompositions, recreated only when the widget id changes), sized to the span minus the 11 dp inset, with `updateAppWidgetSize`/`updateAppWidgetOptions` (min/max width/height in dp) whenever the size changes. When `createView` returns null or the view throws on layout → the placeholder: filled cell, text `widget unavailable`, and `remove`.
- [ ] **Step 3:** Lifecycle: `startListening()` in `MainActivity.onStart` (after `passCrashGuard()` returned true in `onCreate`), `stopListening()` in `onStop`; nothing in `Application.onCreate`. After the layout is loaded and the host is listening, call `releaseOrphans(keep = widget ids in the layout)` once per process (Review Focus 4).
- [ ] **Step 4:** Touch: in normal mode the widget gets its touches; a long press on a widget must still enter edit mode (intercept in a parent: after the long-press timeout without movement, cancel the child's touch and select the item). In edit mode widgets receive no touches. Vertical swipes that the widget does not consume still reach the drawer/notification detectors (Review Focus 3) — say in the report how.
- [ ] **Step 5:** Removal: `remove` in edit mode and `prunePackages` both end in `widgetHost.delete(widgetId)` for the removed widget items (compare layouts before/after in one place, e.g. a collector on `layoutStore.layout`).
- [ ] **Step 6:** Device checks (German), commit `feat: widget host and widget cells`, push, green CI.

### Task 5: Widget picker, bind/configure flow, resize

**Files:**
- Create: `ui/home/WidgetPicker.kt`
- Modify: `ui/home/HomeMenu.kt`, `ui/home/EditMode.kt`, `MainActivity.kt` (activity results), `ui/home/HomeGrid.kt`

**Interfaces:**
- Consumes: Task 4 `WidgetHost`; Task 1 `spanFor`, `addWidget`, `resize`; Task 3 `resizeHandles` slot and `EditPanel.onAddWidget`.

- [ ] **Step 1:** `WidgetPicker` (opened by `[+ widget]` in the home menu and `+ widget` in the edit panel): a full-screen overlay in the drawer's look; providers grouped by app (app name as a section line, alphabetical), each entry a filled panel with the widget's label and its default size in cells (`2×3`), computed with `spanFor` from `minWidth`/`minHeight` (use `targetCellWidth/Height` when the provider sets them, API 31), capped to 4 columns and the page's rows. A preview image (`loadPreviewImage` / `previewLayout` is NOT required — `loadPreviewImage` off the main thread if cheap, else none). Back closes.
- [ ] **Step 2:** Add flow, as one state machine in `MainActivity` (survives the system dialogs): allocate id → `bindIfAllowed` or launch `bindIntent` for result → if `needsConfigure` launch configure for result → on success `layoutStore.update { addWidget(...) }` on the page the user started from → jump to the page it landed on. Any cancel or failure at any stage → `widgetHost.delete(id)`, nothing added. The pending id survives activity recreation (`rememberSaveable`/saved state) and is released by `releaseOrphans` after process death.
- [ ] **Step 3:** Resize: when the selected item is a widget with `resizeMode != RESIZE_NONE`, show four edge handles (16 dp accent squares at the middle of each allowed edge — only horizontal/vertical ones the provider allows). Dragging a handle previews the new span snapped to cells (same free/occupied highlight as moving) and applies `resize` on release when allowed; limits: `minResizeWidth/Height` and `maxResizeWidth/Height` (when > 0) converted with `spanFor`, the grid edges, and other items.
- [ ] **Step 4:** Unit tests (TDD) for any pure helper added (e.g. `spanRange(minResizeDp, maxResizeDp, cell, inset)`), in `core/`.
- [ ] **Step 5:** Device checks (German) incl. a widget with a configure screen (Sanctumd's shortcut widget), a cancelled bind dialog and a cancelled configure; commit `feat: widget picker, add flow and resize`, push, green CI.

### Task 6: Hardening pass, docs, version 0.2.0

**Files:**
- Modify: `app/build.gradle.kts` (versionCode 3, versionName `0.2.0`), `README.md`, `docs/device-checks.md`, `ui/settings/SettingsScreen.kt`

- [ ] **Step 1:** Settings, section `home`: a line `pages: N · items: M` and a button `[reset home layout]` that asks once (`[really reset?]`) and then clears the layout and releases every widget id.
- [ ] **Step 2:** Walk the five Review Focus items against the final code and fix what does not hold; list each with the code path in the report.
- [ ] **Step 2b:** Short-paths audit (spec 7.13): list every panel, menu, overlay and mode of the app (home menu, `[from dock]` panel, drawer action panel, drawer search, app picker, widget picker, edit mode and its panel, settings, home-app card, crash notification) with: what opens it, what closes it (action done / tap outside / Back / Home), and how many taps its main action takes. Fix every place where something stays open after its action, needs a second tap or a confirmation without risk, or must be scrolled sideways. Put the table in the report.
- [ ] **Step 2c:** Hardening carried over from earlier reviews: `repaired()` drops items with a duplicate `widgetId` (test first); at start, a widget item whose provider info is null AND whose package is not installed is pruned (so an app uninstalled while RootD was not running leaves no `widget unavailable` cell); the edge cases noted as deferred in the plan's ledger that the final code still shows.
- [ ] **Step 3:** README: what 0.2.0 adds, that widgets must be placed anew (Android does not let a launcher take over another launcher's layout). `docs/device-checks.md`: order the `## 0.2.0` checks so the owner can go top to bottom in ten minutes.
- [ ] **Step 4:** Commit `0.2.0: version, readme, device checks`, push, green CI. No tag.

### Task 7: Settings in collapsible sections

**Files:**
- Modify: `ui/settings/SettingsScreen.kt` (split: `SettingsScreen.kt` keeps the frame and the accordion, each section's content moves to `ui/settings/sections/*.kt` or one `SettingsSections.kt` if small)
- Create: `core/SettingsSummary.kt`, `app/src/test/java/org/phioster/rootd/core/SettingsSummaryTest.kt`

**Interfaces:**
- Consumes: `RootdSettings`, `HomeLayout`, the existing section contents and `TerminalButton`/`TerminalToggle`/`TerminalSlider`.
- Produces: `enum class SettingsSection { THEME, TILES, DOCK, DRAWER, HOME, SYSTEM }` and pure `fun sectionSummary(section, settings: RootdSettings, paletteLabel: String, layout: HomeLayout, isHomeApp: Boolean, version: String): String`.

Spec: section 7.12 (binding) and 7.13. Mockup: `.superpowers/sdd/2026-12-14-rootd-widgets/mockup-settings.png`.

- [ ] **Step 1:** Tests first for `sectionSummary`: THEME → palette label lowercase (`japan neon`); TILES → `6 shown` (count of enabled tiles; `1 shown`; `none`); DOCK → `4 apps` / `1 app` / `empty`; DRAWER → `icons, tinted` / `icons` / `list` (icons off); HOME → `2 pages, 7 items` / `1 page, 0 items`; SYSTEM → `home app, v0.2.0` / `not home app, v0.2.0`.
- [ ] **Step 2:** Run — expected compile failure; implement; run — pass.
- [ ] **Step 3:** Accordion: header `> settings` + `close` as today; six rows, 56 dp, filled (`Term` surface), drawn chevron left (right = closed, down = open), name 14 sp, summary right 11 sp dimmed (hidden while open); 8 dp gaps; the open row's content directly below it in a filled block. At most one section open; tapping the open row closes it; all closed when settings open (state not persisted). Opening a section scrolls its header into view at the top. Whole row is the touch target. Open/close animates ≤ 150 ms (`animateContentSize` or equivalent), no bounce.
- [ ] **Step 4:** Move each section's existing content under its row unchanged in behaviour (`theme` palette list; `tiles` toggles, order arrows, opacity; `dock` list with arrows and `x`; `drawer` toggles and hidden apps; `home` pages/items line and `[reset home layout]` from Task 6; `system` set as home app, fallback, last crash, version). Back closes an open section first? No: Back closes settings as today (one tap out — spec 7.13).
- [ ] **Step 4b:** Background choice (spec 7.12a). `core/Settings.kt`: `enum class BackgroundMode(val id: String) { PRESET("preset"), OLED("oled"), ANTHRACITE("anthracite") }`, `RootdSettings.backgroundMode: BackgroundMode = PRESET`, encoded as its id, unknown/missing → PRESET (tests first: round trip, unknown id, missing key). `ui/theme`: `fun Palette.withBackground(mode: BackgroundMode): Palette` modelled on Sanctumd's `Theme.kt` (`BackgroundMode`, around lines 83–115: read it and port the values — OLED: background true black, surfaces a shade above; ANTHRACITE: the neutral dark grey set), accent untouched; `RootdTheme` applies it so every `Term.*` consumer follows. In the `theme` section under the palette list: label `background`, three buttons `preset` / `OLED black` / `anthracite` in one row (selected one filled in accent, all three visible without scrolling at 420 dp), and the explanatory sentence from Sanctumd adapted to RootD in lowercase. THEME's summary becomes `japan neon, oled` when the mode is not PRESET.
- [ ] **Step 4c:** Small carried-over fixes: (1) edit mode — a tap on free space while nothing is selected ends edit mode (with something selected it only deselects, as today); (2) `[reset home layout]` releases widget ids through the one release place only (no extra `releaseOrphans(emptySet())`), and `[really reset?]` disarms after 4 s or on any other interaction in settings; (3) `WidgetHost.reportSize` skips the write when the size it would report equals what the widget's options already hold.
- [ ] **Step 5:** Device checks (German) under `### Task 7`; commit `feat: settings in collapsible sections`, push, green CI.
