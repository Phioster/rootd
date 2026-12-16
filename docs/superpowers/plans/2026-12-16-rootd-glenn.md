# RootD The Tile `glenn` Instead of `claude` — Implementation Plan (Plan 7)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> **Precondition (do not start Task 1 before both hold):** Glenn Code 0.2.0 (`org.phioster.glenncode`) with both actions is installed on the owner's phone, **and** its developer has confirmed the fields of `~/.glenncode/status.json`. Four of them were requested by RootD and are **not yet confirmed**: top-level `pid` and `version`, per session `last` and the state value `idle`. Also to be confirmed: the helper runs as the Termux user (otherwise `kill -0 <pid>` is refused and the file is never trusted). If `pid` is not shipped, Task 1's liveness rule must be decided again with the owner before building.

**Goal:** RootD 0.7.0 — the tile and panel `glenn` show the sessions Glenn Code's helper reports (falling back to today's detection) and hand every tap over to Glenn Code by intent; RootD itself starts, stops and attaches nothing any more.

**Architecture:** `rootd-claude list` gains one reader for the status file (`status_sessions`), the only place its format is known; while the helper lives its sessions decide `running`/`wait`/`idle` and add rows, otherwise the script answers byte-for-byte as in 0.6.0. In the app, every decision is pure Kotlin in the new `core/Glenn.kt` (which hand-over a row gets, the cleaned extras, the launch outcome and its line); Android touches it only in one function in `ui/home/SystemActions.kt`. Start, stop, terminal and create paths leave the app; the panel keeps list, `[all N]`, `[pin]` and a name-only `[+ new project]`.

