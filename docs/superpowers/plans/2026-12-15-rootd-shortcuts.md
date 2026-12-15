# RootD Shortcuts and Commands — Implementation Plan (Plan 5)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** RootD 0.5.0 — the prompt finds what the owner's apps publish as shortcuts (chats, playlists, …) and his own links, files and folders exactly like apps; a target can get his own short name and sit on a status tile; `:` lists commands for small device chores (Wi-Fi restart, torch, timer, screenshot, call, searches) — without changing what an app hit, Enter or any 0.4.1 surface does today.

**Architecture:** Everything decidable without Android is pure Kotlin in `core/`: the target model, label cleaning, link rules and the settings codec (`core/Targets.kt`, `core/Settings.kt`), the mixed hit list and its ranking (`core/Hits.kt`), the command table, its filter and argument parsers (`core/Commands.kt`). `data/ShortcutRepository.kt` is the only place that talks to `LauncherApps` for shortcuts (one bounded query off the main thread, memory only, never at start); `PinActivity` accepts "Add to home screen" requests; `data/TargetOpener.kt` opens links, files and folders; `data/ContactsSource.kt` and `data/Torch.kt` serve the commands. Owner entries live in `settings.json` (`targets`, and target tiles inside the existing `tiles` list). `ui/home/PromptLine.kt` stays the one prompt; it gains mixed hit rows, the `[name] [tile]` row and the command list. Wi-Fi restart goes through the existing Termux bridge to a new script `termux/rootd-sys`.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2024.12.01), `LauncherApps`, Storage Access Framework, `ContactsContract`, `CameraManager`, the existing `LockService`, org.json, JUnit 4 via `tools/ktest.sh`; bash + jq for `termux/rootd-sys` (tests in `termux/test.sh`); APK built only by GitHub Actions. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` — section **7.17** is binding (ranking rule, wording, limits, command table, forbidden link schemes); the amendments in **7.2**, **7.5**, **7.12**, **7.16** and section **10** belong to it; **7.8** (stability) and **7.13** (short paths) are rules for every task. Mockup: `~/downloads/rootd/rootd-shortcuts-entwurf.png`.

## Global Constraints

- Package `org.phioster.rootd`; `minSdk 31`, `targetSdk 35`; DejaVu Sans Mono; colours only from `Term.*`; square corners; UI text English, lowercase (the owner's own names stay as typed). The hit list is text only: no app or shortcut icons anywhere in this plan.
- `core/` has no `android.*` / `androidx.*` imports and is unit-tested first (TDD) with `nice -n 19 tools/ktest.sh` (693 tests before this plan). New pure files are registered in `tools/ktest-src.txt`. Existing tests are not edited to make them pass; if one must change, the task says why.
- This is a phone: never run `gradle`, nothing heavy, one job at a time with `nice -n 19`; CI compiles. Never use adb. Never start or stop a Claude session. Never run `termux-wifi-enable` or anything else that changes device state while building or testing: `termux/test.sh` uses fake binaries only. Every task ends with a push to `main` and a green CI run. No tag, no release.
- Nobody but the owner drives the phone. Each task appends its device checks in plain German to `docs/device-checks.md` under `## 0.5.0`.
- No code copied from third-party launchers.
- Must keep working exactly as in 0.4.1: crash guard and fallback, pages/grid/widgets/edit mode, drawer, dock, news page, claude panel, the six status tiles and the claude tile, double tap, settings, safe start; in the prompt: app hits and their order, `MAX_SUGGESTIONS = 4`, Enter on the top hit, web search when nothing matches, `:settings :claude :c :news :crash :crashloop`. Not touched without a need stated in the task: `ui/home/HomeGrid.kt`, `core/NewsSwipe.kt`, `ui/news/NewsTap.kt`, the two `pointerInput` modifiers of the home box and the double-tap gate in `ui/home/HomeScreen.kt`.
- Nothing of this feature runs at process start, on the crash-forward path or by itself on a safe start: `ShortcutRepository`, `ContactsSource` and `Torch` are `by lazy` in `RootdApp` and first touched by the owner's action (prompt focus, the settings section, a command, a tile tap, a pin request). While the safe-start pause holds (`RootdApp.picturesPaused`), no shortcut or contact query starts by itself. Every `LauncherApps`, `ContentResolver`, `CameraManager` and Termux call is off the main thread and inside a catch that turns any `Throwable` except `CancellationException` into a result value.
- Other apps' text is hostile input: every label, app name, contact name, display name and shortcut id passes `cleanLabel` / the id checks before it is stored, compared or drawn; rows are single-line with an ellipsis; nothing from it is ever logged (log counts and package names only, never labels, names, numbers, links or ids).
- Privacy: no network request by any code of this plan; nothing about shortcuts, contacts or files is written anywhere but `settings.json` (owner entries only). No disk cache of published shortcuts or contacts.
- The accessibility service keeps its class name `LockService` and label `RootD lock`, gains no capability (`canRetrieveWindowContent` stays false, no `canTakeScreenshot`, event mask 0) and never calls `takeScreenshot()`.
- Spec 7.13: nothing needs doing twice, nothing scrolls sideways, touch targets ≥ 48 dp, no confirmations.
- Limits (exact): 4 search hits shown; 6 command rows visible (the list scrolls vertically); `MAX_TARGETS = 100`; `MAX_TARGET_TILES = 6`; own name ≤ 24 characters; foreign label ≤ 60; source name ≤ 14 (13 + `…`); link ≤ 2000 characters; shortcut id ≤ 200 characters; ≤ 40 shortcuts per package, ≤ 600 in total; ≤ 3000 contact rows read, ≤ 2000 contacts kept; shortcut and contact lists reloaded when older than 10 minutes or marked stale; shortcut query time-boxed to 5 s; `rootd-sys wifi-restart` 2 s between off and on, 20 s bridge timeout; screenshot 450 ms after the keyboard was asked to close; the `added:` line 1500 ms; timer 1–1440 minutes.

## Review Focus

1. **Hostile input from other apps and from the settings file cannot crash, stall or bloat the launcher:** a label of 50 000 characters with control and RTL-override characters, a null or blank label, 10 000 shortcuts from one package, a shortcut id of 5 000 characters, a contact name that is only bidi marks, a `settings.json` whose `targets` is a 5 MB string, holds 10 000 entries, a `javascript:` or `file:` link, a tile pointing at a target that does not exist. Tests: `TargetsTest` (cleaning, link rules, codec garbage cases) in Task 2; `HitsTest` (`publishedFrom` caps, `contactsFrom` caps, ranking 3 000 entries under 200 ms) in Task 3.
2. **Enter and a tap never do what the owner did not mean:** with no targets and no contacts the hit list is identical to 0.4.1's (`rankApps(...).take(4)`); no published shortcut or contact is ever above an app; nothing but an app matches by letter sequence, so the web-search fallback is not swallowed; a contact hit from the plain search never dials; `:crash` / `:crashloop` run only when typed in full; `:c` still opens the claude list although `:call` and `:crash` share the letter. Tests: `HitsTest` equivalence and group cases in Task 3; `CommandsTest` enter/tap cases in Task 4.
3. **Vanished things and a lost role end in one plain line:** app uninstalled, chat deleted, shortcut disabled by its app, file moved, persisted permission gone, no app for a link or type, RootD not the home app, user still locked after a reboot, a pin request that was cancelled or is for a widget, the 101st entry. Tests: `openLine` and `pinLine` tables in Tasks 2–3; the exception-to-result mapping is read line by line in Task 9 Step 1; German device checks in Tasks 5–7.
4. **Nothing runs when it should not, and never a storm:** no query at process start, on a safe start, on the main thread or per keystroke; `onShortcutsChanged` (WhatsApp fires it constantly) only marks the list stale; one query at a time; a failed query keeps the old list; the pin activity never brings RootD's home task forward and never touches the widget host. Tests: `shouldLoadShortcuts` in Task 3; counted by reading in Task 9 Step 2; the pin window is a device check in Tasks 1 and 5.
5. **Settings stay compatible in both directions and survive a later restore:** every 0.4.1 file decodes to the same settings as before (existing `SettingsTest` untouched and green); a 0.5.0 file read by 0.4.1's rule keeps the seven fixed tiles in order; ids are recomputed from content, never trusted; a restored entry whose grant or pin is gone shows `no access` / `gone` instead of failing. Tests: codec round trip, downgrade simulation and restore cases in `TargetsTest`, Task 2.

---

### Task 1: Device spike — five platform facts before anything is built on them

Safe on the owner's daily launcher: reads only, accepts nothing, stores nothing; the one thing that changes device state (Wi-Fi off and on) happens only on his tap. Tasks 2–4 do not wait for the results; Tasks 5–8 do.

**Files:**
- Create: `ui/home/Spike.kt` (panel and runners), `PinActivity.kt` (final manifest form, spike behaviour)
- Modify: `AndroidManifest.xml` (the activity; `<queries>` packages `com.termux.api`, `app.morphe.android.youtube`, `com.spotify.music`; `<uses-permission android:name="android.permission.ACCESS_WIFI_STATE"/>`), `res/values/themes.xml` (a translucent, no-title theme `Theme.RootD.Pin`), `ui/home/PromptLine.kt` (`"spike"` in `commandTable`, one more callback), `ui/home/HomeScreen.kt` (spike panel state and its place among the overlays; no gesture code touched), `data/TermuxBridge.kt`
- Test: none off-device (nothing here is a pure decision); German device checks

**Interfaces:**
- Consumes: `TermuxBridge` (`commandIntent`, `startService`, the result table), `LockService` untouched, the settings overlay's back handling as the model for the panel.
- Produces:

```kotlin
// data/TermuxBridge.kt — run() keeps its behaviour; the script becomes a parameter
suspend fun run(args: List<String>, timeoutMs: Long = 8_000, script: String = SCRIPT): TermuxOutcome
const val SYS_SCRIPT = "/data/data/com.termux/files/home/.local/bin/rootd-sys"
const val TERMUX_BIN = "/data/data/com.termux/files/usr/bin"
// ui/home/Spike.kt
@Composable internal fun SpikePanel(onClose: () -> Unit)     // full-screen Term.Panel list of [buttons] and result lines; Back and Home close it
// PinActivity.kt — manifest form is final in this task
class PinActivity : ComponentActivity()
```

