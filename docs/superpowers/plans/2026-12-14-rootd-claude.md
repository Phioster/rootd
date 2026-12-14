# RootD Claude Area — Implementation Plan (Plan 3 of 3)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** RootD 0.3.0 — a status tile `claude` that shows how many Claude Code sessions run, and a list that unfolds above the dock from which the owner continues a session (background start + Claude app), opens it in Termux, pins it, or creates a new project — without touching what works in 0.2.0.

**Architecture:** One new Termux script (`termux/rootd-claude`, subcommands `list|start|term|new`) is the only thing that knows about `claude`, `~/.claude-sessions` and the project folders; it prints JSON. RootD calls it through Termux's `RUN_COMMAND` service (`data/TermuxBridge.kt`), gets the result back through a `PendingIntent`, and keeps the last list in a cache file (`data/ClaudeRepository.kt`). Everything decidable without Android (JSON decoding, ordering, labels, diagnosis, pins) is pure Kotlin in `core/ClaudeList.kt`. The UI is one tile in the existing status row and one overlay panel in `HomeScreen`.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2024.12.01), org.json, JUnit 4 via `tools/ktest.sh`; bash + `jq` for the script; Termux `RUN_COMMAND` intent; APK built only by GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` — section **7.14** is binding (it replaces the placement of 7.1/7.6); the script side of **7.6** still applies; **7.13** (short paths) and **7.8** (stability) are rules for every task. Mockup: `~/downloads/rootd/rootd-claude-entwurf.png`, variant **C** only (right-hand screen).

## Global Constraints

- Package `org.phioster.rootd`; `minSdk 31`, `targetSdk 35`; DejaVu Sans Mono; colours only from `Term.*` (panels over the wallpaper use `Term.Panel` with `Term.TileAlpha`); square corners; UI text English, lowercase.
- `core/` has no `android.*` / `androidx.*` imports and is unit-tested first (TDD) with `nice -n 19 tools/ktest.sh` (193 tests before this plan). New pure files are registered in `tools/ktest-src.txt`.
- This is a phone: never run `gradle`, nothing heavy, one job at a time with `nice -n 19`; CI compiles. Every task ends with a push to `main` and a green CI run. No tag, no release.
- Nobody but the owner drives the phone. Each task appends its device checks in German to `docs/device-checks.md` under `## 0.3.0`.
- **Existing Termux scripts are never modified** (`~/.shortcuts/*`, `~/.local/bin/claude-titel`, `claude-projekt`, …). New scripts live in the repo under `termux/` and are copied to `~/.local/bin` by `termux/install.sh`. `~/.local/bin` is not in PATH: always full paths. `~/.claude-sessions` (lines `Name|Session-ID|Folder`) stays the source of truth; the only write to it is appending one line for a new project, exactly as `~/.shortcuts/Neue Idee` does.
- No code copied from third-party launchers or apps.
- Must keep working exactly as in 0.2.0: crash guard and fallback (no Termux call, no repository, no receiver work on the crash-forward path — `RootdApp` properties stay lazy), pages/grid/widgets/edit mode, drawer, dock, prompt, settings, safe start.
- Spec 7.13: the panel closes by itself after every executed action, and on tap outside, Back, Home and `onStop`. No confirmations. Nothing needs sideways scrolling; touch targets ≥ 48 dp.
- Termux contract (verified against the Termux wiki "RUN_COMMAND Intent" and `TermuxConstants`): permission `com.termux.permission.RUN_COMMAND` (runtime permission); explicit service `com.termux/com.termux.app.RunCommandService`, action `com.termux.RUN_COMMAND`; extras `com.termux.RUN_COMMAND_PATH` (String), `com.termux.RUN_COMMAND_ARGUMENTS` (String[]), `com.termux.RUN_COMMAND_WORKDIR`, `com.termux.RUN_COMMAND_BACKGROUND` (boolean), `com.termux.RUN_COMMAND_SESSION_ACTION` (`"0"` = new session and open the Termux activity), `com.termux.RUN_COMMAND_PENDING_INTENT` (Parcelable); the result arrives as Bundle extra `result` with `stdout`, `stderr`, `exitCode` (int), `err` (int), `errmsg`. `allow-external-apps = true` is set in `~/.termux/termux.properties` since 2026-12-14.
- Claude app on this phone: package `com.anthropic.claude` (launcher activity `.mainactivity.MainActivity`); RootD opens it with `getLaunchIntentForPackage`, never by a hard-coded activity name.
- Script output is data, never code: titles and folders may contain `|`, quotes, emoji, newlines-free arbitrary text; JSON is built only with `jq`, decoded tolerantly (a broken entry is dropped, never the whole list).