**Tech Stack:** Kotlin 2.1, Jetpack Compose 1.7.6, AGP 8.10.1, org.json, JUnit 4; bash + jq for the script, `termux/test.sh` with fakes. No new dependency. APK and all tests only on GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` — section **7.19** is binding and replaces the parts of **7.14** it names; **7.6** (script side, Termux problems), **7.8** (stability), **7.13** (short paths, no confirmations) are rules for every task.

## Global Constraints

- Package `org.phioster.rootd`; `minSdk 31`; colours only from `Term.*`; square corners; UI text English, lowercase; rows and buttons ≥ 48 dp.
- Wordings exactly: tile label `glenn`; panel header `> glenn`; command `:glenn`, alias `:g`, second names `:claude` and `:c`; settings section `glenn`; lines `glenn code not found`, `glenn code too old`. Lines that mean the program `claude` in Termux keep their wording (`claude, jq or flock missing in termux`, `claude list failed`, …). The plan adds three wordings the spec lacks: tile `run` (Task 2), `glenn code did not open` and `folder not in termux home` (Task 2).
- Intent contract (counterpart, not in this repo, never touched): package `org.phioster.glenncode`; `org.phioster.glenncode.action.OPEN_SESSION` with `session_id` (String, UUID, required), `cwd` (String, optional), `title` (String, optional); `org.phioster.glenncode.action.NEW_SESSION` with `cwd` (String, absolute, under `/data/data/com.termux/files/home`, required), `title` (String, optional), `create` (Boolean, optional). RootD never sends a first message and never asks Glenn to stop anything.
- Stored keys are **not** renamed: `TileId.CLAUDE` (stored as `CLAUDE` in `tiles`), `claudePins`, `claudeFolders`, `claudeTileOffered`, the cache file `claude.json`, the script path `~/.local/bin/rootd-claude`. Settings files and backup states of 0.6.0 must keep loading. `CommandId.CLAUDE` and `SettingsSection.CLAUDE` keep their Kotlin names (only labels change).
- **Tests do not run on this phone.** No `gradle`, no `tools/ktest.sh`, no `termux/test.sh` locally. Every "run the tests" step is the **CI cycle**: commit, `git push origin main`, wait until `gh run list -R Phioster/rootd --commit "$(git rev-parse HEAD)" --json databaseId -q '.[0].databaseId'` prints an id, then `gh run watch <id> -R Phioster/rootd --exit-status` (the workflow runs `gradle testReleaseUnitTest` and `bash termux/test.sh`). "Watch it fail" = push the test commit first and let CI go red once; at most one red run per task. Android code is compiled only by CI. Agents never ask for a local test run.
- `core/` has no `android.*` / `androidx.*` import; new pure files go into `tools/ktest-src.txt`. Script behaviour is tested only in `termux/test.sh` against fakes in its throwaway `HOME` (a fake status file, a fake helper pid alive and dead). Existing tests are edited or deleted only where this plan removes or changes the behaviour they pin; each task names those files.
- Not touched: `ui/home/HomeGrid.kt`, `core/NewsSwipe.kt`, `core/PageSwipe.kt`, `ui/news/NewsTap.kt`, `ui/home/Dock.kt`, `MainActivity.kt`; in `ui/home/HomeScreen.kt` only the `claudeTap` lambda (today lines 239–262) and the `ClaudePanel(…)` call (today 760–797) change — never the `pointerInput` blocks of the home box, the `detectHomeDrags` call or the double-tap gate.
- Privacy: titles, folders and session ids never in logs (app or script stderr); nothing new leaves the phone; the app reads nothing of Glenn's except through the script's list.
- Stability (7.8): a broken, huge or hostile status file, a missing Glenn Code or a refused `startActivity` never crashes RootD or empties the list; every Android call in the hand-over is wrapped and turned into a result.
- Nobody but the owner drives the phone: agents never start, stop, attach or resume a real Claude session, never start or drive RootD or Glenn Code, never use adb, never run `termux/install.sh`, never modify `~/.shortcuts/*`, `~/.local/bin/*`, `~/.glenncode/*` or `~/.claude*`. Each task with UI appends German device checks under `## 0.7.0` in `docs/device-checks.md`. No tag, no release.

## Review Focus

1. **A hostile or broken status file never breaks the list and never leaks into it raw:** a 3 MB file, `{` , `[]`, `sessions` an object, an entry `42`, an id `-rf` or `a;b`, a title with quotes, `|`, emoji, a tab, an escaped newline, 5 000 characters, a `cwd` that is relative or holds a control character, `state` `7`, `last` `"x"` / `-5` / `1e30`, 600 entries. Expected: bad entries drop one by one, titles come out one line ≤ 200 characters, at most 500 entries are read, anything unreadable means the 0.6.0 answer. Tests: Task 1 `hostile`, `broken file`, `600 entries`.
2. **A dead or absent helper never shows stale sessions as running:** `pid` dead, missing, `"abc"`, `0`, `1`, negative, `2^40`. Expected: today's detection, byte-identical to the 0.6.0 golden document. Tests: Task 1 `helper dead/missing → golden`. (A reused pid cannot be told apart; see the Task 1 note.)
3. **Glenn Code missing, too old or refusing never sends the owner elsewhere:** not installed, installed without the action (an explicit-component intent would still resolve on 0.1.x — the trap), `startActivity` throwing. Expected: `glenn code not found` / `glenn code too old` / `glenn code did not open`, panel closed, never the Claude app or Termux. Tests: Task 2 `glennLaunchResult` with a start callback that counts calls.
4. **Mixed versions keep working:** app 0.6.0 + new script (calls `list`, `start`, `term`, `stop`, `new`), app 0.7.0 + script 0.6.0 (no status file read). Expected: the old app decodes the same item key set and its four commands answer as in 0.6.0; the new app hands over every row of a 0.6.0 list. Tests: Task 1 golden + untouched `start`/`term`/`stop`/`new` sections; Task 3 `oldScriptListHandsOver`.
5. **Hand-over extras are what Glenn accepts:** a map id that is not a UUID, a folder outside the Termux home, `$HOME/x/../y`, a trailing `/`, a blank title, a 5 000-character or multi-line title, a new-project name of only `!!!`. Expected: a refusal line instead of an intent, or cleaned extras. Tests: Task 2 `glennRowHandOver`, `glennNewProject`, `glennTitle`.

---

### Task 1: Script — read Glenn's status file, fall back to today's detection

**Files:**
- Modify: `termux/rootd-claude` (header comment, `status_sessions`, `cmd_list`), `termux/test.sh` (new section `# --- glenn status file ---` after `# --- list ---`; nothing else in it changes), `termux/README.md` (list source, deprecated commands), `termux/install.sh` (one hint line, final line)

**Interfaces:**
- Consumes: nothing new.
- Produces (the list document the app decodes; unchanged key set):

```text
rootd-claude list [<folder>...]   -> {"v":1,"agents":true|false,"items":[{key,kind,id,title,dir,last,running,wait,bg,idle,term[,alias]}]}
status_sessions                   # bash function, the ONLY reader of ~/.glenncode/status.json:
                                  # prints a normalized JSON array [{id,cwd,title,state,last}] and returns 0,
                                  # or prints nothing and returns 1 (file missing, unreadable, > 2 MiB, not an
                                  # object, sessions not an array, pid missing / not an integer > 1 / kill -0 fails)
```

Normalization inside `status_sessions` (one `jq` call on the file): take `.sessions[:500]`; keep an entry only if it is an object whose `id` is a string matching `^[0-9A-Fa-f][0-9A-Fa-f-]{0,63}$`; `cwd` = the string if it starts with `/`, is ≤ 1000 characters and has no control character, else `""`; `title` = the string with every control character (U+0000–U+001F, U+007F–U+009F) as a space, runs of whitespace as one space, trimmed, cut to 200 characters, else `""`; `state` = one of `working waiting idle done stopped failed`, anything else (also missing) `idle`; `last` = `floor(last / 1000)` when a number in `0 ..< 1e15`, else `0`; `at`, `version`, `source` and unknown fields are read by nobody. The pid is read with `jq -r '.pid | if type == "number" and . == floor and . > 1 and . < 4194305 then . else empty end'`, then `kill -0 "$pid" 2>/dev/null`.

`cmd_list` with `status_sessions` succeeding: `claude agents` is **not** called, `agents` is `true`. Map rows (`s:<id>`): the file's entry with that id decides `running` (state `working`, `waiting`, `idle`), `wait` (`waiting`) and `idle` (running and not `working`/`waiting`); title = map name if not blank, else the file's `title` if not blank, else the transcript title, else the map text; `alias` = the first of file title, transcript title that is not blank and differs from the title; `last` = max(transcript mtime, file `last`). Project rows (`p:<dir>`): every file entry with `cwd == dir`, aggregated as today (running if any, wait if any, idle if running and none working or waiting); `id` stays the newest transcript; `last` = max(transcript, file). File entries matched by neither a map id nor a project row's `id` become rows `{key:"s:"+id, kind:"session", id, title, dir:cwd, last, …}` (title may be `""`; the app then shows the folder name). In this mode `bg` and `term` are always `false`. Without the file (or any failure above) `cmd_list` runs exactly today's code path.

- [ ] **Step 1: Write the tests** in `termux/test.sh` (fakes only; the status file at `$HOME/.glenncode/status.json`; a live pid from `sleep 300 & LIVE=$!` killed in the `EXIT` trap, a dead pid from `bash -c 'echo $$'`):
  - `no status file: golden` — the existing `GOLDEN` comparison already pins it; add the same comparison after writing then deleting the file, and with each of: pid dead, pid missing, `"pid":"abc"`, `"pid":0`, `"pid":1`, `"pid":-3`, `"pid":1099511627776`, the file `{`, `[]`, `{"pid":LIVE,"sessions":{}}`, a 3 MiB file (`head -c` of a valid prefix padded with spaces), a directory at the path — each byte-identical to `GOLDEN`.
  - `live helper: agents not asked` — `stub.log` has no `agents` line; `.agents == true`; with `agents-fail` present still `.agents == true`.
  - `states`: file entries for map ids → `ID1` `working` → `running and (wait|not) and (idle|not)`; `ID8` `waiting` → `wait and running`; `IDN` `idle` → `running and idle`; `IDB` `thinking` → `running and idle and (wait|not)`; `ID3` `done` → `running == false` (even though the agents fixture says it runs); a map id absent from the file → `running == false`.
  - `project by cwd`: two entries with `cwd == $HOME/proj` (`idle`, `waiting`) → the `p:` row `running and wait`; `id` still `ID4`; both entries also appear as their own `s:` rows (their ids are neither map ids nor `ID4`); an entry whose id is `ID4` appears only as the `p:` row.
  - `titles`: map name beats the file title; blank map name (`IDN`) → the file title; file-only row title for `"Say \"hi\" | pipe 🦊\tTab\nNext"` is `Say "hi" | pipe 🦊 Tab Next`; a 5 000-character title → 200 characters; `$(touch pwned)` stays text and `$HOME/pwned` does not exist.
  - `last`: `"last":1700000900000` on `ID1` → `.last == 1700000900`; `"x"`, `-5`, `1e30` → the transcript mtime (or `0` for a file-only row).
  - `broken entries drop one by one`: `42`, `null`, `{"id":5}`, `{"id":"-rf"}`, `{"id":"a;b"}`, `{"id":"<uuid>","cwd":"rel/dir"}` (kept, `dir == ""`) next to one good entry → exactly the good one and the relative-cwd one appear as file-only rows.
  - `600 entries`: 600 distinct uuids, all `done` → exactly 500 file-only rows; the 501st id absent; the list still exits 0 within 10 s.
  - `fields`: in file mode `[.items[] | (keys - ["alias"] == ["bg","dir","id","idle","key","kind","last","running","term","title","wait"])] | all` and `all(.items[]; .bg == false and .term == false)`.
  - `privacy`: after all runs, `$T/stderr` contains none of the test titles or folder names.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: the `live helper` and `states` checks fail (the script ignores the file); the golden checks stay green.
- [ ] **Step 3: Implement** `status_sessions` and the file branch of `cmd_list` as specified above (one extra `--argjson g` into the existing final `jq`, `null` in fallback mode, so the fallback bytes cannot change). Header comment: the list's sources, and that `start`, `term`, `new`, `stop` are kept only for RootD 0.6.0 and go in 0.8.0.
- [ ] **Step 4: Docs.** `termux/README.md`: where the list comes from (status file while Glenn's helper lives, else `claude agents --json` and the transcripts), that RootD 0.7.0 calls only `list` and `folders`, the four kept commands marked `(nur noch für RootD 0.6.0, entfällt mit 0.8.0)`. `termux/install.sh`: after the tool checks one line, never a `FEHLER`: `ok:     Glenn-Statusdatei gefunden` when `~/.glenncode/status.json` is a regular file, else `hinweis: keine ~/.glenncode/status.json – RootD zeigt die Sitzungen wie bisher (claude agents)`; the final line becomes `fertig: RootD kann Sitzungen anzeigen und an Glenn Code übergeben und das WLAN neu starten.`
- [ ] **Step 5: Run the tests** — CI cycle green, every 0.6.0 check in `test.sh` unchanged and green. **Commit** (`Script: list reads Glenn's status file, falls back to claude agents`).

**Decision (controller):** `start`, `term`, `new`, `stop` stay in the script, unchanged and untested anew, for one version — `install.sh` may run before the new APK is installed, and RootD 0.6.0 calls all four; removing them would turn its taps into `usage` errors. RootD 0.7.0 never calls them (Task 3); 0.8.0 removes them.
**Decision (controller):** without `pid` the file is not trusted — the spec makes the helper's life the condition, and `at` alone cannot tell a quiet helper from a dead one. A reused pid (helper dead, another process got its number) is accepted as alive; that is rare and ends with the next helper start.
**Decision (controller):** file-only sessions become rows — sessions Glenn started in folders not in `settings → glenn` and not in `~/.claude-sessions` would otherwise be invisible; RootD 0.6.0 shows them too, and its tap on one answers `session not found` (`resolve` finds no map line), never a start.
**Note (unconfirmed fields):** `pid`, `version`, `last` and the state `idle` are RootD's requests. `version` is read by nobody. Missing `last` → `0`; missing `idle` changes nothing (unknown states count as `idle` anyway). If the confirmed format differs, only `status_sessions` and the Task 1 tests change.

---

### Task 2: Pure hand-over decisions, launch outcome, lines and the tile rule

**Files:**
- Create: `app/src/main/java/org/phioster/rootd/core/Glenn.kt`
- Modify: `core/ClaudePanelLogic.kt` (`claudeTileValue` rule), `core/ClaudeList.kt` (`claudeTileText`), `tools/ktest-src.txt`; tests pinning the old tile rule: `ClaudeIdleTest.kt`, `ClaudeListTest.kt`, `ClaudePanelLogicTest.kt`, `ClaudeFixRound1Test.kt`, `ClaudeHardeningTest.kt`, `ClaudeFinalWaveTest.kt` (only their `claudeTileText`/`claudeTileValue` assertions that expect `N run`)
- Test: `app/src/test/java/org/phioster/rootd/core/GlennTest.kt`

**Interfaces:**
- Consumes: `ClaudeEntry`, `ClaudeKind`, `claudeSlug`, `claudeNameProblem`.
- Produces:

```kotlin
// core/Glenn.kt
const val GLENN_PACKAGE = "org.phioster.glenncode"
const val GLENN_ACTION_OPEN = "org.phioster.glenncode.action.OPEN_SESSION"
const val GLENN_ACTION_NEW = "org.phioster.glenncode.action.NEW_SESSION"
const val GLENN_EXTRA_SESSION_ID = "session_id"; const val GLENN_EXTRA_CWD = "cwd"
const val GLENN_EXTRA_TITLE = "title"; const val GLENN_EXTRA_CREATE = "create"
const val GLENN_TITLE_MAX = 200                                   // code points
const val GLENN_NOT_FOUND_LINE = "glenn code not found"
const val GLENN_TOO_OLD_LINE = "glenn code too old"
const val GLENN_FAILED_LINE = "glenn code did not open"
const val GLENN_OUTSIDE_HOME_LINE = "folder not in termux home"
const val GLENN_NO_SESSION_LINE = "session not found"
sealed interface GlennHandOver {
    data class Open(val sessionId: String, val cwd: String?, val title: String?) : GlennHandOver
    data class New(val cwd: String, val title: String?, val create: Boolean) : GlennHandOver
    data class Refused(val line: String) : GlennHandOver
}
fun isGlennSessionId(id: String): Boolean                     // 8-4-4-4-12 hex, any case
fun glennTitle(text: String): String?                          // one line, control chars -> ' ', whitespace runs -> ' ', trimmed, <= 200 code points; blank -> null
fun glennCwd(dir: String, home: String): String?               // trailing '/' dropped; absolute, no "." / ".." segment, no control char, home itself or below; else null
fun glennRowHandOver(entry: ClaudeEntry, home: String): GlennHandOver
fun glennNewProject(name: String, home: String): GlennHandOver
enum class GlennLaunch { SENT, NOT_INSTALLED, TOO_OLD, FAILED }
fun glennLaunchResult(installed: Boolean, resolves: () -> Boolean, start: () -> Boolean): GlennLaunch
fun glennLaunchLine(result: GlennLaunch): String?              // SENT -> null
// core/ClaudeList.kt (same signature, new rule)
fun claudeTileText(runningCount: Int, problem: ClaudeProblem?, agentsKnown: Boolean = true, waitingCount: Int = 0): String
```

Rules: `glennRowHandOver` — an entry with a non-blank `id`: `isGlennSessionId(id)` → `Open(id, glennCwd(dir, home), glennTitle(title))`, else `Refused(GLENN_NO_SESSION_LINE)`; a PROJECT with blank `id`: `glennCwd(dir, home)` strictly below `home` → `New(cwd, glennTitle(title.ifBlank { folder name }), create = false)`, else `Refused(GLENN_OUTSIDE_HOME_LINE)`. `glennNewProject` — `claudeNameProblem(name)` non-null → `Refused(that line)`, else `New("$home/${claudeSlug(name)}", glennTitle(name), create = true)`. `glennLaunchResult` — `!installed` → `NOT_INSTALLED` (neither callback called); `!resolves()` → `TOO_OLD` (start not called); `start()` false → `FAILED`; else `SENT`. Tile: `problem` → `setup`; `!agentsKnown` → `?`; `waitingCount > 0` → `"$waitingCount wait"`; `runningCount > 0` → `run`; else `idle` (`claudeTileValue` passes the same counts as today).

- [ ] **Step 1: Write `GlennTest`** (home = `/data/data/com.termux/files/home`, `H` below):
  - `isGlennSessionId`: `00000001-aaaa-0000-0000-000000000001` and the upper-case form true; `0000000`, `00000001aaaa00000000000000000001`, `g0000001-aaaa-0000-0000-000000000001`, `-0000001-…`, `""` false.
  - `glennTitle`: `"  a\tb\nc  "` → `"a b c"`; `"\u0000"` → null; `"   "` → null; 5 000 × `x` → 200; 199 `x` + `🦊🦊` → 201 code points cut to 200 (no broken surrogate); `Say "hi" | 🦊` unchanged.
  - `glennCwd`: `"$H/a/"` → `"$H/a"`; `H` → `H`; `"$H/a/../b"`, `"$H/./a"`, `"rel"`, `"/sdcard/x"`, `"$Hx"` (prefix but not below), `"$H/a\u0007"` → null.
  - `glennRowHandOver`: a session row (id uuid, dir `"$H/alpha"`, title `Alpha`) → `Open(id, "$H/alpha", "Alpha")`; running, waiting, idle, `terminal = true`, `lastUsed = 0` all give the same `Open`; dir `/sdcard/x` → `Open(id, null, …)`; id `0000000b` → `Refused("session not found")`; a project with id → `Open`; a project without id at `"$H/empty/"` → `New("$H/empty", "empty", false)`; a project without id at `H` or `/sdcard/x` → `Refused("folder not in termux home")`.
  - `glennNewProject`: `"Mein Projekt"` → `New("$H/mein-projekt", "Mein Projekt", true)`; `"Über Größe"` → cwd `"$H/ueber-groesse"`; `"!!!"` → `Refused("name needs letters or digits")`; 101-byte slug → `Refused("name is too long")`.
  - `glennLaunchResult` with counters: not installed → `NOT_INSTALLED`, `resolves` and `start` called 0 times; installed, not resolving → `TOO_OLD`, `start` 0 times; start false → `FAILED`; → `SENT`, `start` exactly once. `glennLaunchLine`: the four mappings.
  - Tile: `claudeTileText(2, null, true, 0) == "run"`, `(2, null, true, 1) == "1 wait"`, `(0, …) == "idle"`, problem → `setup`, `agentsKnown = false` → `?`; `claudeTileValue` of entries {working, idle, waiting} fresh → `1 wait`; {working, idle} fresh → `run`; not fresh → `idle`.
  - In the six listed test files, every assertion expecting `"N run"` becomes `"run"`; no other assertion changes.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: `GlennTest` does not compile (unresolved `glennRowHandOver`).
- [ ] **Step 3: Implement** `core/Glenn.kt` and the tile rule (code points via `codePointCount` / `offsetByCodePoints`).
- [ ] **Step 4: Run the tests** — CI cycle green. **Commit** (`core: glenn hand-over decisions, launch outcome and the waiting-only tile`).

**Decision (controller):** the tile shows `run` (no number) when sessions run but none waits — the spec counts only `waiting`; `idle` there would hide working sessions, a number would count what the spec says not to count. Open for the owner to change to `idle` in one line.
**Decision (controller):** a row whose id is not a UUID is refused, not sent — Glenn requires a UUID; `~/.claude-sessions` ids pass `is_id` but need not be UUIDs.
**Decision (controller):** `NEW_SESSION` needs a folder strictly below the Termux home (the spec: "unter dem Termux-Home"); `OPEN_SESSION` passes `cwd` only when it is the home or below, else omits it (optional extra).

---

### Task 3: Hand over by intent; remove start, stop, terminal and create paths

**Files:**
- Modify: `app/src/main/AndroidManifest.xml` (`<queries>`), `ui/home/SystemActions.kt` (`handOverToGlenn`; `openClaudeApp`, `openTermuxApp` removed), `ui/home/HomeScreen.kt` (the `claudeTap` lambda and the `ClaudePanel(…)` call only), `ui/home/ClaudePanel.kt`, `ui/home/ClaudeRow.kt`, `ui/home/ClaudeNewForm.kt`, `data/ClaudeRepository.kt`, `data/TermuxBridge.kt` (`openTerminal` removed), `core/ClaudePanelLogic.kt`, `core/ClaudeGate.kt`, `core/ClaudeList.kt`
- Delete tests (their subject is removed): `ClaudeStopTest.kt`, `ClaudeTermuxTest.kt`, `ClaudeFormTest.kt` except its `claudeNameProblem`/`claudeSlug` cases (moved into `GlennTest`), and in `ClaudeGateTest`, `ClaudeListTest`, `ClaudePanelLogicTest`, `ClaudeFixRound1Test`, `ClaudeHardeningTest`, `ClaudeFinalWaveTest` the cases of the removed functions listed below
- Test: additions to `app/src/test/java/org/phioster/rootd/core/GlennTest.kt`, `ClaudePanelLogicTest.kt`

**Interfaces:**
- Consumes: everything Task 2 produces.
- Removed: `ClaudeTap.START_AND_OPEN`/`OPEN_ONLY`/`OPEN_TERMUX`/`STAY_WITH_MESSAGE`/`IGNORE`, `claudeRowTag`, `mayStartClaude`, `canStopClaude`, `claudeOpensTermux`, `claudeOpenTermuxLine`, `claudeTerminalRefusal`, `canStartInBackground`, `claudeStartMessage`, `claudeNewMessage`, `claudeStopMessage`, `claudeNewDir`, `ClaudeCreatePress`, `claudeCreatePress`, `ClaudeNewStep`, `claudeNewStep`, `claudeNewPromptMessage`, `claudeNewFormlessMessage`; `ClaudeRepository.start/stop/terminal/newProject` and their timeouts.
- Produces:

```kotlin
// core/ClaudePanelLogic.kt
enum class ClaudeTap { HAND_OVER, CLOSE_ACTIONS }
fun claudeRowTap(entry: ClaudeEntry, actionsKey: String?): ClaudeTap   // actions shown -> CLOSE_ACTIONS, else HAND_OVER
// core/ClaudeList.kt — claudeTag keeps "new" for a SESSION with lastUsed 0 (inline, no canStartInBackground)
// data/ClaudeRepository.kt
data class ClaudeState(val entries: List<ClaudeEntry> = emptyList(), val fresh: Boolean = false,
                       val problem: ClaudeProblem? = null, val loading: Boolean = false, val agentsKnown: Boolean = true)
// ui/home/SystemActions.kt
internal fun handOverToGlenn(context: Context, handOver: GlennHandOver): String?   // the line to say; null when sent
// ui/home/ClaudePanel.kt
fun ClaudePanel(state: ClaudeState, pins: List<String>, mode: ClaudePanelMode, onMode: (ClaudePanelMode) -> Unit,
                onTap: (ClaudeEntry) -> Unit, onPin: (ClaudeEntry) -> Unit, onFix: (ClaudeFix) -> Unit,
                onCreate: (name: String) -> Unit, onBack: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier)
// ui/home/ClaudeRow.kt
internal fun ClaudeRow(entry: ClaudeEntry, tag: String, pinned: Boolean, showActions: Boolean,
                       onTap: () -> Unit, onLongPress: () -> Unit, onPin: () -> Unit)
// ui/home/ClaudeNewForm.kt
internal fun ColumnScope.NewForm(onCreate: (String) -> Unit, onList: () -> Unit)
```

`handOverToGlenn`: `Refused` → its line, no Android call. Else build `Intent(action).setPackage(GLENN_PACKAGE).addCategory(Intent.CATEGORY_DEFAULT)` with the extras (`cwd`/`title` only when not null; `create` only for `New`), `addFlags(FLAG_ACTIVITY_NEW_TASK)`; `glennLaunchResult(installed = getPackageInfo(GLENN_PACKAGE, 0)` succeeds, `resolves = { pm.resolveActivity(intent, 0) != null }`, `start = { runCatching { startActivity(intent) }.isSuccess }`) → `glennLaunchLine`. Every call inside `runCatching`; `Log.w` carries only the `GlennLaunch` value and the exception class.

- [ ] **Step 1: Write the tests.** In `GlennTest`: `oldScriptListHandsOver` — the 0.6.0 `GOLDEN` document from `termux/test.sh` (with `@H` = home) through `decodeClaudeList` → every row with an id gives `Open` with that id (including the never-saved `00000002-…` and the `term == true` row `0000000b-…`), `p:@H/empty` gives `New("@H/empty", "empty", false)`; nothing is `Refused`. In `ClaudePanelLogicTest` (replacing its `claudeRowTap`/`claudeRowTag` cases): `claudeRowTap` → `HAND_OVER` for running, waiting, idle, terminal, never-saved and cached rows; `CLOSE_ACTIONS` whenever an `actionsKey` is set, also for another row.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: unresolved `ClaudeTap.HAND_OVER`.
- [ ] **Step 3: Core and repository.** Remove the listed functions and repository paths with their test cases; keep `notes`/`noteShown` in the repository (no producer left; kept so `HomeScreen` outside the two allowed blocks stays untouched); keep `ClaudeEntry.background`/`terminal` decoded (the script still sends them) but act on neither.
- [ ] **Step 4: Panel.** `ClaudeRow`: long press shows only `[pin]`/`[unpin]`. `ClaudePanel`: header unchanged in this task; `Rows` call `onTap(entry)` for `HAND_OVER`, clear actions for `CLOSE_ACTIONS`; tag = `claudeTag(entry, pins, nowSeconds)`. `NewForm`: one field `name`, `[create]` `[cancel]`; `[create]` with `claudeNameProblem(name)` non-null marks the field with that line (no intent), else `onCreate(name)`; the field `what is it about` is removed.
- [ ] **Step 5: HomeScreen.** `claudeTap = { entry -> handOverToGlenn(context, glennRowHandOver(entry, TermuxBridge.TERMUX_HOME))?.let { say(it) }; setClaudeOpen(false) }`. The `ClaudePanel` call: `onTap = claudeTap`, `onCreate = { name -> handOverToGlenn(context, glennNewProject(name, TermuxBridge.TERMUX_HOME))?.let { say(it) }; setClaudeOpen(false) }`; `onTerminal`, `onStop`, `onNewProject`, `onCreated` gone. Nothing else in the file changes.
- [ ] **Step 6: Manifest.** In `<queries>`: replace `<package android:name="com.anthropic.claude" />` by `<package android:name="org.phioster.glenncode" />` and add one `<intent>` per action (`OPEN_SESSION`, `NEW_SESSION`, each with `<category android:name="android.intent.category.DEFAULT" />`); comment: "the glenn area hands sessions over to Glenn Code"; `com.termux` stays.
- [ ] **Step 7: German device checks** (`### Übergabe an Glenn Code`): mit Glenn Code 0.2.0: Tipp auf eine laufende, eine wartende, eine gespeicherte und eine in Termux offene Sitzung → jedes Mal öffnet Glenn Code genau diese Sitzung, die Liste ist zu, nichts startet von selbst; Tipp auf einen Projektordner ohne Sitzung → Glenn Codes „Neue Sitzung“-Box mit dem Ordner, gestartet wird erst dort; `[+ new project]` → nur noch `name`, `!!!` → `name needs letters or digits` am Feld; ein guter Name → Glenn Codes Box mit `~/<name>` und dem Namen; langer Druck auf eine Zeile → nur `[pin]`, kein `[terminal]`, kein `[stop]`; Glenn Code deinstalliert → Tipp → unten rot `glenn code not found`, weder Claude-App noch Termux öffnet sich; (falls zur Hand) Glenn Code 0.1.x → `glenn code too old`.
- [ ] **Step 8: Run the tests** — CI cycle green. **Commit** (`Glenn: rows and new projects hand over by intent; start, stop and terminal leave the app`).

**Decision (controller):** the intent goes by package and action, never by explicit component — an explicit `org.phioster.glenncode/.MainActivity` resolves on Glenn 0.1.x as well (Android skips the filters for explicit intents), so `glenn code too old` could never appear; `setPackage` resolves only through 0.2.0's own filters and lands on its `MainActivity`.
**Decision (controller):** the project form keeps only the name — `NEW_SESSION` carries no message (spec: RootD gives no first message), so a description would go nowhere; the existence check `a folder with that name exists` goes with the script's `new` (Glenn's helper creates the folder).
**Decision (controller):** a refusal closes the panel too and says its line, like 0.6.0's `claude app not found` — the tap was the action (7.13).

---

### Task 4: Names — tile, panel, command and settings section `glenn`; stored keys stay

**Files:**
- Modify: `core/Commands.kt` (the `CLAUDE` spec), `core/Format.kt` (`tileLabel`, `tileRowLabel`), `core/SettingsSummary.kt` (`label`), `ui/settings/SettingsScreen.kt` (row title uses `section.label`), `ui/home/ClaudePanel.kt` (header text), comments in `ui/settings/SettingsSections.kt` that name the section; tests asserting the old labels: `CommandsTest.kt`, `FormatTest.kt`, `SettingsSummaryTest.kt` (label assertions only)
- Test: `app/src/test/java/org/phioster/rootd/core/GlennNamesTest.kt`

**Interfaces:**
- Consumes: `decodeSettings`, `encodeSettings`, `checkState`, `commandInput`, `commandEnter`.
- Produces:

```kotlin
// core/Commands.kt
CommandSpec(CommandId.CLAUDE, "glenn", ArgKind.NONE, "", "sessions", aliases = listOf("g", "claude", "c"))
// core/SettingsSummary.kt
val SettingsSection.label: String      // CLAUDE -> "glenn", every other -> name.lowercase()
// core/Format.kt
tileLabel(TileId.CLAUDE) == "glenn"; tileRowLabel(TileId.CLAUDE, s) == "glenn"   // other tiles unchanged
```

- [ ] **Step 1: Write `GlennNamesTest`:** `:glenn`, `:g`, `:G`, `:claude`, `:c`, ` :glenn ` each → `commandEnter` = `Run(CommandId.CLAUDE, "")`; `:gl` → first hit `:glenn`; `COMMANDS` holds no spec named `claude`. `tileLabel(TileId.CLAUDE) == "glenn"`; `tileRowLabel(TileId.CLAUDE, RootdSettings()) == "glenn"`; `SettingsSection.CLAUDE.label == "glenn"`, `SettingsSection.BACKUP.label == "backup"`. Compatibility: a 0.6.0 settings text with `"tiles":["CLOCK","CLAUDE"]`, `"claudePins":["p:/x"]`, `"claudeFolders":["/data/data/com.termux/files/home/a"]`, `"claudeTileOffered":true` → decoded tiles contain `TileId.CLAUDE`, pins and folders equal; `encodeSettings` of it still writes the keys `CLAUDE`, `claudePins`, `claudeFolders`, `claudeTileOffered`; a 0.6.0 backup state (`"code":8`) holding those settings → `checkState(text, 9)` is `Ok` with the same values.
- [ ] **Step 2: Watch it fail** — CI cycle; expected red: `:glenn` does not resolve.
- [ ] **Step 3: Implement** the four label changes; header text `> glenn`; update only the old-label assertions in the three listed test files.
- [ ] **Step 4: German device checks** (`### Namen`): die Kachel heißt `glenn`, die Liste `> glenn`; `:glenn`, `:g`, `:claude` und `:c` öffnen dieselbe Liste; `settings → glenn` (früher `claude`) zeigt angeheftete Einträge, `folders` und `[+ folder]` wie bisher; `settings → tiles` nennt die Kachel `glenn`; Kachel an/aus und ihre Stelle sind nach dem Update unverändert; ein Stand aus 0.6.0 (`settings → backup`) lässt sich zurückholen und die Kachel ist danach da.
- [ ] **Step 5: Run the tests** — CI cycle green. **Commit** (`Glenn: tile, panel, command and settings section named glenn`).

**Decision (controller):** `:claude` and `:c` are aliases, so typing `:cla` no longer lists the command (hits match names only) — the spec keeps them as second names, not as listed commands.

---

### Task 5: Read-through, docs, version 0.7.0

**Files:** whatever Step 1 finds; `docs/device-checks.md`, `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md`, `README.md`, `app/build.gradle.kts`

- [ ] **Step 1: Walk the five Review Focus items through the final code**, one written verdict each with file:line; fix what does not hold (with a test where the fix is pure or in the script). In addition: grep every `Log.` and every `>&2` added by this plan — no titles, folders or ids; `grep -rn 'com.anthropic.claude\|openClaudeApp\|openTermuxApp\|"start"\|"stop"\|"term"\|"new"' app/src/main` finds no call of the removed paths.
- [ ] **Step 2: Untouched files:** `git diff 36bb16e -- app/src/main/java/org/phioster/rootd/ui/home/HomeGrid.kt app/src/main/java/org/phioster/rootd/core/NewsSwipe.kt app/src/main/java/org/phioster/rootd/core/PageSwipe.kt app/src/main/java/org/phioster/rootd/ui/news/NewsTap.kt app/src/main/java/org/phioster/rootd/ui/home/Dock.kt app/src/main/java/org/phioster/rootd/MainActivity.kt` is empty; `git diff 36bb16e -- app/src/main/java/org/phioster/rootd/ui/home/HomeScreen.kt` touches only the `claudeTap` lambda, the `ClaudePanel(…)` call and imports.
- [ ] **Step 3: Spec.** 7.14 heading gets `(teilweise ersetzt durch 7.19 ab 0.7.0)`; in 7.14 the bullets "Tipp auf eine Zeile", "Langer Druck", "Sitzung schon in Termux offen" and the description in `[+ new project]` each get `→ ersetzt durch 7.19`; the bullet "Kachel `claude`" gets `(seit 0.7.0 `glenn`, zählt nur `waiting`, siehe 7.19)`. 7.19's heading drops "Entwurf"; under it a line `Festlegungen im Bauplan: Kachel `run` ohne Zahl, `glenn code did not open`, `folder not in termux home`, Projektformular nur mit Namen.`
- [ ] **Step 4: Device checks.** `docs/device-checks.md` `## 0.7.0` as ONE German list in the order the owner tests (the per-task sections merged, nothing dropped), starting with: `Vorher in Termux einmal bash ~/rootd/termux/install.sh ausführen (bringt das neue rootd-claude).` then `Glenn Code 0.2.0 ist installiert und sein Helfer läuft.`; containing a block `Mit angehaltenem Helfer` (Helfer in Glenn Code beenden → die Liste zeigt die Sitzungen wie in 0.6.0 aus `claude agents`, ein Tipp übergibt trotzdem an Glenn Code; Helfer wieder an → nach spätestens 15 s bzw. beim Öffnen der Liste wieder dessen Stand); a line for the tile (`1 wait` sobald eine Sitzung in Glenn Code wartet, sonst `run` solange eine läuft, sonst `idle`; eine `idle`-Sitzung steht blass als `idle` in der Liste); ending with the 0.6.0 regressions (Startseiten-Gesten, Widget hinzufügen, `settings → backup` `[save now]` und `[restore]`).
- [ ] **Step 5: README:** section `Stand 0.7.0` above `Stand 0.6.0`: Kachel und Liste `glenn`, Übergabe an Glenn Code (welche Zeile was bekommt), was RootD nicht mehr tut (starten, beenden, Termux-Fenster, Claude-App), Statusdatei und Rückfall, `install.sh` erneut ausführen, Voraussetzung Glenn Code 0.2.0, Datenschutz; `Was folgt`: `start`/`term`/`new`/`stop` entfallen mit 0.8.0.
- [ ] **Step 6:** `versionCode = 9`, `versionName = "0.7.0"`. Commit (`Docs and version 0.7.0: spec, device checks, README`), CI cycle green. No tag.

---

## Self-review notes (writer)

- **Spec coverage (7.19):** labels and second names → Task 4; `OPEN_SESSION` for every row with an id incl. fallback rows → Tasks 2, 3 (`oldScriptListHandsOver`); 7.14's special cases gone → Task 3; `NEW_SESSION` for an id-less folder and `[+ new project]` with `create` → Tasks 2, 3; name check stays in RootD → Task 2 (`glennNewProject`), Task 3 (form); long press only `[pin]` → Task 3; no message, no stop → Global Constraints, Task 3; `glenn code not found` / `too old`, no fallback → Tasks 2, 3; status file fields, counting, `idle` label, unknown state → Tasks 1, 2; fallback on dead helper / missing / broken file → Task 1; names from `~/.claude-sessions` first, then file title → Task 1; `[all]`, `[pin]`, folders, sort by `last` → Task 1 (`last` in seconds), untouched panel logic; hostile titles, one line, per-entry drop, 500 → Task 1; precondition → top; settings section `glenn` → Task 4; tests old/new app × script → Tasks 1, 3; device checks → Tasks 3, 4, 5. Non-goals (Claude app as second choice, stopping, messages, talking to Glenn's helper) appear in no task.
- **Types:** `GlennHandOver`, `GlennLaunch`, `glennRowHandOver`, `glennNewProject`, `glennLaunchResult`, `glennLaunchLine` (Task 2) → `handOverToGlenn`, `HomeScreen` (Task 3); `ClaudeTap.HAND_OVER`/`CLOSE_ACTIONS`, `ClaudeState` without `starting`/`stopping` (Task 3) used only in Task 3 files; `SettingsSection.label` (Task 4) used in `SettingsScreen`.
- **Review Focus → owning tests:** 1 → Task 1 hostile/broken/600; 2 → Task 1 pid cases against `GOLDEN`; 3 → Task 2 `glennLaunchResult` counters, Task 3 package-scoped intent decision; 4 → Task 1 golden + unchanged command sections, Task 3 `oldScriptListHandsOver`; 5 → Task 2 `glennRowHandOver`, `glennNewProject`, `glennTitle`, `glennCwd`.
- **Spec points the plan had to decide:** the tile text when nothing waits but something runs (→ `run`); no line for a failed `startActivity` or a folder outside the home (→ two new lines); 7.19 sends no description, 7.14 asked for one (→ form keeps only the name); 7.19 line 1100 still says `settings → claude`, line 1109 renames it (→ `glenn`); "höchstens die ersten 500 Einträge" applies to the file's entries (the script's map rows are not capped, as today).