- [ ] **Step 1: `PinActivity` in the manifest, in its final form:** `android:exported="true"`, intent filter `android.content.pm.action.CONFIRM_PIN_SHORTCUT` (+ `DEFAULT` category), `android:taskAffinity="org.phioster.rootd.pin"` (its own task: the system starts it with `NEW_TASK`, and it must never land in or clear MainActivity's home task), `android:excludeFromRecents="true"`, `android:autoRemoveFromRecents="true"`, `android:noHistory="true"`, `android:theme="@style/Theme.RootD.Pin"`. No filter for `CONFIRM_PIN_APPWIDGET`. Spike behaviour: read the request with `LauncherApps.getPinItemRequest(intent)` inside `runCatching`, **do not call `accept()`**, show one line at the bottom in RootD's font on `Term.Panel` — `spike: would add <cleaned label, ≤ 60 chars> (<package>)` or `spike: no request` — for 1500 ms; a tap anywhere or Back finishes it at once. It does not touch `RootdApp`'s stores, the widget host or the crash prefs.
- [ ] **Step 2: `:spike` opens `SpikePanel`** with these rows; every runner works off the main thread, catches every `Throwable` and prints its class name as the result:
  - `[shortcuts]` — `hasShortcutHostPermission()`; one `getShortcuts` for all packages with `FLAG_MATCH_DYNAMIC | FLAG_MATCH_MANIFEST | FLAG_MATCH_PINNED | FLAG_MATCH_CACHED`; prints: host yes/no, total, milliseconds, count per kind (manifest / dynamic / pinned / cached), the 12 packages with the most shortcuts as `package: n`, every distinct category string with its count, and for `com.whatsapp` and `com.spotify.music` the *shape* of up to three ids (letters → `a`, digits → `9`, other characters kept, cut to 40). No label, no id, no name is printed or logged.
  - `[folder]` — opens `ACTION_OPEN_DOCUMENT_TREE` (no permission is persisted); then three buttons that each try one form on the picked folder: `[view tree]` (`ACTION_VIEW`, the tree URI, type `vnd.android.document/directory`), `[view document]` (the same with `DocumentsContract.buildDocumentUri(authority, DocumentsContract.getTreeDocumentId(tree))`), `[picker here]` (`ACTION_OPEN_DOCUMENT`, `*/*`, `EXTRA_INITIAL_URI` = that document URI). Result line: `started` or the exception's class.
  - `[yt a]` `ACTION_SEARCH`, package `app.morphe.android.youtube`, extra `query`; `[yt b]` `ACTION_VIEW` `https://www.youtube.com/results?search_query=rootd+test` with that package; `[yt c]` the same address without a package. `[sp a]` `ACTION_VIEW` `spotify:search:rootd%20test` with package `com.spotify.music`; `[sp b]` `ACTION_VIEW` `https://open.spotify.com/search/rootd%20test`. The query is the fixed text `rootd test`.
  - `[wifi off + on]` — prints `WifiManager.isWifiEnabled`, runs `TERMUX_BIN/termux-wifi-enable false` through the bridge (`script = "$TERMUX_BIN/termux-wifi-enable"`, 8 s), waits 2 s, runs it with `true` **in a `finally`**, waits 3 s, prints both outcomes (exit code, timed out, `err`) and `isWifiEnabled` again. Nothing else in the panel changes device state.
- [ ] **Step 3: German device checks** in `docs/device-checks.md` under `## 0.5.0`, heading `### Vorab-Test (:spike)`, as a list the owner ticks and answers in one word each: (1) `[shortcuts]`: steht dort `host yes`, wie viele, wie viele Millisekunden, stehen WhatsApp und Spotify in der Liste; ein Foto der Ausgabe genügt. (2) In Chrome eine Seite „Zum Startbildschirm hinzufügen“: erscheint unten `spike: would add …`, bleibt Chrome dabei sichtbar, kommt RootDs Startseite **nicht** nach vorn, ist nach dem Home-Druck alles wie vorher (Widgets da, Seite 1). (3) `[folder]`: einen Unterordner wählen, dann die drei Knöpfe: welcher landet in genau diesem Ordner. (4) `[yt a/b/c]`, `[sp a/b]`: welcher öffnet die Suche nach „rootd test“ in Morphe bzw. Spotify. (5) `[wifi off + on]`: geht das WLAN-Symbol aus und wieder an, was steht in den beiden Zeilen.
- [ ] **Step 4: Commit and push** (`Spike: :spike panel and pin request probe for the 0.5.0 platform facts`), CI green. Tell the controller that the owner's answers are needed before Task 5.

**Decision gates (the controller writes the owner's answers under "Spike results" at the end of this file before Task 5 starts):**
- **G1 shortcuts:** `host yes` and a count > 0 → as planned. `host no` although RootD is the home app, or 0 shortcuts → stop after Task 4 and go back to the owner: approach A does not hold on this phone.
- **G2 pin window:** the line shows over the other app and home stays put → `PinActivity` as designed. Home comes forward or widgets reload → `PinActivity` becomes `Theme.NoDisplay` and says its line as a toast (spec 7.17 fallback).
- **G3 folder:** the first of `view document`, `view tree` that lands in the folder becomes `FolderOpen.VIEW_DOCUMENT` / `VIEW_TREE` with the picker as fallback; neither → `FolderOpen.PICKER` only.
- **G4 searches:** the working forms in the order found become `YT_FORMS` and `SP_FORMS`.
- **G5 Wi-Fi:** off and on happened → `rootd-sys wifi-restart` as planned. Not → `:wifi restart` opens the Wi-Fi panel and says `wifi restart not possible here: switch opened`; `termux/rootd-sys` is not shipped.

**Decision (controller):** the spike ships inside a normal build of the daily launcher instead of a separate test app — only the home app gets shortcut access and pin requests, so a separate app could not answer G1 and G2.
**Decision (controller):** the spike prints id shapes, not ids — WhatsApp's ids are phone numbers, and the owner may send a photo of the panel.

---

### Task 2: Pure model — targets, cleaning, link rules, settings codec, target tiles

**Files:**
- Create: `core/Targets.kt`
- Modify: `core/Settings.kt`, `core/Format.kt`, `core/SettingsSummary.kt`, `tools/ktest-src.txt`; and only so that CI still compiles: `ui/home/StatusRow.kt` (a `TargetTile` branch that draws an empty cell), `ui/settings/SettingsSections.kt` (`TilesSection` skips `TargetTile`), `ui/settings/SettingsScreen.kt` (an empty `SHORTCUTS` branch). Their real content comes in Tasks 6 and 7.
- Test: `app/src/test/java/org/phioster/rootd/core/TargetsTest.kt`

**Interfaces:**
- Consumes: `RootdSettings`, `encodeSettings`, `decodeSettings`, `TileId`, `tileLabel`, `SettingsSection`, `sectionSummary`.
- Produces:

```kotlin
// core/Targets.kt
const val MAX_TARGETS = 100; const val MAX_TARGET_TILES = 6
const val MAX_NAME = 24; const val MAX_LABEL = 60; const val MAX_SOURCE = 14
const val MAX_LINK = 2000; const val MAX_SHORTCUT_ID = 200
enum class TargetKind { SHORTCUT, LINK, FILE, FOLDER }
data class Target(
    val kind: TargetKind,
    val name: String = "",          // the owner's name; "" only for SHORTCUT
    val label: String,              // cleaned original: shortcut label, file name, link host, folder name
    val pkg: String = "", val shortcutId: String = "",      // SHORTCUT
    val source: String = "", val word: String = "",          // SHORTCUT: "whatsapp", "chat"
    val uri: String = "", val mime: String = "",              // LINK: the link; FILE: document uri + type; FOLDER: tree uri
    val added: Boolean = false,     // SHORTCUT: came by an "add to home screen" request
) {
    val id: String                  // "s:<pkg>/<shortcutId>" | "l:" / "f:" / "d:" + first 12 hex of sha-256(uri)
    val shown: String               // name, else label
}
fun cleanLabel(raw: CharSequence?, max: Int = MAX_LABEL): String   // control + bidi chars removed, whitespace folded, trimmed, cut on a code point; never throws
fun cleanName(raw: String): String                                  // cleanLabel(raw, MAX_NAME)
fun sourceLabel(appLabel: String?, pkg: String): String             // lowercase cleaned app name, ≤ 14 (13 + "…"); blank → last package segment
fun validPackage(pkg: String?): Boolean                              // ^[A-Za-z0-9_.]{1,200}$
sealed interface LinkCheck { data class Ok(val link: String) : LinkCheck; data object Empty : LinkCheck; data object Forbidden : LinkCheck; data object TooLong : LinkCheck }
fun checkLink(raw: String): LinkCheck
fun linkLabel(link: String): String                                  // host without "www.", else the scheme
fun fileBaseName(displayName: String?): String                       // cleaned, extension dropped, "file" when blank
fun targetTag(t: Target): String                                     // "whatsapp chat" | "spotify" | "link" | "file" | "folder"
fun targetTileLabel(t: Target): String                               // "whatsapp" | "link" | "file" | "folder"
sealed interface NewTarget { data class Added(val target: Target) : NewTarget; data class Refused(val line: String) : NewTarget }
fun newLink(name: String, raw: String, existing: List<Target>): NewTarget
fun newDocument(kind: TargetKind, uri: String, displayName: String?, mime: String?, existing: List<Target>): NewTarget
enum class PinOutcome { ADDED, ALREADY, INVALID, FULL, WIDGET }
fun pinLine(outcome: PinOutcome, name: String): String
// core/Settings.kt
sealed interface Tile
enum class TileId : Tile { CLOCK, DATE, WEATHER, BATTERY, RAM, STORAGE, CLAUDE }    // unchanged values and order
data class TargetTile(val targetId: String) : Tile
// RootdSettings: `tiles` becomes List<Tile> (same default), plus
val targets: List<Target> = emptyList()
fun RootdSettings.target(id: String): Target?
fun RootdSettings.isTargetTiled(id: String): Boolean
fun RootdSettings.addTarget(t: Target): RootdSettings              // unchanged when the id is present or the list is full
fun RootdSettings.nameTarget(t: Target, name: String): RootdSettings
fun RootdSettings.toggleTargetTile(t: Target): RootdSettings       // unchanged when it would be the 7th target tile or the list is full
fun RootdSettings.removeTarget(id: String): RootdSettings          // the entry and its tile
fun RootdSettings.pinnedShortcutIds(): Map<String, List<String>>   // package -> ids of SHORTCUT entries, for LauncherApps.pinShortcuts
fun RootdSettings.moveTile(tile: Tile, delta: Int): RootdSettings; fun RootdSettings.toggleTile(tile: Tile): RootdSettings   // parameter widened from TileId
// core/Format.kt
fun tileRowLabel(tile: Tile, settings: RootdSettings): String      // "clock" | "whatsapp: mama" (settings → tiles)
// core/SettingsSummary.kt: SettingsSection gains SHORTCUTS after DOCK; summary "none" | "1 own" | "4 own"
```

- [ ] **Step 1: Write `TargetsTest` first.**
  - `cleanLabel`: `"  Mama \n ❤\t Handy "` → `Mama ❤ Handy`; U+202E, U+2066–2069, U+200E/200F, U+0000–001F and U+007F–009F removed; a string of 50 000 characters returns exactly `max` code points in under 50 ms and never splits a surrogate pair (an emoji at the cut is dropped whole); `null`, `""` and a string of only bidi marks → `""`.
  - `sourceLabel("WhatsApp", …)` → `whatsapp`; `"YouTube Morphe Extended"` → 13 characters + `…`; `null` with `com.spotify.music` → `music`.
  - `checkLink`: `example.org/a` → `Ok("https://example.org/a")`; `nas.local:8080/x` and `192.168.1.5:8080` → `Ok("https://…")`; `HTTP://x.y` kept; `tel:+4923112345`, `mailto:a@b.c`, `geo:0,0?q=kamen`, `spotify:playlist:abc`, `obsidian://open?vault=x` → `Ok` unchanged; `javascript:alert(1)`, `JAVASCRIPT:x`, `file:///sdcard/a`, `content://x/y`, `intent://x#Intent;end`, `android-app://x`, `data:text/html,x`, `blob:x`, `about:blank`, `vbscript:x` → `Forbidden`; `"a b"`, a link with a newline or U+0000 → `Forbidden`; blank → `Empty`; 2001 characters → `TooLong`.
  - `linkLabel("https://www.bahn.de/x")` → `bahn.de`; `linkLabel("tel:+49231")` → `tel`.
  - `Target.id`: `s:com.whatsapp/abc` for a shortcut; a link's id starts with `l:` and has 12 lowercase hex characters, the same for the same link, different for a different one; file `f:`, folder `d:`.
  - `targetTag`: shortcut with word → `whatsapp chat`, without → `spotify`; `link`, `file`, `folder`. `targetTileLabel` → `whatsapp`, `link`, `file`, `folder`.
  - `newLink`: blank name or link → `Refused("name and link needed")`; forbidden → `Refused("this kind of link is not allowed")`; too long → `Refused("link too long")`; the same link twice → `Refused("already there")`; 100 existing → `Refused("list is full (100)")`; success carries the cleaned name and `label == linkLabel(link)`.
  - `newDocument`: a uri not starting with `content://` → `Refused("could not add")`; `FILE` with display name `Urlaub 2026.mp4` → name `Urlaub 2026`, label `Urlaub 2026.mp4`, the mime kept (blank → `*/*`); `FOLDER` with a null display name → name `folder`; duplicate and full as above.
  - `pinLine`: `added: mama`, `already there: mama`, `could not add`, `list is full (100)`, `widgets: long press on the home screen`.
  - Settings changes: `nameTarget` on a published shortcut that has no entry creates one; naming it `""` afterwards removes the entry again (nothing else holds it); with a tile it stays, name empty; `nameTarget` with `""` on a LINK keeps the old name; `toggleTargetTile` appends `TargetTile(id)` at the end of `tiles`, a second call removes the tile (and the entry if it was an unnamed, not-added shortcut); the 7th target tile is refused (settings unchanged); `removeTarget` drops entry and tile; `pinnedShortcutIds()` groups by package and ignores links/files/folders; `moveTile` and `toggleTile` still pass every existing `SettingsTest` case and move a `TargetTile` among the fixed tiles.
  - Codec: a round trip with one target of each kind and `tiles = [CLOCK, TargetTile(link), DATE]`; the JSON `tiles` array reads `["CLOCK","t:l:…","DATE"]`. **Backward:** every literal JSON string already used in `SettingsTest` decodes to `targets == emptyList()` and the same tiles as before. **Downgrade simulation:** the encoded 0.5.0 `tiles` array filtered by 0.4.1's rule (keep entries that are a `TileId` name) yields the fixed tiles in order. **Hostile file:** `targets` = a string, a number, `{}`; 10 000 entries → the first 100 valid ones; an entry with kind `"X"`, a shortcut with package `"a b"` or an id of 201 characters, a link `javascript:…`, a file uri `file:///x` → dropped one by one, the rest kept; a stored `id` field that does not match the content is ignored (the id is recomputed); a name of 5 000 characters is cut to 24; duplicate ids keep the first; an unnamed, not-added shortcut without a tile is dropped; a tile `t:unknown` is dropped; a 7th target tile is dropped; garbage decodes in under 200 ms.
  - `sectionSummary(SHORTCUTS)`: `none`, `1 own`, `4 own`. `tileRowLabel`: `clock`, `whatsapp: mama`, `link: fahrplan`.
  Run `nice -n 19 tools/ktest.sh`: does not compile.
- [ ] **Step 2: Implement** `core/Targets.kt` and the `Settings.kt` changes. `TileId` implements the sealed `Tile`, so `listOf(TileId.CLOCK, …)`, `TileId.CLAUDE in tiles` and every existing call site keep compiling. `decodeSettings` follows the existing pattern (each field in its own `runCatching`); `targets` is decoded before `tiles` so tiles can be checked against it. Encode a target as an object with `kind`, `name`, `label`, `pkg`, `sid`, `source`, `word`, `uri`, `mime`, `added` (empty fields left out).
- [ ] **Step 3: Run the tests** — all pass (693 + new), none of the old ones edited.
- [ ] **Step 4: Make CI compile** with the three minimal UI branches named under Files, then commit and push (`core: targets, label cleaning, link rules, target tiles, settings codec`), CI green.

**Decision (controller):** owner entries live in `settings.json`, not in a file of their own — the later backup/restore then carries them without knowing about them, and one atomic write covers entry and tile together.
**Decision (controller):** `TileId` implements a sealed `Tile` instead of a second list for target tiles — one ordered list is what `settings → tiles` shows, and no existing call site or test changes.
**Decision (controller):** `intent:` links are refused although Android could open them — parsed with RootD's identity they could address components other apps cannot reach.
**Decision (controller):** ids of links, files and folders are derived from the address — a restored or hand-edited file cannot smuggle in an id that collides with another entry.

---

### Task 3: Pure hits — published shortcuts, contacts, the mixed ranking, the load rule

**Files:**
- Create: `core/Hits.kt`
- Modify: `core/PromptAction.kt`, `tools/ktest-src.txt`
- Test: `core/HitsTest.kt`

**Interfaces:**
- Consumes: `Target`, `cleanLabel`, `sourceLabel`, `validPackage`, `targetTag` (Task 2); `AppEntry`, `rankApps` and the tier rule of `core/AppSearch.kt` (make `matchTier` `internal`; its behaviour does not change).
- Produces:

```kotlin
data class RawShortcut(val pkg: String, val id: String, val shortLabel: String?, val longLabel: String?,
                       val categories: Set<String>, val manifest: Boolean, val cached: Boolean, val enabled: Boolean)
data class Published(val pkg: String, val id: String, val label: String, val source: String, val word: String) {
    val targetId: String             // "s:<pkg>/<id>"
    fun asTarget(added: Boolean = false): Target
}
fun shortcutWord(pkg: String, id: String, categories: Set<String>, manifest: Boolean, cached: Boolean): String   // "chat" | "playlist" | "album" | "artist" | "search" | ""
fun publishedFrom(raw: List<RawShortcut>, appLabels: Map<String, String>): List<Published>
data class ContactRow(val contactId: Long, val name: String?, val number: String?, val type: Int, val superPrimary: Boolean)
data class PhoneNumber(val number: String, val type: String)         // type: "mobile" | "home" | "work" | "other"
data class Contact(val name: String, val numbers: List<PhoneNumber>) // best number first
fun contactsFrom(rows: List<ContactRow>): List<Contact>
sealed interface Hit { val title: String; val tag: String; val key: String }
data class AppHit(val app: AppEntry) : Hit                 // tag "app"
data class TargetHit(val target: Target) : Hit             // an owner entry
data class ShortcutHit(val shortcut: Published) : Hit      // published, no owner entry
data class CallHit(val contact: Contact, val number: PhoneNumber, val direct: Boolean) : Hit   // tag "call" (plain search) or the number type (:call)
fun promptHits(query: String, apps: List<AppEntry>, hidden: Set<String>, targets: List<Target>,
               published: List<Published>, contacts: List<Contact>, max: Int = 4): List<Hit>
fun callHits(arg: String, contacts: List<Contact>, max: Int = 4): List<CallHit>     // direct = true; one hit per number
fun shouldLoadShortcuts(loadedAtMs: Long, nowMs: Long, dirty: Boolean, loading: Boolean, paused: Boolean): Boolean
// core/PromptAction.kt
data class Open(val hit: Hit) : PromptAction               // new variant; Launch, WebSearch, None unchanged
fun resolveHits(query: String, hits: List<Hit>): PromptAction    // AppHit → Launch(app); other → Open(hit); none → WebSearch(q); blank → None
enum class OpenResult { OK, GONE, APP_MISSING, NOT_HOME, NO_ACCESS, NO_APP, LOCKED, FAILED }
fun openLine(result: OpenResult, name: String): String?    // null for OK
```

- [ ] **Step 1: Write `HitsTest` first.**
  - **Equivalence (Review Focus 2):** for the queries `""`, `"s"`, `"spo"`, `"ma"`, `"xyz"`, `"wa"` over a fixture of 12 apps, `promptHits(q, apps, hidden, emptyList(), emptyList(), emptyList())` equals `rankApps(q, apps, hidden).take(4).map(::AppHit)`; a blank query gives an empty list.
  - **Group A:** a link named `mama` and the apps `Maps`, `Magenta`: `ma` → `mama` first, then the apps in `rankApps` order. A link named `fahrplan` and the app `Play Store`: `pla` → `Play Store` first, `fahrplan` after every app (contains-match is group C). A shortcut entry named `gym` whose original label is `Workout Mix`: `gym` → group A; `work` → found, in group C.
  - **Group C:** published `Mama` (whatsapp chat) and the app `Maps`: `ma` → `Maps` before the chat, always; a published shortcut is not matched by letter sequence (`mm` does not find `Mama`, while it may still find an app); order inside C: tier, then owner entry before published shortcut before contact, then title, then key (two runs give the same order).
  - A published shortcut that has an owner entry appears once, as `TargetHit` with the owner's name and the tag from the entry. A published shortcut of a hidden app does not appear; with an owner entry it does.
  - **Contacts:** contact `Mama` appears for `ma` after apps and shortcuts with tag `call` and `direct == false`; `Hannah` is not found by `ann` (prefix and word start only) but `Anna Schmidt` is found by `sch`; no contacts given → no `CallHit`.
  - `callHits("ma", …)`: one hit per number, tag = number type, `direct == true`, the contact's best number first; `callHits("", …)` → empty.
  - `publishedFrom` (Review Focus 1): a disabled shortcut, one without any readable label, one with an id of 201 characters or a blank id, one with an invalid package → dropped; the short label wins over the long one; 10 000 raw shortcuts of one package → 40; 100 packages × 40 → 600; labels cleaned (a 50 000-character label with U+202E → ≤ 60 clean characters); `source` from `appLabels`, else the package's last segment; runs in under 300 ms.
  - `shortcutWord`: category `android.shortcut.conversation` → `chat`; `cached == true` → `chat`; `com.whatsapp` dynamic → `chat`, `com.whatsapp` manifest → `""`; id `spotify:playlist:37i9` → `playlist`; id containing `album`, `artist`, `search` → that word; anything else → `""`.
  - `contactsFrom`: rows of one contact id merge into one contact; the super-primary number first, then mobile, then the rest in row order; identical numbers (ignoring spaces, `-`, `/`, brackets) once; a row with a blank name or blank number is dropped; names cleaned; 5 000 rows → reads the first 3 000, keeps ≤ 2 000 contacts; types map `2 → mobile`, `1 → home`, `3 → work`, others → `other`.
  - Ranking 150 apps + 600 published + 2 000 contacts for a three-letter query takes under 200 ms (assert elapsed).
  - `shouldLoadShortcuts`: never loaded → true; loaded 9 min ago, not dirty → false; 10 min → true; dirty → true; clock went backwards → true; `loading` → false; `paused` → false in every case.
  - `resolveHits`: `AppHit` first → `Launch(app)`; `TargetHit` first → `Open`; no hits and `"wetter kamen"` → `WebSearch("wetter kamen")`; blank → `None`. The existing `resolvePrompt` tests stay untouched and green.
  - `openLine`: `OK` → null; `gone: mama`; `app missing: mama`; `set rootd as home app first`; `no access: mama`; `nothing opens this: mama`; `unlock first`; `could not open: mama`.
  Run the tests: does not compile.
- [ ] **Step 2: Implement `core/Hits.kt`** with the three groups exactly as spec 7.17 states them: A = owner entries with a non-empty name whose *name* matches at tier 0 or 1 (by tier, then lowercase name, then id); B = `rankApps(query, apps, hidden)` unchanged; C = tiers 0–2 only (contacts tiers 0–1 only): owner entries not already in A (matched by name or label), published shortcuts without an owner entry and not from a hidden app, contacts. Lowercase keys are computed once per list, not per comparison.
- [ ] **Step 3: Run the tests**, commit and push (`core: mixed prompt hits, ranking, published shortcuts, contacts, load rule`), CI green.

**Decision (controller):** a named target beats an app only when its name *starts* with what was typed (or a word of it does) — "named first" taken literally would let `fahrplan` take Enter away from `Play Store` on `pla`, and Enter on an app must stay what it is today.
**Decision (controller):** everything that is not an app matches without the letter-sequence tier — with ~200 shortcuts and a whole address book, loose matching would swallow the web-search fallback.
**Decision (controller):** a contact found in the plain search opens the dialer with the number and does not dial; only `:call` dials — a typo plus Enter must not ring someone.
**Decision (controller):** published shortcuts and contacts are held in memory only — no second copy of chat and contact names on disk, and no cache file to harden.

---

### Task 4: Pure commands — table, filter, Enter and tap rules, argument parsers

**Files:**
- Create: `core/Commands.kt`
- Modify: `tools/ktest-src.txt`
- Test: `core/CommandsTest.kt`

**Interfaces:**
- Consumes: `TermuxOutcome`, `claudeProblem`, `ClaudeProblem` (for the Termux lines), nothing else.
- Produces:

```kotlin
enum class CommandId { WIFI, WIFI_RESTART, BT, TORCH, LOCK, SHOT, TIMER, ALARM, CALL, MAPS, YT, SP, WEB, CLAUDE, NEWS, SETTINGS, POWER, CRASH, CRASHLOOP }
enum class ArgKind { NONE, MINUTES, TIME, CONTACT, TEXT }
data class CommandSpec(val id: CommandId, val name: String, val arg: ArgKind, val sample: String, val hint: String,
                       val aliases: List<String> = emptyList(), val fullOnly: Boolean = false) {
    val title: String               // ":timer 5", ":wifi restart", ":yt query"
}
val COMMANDS: List<CommandSpec>     // the 19 rows of spec 7.17 in table order
data class CommandInput(val text: String, val resolved: CommandSpec?, val arg: String, val hits: List<CommandSpec>)
fun commandInput(query: String): CommandInput?                 // null when the trimmed query does not start with ':'
sealed interface CommandStep {
    data class Run(val id: CommandId, val arg: String) : CommandStep
    data class Fill(val text: String) : CommandStep            // put this text into the field, keep the keyboard
    data class Say(val line: String) : CommandStep             // field kept
    data object Clear : CommandStep
}
fun commandEnter(input: CommandInput): CommandStep
fun commandTap(spec: CommandSpec): CommandStep
fun commandHint(spec: CommandSpec, morpheInstalled: Boolean): String    // ":yt" → "youtube morphe" | "youtube"
fun parseTimerMinutes(arg: String): Int?                       // 1..1440
fun parseAlarmTime(arg: String): Pair<Int, Int>?               // "7:30", "07.30", "730", "0730", "7" → 7:00
fun alarmLine(hour: Int, minute: Int): String                  // "alarm: 07:30"
fun dialable(arg: String): String?                             // "+49 231 / 123-45" → "+4923112345"; needs ≥ 3 digits; only digits, + first, * and #
data class SysAck(val ok: Boolean, val error: String?)
fun decodeSysAck(text: String?): SysAck
fun wifiRestartLine(termuxInstalled: Boolean, permissionGranted: Boolean, apiInstalled: Boolean,
                    outcome: TermuxOutcome?, wifiOnAfter: Boolean?): String
```

- [ ] **Step 1: Write `CommandsTest` first.**
  - `COMMANDS` has 19 entries with unique names; the names in order are `wifi`, `wifi restart`, `bt`, `torch`, `lock`, `shot`, `timer`, `alarm`, `call`, `maps`, `yt`, `sp`, `web`, `claude`, `news`, `settings`, `power`, `crash`, `crashloop`; hints literally as in the spec table (`open switch`, `off + on`, `bluetooth`, `flashlight`, `screen off`, `screenshot`, `minutes`, `time`, `contact`, `place`, `youtube morphe`, `spotify`, `web search`, `sessions`, `news page`, `rootd settings`, `power menu`, `test: crash fallback`, `test: crash loop`); only `crash` and `crashloop` are `fullOnly`; `claude` has the alias `c`; no command is named `airplane` or `flight`.
  - `commandInput`: `"spo"` → null; `":"` → all 19 in order, nothing resolved; `": "` the same; `":W"` → `wifi`, `wifi restart`, `web` (prefix of the name or of a word in it, case ignored); `":re"` → `wifi restart`; `":wifi"` → resolved `wifi`, hits start with `wifi` then `wifi restart`; `":wifi r"` → nothing resolved (a command without an argument resolves only on its exact name), hits `wifi restart`; `":wifi restart"` → resolved `WIFI_RESTART`; `":timer 5"` → resolved `timer`, arg `5`; `":yt  lofi beats "` → arg `lofi beats`; `":c"` → resolved `claude`, and it is the first hit although `call`, `claude`, `crash`, `crashloop` also match; `":xyz"` → no hits.
  - `commandEnter`: `":to"` → `Run(TORCH, "")`; `":wifi r"` → `Run(WIFI_RESTART, "")`; `":timer"` → `Fill(":timer ")`; `":ti"` → `Fill(":timer ")`; `":timer 5"` → `Run(TIMER, "5")`; `":timer abc"` and `":timer 0"` and `":timer 1441"` → `Say("usage: :timer 1-1440")`; `":alarm 25:00"` → `Say("usage: :alarm 7:30")`; `":cr"` → `Fill(":crash")` (never `Run`); `":crash"` → `Run(CRASH, "")`; `":crashl"` → `Fill(":crashloop")`; `":crashloop"` → `Run(CRASHLOOP, "")`; `":c"` → `Run(CLAUDE, "")`; `":xyz"` and `":"` → `Clear`.
  - `commandTap`: a no-argument command → `Run`; an argument command → `Fill(":name ")`; `crash` → `Fill(":crash")`.
  - The old `parseCommand` tests stay untouched and green.
  - `parseTimerMinutes`: `"5"`, `" 90 "` ok; `"0"`, `"-3"`, `"1441"`, `"5m"`, `""`, a 40-digit number → null. `parseAlarmTime`: `"7:30"`, `"07.30"`, `"730"`, `"0730"`, `"7"`, `"23:59"`, `"0:05"` ok; `"24:00"`, `"7:60"`, `"7:3x"`, `"12345"`, `""` → null. `alarmLine(7, 5)` → `alarm: 07:05`.
  - `dialable`: `"0231 123-45"` → `023112345`; `"+49 (231) 12345"` → `+4923112345`; `"*100#"` kept; `"mama"`, `"12"`, `"1+2"`, 60 digits → null.
  - `decodeSysAck`: `{"ok":true}`; `{"ok":false,"error":"api missing"}`; null, blank, garbage → `SysAck(false, null)`.
  - `wifiRestartLine`: Termux not installed → `termux is not installed`; no permission → `termux permission missing`; API app missing → `termux:api app missing`; an outcome that `claudeProblem` reads as asleep / external apps / script missing / no answer → `open termux once` / `termux: open termux, run termux-reload-settings` / `run termux/install.sh in termux` / `termux did not answer`; ack `ok` and Wi-Fi on → `wifi back on`; ack `ok` and Wi-Fi off → `wifi is still off: use :wifi`; ack not ok and Wi-Fi off → `wifi is still off: use :wifi`; ack not ok and Wi-Fi on → `wifi restart failed`; Wi-Fi state unknown (null) with ack ok → `wifi restart sent`.
  Run the tests: does not compile.
- [ ] **Step 2: Implement `core/Commands.kt`.** `resolved` = the longest command name (or alias) `n` with `text == n`, or `text.startsWith("$n ")` when the command takes an argument. `hits` = `resolved` first if any, then the commands whose name or one of whose words starts with the text, in table order, without repeats.
- [ ] **Step 3: Run the tests**, commit and push (`core: command table, filter, enter and tap rules, argument parsers`), CI green.

**Decision (controller):** Enter on a filtered list runs the top hit (`:to` → torch) but never a crash command and never an argument command without its argument — short where nothing can break (7.13), spelled out where it can.
**Decision (controller):** two commands beyond the owner's list: `:web <text>` (with shortcuts and contacts in the hits, the web search needs a way to be asked for) and `:power` (same service, one call, no new right). Nothing else was added.

---

### Task 5: Data — reading shortcuts, opening them, pinning, accepting "Add to home screen"

Needs the Spike results G1 and G2.

**Files:**
- Create: `data/ShortcutRepository.kt`
- Modify: `PinActivity.kt` (the real behaviour), `RootdApp.kt` (`val shortcutRepository by lazy { … }`, `val shortcutsDirty = AtomicBoolean(true)`), `data/AppRepository.kt` (its existing `LauncherApps.Callback` gains `onShortcutsChanged` → `shortcutsDirty.set(true)` and nothing else; package added/removed/changed set it too), `ui/home/PromptLine.kt` (a temporary `"sc"` command)
- Test: the pure parts are covered in Tasks 2–3; German device checks

**Interfaces:**
- Consumes: `RawShortcut`, `publishedFrom`, `Published`, `shouldLoadShortcuts`, `OpenResult`, `Target`, `PinOutcome`, `pinLine`, `RootdSettings.addTarget/pinnedShortcutIds`, `SettingsStore.update`, `AppRepository.apps` (for app labels), `RootdApp.picturesPaused`.
- Produces:

```kotlin
class ShortcutRepository(context: Context, private val scope: CoroutineScope, private val settings: SettingsStore,
                         private val appLabels: () -> Map<String, String>, private val dirty: AtomicBoolean,
                         private val paused: () -> Boolean) {
    val published: StateFlow<List<Published>>       // empty until the first load; memory only
    val hostPermission: StateFlow<Boolean?>         // null = not asked in this process
    fun promptFocused()                             // loads when shouldLoadShortcuts(…, paused = paused())
    fun sectionOpened()                             // the same with paused = false: the owner opened the list
    suspend fun open(pkg: String, shortcutId: String): OpenResult
    suspend fun states(targets: List<Target>): Map<String, OpenResult>   // SHORTCUT entries only, one query; for the settings rows
    fun syncPins(pkg: String)                       // pinShortcuts(pkg, settings.pinnedShortcutIds()[pkg].orEmpty()), off the main thread
    fun accept(request: LauncherApps.PinItemRequest): Pair<PinOutcome, String>   // outcome and cleaned name; never throws
}
```

- [ ] **Step 1: The load.** On `Dispatchers.IO`, one job at a time (a second trigger while loading does nothing), inside `withTimeoutOrNull(5_000)`: `hasShortcutHostPermission()` → false: `hostPermission = false`, `published` stays as it is; true: one `getShortcuts(ShortcutQuery().setQueryFlags(DYNAMIC or MANIFEST or PINNED or CACHED), Process.myUserHandle())` for all packages, mapped to `RawShortcut` (only the fields named there; `shortLabel`/`longLabel` via `toString()` capped at 2 000 characters before cleaning), then `publishedFrom`. A null result is an empty list. `SecurityException`, `IllegalStateException` (user locked) and anything else: keep the old list, log the exception's class only. `dirty` is cleared when the query starts (a change during the query makes it stale again).
- [ ] **Step 2: `open`.** Off the main thread: package not installed → `APP_MISSING`; `startShortcut(pkg, id, null, null, user)`; `ActivityNotFoundException` → `GONE`; `IllegalStateException` → `LOCKED`; `SecurityException` → `NOT_HOME` when `hasShortcutHostPermission()` is false, else `GONE`; any other `Throwable` → `FAILED`. `states` asks one query with `setPackage`/`setShortcutIds` per package among the entries (≤ 100 entries, bounded) and maps missing or disabled ids to `GONE`, a missing package to `APP_MISSING`, no host permission to `NOT_HOME`.
- [ ] **Step 3: Pins.** After every settings change that adds, renames into existence or removes a SHORTCUT entry, the caller calls `syncPins(pkg)` (Tasks 6 and 7 do; this task provides it). `pinShortcuts` replaces the package's pinned set for RootD, so the list always comes whole from `pinnedShortcutIds()`; an empty list unpins. Failures are logged by class and otherwise ignored (the entry stays; opening will say what is wrong).
- [ ] **Step 4: `PinActivity` for real.** In `onCreate`, inside one `try`/`catch (Throwable)`: `getPinItemRequest(intent)`; not a shortcut request → `WIDGET`, nothing accepted; `!isValid` → `INVALID`; entry already present → `accept()` and `ALREADY`; list full → no `accept()`, `FULL`; else `accept()` — false → `INVALID`; true → `settings.update { it.addTarget(published.asTarget(added = true)) }` and `ADDED`. The label is `cleanLabel(shortLabel ?: longLabel)`; an unreadable label is `shortcut`; the source comes from the package's app label. It shows `pinLine(outcome, name)` for 1500 ms in RootD's font and finishes (tap or Back: at once). It never touches the widget host, the layout store or the crash prefs, and it works the same when the crash guard is in bypass. If G2 failed: `Theme.NoDisplay`, the line as a toast, `finish()` in `onCreate`.
- [ ] **Step 5: Proof of life without UI:** the temporary command `:sc` calls `sectionOpened()` and says `shortcuts: N` (or `not the home app`) through the prompt message. Task 7 removes it.
- [ ] **Step 6: German device checks** (`### Verknüpfungen lesen und annehmen`): `:sc` zeigt eine Zahl nahe der aus dem Vorab-Test; ein zweites `:sc` gleich danach ist sofort da; in Chrome „Zum Startbildschirm hinzufügen“ → unten `added: <name>`, Chrome bleibt vorn; dasselbe noch einmal → `already there: <name>`; in den Kontakten/WhatsApp „Verknüpfung hinzufügen“ → `added: …`; nach einem Neustart des Handys die Startseite öffnen: sie ist sofort da, nichts hängt; Nothing-Launcher als Start-App wählen, `:sc` → `not the home app`, zurückstellen. Commit and push (`Shortcuts: repository (bounded load, open, pins), pin requests accepted`), CI green.

**Decision (controller):** one query for all packages instead of one per app — one binder call for ~200 entries, and no loop that a hung app could stretch.
**Decision (controller):** what the owner names or puts on a tile is pinned through `LauncherApps.pinShortcuts` — a pinned shortcut survives the app rotating its dynamic list, and per the documentation keeps working even when RootD is not the home app.
**Decision (controller):** the `added:` line is a small window of RootD's own over the app the owner is in, not a system toast — the terminal look is the point of the project; the toast is the fallback if the phone's window handling disagrees (G2).
**Decision (controller):** a pin request is accepted even while RootD is in crash bypass — it is the owner's explicit tap, it touches only `settings.json`, and refusing would lose it silently.

---

### Task 6: Own targets and the settings section `shortcuts`

Needs the Spike result G3.

**Files:**
- Create: `data/TargetOpener.kt`, `ui/settings/ShortcutsSection.kt`
- Modify: `ui/settings/SettingsScreen.kt` (the `SHORTCUTS` branch, the two pickers' launchers), `RootdApp.kt` (`val targetOpener by lazy`), `core/Targets.kt` only if a pure helper is missing (with its test)
- Test: additions to `TargetsTest` for any new pure helper; German device checks

**Interfaces:**
- Consumes: `Target`, `newLink`, `newDocument`, `fileBaseName`, `targetTag`, `OpenResult`, `openLine`, `RootdSettings.addTarget/nameTarget/toggleTargetTile/removeTarget/isTargetTiled`, `ShortcutRepository.open/states/syncPins/sectionOpened/hostPermission`, `HomeRole.request`, `FormField` and `FormNote` of `ui/home/ClaudeNewForm.kt` (reuse, do not copy), `TerminalButton`, the accordion.
- Produces:

```kotlin
enum class FolderOpen { VIEW_DOCUMENT, VIEW_TREE, PICKER }        // the constant FOLDER_OPEN is set from Spike result G3
class TargetOpener(context: Context, private val shortcuts: ShortcutRepository) {
    suspend fun open(target: Target): OpenResult                  // every kind; never throws
    fun folderPickerIntent(target: Target): Intent?               // ACTION_OPEN_DOCUMENT at the folder (EXTRA_INITIAL_URI); the caller launches it for a result
    fun openPicked(uri: Uri): OpenResult                          // a file picked from that picker: ACTION_VIEW with a read grant
    fun takeRead(uri: Uri): Boolean                               // takePersistableUriPermission(read); false when refused
    fun release(target: Target)                                   // releasePersistableUriPermission for FILE/FOLDER; ignores failures
    fun describe(uri: Uri): Pair<String?, String?>                // display name and type, off the main thread, never throws
    suspend fun states(targets: List<Target>): Map<String, OpenResult>   // all kinds: shortcuts via the repository, files/folders via the persisted grants
}
@Composable internal fun ShortcutsSection(settings: RootdSettings, onChange: SettingsChange, homeRole: HomeRole)
```

- [ ] **Step 1: `TargetOpener.open`.** LINK: `ACTION_VIEW` on the stored link (re-checked with `checkLink` first; `Forbidden` → `FAILED`), `FLAG_ACTIVITY_NEW_TASK`; `ActivityNotFoundException` → `NO_APP`. FILE: no persisted read grant for the uri (`contentResolver.persistedUriPermissions`) → `NO_ACCESS`; the document cannot be queried → `GONE`; `ACTION_VIEW` with `setDataAndType(uri, type)` (the current `getType`, else the stored one, else `*/*`) and `FLAG_GRANT_READ_URI_PERMISSION`; no app → `NO_APP`. FOLDER: grant and existence as for a file; then by `FOLDER_OPEN`: `VIEW_DOCUMENT` / `VIEW_TREE` (`ACTION_VIEW`, type `vnd.android.document/directory`); on `ActivityNotFoundException`, or with `PICKER`, the result tells the caller to launch `folderPickerIntent` (add `OpenResult`-independent signalling as a second return value or a sealed result inside this class; the pure `OpenResult` enum stays as tested). SHORTCUT: `shortcuts.open`. Everything runs off the main thread except the `startActivity` call itself; every `Throwable` becomes `FAILED`.
- [ ] **Step 2: The section** (closed summary from Task 2): when `hostPermission` is false, first a line `not the home app: app shortcuts are off` and `[set as home]`. Then one row per entry in list order: the shown name, below it dim `targetTag(target)` and, when `states` says so, ` · gone` / ` · app missing` / ` · no access`; on the right `[name] [tile] [remove]`, in a `FlowRow` so they wrap under the name when the width is short (no sideways scrolling, each ≥ 48 dp high). `[tile]` is filled in the accent colour when `isTargetTiled`. `[name]` unfolds one `FormField` with the current name in place; Enter (IME action done) saves through `nameTarget` and folds; Back folds first. `[remove]` acts at once: `removeTarget`, then `release(target)` for files and folders or `syncPins(pkg)` for shortcuts. Opening the section calls `sectionOpened()` and asks `states` once (not on every recomposition); with no entries a dim line `nothing yet: long press a hit, or add below`.
- [ ] **Step 3: `[+ link] [+ file] [+ folder]`** below the list. `[+ link]` unfolds `name`, `link`, `[paste]` (reads the clipboard's first text item on this tap only, cut to 2 000 characters), `[add]`; `newLink` decides; a refusal's line shows in the form (which keeps its text), success adds and folds. `[+ file]` launches `ACTION_OPEN_DOCUMENT` (`*/*`, `CATEGORY_OPENABLE`, `FLAG_GRANT_READ_URI_PERMISSION or FLAG_GRANT_PERSISTABLE_URI_PERMISSION`); on a result: `takeRead` (false → line `could not add`), `describe`, `newDocument(FILE, …)`, add; the new row opens with its `[name]` field unfolded, pre-filled and selected. `[+ folder]` the same with `ACTION_OPEN_DOCUMENT_TREE` and `FOLDER`. A cancelled picker changes nothing. A second tap on an unfolded `[+ link]` folds it. The keyboard never opens by itself except for that pre-filled name field.
- [ ] **Step 4: German device checks** (`### Eigene Ziele`): `[+ link]` mit `bahn.de` und Namen `fahrplan` → steht in der Liste mit `link`; dieselbe Adresse noch einmal → `already there`; `javascript:alert(1)` → `this kind of link is not allowed`; `[+ file]` ein Video wählen → Zeile mit vorbelegtem Namen; `[+ folder]` einen Unterordner wählen; den Download-Ordner selbst bietet Android nicht an (erwartet); `[remove]` nimmt die Zeile sofort weg; `[name]` ändert den Namen; die gewählte Datei in der Dateien-App umbenennen oder löschen, Einstellungen neu öffnen → `gone` oder `no access` an der Zeile; Nothing-Launcher als Start-App → die Zeile `not the home app…` mit `[set as home]`. Commit and push (`Settings: shortcuts section, own links, files and folders`), CI green.

**Decision (controller):** `[remove]` acts at once, like `remove` on a custom feed — one entry is quickly made again, and the owner's rule is no confirmations (7.13).
**Decision (controller):** only read access is taken for files and folders — RootD never writes to them, and a smaller grant is a smaller risk.
**Decision (controller):** a folder whose view intent finds no app falls back to Android's picker at that folder — the only documented way; RootD does not grow a file browser of its own.

---

### Task 7: Prompt — mixed hits, the right-hand tag, `[name] [tile]`, the tile

**Files:**
- Create: `ui/home/PromptHits.kt` (the hit row, the action row)
- Modify: `ui/home/PromptLine.kt`, `ui/home/HomeScreen.kt` (what is passed to `PromptLine` and `StatusRow`, the `Open` action, the folder picker's launcher; no gesture code, no change to the two `pointerInput` modifiers or the double-tap gate), `ui/home/StatusRow.kt`, `ui/settings/SettingsSections.kt` (`TilesSection`), `core/Format.kt` only if a pure helper is missing (with its test)
- Test: German device checks; pure additions get tests in the existing files

**Interfaces:**
- Consumes: `promptHits`, `resolveHits`, `Hit` and its four kinds, `PromptAction.Open`, `Published.asTarget`, `Target`, `targetTileLabel`, `tileRowLabel`, `openLine`, `TargetOpener.open/folderPickerIntent/openPicked`, `ShortcutRepository.published/promptFocused/syncPins`, `RootdSettings.targets/nameTarget/toggleTargetTile/isTargetTiled`, `TileText`, the row's `combinedClickable` as used in `ui/drawer/AppDrawer.kt` (same mechanism, not a second one).
- Produces:

```kotlin
// ui/home/PromptLine.kt — every new parameter has a default, so the 0.4.1 call still compiles
@Composable fun PromptLine(
    apps: List<AppEntry>, onAction: (PromptAction) -> Unit, onCommand: (String) -> Boolean,
    modifier: Modifier = Modifier, hidden: Set<String> = emptySet(), active: Boolean = true, resetKey: Int = 0,
    message: String? = null, messageIsError: Boolean = true,
    targets: List<Target> = emptyList(), published: List<Published> = emptyList(), contacts: List<Contact> = emptyList(),
    tiled: Set<String> = emptySet(),
    onFocus: () -> Unit = {},
    onName: (Target, String) -> String? = { _, _ -> null },     // returns the line to say
    onTile: (Target) -> String? = { null },
)
// ui/home/PromptHits.kt
@Composable internal fun HitRow(title: String, tag: String, top: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?)
@Composable internal fun HitActions(target: Target, tiled: Boolean, onName: () -> Unit, onTile: () -> Unit)
// ui/home/StatusRow.kt
@Composable fun StatusRow(snapshot: StatusSnapshot, tiles: List<Tile>, /* … as today … */,
                          targetOf: (String) -> Target? = { null }, onTargetTap: (Target) -> Unit = {})
```

- [ ] **Step 1: Hits.** `PromptLine` computes `promptHits(query, apps, hidden, targets, published, contacts, MAX_SUGGESTIONS)` in a `remember` keyed on those inputs; `MAX_SUGGESTIONS` stays 4. A row is what it is today (`▸ ` and `Term.Ink` for the top hit, two spaces and `Term.InkDim` for the others, `bodyLarge`, one line with an ellipsis, 6 dp vertical padding) plus the tag at the right end: `bodySmall`, `Term.InkDim`, one line, never pushing the title below 40 % of the width. Enter goes through `resolveHits`; a tap on a row acts on that hit. `onFocus` fires when the field gains focus (HomeScreen calls `shortcutRepository.promptFocused()`; the repository itself checks the pause and the age). With `targets`, `published` and `contacts` empty the panel is pixel-for-pixel 0.4.1 except for the word `app` on the right.
- [ ] **Step 2: Acting on a hit** (HomeScreen's `onAction`): `Launch` and `WebSearch` unchanged; `Open(TargetHit)` → `targetOpener.open(target)`; `Open(ShortcutHit)` → `shortcutRepository.open(pkg, id)`; `Open(CallHit)` with `direct == false` → `ACTION_DIAL` with `tel:` and the number (no permission); the result line from `openLine(result, shownName)` goes through `say`. A folder that needs the picker launches `folderPickerIntent` with a `rememberLauncherForActivityResult` and opens the picked file with `openPicked`.
- [ ] **Step 3: Long press.** On a `TargetHit` or `ShortcutHit` row (apps, contacts and commands: no long press, as today) the hit panel shows only that row and under it `HitActions`: `[name]` and `[tile]` (reads `[untile]` when `tiled` holds its id). The panel is state inside `PromptLine`; it closes on: an action done, any change of the query that is not the name being typed, Back (a `BackHandler` enabled only while it is open), `active == false`, a new `resetKey`, `ON_STOP`. `[tile]` calls `onTile(target)` (HomeScreen: `toggleTargetTile`, `syncPins` for a shortcut, returns `tile: <name>`, `tile removed: <name>` or `tiles full (6)`), says the line, then `finish()`. `[name]` switches the line into name mode: the `> ` reads `name> `, the field is empty with the current shown name as placeholder, the hit panel shows the one row; Enter calls `onName(target, text)` (HomeScreen: `nameTarget` with `cleanName`, `syncPins` for a shortcut, returns `named: <name>` or `name removed`), says the line, `finish()`. Leaving name mode any other way changes nothing.
- [ ] **Step 4: Messages.** `messageIsError = false` draws the line in `Term.Ink` instead of `Term.Danger`; HomeScreen's `say` gains a second parameter `ok: Boolean = false`. `tile:`, `named:`, `name removed`, `added:` are ok-lines; everything from `openLine` is an error line. Existing callers are unchanged.
- [ ] **Step 5: The tile.** `StatusRow` draws a `TargetTile` with the existing `Tile` composable's look: label `targetTileLabel(target)`, value `TileText(target.shown)` (the existing size rule shrinks long names, the ellipsis is the last resort), clickable when `enabled`, tap → `onTargetTap` (HomeScreen: `targetOpener.open`, line through `say`). A `TargetTile` whose target is missing draws nothing and takes no cell (decode already drops them; this is the guard for the moment between two writes). `statusRowHeight` is called with the count of tiles actually drawn. `TilesSection` lists target tiles in the same list with `tileRowLabel` and the same arrows; its toggle on a target tile removes the tile (`toggleTargetTile`), and target tiles that are off are not listed (they are put on from the prompt or the `shortcuts` section).
- [ ] **Step 6: Remove `:sc`.** German device checks (`### Befehlszeile und Kacheln`): `spo` + Enter öffnet Spotify wie immer; `ma` zeigt Apps zuerst, darunter Chats mit `whatsapp chat` rechts; ein Tipp auf einen Chat öffnet genau diesen Chat; langer Druck auf den Chat → `[name] [tile]`; `[name]`, `mama`, Enter → `named: mama`; jetzt steht `mama` bei `ma` ganz oben und Enter öffnet den Chat; `pla` + Enter öffnet weiter den Play Store, auch wenn ein Ziel `fahrplan` heißt; `[tile]` → oben erscheint die Kachel `whatsapp / mama`, ein Tipp öffnet den Chat; in `settings → tiles` lässt sie sich nach oben schieben und ausschalten; ein Wort ohne jeden Treffer + Enter öffnet die Websuche; langer Druck auf eine App-Zeile tut nichts; Zurück schließt das Feld `[name] [tile]`; nach `:crash` (sicherer Start) findet die Zeile Apps und `mama`, aber keine anderen Chats, bis `[load widgets]` getippt ist; Doppeltipp auf die Ziel-Kachel sperrt nicht, Doppeltipp daneben sperrt. Commit and push (`Prompt: mixed hits with tags, name and tile from a long press; target tiles`), CI green.

**Decision (controller):** the hit rows keep 0.4.1's look (`▸`, no highlight band as in the mockup) — released look does not change where the owner did not ask; the mockup's band is one line to add if he wants it.
**Decision (controller):** `[tile]` does not force a name first — the shortcut's own label is shown until he names it; nothing needs doing twice (7.13).
**Decision (controller):** the name is typed in the prompt field itself, not in a second field — one field, one keyboard, and it closes with Enter.

---

### Task 8: Commands — the list in the prompt and what each one does

Needs the Spike results G4 and G5.

**Files:**
- Create: `ui/home/CommandRunner.kt`, `data/ContactsSource.kt`, `data/Torch.kt`, `termux/rootd-sys`
- Modify: `ui/home/PromptLine.kt` (command rows, Enter/tap through `commandEnter`/`commandTap`, `:call` mode), `ui/home/HomeScreen.kt` (wiring, two permission launchers; no gesture code), `LockService.kt`, `res/values/strings.xml` (the service description), `AndroidManifest.xml` (`READ_CONTACTS`, `CALL_PHONE`, `<uses-feature android:name="android.hardware.telephony" android:required="false"/>`), `RootdApp.kt` (`contactsSource`, `torch` by lazy), `termux/install.sh`, `termux/test.sh`, `termux/README.md`
- Test: `termux/test.sh` cases for `rootd-sys`; German device checks

**Interfaces:**
- Consumes: everything of Task 4; `callHits`, `contactsFrom`, `ContactRow`, `Contact` (Task 3); `TermuxBridge.run(script = SYS_SCRIPT)`, `TermuxBridge.installed/permissionGranted`; `webSearch`, `openAppDetails` (`ui/home/SystemActions.kt`); the accessibility-settings jump the double tap already uses; `triggerCrash`.
- Produces:

```kotlin
// LockService.kt — class name, label and capabilities unchanged
fun screenshot(): Boolean      // performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); false when not connected or failed; never throws
fun powerMenu(): Boolean       // performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
// data/ContactsSource.kt
class ContactsSource(context: Context, scope: CoroutineScope, paused: () -> Boolean) {
    val contacts: StateFlow<List<Contact>>    // empty without READ_CONTACTS; memory only
    val granted: Boolean
    fun promptFocused()                        // loads when granted, not paused and never loaded or older than 10 min
    fun grantedNow()                           // loads at once
}
// data/Torch.kt
class Torch(context: Context) { fun toggle(): String? }   // null on success, else "no flashlight" | "flashlight busy"
// ui/home/CommandRunner.kt
internal class CommandRunner(/* context, app, say, the three open* callbacks, the permission launchers */) {
    fun run(id: CommandId, arg: String)        // never throws; says one line or nothing
}
// ui/home/PromptLine.kt gains
onRun: (CommandId, String) -> Unit = { _, _ -> }, morpheInstalled: Boolean = true, contactsGranted: Boolean = true,
onAskContacts: () -> Unit = {}, onDirectCall: (CallHit) -> Unit = {}
```

- [ ] **Step 1: `termux/rootd-sys`, tests first** in `termux/test.sh` with fake binaries in a throwaway `PATH` (a fake `termux-wifi-enable` that appends its argument to a file; variants that exit 1 on `false`, that sleep past the timeout, that are missing): `wifi-restart` writes exactly `false` then `true` and prints `{"ok":true}`; a failing `false` → `{"ok":false,"error":"off failed"}` and **still** a `true` afterwards; a hanging one is cut by `timeout 6` and still followed by `true`; a missing binary → `{"ok":false,"error":"api missing"}` and no call; missing `jq` → the same plain fallback line the other script uses; an unknown subcommand → `{"ok":false,"error":"usage"}`, exit 1; the `true` is also sent when the script gets `TERM` between the two calls (a `trap`). Then the script: bash, `set -u`, `PATH` fixed like `rootd-claude`, the wait overridable by `ROOTD_WIFI_WAIT` for the tests (default 2), stdout exactly one JSON document built with `jq`. `install.sh` copies it next to `rootd-claude` and reports whether `termux-wifi-enable` exists; `termux/README.md` documents the subcommand in German. If G5 failed: no script; `WIFI_RESTART` opens the Wi-Fi panel and says `wifi restart not possible here: switch opened`.
- [ ] **Step 2: The list in the prompt.** With `commandInput(query) != null` the hit panel shows `input.hits` as `HitRow(title = spec.title, tag = commandHint(spec, morpheInstalled))`, the first one marked, in a `LazyColumn` whose height is capped at 6 rows (vertical scroll only). Enter → `commandEnter(input)`, a tap → `commandTap(spec)`: `Run` → for `CRASH`/`CRASHLOOP` the existing delayed path (keyboard closed first, 150 ms), otherwise `onRun(id, arg)` then `finish()`; `Fill` → the field's text with the cursor at the end, keyboard stays; `Say` → the line, field kept; `Clear` → `finish()`. While the resolved command is `CALL` and the argument is not blank and not `dialable`, the rows are `callHits(arg, contacts)` (or the single row `allow contacts` when `!contactsGranted`), and Enter/tap acts on the top call hit (`onDirectCall`) or asks (`onAskContacts`). The old `commandTable`/`runPromptCommand` path is replaced by `COMMANDS`; `:settings`, `:claude`, `:c`, `:news`, `:crash`, `:crashloop` behave as before when typed in full.
- [ ] **Step 3: `CommandRunner`**, each branch in its own `runCatching`, wording exactly as spec 7.17:
  - `WIFI`: `Settings.Panel.ACTION_WIFI`, on failure `Settings.ACTION_WIFI_SETTINGS`, else `no wifi settings`. `BT`: `Settings.ACTION_BLUETOOTH_SETTINGS`, else `no bluetooth settings`.
  - `WIFI_RESTART`: says `wifi restarting…` (ok-line), then in the app scope: Termux installed? permission? `com.termux.api` installed? → else the line from `wifiRestartLine`; `bridge.run(listOf("wifi-restart"), 20_000, TermuxBridge.SYS_SCRIPT)`; then `WifiManager.isWifiEnabled` (`ACCESS_WIFI_STATE`) after 3 s; says `wifiRestartLine(…)`. A second `:wifi restart` while one runs says `wifi restart is running`.
  - `TORCH`: `torch.toggle()`; the camera id with `FLASH_INFO_AVAILABLE` (back-facing first) is found once; the current state comes from a `TorchCallback` registered at first use; `CameraAccessException` → `flashlight busy`, no flash unit → `no flashlight`.
  - `LOCK`: connected → `LockService.lock()` or `lock failed`; not connected → the accessibility settings, as the double tap does. `SHOT`: `finish()` first, then after 450 ms `LockService.screenshot()` or `screenshot failed`; not connected → the accessibility settings. `POWER`: `LockService.powerMenu()` or `power menu failed`.
  - `TIMER`: `ACTION_SET_TIMER`, `EXTRA_LENGTH = minutes * 60`, `EXTRA_SKIP_UI = true`; says `timer: 5 min`; no activity → `no clock app`. `ALARM`: `ACTION_SET_ALARM` with `EXTRA_HOUR`, `EXTRA_MINUTES`, `EXTRA_SKIP_UI = true`; says `alarmLine(h, m)`.
  - `CALL`: a `dialable` argument or a chosen `CallHit` → with `CALL_PHONE` granted `ACTION_CALL` on `tel:`; not granted → the permission launcher, and in its result: granted → the same call goes out now, denied → `ACTION_DIAL` with the number. No dialer → `no phone app`. A name with no hit → `no contact: <text>`.
  - `MAPS`: `geo:0,0?q=` + `Uri.encode(arg)`, else `https://www.google.com/maps/search/?api=1&query=…`, else `no maps app`. `YT` / `SP`: the forms from Spike result G4 in order, the first that starts wins, else `nothing opens youtube` / `nothing opens spotify`. `WEB`: `webSearch(context, arg)`.
  - `CLAUDE`, `NEWS`, `SETTINGS`: the existing callbacks.
- [ ] **Step 4: Contacts.** `ContactsSource` reads `ContactsContract.CommonDataKinds.Phone.CONTENT_URI` (`CONTACT_ID`, `DISPLAY_NAME`, `NUMBER`, `TYPE`, `IS_SUPER_PRIMARY`) on `Dispatchers.IO`, stops after 3 000 rows, maps through `contactsFrom`; any `Throwable` keeps the old list. `allow contacts` → the `READ_CONTACTS` launcher; granted → `grantedNow()`; denied and `shouldShowRequestPermissionRationale` false → the next tap opens `openAppDetails`. HomeScreen passes `contactsSource.contacts` to `PromptLine` (so the plain search gets its `call` hits) and calls `contactsSource.promptFocused()` beside the shortcut one. Neither permission is added to `askPermissionsOnce` (spec section 10, exception 0.5.0).
- [ ] **Step 5: The service.** `LockService` gains the two calls in the shape of `lock()`. `lock_service_description` becomes: `Lets RootD lock the phone (double tap, :lock), take a screenshot (:shot) and open the power menu (:power) when you ask for it. RootD does not read the screen.` `res/xml/lock_service.xml` and the manifest entry are not changed (the XML comment is updated to name the three actions).
- [ ] **Step 6: German device checks** (`### Befehle`), one line per row of the spec table in table order, each with what must be seen, plus: `:` zeigt die Liste, sie rollt nur senkrecht; `:to` + Enter schaltet die Lampe; `:cr` + Enter schreibt nur `:crash` ins Feld; `:c` + Enter öffnet die Claude-Liste; `:timer` + Enter schreibt `:timer ` und lässt die Tastatur offen; `:shot`: auf dem Bild sind weder Tastatur noch getippter Text; `:call` ohne Berechtigung zeigt `allow contacts`, nach dem Erlauben stehen Kontakte da; der erste Anruf fragt nach der Anruf-Berechtigung und wählt danach ohne zweites Tippen; mit „Nicht zulassen“ öffnet sich die Telefon-App mit der Nummer; `mama` in der normalen Suche: der Treffer `call` öffnet die Telefon-App und wählt nicht; `:wifi restart` mit geschlossenem Termux nach einem Neustart → `open termux once`, das WLAN bleibt an; mit laufendem Termux → `wifi restarting…`, dann `wifi back on`; in den Android-Bedienungshilfen steht bei „RootD lock“ der neue Satz, der Dienst ist noch eingeschaltet. Before the list: `bash ~/rootd/termux/install.sh` in Termux. Commit and push (`Commands: list in the prompt, device chores, call, searches, rootd-sys`), CI green.

**Decision (controller):** Wi-Fi restart is a script in the repo run through the bridge, not two bridge calls from RootD — the off and the on then belong to one Termux process with a trap, so a dying launcher cannot leave Wi-Fi off; the cost is one `install.sh` run.
**Decision (controller):** after the script RootD asks Android whether Wi-Fi is on and says that — the script's exit code only proves a command was sent.
**Decision (controller):** `:shot` waits 450 ms and clears the line first — the picture should show the screen, not the keyboard.
**Decision (controller):** a denied call permission falls back to the dialer instead of a dead end — one extra tap for him, never a refusal.

---

### Task 9: Hardening pass, spike removal, docs, version 0.5.0

**Files:** whatever the pass finds; `ui/home/Spike.kt` (deleted) and its wiring; `docs/device-checks.md`, `README.md`, `termux/README.md`, `app/build.gradle.kts`

- [ ] **Step 1: Walk the five Review Focus items through the final code**, one written verdict each with file:line, and fix what does not hold. In particular, start RootD in thought with: `settings.json` whose `targets` holds 10 000 entries / a `javascript:` link / a tile `t:` pointing nowhere; a phone where one app publishes 5 000 shortcuts with 50 000-character labels; RootD not the home app; the user still locked after a reboot; Termux not running; the accessibility service off; contacts denied forever; a pin request arriving while RootD's process is dead, while it is in crash bypass, and twice within a second.
- [ ] **Step 2: Count by reading the code** and write the numbers into the report: binder calls per prompt focus (expected: 0 when fresh, else 1 shortcut query + 1 contacts query), per keystroke (expected: 0), at process start and on a safe start (expected: 0); confirm `onShortcutsChanged` does nothing but set the flag; confirm no label, name, number, link or id reaches `Log`.
- [ ] **Step 3: Short-paths walk-through** (spec 7.13) over every new surface: what closes when (hit actions, name mode, `[+ link]`, the name field in settings, the `added:` line), any tap needed twice, any sideways scrolling, touch targets.
- [ ] **Step 4: 0.4.1 regression read:** `PromptLine` diffed against 0.4.1 for the case "no targets, no published, no contacts, a query without `:`" (same rows, same Enter, same web search, same crash-command delay); `git diff 20a12b0 -- app/src/main/java/org/phioster/rootd/ui/home/HomeGrid.kt app/src/main/java/org/phioster/rootd/core/NewsSwipe.kt app/src/main/java/org/phioster/rootd/ui/news/NewsTap.kt` is empty; in `HomeScreen.kt` the two `pointerInput` modifiers of the home box and the double-tap gate are byte-identical to 0.4.1; the status tiles' seven fixed branches are unchanged; `askPermissionsOnce` asks for nothing new.
- [ ] **Step 5: Remove the spike:** `Spike.kt`, the `spike` command and its panel state go; `PinActivity`, the `<queries>` entries and `ACCESS_WIFI_STATE` stay (they are used). `CommandsTest` still says 19 commands.
- [ ] **Step 6: Docs.** `docs/device-checks.md` `## 0.5.0` rewritten as ONE German list in the order the owner would test (per-task sections merged, nothing dropped, the spike section removed), starting with `bash ~/rootd/termux/install.sh`. `README.md`: section `Stand 0.5.0` (what the prompt finds, the ranking in three sentences, the command table, the two new permissions and when they are asked, that nothing of it leaves the phone, what does not work when RootD is not the home app, the folder fallback as decided by the spike), `Was folgt` updated. `termux/README.md`: `rootd-sys`.
- [ ] **Step 7:** `versionCode = 7`, `versionName = "0.5.0"`. Commit and push, CI green. No tag.

---

## Spike results

Owner's device test of build 21010e1 on 2026-12-15 (panel photo and one-word answers):

- **G1 shortcuts: as planned.** `host yes`, `total 190 in 9 ms` (manifest 54 / dynamic 121 / pinned 0 / cached 33). WhatsApp 19 (ids are phone-number shaped, `…@a.aa` / `…@aaa`), Spotify present (ids letter-shaped), also Messages 16, Discord 15, Gmail 8, GitHub 7. Categories seen: `android.shortcut.conversation` 20; WhatsApp's own `com.whatsapp.sharing.category.SHARE_TARGET_DEFAULT` 17; Discord `DIRECT_SHARE_TARGET` 15; `android.shortcut.media` 1. Consequence for the right-hand word: most WhatsApp chats do NOT carry `android.shortcut.conversation`, so the chat-app list (package based) decides `chat`, not the category alone.
- **G2 pin window: as designed** (owner: worked) → `PinActivity` stays the translucent own-task window.
- **G3 folder: `FolderOpen.VIEW_DOCUMENT`**, picker as fallback (`view document` and `picker here` both land in the folder; `view tree` does not). Note: in the files app, Back walks up the folder structure before returning to RootD — expected files-app behaviour, Home returns at once; name it in the device checks.
- **G4 searches:** `YT_FORMS` = b (`ACTION_VIEW` `https://www.youtube.com/results?search_query=…` with package `app.morphe.android.youtube`), then c (same address without package). Form a (`ACTION_SEARCH`) lands on Morphe's start page: not used. `SP_FORMS` = a, then b (both work).
- **G5 Wi-Fi: as planned** (off and on happened through the bridge) → `termux/rootd-sys wifi-restart` ships.

## Self-review notes (writer)

- **Spec coverage (7.17):** apps deliver, load rule, limits → Tasks 3, 5; pin requests → Tasks 1, 5; ranking, tags, contacts in the plain search → Tasks 3, 7, 8; long press `[name] [tile]`, naming rules → Tasks 2, 7; link / file / folder and the folder fallback → Tasks 1, 2, 6; target tile → Tasks 2, 7; settings section → Tasks 2, 6; command table, Enter rules → Tasks 4, 8; Wi-Fi restart → Tasks 1, 4, 8; permissions at first use → Task 8; not the home app, vanished things → Tasks 3, 5, 6; storage and compatibility → Task 2; privacy → Global Constraints, Task 9 Step 2; service description (7.16) → Task 8. Non-goals (dock, page cells, airplane mode, contact tiles, app aliases, icons) appear in no task.
- **Platform facts not settled by documentation** and where each is settled: shortcut access on this phone (G1), the pin window over a foreign app (G2), a folder in the files app (G3), Morphe and Spotify search intents (G4), `termux-wifi-enable` on Android 15/16 (G5); pinned shortcuts opening while RootD is not the home app, and the torch staying on after RootD leaves the foreground, are device checks in Tasks 5 and 8.
- **Types:** `RawShortcut` → `publishedFrom` → `Published` (Task 3) → `ShortcutRepository.published` (Task 5) → `promptHits` → `ShortcutHit` (Tasks 3, 7); `Published.asTarget()` → `Target` → `RootdSettings.targets` (Task 2) → `TargetHit`, `TargetTile`, the settings rows (Tasks 6, 7). `OpenResult` is the one result type of every open (Tasks 3, 5, 6); `CommandStep` the one outcome of Enter and tap on a command (Tasks 4, 8).
- **Review Focus → owning tests:** 1 → `TargetsTest` cleaning/link/codec garbage cases, `HitsTest` `publishedFrom`/`contactsFrom` caps and the timing assert; 2 → `HitsTest` equivalence and group cases, `CommandsTest` enter/tap cases; 3 → `openLine`/`pinLine` tables, Task 9 Step 1, device checks of Tasks 5–7; 4 → `shouldLoadShortcuts`, Task 9 Step 2, device checks of Tasks 1 and 5; 5 → `TargetsTest` round trip, downgrade simulation, recomputed ids, untouched `SettingsTest`.
