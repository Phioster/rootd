# RootD Saving and Restoring States — Implementation Plan (Plan 6)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** RootD 0.6.0 — RootD keeps earlier states of settings and home layout by itself (`auto`), on request (`saved by you`) and before every restore (`before restore`); a state comes back with two taps in the new settings section `backup`, widgets included as far as Android allows; `[export]` / `[import]` carry one state as a file.

**Architecture:** Everything decidable without Android is pure Kotlin in `core/`: the state document, its kinds, file names, retention, the day rule and the labels (`core/Backup.kt`), and the widget restore plan with the `tap to restore` placeholder rule (`core/RestorePlan.kt`). `data/BackupStore.kt` owns `files/backups/` (blocking, one lock, plain `java.io`); `data/Backups.kt` is the one orchestrator (auto rule through two hooks in `SettingsStore` / `LayoutStore`, save, delete, restore pipeline, export, import), free of Android types so both are tested on the JVM with fakes; Android touches it only through `WidgetBinder` (an adapter over `WidgetHost`) and the content resolver streams. A `tap to restore` cell is a `WidgetItem` with a negative widget id, so `HomeGrid.kt` stays untouched; a tap runs the existing `WidgetAddFlow` for exactly that item.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM 2024.12.01), `AppWidgetHost`, Storage Access Framework (`CreateDocument`, `OpenDocument` via `rememberLauncherForActivityResult`), org.json, `java.time`, kotlinx.coroutines, JUnit 4 (`TemporaryFolder` for the data tests). APK and all tests only on GitHub Actions. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` — section **7.18** is binding, including "Festlegungen nach dem Gegenlesen"; **7.8** (stability, safe start), **7.11** (widgets, `widget unavailable`, safe start), **7.12** (accordion), **7.13** (short paths, no confirmations) and **7.17 "Speicherung"** (lenient readers, `gone` / `no access`) are rules for every task.

## Global Constraints

- Package `org.phioster.rootd`; `minSdk 31`, `targetSdk 35`; DejaVu Sans Mono; colours only from `Term.*`; square corners; UI text English, lowercase.
- Wordings exactly: section `backup`; buttons `[save now]` `[export]` `[import]` `[restore]` `[delete]`; kinds `auto` / `saved by you` / `before restore`; lines `restored`, `exported`, `tap to restore`, `made by a newer version`, `not a rootd backup`, `20 saved – delete one first` (en dash), `could not save a state`, `not during safe start`; header summary `none` / `1 state` / `5 states`; times `today 14:02`, `yesterday 18:40`, `mon 14 dec`; export name `rootd-backup-2026-12-16.json`. The plan adds one wording the spec lacks: `could not restore` (Task 5).
- Numbers exactly: keep 7 `auto`, 3 `before restore`; at most 20 `saved by you`, never deleted by RootD; 1 MB (`1_048_576` bytes) checked while reading, not after.
- **Tests do not run on this phone.** No `gradle`, no `tools/ktest.sh`, no `termux/test.sh` locally. Every "run the tests" step is the **CI cycle**: commit, `git push origin main`, wait until `gh run list -R Phioster/rootd --commit "$(git rev-parse HEAD)" --json databaseId -q '.[0].databaseId'` prints an id, then `gh run watch <id> -R Phioster/rootd --exit-status` (the workflow runs `gradle testReleaseUnitTest` and `termux/test.sh`). "Watch it fail" = push the test commit first and let CI go red once; at most one red run per task. Android code is compiled only by CI. Agents never ask for a local test run.
- `core/` has no `android.*` / `androidx.*` import; new pure files are added to `tools/ktest-src.txt` (keeps the list complete; not run here). `data/BackupStore.kt` and `data/Backups.kt` import nothing from Android but `android.util.Log` (stubbed in unit tests by `isReturnDefaultValues`). Tests live in `app/src/test/java/org/phioster/rootd/core/` and `…/data/`. Existing tests are not edited to make them pass, except `SettingsSummaryTest.sectionsAreInSettingsOrder` (gains `BACKUP`, Task 1).
- Not touched: `ui/home/HomeGrid.kt`, `core/NewsSwipe.kt`, `core/PageSwipe.kt`, `ui/news/NewsTap.kt`, `ui/home/Dock.kt`, and in `ui/home/HomeScreen.kt` the `pointerInput` blocks of the home box, the `detectHomeDrags` call and the double-tap gate. `MainActivity.kt` is not changed: the two document launchers live in the section via `rememberLauncherForActivityResult`, as `ShortcutsSection` does (settings stay open across `onStop`, `MainActivity.kt:224-238`).
- Stability (7.8): every disk, stream and widget-service call runs off the main thread and turns any `Throwable` except `CancellationException` into a result value; nothing of this feature runs on the crash-forward path. During safe start (`RootdApp.picturesPaused` after `liftPicturePauseIfDue()`) RootD saves nothing by itself, offers no `[restore]` and no `[import]`; nor while `layoutStore.loaded` is false (auto only).
- Imported files and own state files are hostile input: read capped, decoded with the existing lenient readers (`decodeSettings`, `decodeLayout`), never trusted for widget ids.
- Privacy: states only in `files/backups/` (`android:allowBackup="false"` stays); no network; logs carry kinds, counts, widget ids and exception class names only — never target names, URIs, file contents or the export location.
- Spec 7.13: no confirmation anywhere; rows and buttons ≥ 48 dp; a row's `[restore] [delete]` folds after its action; settings close after `[restore]` and an accepted `[import]`.
- Must keep working exactly as in 0.5.0: home pages, widgets, edit mode, add flow, safe start and `[load widgets]`, orphan release, drawer, dock, prompt, news page, claude panel, settings sections, shortcuts and commands.
- Nobody but the owner drives the phone: agents never start or drive the app, never use adb, never start Claude sessions, never modify `~/.shortcuts/*`. Each task with UI appends German device checks to `docs/device-checks.md` under `## 0.6.0`. No tag, no release.

## Review Focus

1. **A hostile or broken import cannot crash, stall or half-apply:** a file of 1 MB + 1 byte, an empty file, a photo, a JSON array, `[` nested 100 000 deep, the marker with `layout` as a string, 30 000 home items, `code` 999, a `javascript:` link target, a tile `t:` pointing nowhere. Tests: `checkState` cases in `BackupTest` (Task 1); `readCapped` in `BackupStoreTest` (Task 3); import cases in `BackupsTest` (Task 7).
2. **A restore that fails part-way leaves the previous state whole and the way back on disk:** the `before restore` write fails (disk full), the widget service throws mid-plan, a second `[restore]` tap while one runs. Tests: `RestoreTest` (Task 5).
3. **The automatic save never storms, never runs at the wrong time, never pushes real states out:** 50 changes in a minute, the first change after midnight, a change during safe start, an unreadable `layout.json` (its empty layout must never become an `auto`), the app-list prune on an IO thread, the restore's own change, a state dated in the future. Tests: `autoSaveDue` in `BackupTest` (Task 1); `BackupsTest` auto cases (Task 4); `restoreLeavesNoAuto` in `RestoreTest` (Task 5).
4. **After a restore no dead widget id is in the layout, none leaks, none shows twice:** the same id now bound to another provider (every import), one id twice in a state, a provider whose app is gone, a widget that needs its configure screen, a refused bind, a placeholder saved inside a state. Tests: `RestorePlanTest` (Task 2); `widgetsFollowThePlan` in `RestoreTest` (Task 5).
5. **The list stays bounded and its rules hold over time:** the 8th `auto`, the 4th `before restore`, the 21st `saved by you`, two saves in one millisecond, foreign or `.tmp` files in `backups/`, a corrupt own state file (a row that refuses to restore with a line, no crash). Tests: `BackupStoreTest` (Task 3); `loadOfCorruptOwnFile` in `RestoreTest` (Task 5).

---

### Task 1: Pure state — document, kinds, file names, retention, day rule, labels

**Files:**
- Create: `core/Backup.kt`
- Modify: `core/SettingsSummary.kt` (section `BACKUP`, summary), `tools/ktest-src.txt`, `app/src/test/java/org/phioster/rootd/core/SettingsSummaryTest.kt` (order test only); and only so CI compiles: `ui/settings/SettingsScreen.kt` (an empty `BACKUP` branch; content in Task 4)
- Test: `app/src/test/java/org/phioster/rootd/core/BackupTest.kt`

**Interfaces:**
- Consumes: `RootdSettings`, `encodeSettings`, `decodeSettings`, `HomeLayout`, `encodeLayout`, `decodeLayout`, `isLayoutDocument`, `SettingsSection`, `sectionSummary`.
- Produces:

```kotlin
// core/Backup.kt
const val MAX_AUTO = 7; const val MAX_BEFORE_RESTORE = 3; const val MAX_SAVED = 20
const val MAX_STATE_BYTES = 1_048_576
const val MAX_STATE_ITEMS = 500                         // home items taken from a state (builder's cap, see decision)
const val SAVED_FULL_LINE = "20 saved – delete one first"
const val SAVE_FAILED_LINE = "could not save a state"
const val NOT_A_BACKUP_LINE = "not a rootd backup"
const val NEWER_LINE = "made by a newer version"
const val SAFE_START_LINE = "not during safe start"
enum class StateKind(val token: String, val label: String) {
    AUTO("auto", "auto"), SAVED("saved", "saved by you"), BEFORE_RESTORE("before", "before restore")
}
data class StateMeta(val at: Long, val kind: StateKind) { val fileName: String }   // "state-<at>-<token>.json"
fun parseStateFileName(name: String): StateMeta?
data class StateBody(val settings: RootdSettings, val layout: HomeLayout)
fun encodeState(body: StateBody, kind: StateKind, at: Long, versionName: String, versionCode: Long): String
sealed interface StateCheck {
    data class Ok(val body: StateBody) : StateCheck; data object NotAState : StateCheck; data object Newer : StateCheck
}
fun checkState(text: String?, currentVersionCode: Long): StateCheck      // never throws
fun stateCheckLine(check: StateCheck): String?                            // null for Ok
fun expiredStates(metas: List<StateMeta>): List<StateMeta>                // autos past the newest 7, befores past the newest 3, never SAVED
fun savedFull(metas: List<StateMeta>): Boolean                            // 20 or more SAVED
fun autoSaveDue(metas: List<StateMeta>, newest: StateBody?, before: StateBody, nowMs: Long, zone: ZoneId): Boolean
fun stateTimeLabel(at: Long, nowMs: Long, zone: ZoneId): String
fun exportFileName(nowMs: Long, zone: ZoneId): String
fun backupSummary(count: Int): String
// core/SettingsSummary.kt
enum class SettingsSection { THEME, TILES, DOCK, SHORTCUTS, DRAWER, HOME, CLAUDE, NEWS, BACKUP, SYSTEM }
fun sectionSummary(section, settings, paletteLabel, layout, isHomeApp, version, stateCount: Int = 0): String   // BACKUP -> backupSummary(stateCount)
```

Document: one JSON object `{"rootd":"state","format":1,"kind":"<token>","at":<ms>,"version":"0.6.0","code":8,"settings":{…},"layout":{…}}`; `settings` and `layout` are the objects `encodeSettings` / `encodeLayout` produce.

- [ ] **Step 1: Write `BackupTest`** (zone `Europe/Berlin`, "now" = 2026-12-16 15:00 local unless stated):
  - File names: `StateMeta(1765890000000, AUTO).fileName == "state-1765890000000-auto.json"`; parse round trip for all three kinds; `parseStateFileName` → null for `state-12-x.json`, `state--auto.json`, `state-12-auto.json.tmp`, `notes.txt`, `state-99999999999999999999-auto.json`.
  - `stateRoundTripIsLossless`: a body with palette `japan neon`, 3 dock apps, 2 hidden, tiles `[CLOCK, TargetTile(<link id>), DATE]`, one target of each kind, one default news source off plus one custom feed, an extra claude folder, `tileAlpha = 0.5f`, `doubleTapLocks = false`, and a 2-page layout with apps and widgets and `nextId = 40` → `checkState(encodeState(body, BEFORE_RESTORE, t, "0.6.0", 8), 8) == StateCheck.Ok(body)`; the text contains `"rootd":"state"`, `"kind":"before"`, `"version":"0.6.0"`, `"code":8`.
  - Older: `code` 7 with settings lacking `targets` and `newsHideAds` → `Ok`, those fields at their defaults; no `code` at all → `Ok`.
  - Newer: `code` 9 against 8 → `Newer`, also when `settings` is garbage.
  - `NotAState` for: `null`, `""`, `"  "`, `"[]"`, `"{}"`, `{"rootd":"other",…}`, the marker with `settings` a string, with `layout` missing, with `layout` `"x"` (whole or nothing: valid settings do not pass alone), 2 000 random bytes decoded as ISO-8859-1, `"["` repeated 100 000 times, a valid document cut in half. None throws.
  - Hostile entries: a target list with a `javascript:` link and a valid link → only the valid one; tile `t:nowhere` dropped; a layout of 30 000 app items → `Ok` with exactly the first 500 (`MAX_STATE_ITEMS`); a ~1 MB document decodes in under 2 s.
  - `stateCheckLine`: `Newer` → `made by a newer version`, `NotAState` → `not a rootd backup`, `Ok` → null.
  - `expiredStates`: 9 autos → the 2 oldest; 5 befores → the 2 oldest; 25 SAVED → none; a mix applies each rule only to its kind.
  - `savedFull`: 19 → false, 20 → true.
  - `autoSaveDue`: no states → true; an `auto` at 00:10 today → false; an `auto` yesterday 23:59 with now today 00:01 → true; only a SAVED today → true; `before == newest` → false; `newest == null` → true; an `auto` dated tomorrow (clock moved back) → true.
  - `stateTimeLabel`: today 14:02 → `today 14:02`; 2026-12-15 18:40 → `yesterday 18:40`; 2026-12-14 09:31 → `mon 14 dec`; today 00:00 → `today 00:00`; 2026-12-15 23:59 → `yesterday 23:59`; 2025-12-14 → `sun 14 dec`; 2026-12-17 → `thu 17 dec`.
  - `exportFileName(2026-12-16 15:00)` → `rootd-backup-2026-12-16.json`; at 2026-12-16 23:30 → same date (local, not UTC).
  - `backupSummary`: 0 → `none`, 1 → `1 state`, 5 → `5 states`; `sectionSummary(BACKUP, …, stateCount = 5) == "5 states"`.
  - In `SettingsSummaryTest.sectionsAreInSettingsOrder`: `BACKUP` between `NEWS` and `SYSTEM` (the spec adds the section there, 7.12/7.18).
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: `BackupTest` does not compile (unresolved `checkState`).
- [ ] **Step 3: Implement** `core/Backup.kt` and the `SettingsSummary.kt` change. `checkState` order: parse the object (any `Throwable` → `NotAState`), marker `rootd == "state"` else `NotAState`, `code` (a whole number; missing → 0) `> current` → `Newer`, then `settings` and `layout` must both be `JSONObject`s and the layout text must pass `isLayoutDocument`, else `NotAState`; only then decode both with `decodeSettings` / `decodeLayout` and cut the layout to its first `MAX_STATE_ITEMS` items (keeping `nextId`). Labels via `java.time` with `Locale.ENGLISH`, lowercased; `HH:mm`. `autoSaveDue` = no AUTO whose local date equals today's, and `before != newest`.
- [ ] **Step 4: Run the tests** — CI cycle green (all old tests untouched except the order test).
- [ ] **Step 5: Commit** (`core: backup states, retention, day rule and labels`) — pushed in Step 4.

**Decision (controller):** "newer" means a higher `versionCode` than the running app — the spec's words; a missing `code` counts as older so hand-made or early files still load.
**Decision (controller):** a state keeps at most 500 home items — a 1 MB file could hold ~30 000, and `repaired` is quadratic on every frame; 500 is 20 full pages.
**Decision (controller):** a file over 1 MB says `not a rootd backup` — the spec gives no own line, and no real state comes near that size.

---

### Task 2: Pure restore plan — widgets, placeholders, the restored body, what to release

**Files:**
- Create: `core/RestorePlan.kt`
- Modify: `core/WidgetMath.kt` (`widgetIds`, `releasedWidgetIds` ignore ids < 0), `tools/ktest-src.txt`
- Test: `app/src/test/java/org/phioster/rootd/core/RestorePlanTest.kt`

**Interfaces:**
- Consumes: `StateBody` (Task 1), `WidgetItem`, `HomeLayout`, `pruneApps`, `withDockPruned`, `validPackage`, `widgetIds`.
- Produces:

```kotlin
// core/RestorePlan.kt
val WidgetItem.awaitingRestore: Boolean                      // widgetId < 0: a `tap to restore` cell, no widget behind it
sealed interface WidgetStep { data object Keep : WidgetStep; data object Rebind : WidgetStep; data object Drop : WidgetStep }
fun providerPackage(provider: String): String?               // "pkg/cls" -> pkg when validPackage(pkg) and cls is not empty
fun widgetRestorePlan(state: HomeLayout, current: HomeLayout, isInstalled: (pkg: String) -> Boolean): Map<Long, WidgetStep>   // by the state's item id, one per WidgetItem
fun restoredBody(state: StateBody, plan: Map<Long, WidgetStep>, bound: Map<Long, Int>, installedAppKeys: Set<String>?): StateBody
fun replacedWidgets(old: HomeLayout, next: HomeLayout): List<WidgetItem>     // old widgets (id >= 0) whose id next no longer uses
fun HomeLayout.boundAt(itemId: Long, widgetId: Int): HomeLayout?             // the awaiting item now holds widgetId; null when not possible
```

Rules: `Keep` when the id is ≥ 0, not seen earlier in the state, and `current` holds a `WidgetItem` with the same id **and** the same provider string. Otherwise `Drop` when `providerPackage` is null or `!isInstalled(pkg)`, else `Rebind`. In `restoredBody`: Keep → the state's item unchanged (state's place and size); Rebind with `bound[itemId]` → that id; Rebind without → a placeholder id `-1`, `-2`, … in item order; Drop → removed; pages compacted; with `installedAppKeys != null` app items not in it are pruned and the settings get `withDockPruned(installedAppKeys)`; nothing else in the settings changes.

- [ ] **Step 1: Write `RestorePlanTest`:**
  - `keepsWidgetStillOnHome` (state wid 7 `a.b/.W` at page 1 col 2 span 2×2; current wid 7 `a.b/.W` at page 0) → `Keep`; `restoredBody` puts it at page 1 col 2, 2×2.
  - `sameIdOtherProviderIsRebound` (current wid 7 is `x.y/.Z`) → `Rebind`; `deletedWidgetIsRebound`; `uninstalledAppDrops`; bad providers `""`, `"nopkg"`, `"a b/.W"`, `"/x"`, `"a.b/"` → `Drop`; a negative id in the state is never `Keep`, even when current holds the same negative id and provider; one id twice in the state → first `Keep`, second `Rebind`; app items have no entry.
  - `restoredBody`: bound `{item → 31}` → widgetId 31 at the state's place; two unbound → `-1` and `-2`; `Drop` of the only item of page 1 → `pageCount == 1`; installed keys `{a/.A}` → app item `b/.B` gone and `b/.B` out of `dock` and `hidden`; `installedAppKeys = null` → nothing pruned; settings otherwise equal to the state's.
  - `replacedWidgets(old {7, 9, -1}, next {7, -2})` → the item with 9 only; equal layouts → empty.
  - `widgetIds` of a layout with 7 and -1 → `{7}`; `releasedWidgetIds` never returns a negative id; `repaired` keeps two placeholders `-1`, `-2` both; `uninstalledWidgetIds` drops a placeholder whose package is not installed.
  - `boundAt`: awaiting item 4 with 55 → that item's widgetId 55, place and span unchanged; a bound item → null; a missing item → null; 55 already used in the layout → null; widgetId ≤ 0 → null.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: `RestorePlanTest` does not compile.
- [ ] **Step 3: Implement** `core/RestorePlan.kt` and the two `WidgetMath.kt` filters.
- [ ] **Step 4: Run the tests** — CI cycle green; `WidgetMathTest` unchanged and green.
- [ ] **Step 5: Commit** (`core: widget restore plan and tap-to-restore placeholders`) — pushed in Step 4.

**Decision (controller):** a `tap to restore` cell is a `WidgetItem` with a negative widget id, not a new `GridItem` type — `HomeGrid.kt:414-418` switches over the item types and may not be touched; negative ids are never handed out by Android, are unique per layout, survive the layout codec, and an older RootD shows them as `widget unavailable` with `remove`.
**Decision (controller):** a placeholder in a saved state is retried (Rebind), never kept — its number means nothing.

---

### Task 3: Disk — `files/backups/`

**Files:**
- Create: `data/BackupStore.kt`
- Test: `app/src/test/java/org/phioster/rootd/data/BackupStoreTest.kt`

**Interfaces:**
- Consumes: `StateMeta`, `StateKind`, `parseStateFileName`, `expiredStates`, `savedFull`, `MAX_STATE_BYTES` (Task 1).
- Produces:

```kotlin
sealed interface SaveResult { data class Saved(val meta: StateMeta) : SaveResult; data object Full : SaveResult; data object Failed : SaveResult }
/** Blocking; call from an IO thread. One lock for every operation. Never throws. */
class BackupStore(private val dir: File) {
    fun list(): List<StateMeta>                                     // newest first; only regular files whose name parses; missing dir -> empty
    fun save(kind: StateKind, nowMs: Long, text: (at: Long) -> String): SaveResult
    fun read(meta: StateMeta): String?                              // null when missing, unreadable or over MAX_STATE_BYTES
    fun delete(meta: StateMeta): Boolean
}
fun readCapped(input: InputStream, max: Int = MAX_STATE_BYTES): String?   // UTF-8; null when over max or failing; reads at most max + 1 bytes; closes the stream
```

`save`: `mkdirs`; a SAVED while `savedFull(list())` → `Full`, nothing written; `at` = `nowMs`, or one more than the newest existing `at` if that is ≥ `nowMs`; write `<fileName>.tmp`, then `Files.move` with `ATOMIC_MOVE, REPLACE_EXISTING`; any failure → delete the tmp, `Failed`; after a success delete `expiredStates(list())` (failures there ignored).

- [ ] **Step 1: Write `BackupStoreTest`** (`TemporaryFolder`): save → list → read → delete round trip; `list` newest first; 8 autos → 7 left, the oldest gone; 4 befores → 3 left; 20 SAVED plus 10 autos → all 20 SAVED left; the 21st SAVED → `Full`, still 20 files; two saves with the same `nowMs` → two metas `at` and `at + 1`; `notes.txt`, `state-1-x.json`, `state-1-auto.json.tmp` and a directory named `state-5-auto.json` are not listed; `dir` an existing regular file → `save` gives `Failed`, `list` empty, nothing throws; a state file of exactly 1 MB → `read` non-null, 1 MB + 1 byte → null; `readCapped` on an endless counting stream → null after reading ≤ `max + 1` bytes; a stream that throws → null; invalid UTF-8 → a string, no throw.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: unresolved `BackupStore`.
- [ ] **Step 3: Implement** `data/BackupStore.kt` (`@Synchronized` or one `ReentrantLock`; `Log` only with kind and exception class).
- [ ] **Step 4: Run the tests** — CI cycle green.
- [ ] **Step 5: Commit** (`data: backup store in files/backups`) — pushed in Step 4.

**Decision (controller):** one file per state, kind and time in the name — the list shows without reading a single state, and a corrupt file still shows as its row.
**Decision (controller):** the store is blocking and Android-free — the JVM tests can then prove retention and the 1 MB cap without a device.

---

### Task 4: Store hooks, the auto rule, `[save now]`, `[delete]` and the section `backup`

**Files:**
- Create: `data/Backups.kt`, `ui/settings/BackupSection.kt`
- Modify: `data/SettingsStore.kt`, `data/LayoutStore.kt` (the hook only), `data/WidgetHost.kt` (`HostBinder`), `RootdApp.kt` (`val backups by lazy`, `isInstalled` becomes `internal`, `watch()` from `decideSafeStart`), `ui/settings/SettingsScreen.kt` (the `BACKUP` branch, `stateCount`, safe-start flag, refresh on open)
- Test: `app/src/test/java/org/phioster/rootd/data/BackupsTest.kt`, `app/src/test/java/org/phioster/rootd/data/StoreHookTest.kt`

**Interfaces:**
- Consumes: Task 1 and Task 3 in full; `SettingsStore`, `LayoutStore.loaded`, `RootdApp.picturesPaused`, `liftPicturePauseIfDue`, `TerminalButton`, the accordion.
- Produces:

```kotlin
// data/SettingsStore.kt, data/LayoutStore.kt
@Volatile var onChanged: ((before: RootdSettings) -> Unit)? = null   // LayoutStore: (before: HomeLayout)
// called on the changing thread, after a change that made the value different, with the value before it; its exceptions are caught
// data/Backups.kt
interface WidgetBinder {                                  // used from Task 5 on
    fun allocate(): Int?; fun bindIfAllowed(widgetId: Int, provider: String): Boolean
    fun needsConfigure(widgetId: Int): Boolean; fun settle(widgetId: Int); fun delete(widgetId: Int)
}
data class BackupNote(val id: Long, val text: String, val ok: Boolean)
class Backups(
    store: BackupStore, settings: SettingsStore, layout: LayoutStore,
    binder: () -> WidgetBinder,                           // created only by a restore
    isInstalled: (pkg: String) -> Boolean,
    installedAppKeys: () -> Set<String>?,                 // null while the app list is not loaded
    safeStart: () -> Boolean,
    versionName: String, versionCode: Long,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO, main: CoroutineDispatcher = Dispatchers.Main,
    clock: () -> Long = System::currentTimeMillis, zone: () -> ZoneId = ZoneId::systemDefault,
) {
    val states: StateFlow<List<StateMeta>>                // newest first, after refresh()
    val line: StateFlow<String?>                          // the section's line under the buttons
    val note: StateFlow<BackupNote?>                      // the prompt's line (Task 5)
    fun watch()                                           // installs both hooks; once per process
    fun refresh(); fun saveNow(); fun delete(meta: StateMeta)
}
// data/WidgetHost.kt
class HostBinder(private val host: WidgetHost) : WidgetBinder   // each call through WidgetHost's wrappers; provider via ComponentName.unflattenFromString (null -> bind false); allocate null for INVALID_APPWIDGET_ID
// ui/settings/BackupSection.kt
@Composable internal fun BackupSection(backups: Backups, safeStart: Boolean, onClose: () -> Unit)
```

- [ ] **Step 1: Write the tests.** `StoreHookTest` (temp files, a scope on `Dispatchers.Unconfined`): `SettingsStore.update` that changes → hook once with the old value; `update { it }` → no call; a hook that throws → the change stands; the same three for `LayoutStore.update`. `BackupsTest` (stores on temp files, `io = main = Dispatchers.Unconfined`, a settable clock and `safeStart`, zone Berlin):
  - `firstChangeOfTheDaySavesTheStateBeforeIt`: palette change → one AUTO whose body holds the old palette and the current layout.
  - `laterChangesThatDaySaveNothing` (50 changes → still one AUTO); `nextDaySavesAgain` (clock + 1 day → two).
  - `layoutChangeCountsToo` → AUTO with the old layout and the current settings.
  - `noAutoDuringSafeStart`; `noAutoWhenLayoutUnreadable` (`layout.json` holds `{`); `noAutoWhenSameAsNewest` (`saveNow`, then a change: no AUTO); `noAutoForAChangeWithoutDifference`.
  - `failedAutoKeepsTheChange`: `backups` dir is a regular file → the new palette is in the store, `line.value == "could not save a state"`.
  - `saveNowPutsSavedOnTop` (`states.value.first().kind == SAVED`, `line` null); `saveNowAtTwenty` → `line == "20 saved – delete one first"`, still 20; `deleteRemovesTheRow`.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: unresolved `Backups`.
- [ ] **Step 3: Hooks.** In both stores capture the old value inside `state.update`, and after the update call `onChanged` only when the new value differs (inside `runCatching`); `SettingsStore` keeps writing as today. Nothing else in either store changes in this task.
- [ ] **Step 4: Auto rule** in `Backups.watch()`: the settings hook builds `StateBody(before, layout.layout.value)`, the layout hook `StateBody(settings.settings.value, before)`; then: return when `!layout.loaded` or `safeStart()`; return when an `AtomicLong` already holds today's epoch day (else set it — the first change of the day is the one, even if the save then fails: no retry storm on a full disk); then on `io`: `autoSaveDue(store.list(), newest body via checkState(store.read(newest)), before, clock(), zone())` → `store.save(AUTO, …)`; `Failed` → `line = SAVE_FAILED_LINE`; `refresh()`. `saveNow`: on `io`, snapshot taken on the caller's thread before; `Full` → `SAVED_FULL_LINE`, `Failed` → `SAVE_FAILED_LINE`, `Saved` → `line = null`. `delete`: on `io`, then `refresh()`.
- [ ] **Step 5: Wiring.** `RootdApp.backups by lazy { Backups(BackupStore(File(filesDir, "backups")), settingsStore, layoutStore, binder = { HostBinder(widgetHost) }, isInstalled = ::isInstalled, installedAppKeys = { appRepository.apps.value.takeIf { it.isNotEmpty() }?.mapTo(HashSet()) { it.key } }, safeStart = { liftPicturePauseIfDue(); picturesPaused.value }, versionName/versionCode from `packageManager.getPackageInfo(packageName, 0)` (`longVersionCode`), scope = appScope) }`; `decideSafeStart` keeps its once-guard, sets the pause as today when `paused`, and in both cases ends with `backups.watch()` (so the hooks exist only after the safe-start decision, never on the crash-forward path). `SettingsScreen` calls `app.liftPicturePauseIfDue()` and `app.backups.refresh()` once when it opens, passes `stateCount = states.size` to `sectionSummary` and `safeStart = app.picturesPaused.collectAsState().value` to the section.
- [ ] **Step 6: The section.** `[save now]` (`TerminalButton`, ≥ 48 dp); under it the `line` when not null (`Term.Danger` for the three failure lines); during safe start the dim line `not during safe start`. Then one row per state, newest first: left `stateTimeLabel(at, now, zone)` (`bodyMedium`), right `kind.label` (`bodySmall`, `Term.InkDim`), ≥ 48 dp, the whole row the touch target. A tap unfolds `[delete]` under it (`[restore]` joins in Task 5); a tap on another row moves the fold there, on the same row folds it; `[delete]` acts at once and folds. No line on a successful `[save now]`: the new row appears on top.
- [ ] **Step 7: German device checks** (`### Stände merken`): `settings → backup` zeigt rechts `none` bzw. die Anzahl; `[save now]` → oben `today <uhrzeit>` mit `saved by you`, sonst nichts; eine Zeile antippen → `[delete]`, antippen → Zeile weg, ohne Rückfrage; eine andere Einstellung ändern (etwa das Farbschema) und den Bereich neu öffnen → eine Zeile `auto` mit dem Stand davor (nur bei der ersten Änderung des Tages); nach `:crash` (sicherer Start) eine Einstellung ändern → keine neue `auto`-Zeile, im Bereich `not during safe start`.
- [ ] **Step 8: Run** — CI cycle green. **Commit** (`Backup: automatic and hand-saved states, settings section backup`).

**Decision (controller):** the hooks live in the two stores, not at the call sites — every change counts, including the app-list prune on an IO thread (spec: "auch eine, die RootD selbst auslöst"), and no caller can forget it.
**Decision (controller):** `[save now]` and `[delete]` stay available during safe start — the spec withholds only `[restore]` and `[import]` there; a hand save is the owner's own act.

---

### Task 5: Restore — before restore, widgets, both stores, `restored`

**Files:**
- Modify: `data/Backups.kt` (`load(meta)`, `restore`, `restoreNow`, `noteShown`), `data/SettingsStore.kt` and `data/LayoutStore.kt` (`replace`), `ui/settings/BackupSection.kt` (`[restore]`), `ui/home/HomeScreen.kt` (the note → `say`; no gesture code)
- Test: `app/src/test/java/org/phioster/rootd/data/RestoreTest.kt`

**Interfaces:**
- Consumes: `checkState`, `stateCheckLine`, `StateBody` (Task 1); `widgetRestorePlan`, `restoredBody`, `replacedWidgets` (Task 2); `BackupStore` (Task 3); `Backups`, `WidgetBinder`, `HostBinder`, `BackupNote` (Task 4).
- Produces:

```kotlin
// data/SettingsStore.kt
fun replace(next: RootdSettings)                    // = update { next }
// data/LayoutStore.kt
fun replace(next: HomeLayout)                       // whole switch: emits replacedWidgets(old, next) on `removed` (by widget id, not item id), then hook and write as update
// data/Backups.kt
sealed interface Loaded { data class Ok(val body: StateBody) : Loaded; data class Refused(val line: String) : Loaded }
suspend fun load(meta: StateMeta): Loaded           // read + checkState on io; unreadable -> Refused("not a rootd backup")
fun restore(body: StateBody)                        // launches restoreNow in the app scope; runs to the end with the settings closed
suspend fun restoreNow(body: StateBody): String?    // the pipeline; the prompt line, null when ignored (one already running)
fun noteShown(id: Long)
const val RESTORE_FAILED_LINE = "could not restore"
```

Pipeline of `restoreNow`, in this order: an `AtomicBoolean` refuses a second run (null); `safeStart()` → `SAFE_START_LINE`; on `main` snapshot `current = StateBody(settings.value, layout.value)`; on `io` `store.save(BEFORE_RESTORE, …current)` — not `Saved` → `SAVE_FAILED_LINE`, nothing else happens; on `io` the plan against `current.layout`, for each `Rebind`: `allocate()`, then `bindIfAllowed` and `!needsConfigure` → `bound[itemId] = id`, else `delete(id)`; on `main` `next = restoredBody(body, plan, bound, installedAppKeys())`, then `settings.replace(next.settings)` and `layout.replace(next.layout)` back to back, then `settle` every bound id; `refresh()`; → `"restored"`. Any `Throwable` before the two replaces: `delete` every bound id, nothing switched, `RESTORE_FAILED_LINE`. Every outcome is also published as `note` (`ok = true` only for `restored`).

- [ ] **Step 1: Write `RestoreTest`** (fake binder recording calls; ids from 100 up; `needsConfigure` and bind refusal per provider; stores on temp files; Unconfined dispatchers):
  - `restoreWritesBeforeRestoreFirstThenSwitchesBoth`: S1/L1 current, S0/L0 restored → stores hold S0/L0; one `BEFORE_RESTORE` whose `checkState` body is S1/L1; result and note `restored`, `ok = true`.
  - `beforeRestoreFailsNothingChanges` (dir is a file) → stores still S1/L1, binder never called, `could not save a state`, `ok = false`.
  - `widgetsFollowThePlan`: current wid 7 (`a.a/.A`) and 8 (`e.e/.E`); state wid 7 (`a.a/.A`) elsewhere, 9 (`b.b/.B`, gone), 11 (`c.c/.C`, needs configure), 13 (`d.d/.D`, not installed) → 7 at the state's place, 9 as 100, 11 as `-1` with 101 deleted, 13 absent; `settled == [100]`; `layout.removed` emitted the item with 8.
  - `bindRefusedBecomesPlaceholder`; `foreignIdsNeverKept` (state wid 7 `x.x/.X`, current wid 7 `y.y/.Y` → rebound, 7 released).
  - `binderThrowsNothingSwitched` → stores S1/L1, every allocated id deleted, `could not restore`; the `BEFORE_RESTORE` stays on disk.
  - `secondRestoreIgnored`: a binder that calls `restoreNow` from inside `bindIfAllowed` gets null.
  - `refusedDuringSafeStart` → `not during safe start`, nothing written.
  - `appsNoLongerInstalledFallAway` (`installedAppKeys = {a/.A}`): app item `b/.B` and dock entry `b/.B` gone.
  - `restoreLeavesNoAuto`: on a day without states, restore → exactly one state (`before restore`), no AUTO.
  - `loadOfCorruptOwnFile` → `Refused("not a rootd backup")`; a stored state with `code` 99 → `Refused("made by a newer version")`.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: unresolved `restoreNow`.
- [ ] **Step 3: Implement** the pipeline and the two `replace`. Pins and file grants are not touched by a restore.
- [ ] **Step 4: UI.** In the unfolded row `[restore] [delete]`; during safe start only `[delete]`. `[restore]`: `load(meta)` in the composition's scope; `Refused` → its line in the section, settings stay; `Ok` → `backups.restore(body)`, then `onClose()` at once. `HomeScreen`: `val note by app.backups.note.collectAsState()`; `LaunchedEffect(note?.id, resumed)` → `say(note.text, ok = note.ok)`, then `noteShown(id)` after `NOT_FOUND_MS` — the same path as the claude notes (`HomeScreen.kt:179-185`).
- [ ] **Step 5: German device checks** (`### Zurückholen`): vorher `[save now]`; dann eine App auf die Startseite legen, ein Widget entfernen, das Farbschema ändern; die `saved by you`-Zeile → `[restore]`: Einstellungen schließen sich, unten kurz `restored`, Farbschema, App und Widget wie vorher, ohne Rückfrage; das Widget zeigt wieder seinen Inhalt (oder `tap to restore`, falls es eine Einrichtung braucht); oben im Bereich steht jetzt `before restore`, dessen `[restore]` holt den Stand von eben zurück; nach `:crash` bietet eine aufgeklappte Zeile nur `[delete]`.
- [ ] **Step 6: Run** — CI cycle green. **Commit** (`Backup: restore with before-restore state and widget rebinding`).

**Decision (controller):** settings close at `[restore]`'s tap, after the state file was checked, not after the whole pipeline — the close is the action done (7.13); the pipeline runs in the app scope and says `restored` in the prompt.
**Decision (controller):** a restore pins and releases nothing — `syncPins` would unpin the current state's shortcuts and make the way back lossy; an unused pin is harmless and the next edit reconciles it.
**Decision (controller):** `could not restore` is added for a failure after the `before restore` was written — the spec names no line for it, and a silent failure would look like success.

---

### Task 6: `tap to restore` cells

**Files:**
- Modify: `ui/home/WidgetCell.kt` (placeholder variant, label), `ui/home/WidgetAddFlow.kt` (`restoreAt`), `data/WidgetHost.kt` (`providerLabel`), `ui/home/HomeScreen.kt` (the `WidgetCell` call site only)
- Test: `boundAt` cases already in `RestorePlanTest` (Task 2); German device checks

**Interfaces:**
- Consumes: `WidgetItem.awaitingRestore`, `HomeLayout.boundAt` (Task 2); `WidgetAddFlow` as it is; `cleanLabel`.
- Produces:

```kotlin
// ui/home/WidgetCell.kt — new parameters with defaults
fun WidgetCell(item, views, metrics, editMode, paused, onLongPress, onRemove, hiddenFromAccessibility = false,
               restoreLabel: String = "", onRestore: () -> Unit = {})
@Composable internal fun rememberProviderLabel(host: WidgetHost, provider: String): String   // IO lookup; until then and on failure the package's last segment
// data/WidgetHost.kt
fun providerLabel(provider: String): String?        // installed provider's loadLabel, cleaned (cleanLabel, 60); null when not offered
// ui/home/WidgetAddFlow.kt
fun restoreAt(item: WidgetItem)                     // the normal add flow (bind, consent dialog, configure) for this item's place
```

- [ ] **Step 1: The cell.** `item.awaitingRestore` is checked first: the placeholder panel of `widget unavailable` with a bordered `tap to restore` box (clickable, ≥ 48 dp high) instead of the label, the widget's name small and dim under it (one line, ellipsis), then `remove` as today. Only the two boxes are clickable, so the free panel keeps the long press into the edit mode. `onRemove` as for the other placeholders.
- [ ] **Step 2: The flow.** `Pending` gains `replace: Long? = null` (saved state key `replace`, absent = null). `restoreAt` parses the provider (`ComponentName.unflattenFromString`; null → `failures++`) and runs `start`'s path with `fromPage = item.page`, `select = false`, `replace = item.id`. In `place`, a flow with `replace` does not wait for rows: `store.layout.value.boundAt(replace, id)` null (the cell was removed or moved on) → `fail(p)`; else `store.update { it.boundAt(replace, id) ?: it }`, `host.settle(id)`, outcome on the item's page, no edit mode. Cancel and failure keep the placeholder; failures count as today (`widget not added`).
- [ ] **Step 3: Wire** in `HomeScreen`'s `widget` lambda: `restoreLabel = rememberProviderLabel(app.widgetHost, item.provider)` only when `item.awaitingRestore`, `onRestore = { widgetAdd.restoreAt(item) }`.
- [ ] **Step 4: German device checks** (`### tap to restore`): ein Widget mit Einrichtung (etwa ein Sanctumd-Widget) auf die Startseite, `[save now]`, das Widget entfernen, die Zeile zurückholen → an seinem Platz `tap to restore`, darunter klein sein Name; antippen → Androids Erlauben-Dialog bzw. die Einrichtung, danach sitzt das Widget genau dort; abbrechen → das Feld bleibt; `remove` nimmt es weg; langer Druck auf die freie Fläche des Feldes startet den Bearbeiten-Modus wie bei jedem Widget.
- [ ] **Step 5: Run** — CI cycle green (compile). **Commit** (`Home: tap to restore cells run the add flow for their place`).

**Decision (controller):** `tap to restore` is a box inside the placeholder, not the whole cell — a clickable over the whole cell would compete with the long press that `HomeGrid.kt` owns.

---

### Task 7: `[export]` and `[import]`

**Files:**
- Modify: `data/Backups.kt` (`export`, `load(open)`), `ui/settings/BackupSection.kt` (buttons, launchers)
- Test: additions to `app/src/test/java/org/phioster/rootd/data/BackupsTest.kt`

**Interfaces:**
- Consumes: `encodeState`, `exportFileName`, `readCapped`, `checkState`, `Loaded`, `restore` (Tasks 1, 3, 5).
- Produces:

```kotlin
suspend fun export(open: () -> OutputStream?): Boolean     // the in-memory state as SAVED, now; sets line "exported" or "could not save a state"
suspend fun load(open: () -> InputStream?): Loaded          // import: readCapped + checkState on io; null stream, throw, over 1 MB, not a state -> Refused("not a rootd backup"); newer -> Refused("made by a newer version")
```

- [ ] **Step 1: Tests** in `BackupsTest`: `exportThenImportIsLossless` (export into a `ByteArrayOutputStream`, `load` from its bytes → `Ok` equal to the current settings and layout); `importOverOneMegabyte` (1 MB + 1 byte, counting stream: ≤ 1 MB + 1 read) → `not a rootd backup`; `importGarbage`, `importEmpty`, `importNullStream`, `importThrowingStream` → `not a rootd backup`; `importNewer` → `made by a newer version`; `exportFailure` (`open` returns null, or a stream that throws on write) → false and `line == "could not save a state"`; `exportSuccess` → `line == "exported"`.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: unresolved `export`.
- [ ] **Step 3: Implement** both in `Backups`; nothing about the stream's URI is logged.
- [ ] **Step 4: UI.** The top row reads `[save now]   [export]   [import]` (a `FlowRow`, wraps, never scrolls sideways); during safe start `[import]` is not shown. `[export]` → `rememberLauncherForActivityResult(CreateDocument("application/json"))` launched with `exportFileName(now, zone)`; a result URI → `export { resolver.openOutputStream(uri, "wt") }`; cancel → nothing. `[import]` → `OpenDocument()` with `arrayOf("*/*")`; a result URI → `load { resolver.openInputStream(uri) }` → `Refused` → its line in the section; `Ok` → `backups.restore(body)`, `onClose()`. No persistable grant is taken. A launcher that cannot start (no documents UI) → `could not save a state` for export, `not a rootd backup` for import.
- [ ] **Step 5: German device checks** (`### Datei zum Mitnehmen`): `[export]` öffnet Androids „Speichern unter“ mit `rootd-backup-<heutiges datum>.json`; speichern → im Bereich `exported`; in der Dateien-App liegt die Datei; etwas ändern, `[import]` → diese Datei → Einstellungen schließen sich, `restored`, alles wie beim Export, oben `before restore`; `[import]` mit einem Foto → `not a rootd backup`, die Einstellungen bleiben offen; Abbrechen in der Auswahl ändert nichts.
- [ ] **Step 6: Run** — CI cycle green. **Commit** (`Backup: export and import one state as a file`).

**Decision (controller):** the picker offers every file type — file managers label JSON inconsistently, and the reader decides by content anyway.

---

### Task 8: Read-through, docs, version 0.6.0

**Files:** whatever Step 1 finds; `docs/device-checks.md`, `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md`, `README.md`, `app/build.gradle.kts`

- [ ] **Step 1: Walk the five Review Focus items through the final code**, one written verdict each with file:line; fix what does not hold (with a test where the fix is pure). In addition: grep every `Log.` added by this plan — no names, URIs or contents; nothing of `Backups` runs at process start or on the crash-forward path (the hooks exist only after `decideSafeStart`); no disk call on the main thread.
- [ ] **Step 2: Untouched files:** `git diff 46a8578 -- app/src/main/java/org/phioster/rootd/ui/home/HomeGrid.kt app/src/main/java/org/phioster/rootd/core/NewsSwipe.kt app/src/main/java/org/phioster/rootd/core/PageSwipe.kt app/src/main/java/org/phioster/rootd/ui/news/NewsTap.kt app/src/main/java/org/phioster/rootd/ui/home/Dock.kt app/src/main/java/org/phioster/rootd/MainActivity.kt` is empty; in `HomeScreen.kt` the `pointerInput` blocks, the `detectHomeDrags` call and the double-tap gate are byte-identical to `46a8578`.
- [ ] **Step 3: Spec.** Section 3: the non-goal "keine Sicherung/Wiederherstellung des Layouts" gets "(kommt mit 0.6.0, siehe 7.18)", as the deeplinks line has. Section 7.12: "Nachtrag 0.6.0: neuer Bereich `backup` vor `system` (Stand rechts `none` / `5 states`); Inhalt in 7.18." Section 7.18's heading drops "Entwurf".
- [ ] **Step 4: Device checks.** `docs/device-checks.md` `## 0.6.0` as ONE German list in the order the owner tests (the per-task sections merged, nothing dropped), starting with: `Achtung: vor dem ersten Zurückholen einmal [save now], dann ist der jetzige Stand sicher.` and ending with the 0.5.0 regressions (Startseiten-Gesten, Widget hinzufügen, sicherer Start mit `[load widgets]`).
- [ ] **Step 5: README:** section `Stand 0.6.0` (what a state holds and what not, when RootD saves by itself, 7 / 3 / 20, restore and its way back, widgets and `tap to restore`, export/import, that states die with an uninstall and only an exported file survives, privacy); `Was folgt` updated (folders deferred).
- [ ] **Step 6:** `versionCode = 8`, `versionName = "0.6.0"`. Commit, CI cycle green. No tag.

---

## Self-review notes (writer)

- **Spec coverage (7.18):** what a state holds → Task 1; when RootD saves (day rule, equality, before restore, retention, never main thread / safe start / unreadable layout, failure line) → Tasks 1, 3, 4, 5; section `backup` (place, summary, rows, labels, unfold, `[save now]`, `[delete]`, `[restore]`) → Tasks 1, 4, 5; both-or-none and before-restore-first → Task 5; widgets keep / rebind / `tap to restore` / drop and release → Tasks 2, 5, 6; apps and dock pruned, targets `gone` / `no access` unchanged → Task 5 (via 7.17's existing states); older / newer states → Task 1; export, import, 1 MB while reading, hostile input → Tasks 1, 3, 7; privacy → Global Constraints, Task 8 Step 1; safe start without `[restore]` / `[import]` → Tasks 4, 5, 7; spec non-goal and 7.12 → Task 8. Non-goals (cloud, scheduled saves, wallpaper, news/weather/icons/claude list, names, partial restore) appear in no task.
- **Types:** `StateBody` / `StateMeta` / `StateKind` / `StateCheck` (Task 1) → `BackupStore` (Task 3) → `Backups` (Tasks 4, 5, 7); `WidgetStep` and the plan functions (Task 2) → `restoreNow` (Task 5); `awaitingRestore` / `boundAt` (Task 2) → `WidgetCell` / `WidgetAddFlow.restoreAt` (Task 6); `WidgetBinder` and `HostBinder` declared in Task 4, first called by `restoreNow` in Task 5.
- **Review Focus → owning tests:** 1 → `BackupTest` `NotAState`/hostile cases, `BackupStoreTest` `readCapped`, `BackupsTest` import cases; 2 → `RestoreTest` `beforeRestoreFailsNothingChanges`, `binderThrowsNothingSwitched`, `secondRestoreIgnored`; 3 → `autoSaveDue` cases, `BackupsTest` auto cases, `restoreLeavesNoAuto`; 4 → `RestorePlanTest`, `widgetsFollowThePlan`, `foreignIdsNeverKept`; 5 → `BackupStoreTest`, `loadOfCorruptOwnFile`.
- **Spec points the plan had to decide:** the mockup shows `yesterday` without a time, the text `yesterday 18:40` — the plan follows the text; no line for a too-large import (→ `not a rootd backup`), an export failure (→ `could not save a state`) or a failure after `before restore` (→ new `could not restore`); "das Dock kommt vollständig" next to "Apps, die nicht mehr installiert sind, fallen weg (wie heute beim Laden)" — today's load prunes the dock (`AppRepository.kt:105`), so the restore does too.