## Review Focus

1. **Termux not usable**: Termux not installed, permission not granted or revoked, `allow-external-apps` off, script not installed, Termux killed or not answering within the timeout → the panel shows one line saying what is missing (with the one action that fixes it where RootD can), the tile shows `claude` / `setup`, and the rest of RootD is unaffected. No crash on `SecurityException` / `IllegalStateException` from `startService`.
2. **A session started twice**: double tap on a row, tap while the list still says "not running" because the cache is old, tap on a row whose session was started from the Termux widget a second ago → never two processes on one session id (guard in the UI *and* in the script).
3. **Stale cache**: a cached list shows a session as `running` that died, or misses one that was started elsewhere → `running` is only shown from a list received in this process; cached entries show without it until the first fresh answer.
4. **Hostile text**: session names with `|`, `"`, `\`, `,`, `$(…)`, emoji, 200 characters; folders that no longer exist; an empty or missing `~/.claude-sessions`; a new-project name that is empty, only symbols, or already exists as a folder.
5. **Lifecycle**: a result arriving after the activity or the whole process is gone; process death while the new-project form is open; Home pressed while `[all N]` with the keyboard is open; the list refreshing under the finger during a long press.

---

### Task 1: The Termux script `rootd-claude` and its installer

**Files:**
- Create: `termux/rootd-claude` (bash, executable), `termux/install.sh`, `termux/test.sh`, `termux/README.md` (German, short: what it is, how to install, what it never touches)

**Interfaces:**
- Consumes (read-only, by full path): `~/.claude-sessions`, `~/.local/bin/claude-titel <file> [--nur-eigener]`, `~/.claude/projects/<slug>/<id>.jsonl` (slug = folder path with `/` and `.` replaced by `-`, as in `claude-projekt`), `claude agents --json` (array of `{sessionId, cwd, kind, name, state|status, …}` — the set of active sessions), `claude --bg --remote-control [name] --resume <id>` ("continues that session in the background under the same ID"), `claude stop|rm <id>`.
- Produces — the command line later tasks call (`$1` = subcommand):

```
rootd-claude list [<pinned-folder>…]   → stdout: one JSON object, exit 0
rootd-claude start <key>               → starts in the background unless already active; stdout JSON {"ok":true,"state":"started"|"running"} or {"ok":false,"error":"…"}
rootd-claude term <key>                → exec's the foreground claude for a terminal session (called with BACKGROUND=false)
rootd-claude new <name> <description>  → folder + line in ~/.claude-sessions + background start; stdout JSON {"ok":true,"key":"s:<id>","dir":"…"} or {"ok":false,"error":"exists"|"name"|"…"}
```

`list` JSON (exact field names): `{"v":1,"items":[{"key":"s:<uuid>"|"p:<abs folder>","kind":"session"|"project","id":"<uuid or \"\">","title":"…","dir":"<abs folder>","last":<epoch seconds, 0 if never saved>,"running":true|false}]}`.

- [ ] **Step 1: Write `termux/test.sh` first** — runs the script against a throwaway `HOME` (a temp dir with a fixture `.claude-sessions`, fake `.claude/projects/*/*.jsonl`, a stub `claude` and stub `claude-titel` placed via `ROOTD_CLAUDE_BIN` / `ROOTD_TITLE_BIN` overrides) and checks with `jq -e`: a line with a title containing `"`, `\`, `$(touch pwned)`, an emoji and 200 characters comes back byte-identical in `title`; a name with a comma survives; a line with a missing id is skipped; a missing or empty `.claude-sessions` gives `{"v":1,"items":[]}`; a session whose id is in the stub's `agents --json` has `running:true`; a pinned folder with history appears as `kind:"project"` and is `running` when an active session has that `cwd`; a pinned folder in which a named session already lives is NOT emitted as a project row; `last` equals the transcript's mtime; `start` of an active id prints `"state":"running"` and does not call the stub's start; two `start` calls 1 s apart for an inactive id call the stub's start once (lock); `new ""` and `new "///"` give `"error":"name"`; `new` with an existing folder gives `"error":"exists"` and appends nothing. Run it: it fails (no script).
- [ ] **Step 2: Write `termux/rootd-claude`.** Rules the tests do not fully pin:
  - Titles: `claude-titel <jsonl> --nur-eigener`, falling back to the name from the map (as `~/.shortcuts/claude` does); project rows: the folder's base name.
  - Project rows: every folder given as argument that exists; plus nothing else. Its session = the newest `*.jsonl` in its slug directory.
  - `start s:<id>`: `cd` to the folder (or `$HOME`); saved transcript → `claude --bg --remote-control "<title>" --resume <id>`; never saved → `claude --bg --remote-control "<title>" --session-id <id>`. `start p:<dir>`: resume the folder's newest session id the same way, or a fresh `claude --bg --remote-control "<folder name>"` when it has none. Always with `env -u CLAUDE_CODE_EXECPATH -u CLAUDE_CODE_CHILD_SESSION` as in `tasks/Auftrag`.
  - Double-start guard: re-read `claude agents --json` immediately before starting; plus a lock directory `$TMPDIR/rootd-claude-<key hash>.lock` that is honoured for 30 s.
  - `term`: same resolution, but `exec claude --resume <id>` / `--session-id <id>` / `--continue` in the foreground (logic of `~/.shortcuts/claude` and `claude-projekt`, re-implemented, not sourced). If the session is already active in the background: `exec claude attach <id>`.
  - `new`: slug rule and the appended line exactly as in `~/.shortcuts/Neue Idee`; the first prompt is `Neue Projektidee „<name>“ (Ordner <dir>). <description or "Ich erzähle dir gleich mehr.">`; started with `--bg --remote-control "<name>" --session-id <id>`.
  - Every failure prints a JSON error object and exits non-zero; nothing is written to the terminal besides the one JSON document (stderr may carry diagnostics).
- [ ] **Step 3: Run `nice -n 19 termux/test.sh`** — all checks pass.
- [ ] **Step 4: `termux/install.sh`** copies `rootd-claude` to `~/.local/bin/` (mode 755), refuses to overwrite any file other than a previous `rootd-claude`, checks `jq` and `claude` exist, checks `allow-external-apps = true` in `~/.termux/termux.properties` (prints what to change, changes nothing), prints the result in German. Run it once; then run the real `~/.local/bin/rootd-claude list ~/sanctumd ~/glyphsmith ~/flaresmith | jq .` and paste the shape (titles shortened) into the report.
- [ ] **Step 5: Verify the background resume once, for real, in a scratch folder** (`~/rootd-claude-probe`): `new` → the id appears in `claude agents --json` → `start` reports `running` → `claude stop <id>` and `claude rm <id>`, remove the probe folder and its line from `~/.claude-sessions`. Report the exact commands and outputs. If `--bg` cannot be combined with `--session-id` or `--remote-control`, stop and report instead of guessing.
- [ ] **Step 6: Commit and push** (`termux: rootd-claude script (list/start/term/new) and installer`), CI green.

**Decision (controller):** one script with subcommands instead of four files — one thing to install and to keep in sync.
**Decision (controller):** project rows come only from the pinned folders RootD passes in — the spec's "Projektordner" are the pinned ones (Sanctumd, Glyphsmith, Flaresmith); scanning `$HOME` would list every folder that ever saw Claude.
**Decision (controller):** a session active in a plain Termux terminal (kind `interactive`) also counts as `running` — a second process on it is exactly what must never happen.
**Decision (controller):** the one real probe in Step 5 costs a few tokens of a background session and is stopped at once — cheaper than discovering on the owner's phone that the flags do not combine.

---

### Task 2: Pure model — list, order, labels, pins, diagnosis

**Files:**
- Create: `app/src/main/java/org/phioster/rootd/core/ClaudeList.kt`, `app/src/test/java/org/phioster/rootd/core/ClaudeListTest.kt`
- Modify: `core/Settings.kt` (+ its test), `core/SettingsSummary.kt` (+ its test), `core/PromptAction.kt` only if a helper is needed, `tools/ktest-src.txt`

**Interfaces — Produces (exact):**

```kotlin
enum class ClaudeKind { SESSION, PROJECT }
data class ClaudeEntry(val key: String, val kind: ClaudeKind, val id: String, val title: String,
                       val dir: String, val lastUsed: Long, val running: Boolean)
/** Tolerant: null for text that is no list document; broken items are dropped; duplicate keys keep the first. */
fun decodeClaudeList(text: String?): List<ClaudeEntry>?
/** Cached lists never claim `running` (Review Focus 3). */
fun List<ClaudeEntry>.asCached(): List<ClaudeEntry>
/** running first (most recent first), then pinned in pin order, then the rest by lastUsed descending; ties by title. */
fun orderClaude(entries: List<ClaudeEntry>, pins: List<String>): List<ClaudeEntry>
const val CLAUDE_SHORT_ROWS = 6
fun claudeFilter(entries: List<ClaudeEntry>, query: String): List<ClaudeEntry>   // case-insensitive, title or folder name
/** "running" | "pinned" | relative time | "" */
fun claudeTag(entry: ClaudeEntry, pins: List<String>, nowSeconds: Long): String
fun relativeTime(nowSeconds: Long, thenSeconds: Long): String
fun claudeTileText(runningCount: Int, problem: ClaudeProblem?): String             // "2 run" | "idle" | "setup"
enum class ClaudeProblem(val line: String) {
    TERMUX_MISSING("termux is not installed"), PERMISSION("termux permission missing"),
    EXTERNAL_APPS("termux: set allow-external-apps = true"), SCRIPT_MISSING("run termux/install.sh in termux"),
    NO_ANSWER("termux did not answer"), FAILED("claude list failed")
}
data class TermuxOutcome(val exitCode: Int?, val err: Int?, val errmsg: String?, val stdout: String?, val timedOut: Boolean)
fun claudeProblem(termuxInstalled: Boolean, permissionGranted: Boolean, outcome: TermuxOutcome?): ClaudeProblem?
/** Result of start/new: parsed `{"ok":…}` document; anything else is a failure. */
data class ClaudeAck(val ok: Boolean, val state: String?, val key: String?, val error: String?)
fun decodeClaudeAck(text: String?): ClaudeAck
fun pinKey(entry: ClaudeEntry): String = entry.key
```

Settings additions: `TileId.CLAUDE`; `RootdSettings.claudePins: List<String>` (default: `p:` + the three folders `sanctumd`, `glyphsmith`, `flaresmith` under `/data/data/com.termux/files/home/`), `fun RootdSettings.toggleClaudePin(key: String)`, `fun RootdSettings.pinnedFolders(): List<String>` (the `p:` keys without prefix); one-time migration flag `claudeTileOffered: Boolean` — `decodeSettings` of a document without the flag appends `TileId.CLAUDE` to `tiles` once and sets it; a document with the flag keeps the owner's choice. `SettingsSection.CLAUDE` (between `HOME` and `SYSTEM`), summary `"3 pinned"` / `"1 pinned"` / `"none pinned"`.

- [ ] **Step 1: Write the failing tests** in `ClaudeListTest.kt` (and extend the settings/summary tests):
  - decode: the document from Task 1's shape; titles with `"`, `\`, `|`, emoji round-trip; item without `key` dropped, others kept; `"last"` missing → 0; unknown `kind` dropped; blank / array / truncated text → `null`; `{"v":1,"items":[]}` → empty list; duplicate key keeps the first.
  - `asCached` clears every `running`.
  - order: running before pinned before recent; pinned keep the order of `pins`; a pinned *and* running entry appears once, among the running; ties stable by title.
  - `relativeTime` (now = T): T−30 s → `now`; T−5 min → `5m`; T−59 min 59 s → `59m`; T−60 min → `1h`; T−23 h → `23h`; T−24 h → `yesterday`; T−47 h → `yesterday`; T−48 h → `2d`; T−13 d → `13d`; T−14 d → `2w`; T−400 d → `57w`; then = 0 → `""`; then in the future → `now`.
  - `claudeTag`: running wins over pinned wins over time.
  - `claudeTileText(0, null)` = `idle`, `(1, null)` = `1 run`, `(12, null)` = `12 run`, any problem → `setup`.
  - `claudeProblem`: not installed → `TERMUX_MISSING`; no permission → `PERMISSION`; `errmsg` containing `allow-external-apps` → `EXTERNAL_APPS`; `exitCode` 126/127 or `errmsg` naming the script path as not found / not a regular file → `SCRIPT_MISSING`; `timedOut` → `NO_ANSWER`; exit 0 with undecodable stdout or any other non-zero → `FAILED`; exit 0 with a list → `null`.
  - `decodeClaudeAck`: `{"ok":true,"state":"started"}`, `{"ok":false,"error":"exists"}`, garbage → `ok=false`.
  - settings: old document (no flag) gains `CLAUDE` as the last tile exactly once; a document with the flag and without the tile stays without; pins round-trip; `toggleClaudePin` adds at the end / removes; unknown tile names in a stored list are still ignored.
- [ ] **Step 2: Run `nice -n 19 tools/ktest.sh`** — the new tests fail to compile or fail.
- [ ] **Step 3: Implement** `core/ClaudeList.kt` and the settings changes. org.json only; no clock inside the functions (time is a parameter).
- [ ] **Step 4: Run the tests** — all green; report the count.
- [ ] **Step 5: Commit and push**, CI green (the app must still compile: every `when (TileId)` and `when (SettingsSection)` gets a branch — the tile shows `claude` / `idle` and does nothing yet, the section shows an empty body).

**Decision (controller):** the `claude` tile is switched on once for existing installs (7 tiles → a third row on page 1) — without it nothing would lead to the list except `:c`; the owner was told and can switch a tile off.
**Decision (controller):** time labels `now, 5m, 2h, yesterday, 3d, 2w` — short enough for the tag column of the mockup.
**Decision (controller):** default pins are stored with the absolute Termux home path — RootD is a one-phone app and the script needs absolute folders.

---

### Task 3: Termux bridge, repository, permission

**Files:**
- Create: `data/TermuxBridge.kt`, `data/TermuxResultReceiver.kt`, `data/ClaudeRepository.kt`
- Modify: `AndroidManifest.xml`, `RootdApp.kt` (lazy `termuxBridge`, `claudeRepository`), `MainActivity.kt` (refresh on return to home; permission request), the first-start permission code (add the Termux permission to the existing request)

**Interfaces:**
- Consumes: Task 1's command line; Task 2's `decodeClaudeList`, `asCached`, `claudeProblem`, `TermuxOutcome`, `decodeClaudeAck`, `pinnedFolders()`.
- Produces (exact):

```kotlin
class TermuxBridge(context: Context, scope: CoroutineScope) {
    val installed: Boolean; val permissionGranted: Boolean
    /** Never throws. Background runs return the outcome or timedOut=true after [timeoutMs]. */
    suspend fun run(args: List<String>, timeoutMs: Long = 8_000): TermuxOutcome
    /** Foreground terminal session (opens Termux). False when the service could not be started. */
    fun openTerminal(args: List<String>): Boolean
}
data class ClaudeState(val entries: List<ClaudeEntry>, val fresh: Boolean, val problem: ClaudeProblem?,
                       val loading: Boolean, val starting: Set<String>)
class ClaudeRepository(…) {
    val state: StateFlow<ClaudeState>
    fun refresh(force: Boolean = false)          // throttled to one call per 15 s unless forced; one at a time
    fun start(entry: ClaudeEntry): Boolean        // false when ignored (already starting / running)
    fun terminal(entry: ClaudeEntry): Boolean
    suspend fun newProject(name: String, description: String): ClaudeAck
    val failures: StateFlow<Int>                  // increments when a start or new did not succeed
}
```

- Manifest: `<uses-permission android:name="com.termux.permission.RUN_COMMAND" />`; `<queries>` gains `<package android:name="com.termux" />` and `<package android:name="com.anthropic.claude" />`; `<receiver android:name=".data.TermuxResultReceiver" android:exported="false" />`.

- [ ] **Step 1: `TermuxBridge`.** Script path constant `/data/data/com.termux/files/home/.local/bin/rootd-claude`, workdir the Termux home. Each run gets a request number; the `PendingIntent` is a broadcast to `TermuxResultReceiver` with that number as request code and in the data URI (so two pending results never collapse), `FLAG_MUTABLE` (Termux fills in the result) with an explicit component, `FLAG_ONE_SHOT`. The receiver looks the number up in a process-wide map of waiting continuations; an unknown number (result for a dead process or after a timeout) is ignored without error. `startService` is wrapped: `SecurityException`, `IllegalStateException`, anything else → an outcome with `err = -1` and the exception's message as `errmsg`. Read `result` Bundle keys exactly as in Global Constraints.
- [ ] **Step 2: `ClaudeRepository`.** Cache file `claude.json` in `filesDir` holding the last good raw list document, written atomically like `settings.json`; on creation the cache is shown through `asCached()` with `fresh = false`. `refresh` runs `list` with the settings' pinned folders; a good answer replaces entries (`fresh = true`), clears `problem`, updates the cache; a bad one keeps the cached entries and sets `problem` via `claudeProblem`. `start`: adds the key to `starting`, runs `start <key>`, then forces a refresh after 2 s and removes the key; ignored while the key is in `starting` or the fresh entry says `running` (Review Focus 2). `newProject` runs `new`, then forces a refresh. Everything on the app scope; no work in the constructor besides reading the cache lazily on first `state` use.
- [ ] **Step 3: Wiring.** `RootdApp`: both lazy, never touched on the crash-forward path. `MainActivity.onResume` (guard passed only): `claudeRepository.refresh()` when the `claude` tile is enabled. Permission: added to the existing first-start request; when it is missing later, the panel's problem line carries the action (Task 4) which calls `requestPermissions`.
- [ ] **Step 4: Pure parts stay pure** — if any decision in Steps 1–3 turned out testable without Android (request-number bookkeeping, throttle), put it in `core/` with a test first.
- [ ] **Step 5: German device checks** (`## 0.3.0`, `### Task 3`): Berechtigungsabfrage „Befehle in Termux ausführen“ erscheint; nach Verweigern läuft RootD normal.
- [ ] **Step 6: Commit and push**, CI green.

**Decision (controller):** results come back by broadcast to a manifest receiver, not a service — nothing of RootD needs to stay alive for it, and a result for a dead process is simply dropped.
**Decision (controller):** timeout 8 s for `list` and `start` — `claude-titel` over ~20 transcripts takes about a second; longer than 8 s means Termux is not answering.
**Decision (controller):** refresh on return to home (throttled 15 s), on opening the panel, and 2 s after a start — no periodic polling, to spare the battery.

---

### Task 4: Tile and panel — list, tap, long press, `:c`

**Files:**
- Create: `ui/home/ClaudePanel.kt`
- Modify: `ui/home/StatusRow.kt`, `data/StatusSource.kt` only if the tile value is routed through the snapshot (prefer passing the text in), `ui/home/HomeScreen.kt`, `ui/home/PromptLine.kt` (`commandTable` gains `c` and `claude`), `ui/home/SystemActions.kt` (open the Claude app)

**Interfaces:**
- Consumes: `ClaudeRepository.state`, `orderClaude`, `CLAUDE_SHORT_ROWS`, `claudeTag`, `claudeTileText`, `ClaudeProblem.line`, `toggleClaudePin`.
- Produces: `@Composable fun ClaudePanel(state, pins, mode, onMode, onStart, onTerminal, onPin, onFix, onClose)` with `enum class ClaudePanelMode { LIST, ALL, NEW }` (ALL and NEW are filled in Task 5; this task shows `[all N]` and `[+ new project]` as buttons that switch the mode to an empty body).

- [ ] **Step 1: Tile.** `TileId.CLAUDE` shows label `claude` and `claudeTileText(running count of the fresh list, problem)`; tap opens the panel (inert in edit mode like the other tiles).
- [ ] **Step 2: Panel.** An overlay above the dock, as wide as the dock, anchored to the top of the dock (or the prompt), `Term.Panel` × `TileAlpha` with a 1 dp `Term.InkFaint` border, the home content dimmed behind it; header `> claude` and `close`. Rows: `>` title (one line, ellipsis) and the tag on the right (`running` in the palette's positive/accent tone used elsewhere, `pinned` and times in `Term.InkDim`); row height ≥ 48 dp. LIST mode shows the first `CLAUDE_SHORT_ROWS` of the ordered list, then `[+ new project]` `[all N]` (N = total). With a problem: its `line` as the first row, with the action where RootD can act (`PERMISSION` → `[grant]` → `requestPermissions`; `NO_ANSWER`/`FAILED` → `[retry]`); cached rows stay usable below it. Empty list without problem: `no sessions yet`. While `loading` without cached rows: `loading…`.
- [ ] **Step 3: Tap** on a row: `repository.start(entry)` (skipped when the entry is `running`), open the Claude app at once (do not wait for the script), close the panel. If the Claude app is not installed: prompt message `claude app not found` and the session is still started. A failed start (`failures` increments) shows `claude not started` in the prompt panel the way `widget not added` does.
- [ ] **Step 4: Long press** on a row swaps its tag for `[terminal]` `[pin]`/`[unpin]` (one row at a time; a tap elsewhere in the panel puts the tag back). `[terminal]` → `repository.terminal(entry)`, close the panel; `[pin]`/`[unpin]` → settings update, the row moves, the panel stays open (the owner may pin several — the one exception to closing, as with move/resize in edit mode).
- [ ] **Step 5: Closing.** Tap outside, `close`, Back, Home (`onNewIntent`), `onStop`, and every executed action close it. While open it is part of `covered` in `HomeScreen` (no pager swipe, no drawer swipe, no home menu underneath). Opening the panel calls `refresh(force = true)`. `:c` and `:claude` open it from the prompt (and clear the prompt text).
- [ ] **Step 6: German device checks** (`### Task 4`): Kachel zeigt `idle` / `1 run`; Tipp klappt die Liste über dem Dock auf; Tipp auf eine Zeile → Claude-App kommt nach vorne, Sitzung erscheint dort, Liste ist zu; laufende Zeile zeigt `running` und startet nichts Zweites (zweimal schnell tippen); langer Druck → `[terminal]` öffnet Termux mit der Sitzung; `[pin]` schiebt die Zeile nach oben; `:c` öffnet dieselbe Liste; Tipp daneben, Zurück und Home schließen; im Flugmodus / ohne Termux-Berechtigung steht die Hinweiszeile da.
- [ ] **Step 7: Commit and push**, CI green.

**Decision (controller):** the Claude app is opened immediately on tap, in parallel with the background start — the spec wants no waiting, and the session needs a few seconds to appear in the app anyway.
**Decision (controller):** pinning keeps the panel open, everything else closes it — pinning is arranging, not "an action done".
**Decision (controller):** long-press actions appear inside the row instead of a second panel — one surface, no extra tap to dismiss.

---

### Task 5: `[all N]` with search, `[+ new project]`, settings section

**Files:**
- Modify: `ui/home/ClaudePanel.kt`, `ui/home/HomeScreen.kt`, `ui/settings/SettingsSections.kt` / `SettingsScreen.kt`

**Interfaces:** Consumes `claudeFilter`, `ClaudeRepository.newProject`, `ClaudeAck`, `SettingsSection.CLAUDE`, `toggleClaudePin`.

- [ ] **Step 1: ALL mode.** The panel grows to the full height between status bar and prompt; a search line `> filter` at the bottom of the panel (keyboard opens only on tapping it — never by itself); the list scrolls; rows behave as in Task 4. Back returns to LIST first, then closes; Home closes at once.
- [ ] **Step 2: NEW mode.** In the same panel: field `name` (one line), field `what is it about` (up to 4 lines), `[create]` `[cancel]`. `[create]` with an empty or symbols-only name does nothing but mark the field in `Term.Danger`; otherwise it runs `newProject`, shows `creating…` on the button (second tap ignored), then opens the Claude app and closes the panel. `"error":"exists"` → the line `a folder with that name exists` under the name field, the form stays; any other failure → `project not created` in the prompt panel, the form stays with its text.
- [ ] **Step 3: Settings section `claude`.** Rows: the pinned entries (title or folder name) each with `unpin`; a line with the Termux state (`ready` or the `ClaudeProblem.line`) and `[check]` (forces a refresh). The tile itself is toggled and sorted in `tiles` like every tile — no second switch here.
- [ ] **Step 4: German device checks** (`### Task 5`): `[all N]` zeigt alle Sitzungen, Filter findet per Teilwort; neues Projekt mit Namen `Test "x" | y` anlegen → Ordner `~/test-x-y`, Zeile in `~/.claude-sessions`, Sitzung in der Claude-App mit der Beschreibung als erster Nachricht; gleicher Name noch einmal → Hinweis, nichts doppelt; Einstellungen → `claude` zeigt die angehefteten, `unpin` wirkt sofort in der Liste.
- [ ] **Step 5: Commit and push**, CI green.

**Decision (controller):** the new-project form lives in the panel, not in a dialog — spec 7.14 ("im selben Feld") and short paths.
**Decision (controller):** the form's text is not kept across process death (`stateNotNeeded` activity, as ruled for the widget add flow in Plan 2) — re-typing two fields is cheaper than a saved-state path that is never exercised.

---

### Task 6: Hardening pass, docs, version 0.3.0

**Files:**
- Modify: whatever the pass finds; `README.md` (German: section `Stand 0.3.0`, how to install the Termux part, what follows), `docs/device-checks.md`, `app/build.gradle.kts` (`versionCode = 4`, `versionName = "0.3.0"`), `termux/README.md`

- [ ] **Step 1: Walk the five Review Focus items against the final code**, each with a written verdict (file:line) in the report; fix what does not hold. In particular: every `startService`/`startActivity`/`requestPermissions` towards Termux or the Claude app is wrapped; no path writes `~/.claude-sessions` other than the script's `new`; the receiver cannot be reached by other apps; the crash-forward path creates neither bridge nor repository.
- [ ] **Step 2: Short paths (spec 7.13) walk-through** of every surface added by this plan: what closes when, no redundant tap, no sideways scrolling, touch targets ≥ 48 dp at 420 dp width and at font scale 1.3.
- [ ] **Step 3: Tests** for anything pure that Steps 1–2 changed; `nice -n 19 tools/ktest.sh` and `nice -n 19 termux/test.sh` green.
- [ ] **Step 4: Docs and version.** README; the complete German checklist under `## 0.3.0` in the order the owner would test (setup → tile → list → start → terminal → pin → all/search → new project → failure cases → "alles aus 0.2.0 geht noch": Seiten, Widgets, Drawer, Dock, `:crashloop`).
- [ ] **Step 5: Commit and push**, CI green. No tag.

---

## Self-review notes (writer)

- Spec coverage: 7.14 tile → Tasks 2/4; list, order, `:c` → 2/4; tap/running → 1/3/4; long press → 4; closing rules → 4/5/6; `[all N]`, `[+ new project]` → 5; Termux missing-setup line → 2/3/4. 7.6 script side (list as JSON, resume logic, new project with arguments, scripts under `termux/` with installer, nothing existing modified) → Task 1. 7.6 "cached so the list is there at once, refreshed on return to home" → Task 3. 7.8 → Global Constraints, Task 6.
- Review Focus → owning tests: 1 → `claudeProblem` tests (Task 2) + bridge wrapping (Task 3) + device checks; 2 → script lock test (Task 1) + `start` guard (Task 3); 3 → `asCached` test (Task 2); 4 → `termux/test.sh` fixtures and decode tests; 5 → receiver lookup (Task 3), closing rules (Task 4/5), device checks.
- Open risk carried in Task 1 Step 5: whether `claude --bg --remote-control` accepts `--session-id` for a never-saved session and `--resume` for a saved one in this CLI version; the help text documents `--bg` with `--resume <session-id>` only.
