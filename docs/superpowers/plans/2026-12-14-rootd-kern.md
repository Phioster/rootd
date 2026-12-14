# RootD Kern (Plan 1 von 3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ein täglich nutzbarer RootD-Launcher: Startseite mit Statuskacheln, Dock, Befehlszeile, App-Drawer, Farbschemas, Einstellungen und Absturz-Rückfall auf den Nothing-Launcher.

**Architecture:** Eine Compose-Activity als Android-Startbildschirm. Alle Entscheidungen (Suche, Einstellungen, Absturzschleife, Formatierung) liegen in reinem Kotlin ohne Android-Importe unter `core/` und werden dort getestet; die Android-Schicht (App-Liste, Statusquellen, Absturz-Handler) ist dünn und reicht nur Daten durch. Fremde Widgets (Plan 2) und der Claude-Bereich (Plan 3) kommen später; die Startseite lässt dafür Platz, bereitet aber nichts vor.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2024.12.01, Material3 nur als Unterbau), AGP 8.10.1, Gradle 8.11.1, JUnit 4, org.json, OkHttp 4.12.0. Bau über GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-14-terminal-launcher-design.md` (deutsch). Dieser Plan deckt die Abschnitte 7.1 (ohne Seiten/Widgets/Claude), 7.2, 7.4, 7.5, 7.7, 7.8, 7.9 und 8 ab. 7.3 → Plan 2, 7.6 → Plan 3.

## Global Constraints

- Paket und `applicationId`: `org.phioster.rootd`. App-Name: `RootD`. Darf sich nie mehr ändern.
- `minSdk 31`, `targetSdk 35`, `compileSdk 35`, Java/JVM-Target 17.
- Repo: `Phioster/rootd`, **öffentlich**. Kein Lizenztext (alle Rechte vorbehalten, wie Glyphsmith).
- **Nicht auf dem Handy bauen.** Kein `gradle` lokal. Lokal nur `tools/ktest.sh`, immer als `nice -n 19 tools/ktest.sh`, nie zwei gleichzeitig. Der APK-Bau läuft nur in GitHub Actions.
- Sparsam bauen: Push erst am Ende eines Tasks, nicht nach jedem Commit.
- Dateien unter `core/` importieren nichts aus `android.*` oder `androidx.*`. Nur sie und ihre Tests stehen in `tools/ktest-src.txt`.
- Kein Code aus fremden Launchern kopieren (Lawnchair, KISS, Olauncher, Kvaesitso sind nur Ideenquelle). Kopieren aus Philips eigenen Repos `~/sanctumd` und `~/glyphsmith` ist erwünscht.
- **Alle sichtbaren Texte der App sind englisch** und klein geschrieben, wie in Sanctumd und den Glyph-Apps. Die im Plan genannten Texte gelten wörtlich.
- Optik: keine runden Ecken (`RectangleShape`), Rahmen 1 dp, Schrift DejaVu Sans Mono, keine Material-Dialoge, -FABs oder -Sheets sichtbar. Beschriftungen klein geschrieben in `[eckigen klammern]`.
- Alles Langsame (App-Liste, Symbole, Netz, Dateien) läuft auf `Dispatchers.IO`; die Startseite zeigt zuerst den zuletzt gespeicherten Stand.
- Bestehende Dateien außerhalb dieses Repos (Termux-Skripte, andere Projekte) werden nicht verändert.
- Der Projektordner bleibt während der Umsetzung `~/nothing-widget-builder`. Nicht umbenennen.
- Commit-Nachrichten ohne Attributionszeilen.

## Review Focus

1. **App verschwindet:** Eine App im Dock oder in der Trefferliste wurde deinstalliert oder lässt sich nicht starten → kein Absturz, der Eintrag verschwindet aus Dock/Liste, eine Zeile `> app not found` erscheint kurz. (Test in Task 3, Geräteprüfung in Task 6)
2. **Kaputte Einstellungsdatei:** `settings.json` leer, abgeschnitten oder mit falschen Typen → RootD startet mit Standardwerten, behält gültige Felder. (Task 3)
3. **Rückfall ohne Nothing-Launcher:** `com.nothing.launcher` fehlt oder ist deaktiviert, während der Absturz-Rückfall greift → anderer Startbildschirm wird gewählt; gibt es keinen, startet RootD normal statt in einer Schleife zu hängen. (Task 4)
4. **Schwierige App-Namen:** gleiche Namen bei zwei Apps, leerer Name, Emoji, Umlaute, Großschreibung → beide Apps bleiben einzeln startbar, Suche findet `ä` über `a` nicht zwingend, stürzt aber nie ab; leere Namen fallen auf den Paketnamen zurück. (Task 2)
5. **Kein Netz, kein Standort:** Wetter nicht abrufbar oder Standort verweigert → Kachel zeigt `--°`, alle anderen Kacheln und der Rest laufen normal, kein Wiederholen in Dauerschleife. (Task 8)

---

## Dateiübersicht

```
settings.gradle.kts, build.gradle.kts, gradle.properties, .gitignore, README.md
.github/workflows/build.yml
tools/ktest.sh, tools/ktest-src.txt
app/build.gradle.kts, app/proguard-rules.pro
app/src/main/AndroidManifest.xml
app/src/main/res/values/{strings.xml,themes.xml}
app/src/main/res/font/{dejavu_mono.ttf,dejavu_mono_bold.ttf}
app/src/main/assets/fonts/{LICENSE-DejaVu.txt,NOTICE.md}
app/src/main/java/org/phioster/rootd/
  RootdApp.kt                 Application: Absturz-Handler, Container der Repositories
  MainActivity.kt             Startbildschirm-Activity, Startentscheidung, Navigation
  core/AppSearch.kt           AppEntry, Rangfolge der Suche
  core/PromptAction.kt        Was Enter in der Befehlszeile tut
  core/Settings.kt            RootdSettings, JSON lesen/schreiben, Dock-Bereinigung
  core/CrashGuard.kt          Absturzschleife erkennen
  core/Format.kt              Texte der Statuskacheln
  core/Weather.kt             Open-Meteo-Antwort auswerten, Wetterzeichen
  data/SettingsStore.kt       settings.json in filesDir, StateFlow
  data/AppRepository.kt       App-Liste über LauncherApps, Zwischenspeicher, Starten
  data/IconCache.kt           App-Symbole, asynchron
  data/StatusSource.kt        Uhr, Akku, RAM, Speicher
  data/WeatherRepository.kt   Standort + Abruf + Zwischenspeicher
  crash/CrashHandler.kt       Fängt Fehler ab, schreibt Zustand, öffnet Rückfall
  crash/Fallback.kt           Findet und startet den Ersatz-Startbildschirm
  crash/RetryReceiver.kt      Benachrichtigungs-Aktion „erneut versuchen“
  ui/theme/Palette.kt         Palettenmodell + 9 Voreinstellungen
  ui/theme/RootdTheme.kt      Term-Farben, Schrift, Typografie
  ui/term/TerminalWidgets.kt  SectionHeader, TerminalButton, TerminalToggle, TerminalSlider, TermPanel
  ui/home/HomeScreen.kt       Aufbau der Startseite
  ui/home/StatusRow.kt        Statuskacheln
  ui/home/Dock.kt             Dock
  ui/home/PromptLine.kt       Befehlszeile mit Treffern
  ui/drawer/AppDrawer.kt      Drawer, Suchfeld, Kontextzeile
  ui/settings/SettingsScreen.kt
app/src/test/java/org/phioster/rootd/core/*Test.kt
```

---

### Task 1: Gerüst, Repo, Signatur, erster grüner Bau

**Files:**
- Create: alle Gradle-Dateien, `.gitignore`, `.github/workflows/build.yml`, `tools/ktest.sh`, `tools/ktest-src.txt`, `app/src/main/AndroidManifest.xml`, `res/values/*`, `RootdApp.kt`, `MainActivity.kt`, `app/src/test/java/org/phioster/rootd/core/SmokeTest.kt`

**Interfaces:**
- Produces: lauffähiges Projekt; `tools/ktest.sh` (lokaler Schnelltest); Workflow-Artefakt `rootd-apk` mit `app-release.apk`; `class RootdApp : Application`; `class MainActivity : ComponentActivity`.

- [ ] **Step 1: Gradle-Gerüst anlegen.** Vorlage ist `~/sakura-widgets` (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts` samt `env()`-Signaturblock und Debug-Rückfall). Abweichungen: `rootProject.name = "RootD"`; Plugins zusätzlich `org.jetbrains.kotlin.plugin.compose` 2.1.0; `namespace`/`applicationId` `org.phioster.rootd`; `minSdk 31`, `targetSdk 35`, `compileSdk 35`; `versionCode 1`, `versionName "0.1.0"`; `buildFeatures { compose = true }`; `isShrinkResources = false`. Abhängigkeiten:

```kotlin
implementation(platform("androidx.compose:compose-bom:2024.12.01"))
implementation("androidx.activity:activity-compose:1.9.3")
implementation("androidx.compose.ui:ui")
implementation("androidx.compose.foundation:foundation")
implementation("androidx.compose.material3:material3")
implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
implementation("androidx.core:core-ktx:1.15.0")
implementation("com.squareup.okhttp3:okhttp:4.12.0")
testImplementation("junit:junit:4.13.2")
testImplementation("org.json:json:20240303")
```

- [ ] **Step 2: Manifest.** Eine Activity `.MainActivity`, `exported=true`, `launchMode="singleTask"`, `stateNotNeeded="true"`, `excludeFromRecents="true"`, `screenOrientation="portrait"`, `windowSoftInputMode="adjustResize"`, Theme `@style/Theme.RootD`. Zwei Intent-Filter: `MAIN`+`LAUNCHER` und `MAIN`+`HOME`+`DEFAULT`. `android:name=".RootdApp"`. Berechtigungen: `INTERNET`, `ACCESS_COARSE_LOCATION`, `POST_NOTIFICATIONS`, `REQUEST_DELETE_PACKAGES`. `<queries>` mit einem Intent `MAIN`+`HOME` (für den Rückfall). `themes.xml`: `Theme.RootD` erbt von `android:Theme.Material.NoActionBar` mit `android:windowShowWallpaper=true`, `android:windowBackground=@android:color/transparent`, transparenter Status- und Navigationsleiste.

- [ ] **Step 3: Platzhalter-Oberfläche.** `MainActivity.onCreate` ruft `enableEdgeToEdge()` und zeigt per `setContent` den Text `> rootd_` in Monospace, Farbe `0xFF00FF41`, mittig.

- [ ] **Step 4: Lokaler Schnelltest.** `tools/ktest.sh` aus `~/sakura-widgets/tools/ktest.sh` übernehmen; Pfade auf `org/phioster/rootd` ändern, Quellen aus `tools/ktest-src.txt` relativ zu `app/src/main/java/org/phioster/rootd/`, Tests aus `app/src/test/java/org/phioster/rootd/core/*.kt`; Klassenpfad zusätzlich `$L/json-20240303.jar`. Falls die Datei in `~/glyphsmith-research/local-test-harness/libs` fehlt, einmalig laden: `curl -fsSL -o "$L/json-20240303.jar" https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar`. `tools/ktest-src.txt` zunächst leer. `SmokeTest` enthält einen Test `smoke()` mit `assertEquals(4, 2 + 2)`.

Run: `nice -n 19 tools/ktest.sh`
Expected: `OK (1 test)`

- [ ] **Step 5: Workflow.** `.github/workflows/build.yml` aus `~/sakura-widgets/.github/workflows/build.yml` übernehmen. Abweichungen: Auslöser `push` nur auf Branch `main` und Tags `v*`, dazu `workflow_dispatch`; Artefaktname `rootd-apk`; ein weiterer Schritt nur bei Tags (`if: startsWith(github.ref, 'refs/tags/v')`), der die APK als `rootd-${{ github.ref_name }}.apk` umbenennt und mit `gh release create "$GITHUB_REF_NAME" <datei> --generate-notes` veröffentlicht (`permissions: contents: write`, `GH_TOKEN: ${{ github.token }}`).

- [ ] **Step 6: Schlüssel und Repo.** Im Projektordner `git init -b main`. Schlüssel außerhalb des Repos erzeugen:

```bash
PW=$(head -c 24 /dev/urandom | base64 | tr -d '/+=')
umask 077; printf '%s\n' "$PW" > ~/rootd-release.keystore.pass
keytool -genkeypair -keystore ~/rootd-release.keystore -storetype PKCS12 -alias rootd \
  -keyalg RSA -keysize 4096 -validity 10000 -storepass "$PW" -keypass "$PW" \
  -dname "CN=RootD, O=Phioster"
gh repo create Phioster/rootd --public --source=. --remote=origin
base64 -w0 ~/rootd-release.keystore | gh secret set RELEASE_KEYSTORE_B64 -R Phioster/rootd
gh secret set RELEASE_STORE_PASSWORD -R Phioster/rootd --body "$PW"
gh secret set RELEASE_KEY_PASSWORD   -R Phioster/rootd --body "$PW"
gh secret set RELEASE_KEY_ALIAS      -R Phioster/rootd --body "rootd"
```

`.gitignore`: `build/`, `.gradle/`, `local.properties`, `*.keystore`, `*.jks`, `.superpowers/`.

- [ ] **Step 7: Commit, Push, Bau prüfen.**

```bash
git add -A && git commit -m "chore: project scaffold, CI and signing"
git push -u origin main
gh run watch -R Phioster/rootd --exit-status
```

Expected: Lauf grün. Dann prüfen, dass wirklich mit dem Release-Schlüssel signiert wurde:
`gh run download -R Phioster/rootd -n rootd-apk -D "$TMPDIR/rootd-apk"` und
`keytool -printcert -jarfile "$TMPDIR/rootd-apk/app-release.apk" | grep "CN=RootD"` → eine Trefferzeile. (`CN=Android Debug` heißt: Secrets fehlen.)

- [ ] **Step 8: Auf dem Gerät prüfen.** APK installieren (`adb install -r`, sonst `termux-open` auf die Datei). RootD aus der App-Liste öffnen: `> rootd_` steht über dem Hintergrundbild. Noch **nicht** als Standard-Start-App setzen.

---

### Task 2: App-Suche und Befehlszeilen-Entscheidung (reine Logik)

**Files:**
- Create: `core/AppSearch.kt`, `core/PromptAction.kt`
- Test: `core/AppSearchTest.kt`, `core/PromptActionTest.kt`
- Modify: `tools/ktest-src.txt` (beide Dateien eintragen)

**Interfaces:**
- Produces:

```kotlin
data class AppEntry(val label: String, val packageName: String, val activityName: String) {
    val key: String            // "$packageName/$activityName"
    val displayName: String    // label getrimmt; wenn leer: packageName
}
fun rankApps(query: String, apps: List<AppEntry>, hidden: Set<String> = emptySet()): List<AppEntry>

sealed interface PromptAction {
    data class Launch(val app: AppEntry) : PromptAction
    data class WebSearch(val query: String) : PromptAction
    data object None : PromptAction
}
fun resolvePrompt(query: String, ranked: List<AppEntry>): PromptAction
```

Rangfolge von `rankApps` (Vergleich ohne Groß-/Kleinschreibung, `Locale.ROOT`, auf `displayName`): Stufe 0 Name beginnt mit der Eingabe · Stufe 1 ein Wort im Namen beginnt damit (Worttrenner: Leerzeichen, `-`, `_`, `.`) · Stufe 2 Name enthält sie · Stufe 3 Buchstaben kommen in dieser Reihenfolge vor. Nicht passende Apps fallen raus. Innerhalb einer Stufe alphabetisch nach `displayName`, bei Gleichstand nach `key`. Leere oder nur aus Leerzeichen bestehende Eingabe: alle Apps alphabetisch. `hidden` enthält `key`-Werte und wird nur bei leerer Eingabe herausgefiltert (wer sucht, findet auch Verstecktes).

- [ ] **Step 1: Tests schreiben.**

```kotlin
private fun app(label: String, pkg: String = "p.${label.lowercase()}") = AppEntry(label, pkg, "$pkg.Main")
private val apps = listOf(app("Spotify"), app("YouTube"), app("Brave"), app("WhatsApp"),
    app("Claude"), app("Play Store"), app("Sanctumd"), app("Termux"))

@Test fun prefixWins() = assertEquals("Spotify", rankApps("spo", apps).first().label)
@Test fun wordPrefixBeatsSubstring() {
    val r = rankApps("st", apps + app("Instagram")).map { it.label }
    assertEquals(listOf("Play Store", "Instagram", "Sanctumd", "Spotify"), r)   // Wortanfang, enthält, dann Buchstabenfolge
}
@Test fun subsequenceMatchesLast() = assertEquals(listOf("YouTube"), rankApps("ytb", apps).map { it.label })
@Test fun noMatchIsEmpty() = assertTrue(rankApps("zzzq", apps).isEmpty())
@Test fun blankListsAllAlphabetically() =
    assertEquals(listOf("Brave", "Claude", "Play Store", "Sanctumd", "Spotify", "Termux", "WhatsApp", "YouTube"),
        rankApps("  ", apps).map { it.label })
@Test fun hiddenOnlyAffectsBlankQuery() {
    val h = setOf(app("Termux").key)
    assertFalse(rankApps("", apps, h).any { it.label == "Termux" })
    assertEquals("Termux", rankApps("ter", apps, h).first().label)
}
@Test fun sameLabelKeepsBoth() {
    val two = listOf(app("Files", "a.files"), app("Files", "b.files"))
    assertEquals(listOf("a.files", "b.files"), rankApps("fil", two).map { it.packageName })
}
@Test fun emptyLabelFallsBackToPackage() {
    val e = AppEntry("  ", "org.example.tool", "org.example.tool.Main")
    assertEquals("org.example.tool", e.displayName)
    assertEquals(listOf(e), rankApps("example", listOf(e)))
}
@Test fun emojiAndUmlautsDoNotThrow() {
    val odd = listOf(app("Über 🚀", "x.uber"), app("ÄÖÜ", "x.aou"))
    assertEquals(1, rankApps("üb", odd).size)
    rankApps("🚀", odd); rankApps("\\", odd); rankApps("a".repeat(500), odd)
}

// PromptActionTest
@Test fun enterLaunchesTopHit() = assertEquals(PromptAction.Launch(apps[0]), resolvePrompt("spo", listOf(apps[0])))
@Test fun noHitSearchesWebWithTrimmedQuery() =
    assertEquals(PromptAction.WebSearch("wetter morgen"), resolvePrompt("  wetter morgen ", emptyList()))
@Test fun blankDoesNothing() = assertEquals(PromptAction.None, resolvePrompt("   ", apps))
```

- [ ] **Step 2: Run** `nice -n 19 tools/ktest.sh` → Expected: kompiliert nicht (`unresolved reference: rankApps`).
- [ ] **Step 3: Implementieren** in `core/AppSearch.kt` und `core/PromptAction.kt` nach den Signaturen und der Rangfolge oben.
- [ ] **Step 4: Run** `nice -n 19 tools/ktest.sh` → Expected: `OK (13 tests)`.
- [ ] **Step 5: Commit** `git add -A && git commit -m "feat: app search ranking and prompt resolution"`

---

### Task 3: Einstellungen (Modell, JSON, Speicher)

**Files:**
- Create: `core/Settings.kt`, `data/SettingsStore.kt`
- Test: `core/SettingsTest.kt`
- Modify: `tools/ktest-src.txt` (`core/Settings.kt`)

**Interfaces:**
- Consumes: `AppEntry.key` (Task 2).
- Produces:

```kotlin
enum class TileId { CLOCK, DATE, WEATHER, BATTERY, RAM, STORAGE }

data class RootdSettings(
    val paletteId: String = "matrix",
    val dock: List<String> = emptyList(),          // AppEntry.key, höchstens 5
    val hidden: Set<String> = emptySet(),          // AppEntry.key
    val tiles: List<TileId> = listOf(TileId.CLOCK, TileId.WEATHER, TileId.BATTERY, TileId.RAM, TileId.STORAGE),
    val tileAlpha: Float = 0.72f,                  // 0.0..1.0
    val drawerIcons: Boolean = true,
)
const val MAX_DOCK = 5
fun encodeSettings(s: RootdSettings): String
fun decodeSettings(text: String?): RootdSettings
fun RootdSettings.withDockPruned(installed: Set<String>): RootdSettings
fun RootdSettings.toggleDock(key: String): RootdSettings   // entfernt, wenn drin; fügt an, wenn < MAX_DOCK; sonst unverändert

class SettingsStore(private val file: File, scope: CoroutineScope) {
    val settings: StateFlow<RootdSettings>
    fun update(change: (RootdSettings) -> RootdSettings)   // schreibt atomar (temp-Datei + rename) auf Dispatchers.IO
}
```

`decodeSettings` ist tolerant: `null`, leer, kein JSON → Standardwerte. Einzelne Felder mit falschem Typ oder unbekannten Werten → nur dieses Feld auf Standard. `tileAlpha` wird auf `0f..1f` begrenzt, `dock` auf `MAX_DOCK` gekürzt, doppelte Einträge und unbekannte `TileId`-Namen entfernt. Datei: `File(context.filesDir, "settings.json")`.

- [ ] **Step 1: Tests schreiben.**

```kotlin
@Test fun roundTrip() {
    val s = RootdSettings("tron", listOf("a/A", "b/B"), setOf("c/C"), listOf(TileId.RAM, TileId.CLOCK), 0.5f, false)
    assertEquals(s, decodeSettings(encodeSettings(s)))
}
@Test fun garbageGivesDefaults() {
    for (t in listOf(null, "", "   ", "{", "[1,2]", "null", "{\"dock\":")) assertEquals(RootdSettings(), decodeSettings(t))
}
@Test fun wrongTypesFallBackPerField() {
    val s = decodeSettings("""{"paletteId":"amber","dock":"oops","tileAlpha":"x","drawerIcons":7,"tiles":["RAM","NOPE"]}""")
    assertEquals("amber", s.paletteId); assertEquals(emptyList<String>(), s.dock)
    assertEquals(0.72f, s.tileAlpha); assertEquals(true, s.drawerIcons); assertEquals(listOf(TileId.RAM), s.tiles)
}
@Test fun clampsAndDedupes() {
    val s = decodeSettings("""{"tileAlpha":9,"dock":["a","a","b","c","d","e","f"]}""")
    assertEquals(1f, s.tileAlpha); assertEquals(listOf("a", "b", "c", "d", "e"), s.dock)
}
@Test fun pruneDropsUninstalledDockAndHidden() {
    val s = RootdSettings(dock = listOf("a", "gone", "b"), hidden = setOf("gone", "b")).withDockPruned(setOf("a", "b"))
    assertEquals(listOf("a", "b"), s.dock); assertEquals(setOf("b"), s.hidden)
}
@Test fun toggleDockAddsRemovesAndStopsAtFive() {
    var s = RootdSettings().toggleDock("a"); assertEquals(listOf("a"), s.dock)
    s = s.toggleDock("a"); assertEquals(emptyList<String>(), s.dock)
    s = RootdSettings(dock = listOf("1", "2", "3", "4", "5")).toggleDock("6"); assertEquals(5, s.dock.size)
}
```

- [ ] **Step 2: Run** `nice -n 19 tools/ktest.sh` → Expected: kompiliert nicht.
- [ ] **Step 3: Implementieren** `core/Settings.kt` mit `org.json.JSONObject`/`JSONArray` (jedes Feld einzeln in `runCatching`).
- [ ] **Step 4: Run** `nice -n 19 tools/ktest.sh` → Expected: `OK (19 tests)`.
- [ ] **Step 5: `data/SettingsStore.kt` implementieren.** Liest beim Erzeugen einmal synchron (Datei ist winzig, damit das erste Bild schon die richtigen Farben hat); `update` setzt den `StateFlow` sofort und schreibt danach.
- [ ] **Step 6: Commit** `git commit -am "feat: settings model with tolerant JSON and store"`

---

### Task 4: Absturz-Rückfall auf den Nothing-Launcher

**Files:**
- Create: `core/CrashGuard.kt`, `crash/CrashHandler.kt`, `crash/Fallback.kt`, `crash/RetryReceiver.kt`
- Modify: `RootdApp.kt`, `MainActivity.kt`, `AndroidManifest.xml` (Receiver, nicht exportiert), `tools/ktest-src.txt`
- Test: `core/CrashGuardTest.kt`

**Interfaces:**
- Produces:

```kotlin
const val QUICK_CRASH_WINDOW_MS = 10_000L   // Absturz innerhalb von 10 s nach Start = „schnell“
const val LOOP_THRESHOLD = 2                // so viele schnelle Abstürze in Folge = Schleife

data class CrashState(val quickCrashes: Int = 0, val bypass: Boolean = false)
enum class StartDecision { RUN, FORWARD_TO_FALLBACK }

fun afterCrash(state: CrashState, startedAtMs: Long, crashedAtMs: Long): CrashState
fun afterHealthyRun(state: CrashState): CrashState      // nach 10 s ohne Absturz: quickCrashes = 0
fun afterRetry(state: CrashState): CrashState           // Benachrichtigung angetippt: alles zurück
fun decideStart(state: CrashState, fallbackAvailable: Boolean): StartDecision
const val NOTHING_LAUNCHER = "com.nothing.launcher"
fun pickFallback(homeActivities: List<Pair<String, String>>, self: String): Pair<String, String>?  // (package, activity)

// crash/Fallback.kt
fun findFallback(context: Context): ComponentName?
fun launchFallback(context: Context): Boolean
```

Regeln: Ein langsamer Absturz (später als 10 s) setzt `quickCrashes` auf 0 und lässt `bypass` aus. `bypass` wird wahr, sobald `quickCrashes >= LOOP_THRESHOLD`. `decideStart` gibt `FORWARD_TO_FALLBACK` nur, wenn `bypass` **und** `fallbackAvailable`; ohne Rückfall läuft RootD immer normal. `pickFallback` bevorzugt `com.nothing.launcher`, sonst den ersten Eintrag, der nicht `self` ist, sonst `null`; es ist reine Logik und steht deshalb in `core/CrashGuard.kt`.

- [ ] **Step 1: Tests schreiben.**

```kotlin
@Test fun slowCrashNeverBypasses() {
    var s = CrashState()
    repeat(5) { s = afterCrash(s, startedAtMs = 0, crashedAtMs = 60_000) }
    assertEquals(CrashState(0, false), s)
}
@Test fun twoQuickCrashesBypass() {
    var s = afterCrash(CrashState(), 0, 3_000); assertEquals(CrashState(1, false), s)
    s = afterCrash(s, 0, 9_999); assertEquals(CrashState(2, true), s)
}
@Test fun exactlyAtWindowIsNotQuick() = assertEquals(CrashState(0, false), afterCrash(CrashState(1), 0, 10_000))
@Test fun healthyRunResetsCounterButNotBypass() {
    assertEquals(CrashState(0, false), afterHealthyRun(CrashState(1, false)))
    assertEquals(CrashState(0, true), afterHealthyRun(CrashState(2, true)))
}
@Test fun retryClearsEverything() = assertEquals(CrashState(), afterRetry(CrashState(2, true)))
@Test fun bypassForwardsOnlyWithFallback() {
    assertEquals(StartDecision.FORWARD_TO_FALLBACK, decideStart(CrashState(2, true), true))
    assertEquals(StartDecision.RUN, decideStart(CrashState(2, true), false))
    assertEquals(StartDecision.RUN, decideStart(CrashState(1, false), true))
}
@Test fun clockGoingBackwardsCountsAsQuickNotCrash() = assertEquals(CrashState(1, false), afterCrash(CrashState(), 5_000, 1_000))
@Test fun fallbackPrefersNothingThenOthersNeverSelf() {
    val self = "org.phioster.rootd"
    assertEquals("com.nothing.launcher" to "L", pickFallback(listOf(self to "M", "x.other" to "O", "com.nothing.launcher" to "L"), self))
    assertEquals("x.other" to "O", pickFallback(listOf(self to "M", "x.other" to "O"), self))
    assertNull(pickFallback(listOf(self to "M"), self))
    assertNull(pickFallback(emptyList(), self))
}
```

- [ ] **Step 2: Run** `nice -n 19 tools/ktest.sh` → Expected: kompiliert nicht.
- [ ] **Step 3: `core/CrashGuard.kt` implementieren.**
- [ ] **Step 4: Run** `nice -n 19 tools/ktest.sh` → Expected: `OK (27 tests)`.
- [ ] **Step 5: Android-Teil.**
  - `findFallback`: `queryIntentActivities` für `MAIN`+`HOME`, nur aktivierte Einträge, Ergebnis durch `pickFallback`.
  - `CrashHandler.install(app, startedAtMs)`: `Thread.setDefaultUncaughtExceptionHandler`. Im Handler, alles in `runCatching`: Zustand über `afterCrash` berechnen und mit `SharedPreferences("crash").edit().commit()` (synchron) sichern; Stacktrace nach `filesDir/last-crash.txt` (höchstens 64 KB); `launchFallback`; dann `Process.killProcess(myPid())` und `exitProcess(10)`. Der Handler darf selbst nie werfen.
  - `RootdApp.onCreate`: Handler installieren; nach `QUICK_CRASH_WINDOW_MS` per `Handler(mainLooper).postDelayed` `afterHealthyRun` speichern.
  - `MainActivity.onCreate`, vor `setContent`: `decideStart(...)`. Bei `FORWARD_TO_FALLBACK`: `launchFallback`, Benachrichtigung zeigen (Kanal `crash`, Titel `rootd crashed`, Aktion `[retry rootd]` → `RetryReceiver`), `finish()` ohne Oberfläche.
  - `RetryReceiver`: `afterRetry` speichern, Benachrichtigung entfernen, `MainActivity` starten.
- [ ] **Step 6: Auslöser zum Testen.** Der Rückfall muss auch in der Release-APK prüfbar sein. Deshalb: Eingabe `:crash` in der Befehlszeile (Task 7 verdrahtet sie) wirft `IllegalStateException("manual crash")`, Eingabe `:crashloop` setzt zusätzlich ein Flag, das beim nächsten `onCreate` sofort wirft, bis `afterRetry` läuft. Hier nur die Funktion `fun triggerCrash(loop: Boolean)` in `crash/CrashHandler.kt` anlegen.
- [ ] **Step 7: Commit** `git commit -am "feat: crash fallback to the Nothing launcher with loop guard"`

---

### Task 5: Farbschemas und Terminal-Bausteine

**Files:**
- Create: `ui/theme/Palette.kt`, `ui/theme/RootdTheme.kt`, `ui/term/TerminalWidgets.kt`, `res/font/dejavu_mono.ttf`, `res/font/dejavu_mono_bold.ttf`, `assets/fonts/LICENSE-DejaVu.txt`, `assets/fonts/NOTICE.md`
- Modify: `MainActivity.kt` (Platzhalter in `RootdTheme` einbetten)

**Interfaces:**
- Consumes: `RootdSettings.paletteId`, `tileAlpha` (Task 3).
- Produces:

```kotlin
data class Palette(val id: String, val label: String, val accent: Color, val background: Color, val surface: Color, val surfaceHi: Color)
val PALETTES: List<Palette>            // 9 Stück, Reihenfolge und Werte exakt wie in Sanctumd
const val DEFAULT_PALETTE_ID = "matrix"
fun paletteById(id: String?): Palette  // unbekannt → erste

object Term {                          // liest aus CompositionLocals, nur in @Composable nutzbar
    val Ink: Color; val InkDim: Color; val InkFaint: Color      // accent, accent·0.60 Alpha, accent·0.28 Alpha
    val Background: Color; val Surface: Color; val SurfaceHi: Color
    val Danger: Color                                            // 0xFFFF5555, fest
    val TileAlpha: Float
}
@Composable fun RootdTheme(palette: Palette, tileAlpha: Float, content: @Composable () -> Unit)
val Mono: FontFamily                   // DejaVu Sans Mono normal + fett

@Composable fun SectionHeader(label: String, modifier: Modifier = Modifier)
@Composable fun TerminalButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, accent: Color = Term.Ink)
@Composable fun TerminalToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier)
@Composable fun TerminalSlider(label: String, value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier)
@Composable fun TermPanel(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit)
```

- [ ] **Step 1: Paletten kopieren.** `Palette` und die Liste `PALETTES` aus `~/sanctumd/app/src/main/java/org/phioster/sanctumd/ui/theme/Theme.kt` übernehmen: `matrix`, `ae86`, `amber`, `ice`, `synthwave`, `neon`, `tron`, `toxic`, `solarpunk`, mit denselben Hex-Werten.
- [ ] **Step 2: Schrift.** `dejavu_mono.ttf`, `dejavu_mono_bold.ttf`, `LICENSE-DejaVu.txt` aus `~/glyphsmith/app/src/main/assets/fonts/` kopieren; `NOTICE.md` nennt nur DejaVu.
- [ ] **Step 3: `RootdTheme`.** Material3 `darkColorScheme` aus der Palette (wie Sanctumd), Typografie durchgehend `Mono`: `bodyMedium` 14 sp, `bodySmall` 12 sp, `labelSmall` 11 sp mit 1 sp Laufweite, `titleMedium` 18 sp fett. Alle Material-Formen auf `RectangleShape`.
- [ ] **Step 4: Bausteine.** `SectionHeader`, `TerminalButton`, `TerminalToggle`, `TerminalSlider` aus `~/glyphsmith/app/src/main/java/org/phioster/glyphsmith/ui/TerminalWidgets.kt` übernehmen und auf `Term` dieses Projekts umstellen. `TerminalButton` zeigt `[label]`. `TermPanel` neu: Rahmen 1 dp `Term.InkFaint`, Füllung `Term.Surface` mit `Term.TileAlpha`, optionaler Titel als `┌ titel` in `Term.InkDim` über dem Inhalt, Innenabstand 10 dp.
- [ ] **Step 5: Platzhalter erweitern.** `MainActivity` zeigt innerhalb von `RootdTheme` ein `TermPanel(title = "rootd")` mit einem `SectionHeader("themes")` und je einem `TerminalButton` pro Palette, der die Palette über `SettingsStore.update` wechselt.
- [ ] **Step 6: Commit, Push, Bau, Geräteprüfung.** `git commit -am "feat: palettes, mono type and terminal components"`, `git push`, `gh run watch --exit-status`. Auf dem Gerät: alle neun Schemas durchschalten; Hintergrundbild scheint durch das Panel; Wahl bleibt nach App-Neustart erhalten; nirgends runde Ecken.

---

### Task 6: App-Liste und Drawer

**Files:**
- Create: `data/AppRepository.kt`, `data/IconCache.kt`, `ui/drawer/AppDrawer.kt`, `ui/home/HomeScreen.kt`
- Modify: `RootdApp.kt` (Repositories bereitstellen), `MainActivity.kt` (zeigt `HomeScreen`)
- Test: `core/AppSearchTest.kt` erweitern

**Interfaces:**
- Consumes: `AppEntry`, `rankApps` (Task 2); `SettingsStore`, `withDockPruned`, `toggleDock` (Task 3); Bausteine (Task 5).
- Produces:

```kotlin
class AppRepository(context: Context, scope: CoroutineScope) {
    val apps: StateFlow<List<AppEntry>>                 // sofort aus filesDir/apps.json, danach frisch von LauncherApps
    fun launch(app: AppEntry): Boolean                  // false statt Ausnahme, wenn nicht startbar
    fun openInfo(app: AppEntry); fun uninstall(app: AppEntry)
    fun byKey(key: String): AppEntry?
}
fun encodeApps(apps: List<AppEntry>): String            // in core/AppSearch.kt
fun decodeApps(text: String?): List<AppEntry>           // tolerant wie decodeSettings
class IconCache(context: Context) { suspend fun icon(app: AppEntry): ImageBitmap? }   // LruCache, 48 dp, Dispatchers.IO

@Composable fun AppDrawer(apps: List<AppEntry>, hidden: Set<String>, showIcons: Boolean, dock: List<String>,
    onLaunch: (AppEntry) -> Unit, onInfo: (AppEntry) -> Unit, onUninstall: (AppEntry) -> Unit,
    onToggleDock: (AppEntry) -> Unit, onToggleHidden: (AppEntry) -> Unit, onClose: () -> Unit)
@Composable fun HomeScreen(...)   // Zustand aus RootdApp-Repositories
```

- [ ] **Step 1: Tests für den Zwischenspeicher.**

```kotlin
@Test fun appsRoundTrip() { val l = listOf(app("Spotify"), app("Über 🚀", "x.u")); assertEquals(l, decodeApps(encodeApps(l))) }
@Test fun appsGarbageIsEmpty() { for (t in listOf(null, "", "{", "{}", "[1,\"x\",{}]")) assertEquals(emptyList<AppEntry>(), decodeApps(t)) }
```

- [ ] **Step 2: Run** → kompiliert nicht. **Step 3: Implementieren** (`encodeApps`/`decodeApps`). **Step 4: Run** → `OK (29 tests)`.
- [ ] **Step 5: `AppRepository`.** Quelle `LauncherApps.getActivityList(null, Process.myUserHandle())`, RootD selbst ausgenommen. `LauncherApps.Callback` (hinzugefügt/entfernt/geändert) lädt neu. Nach jedem Laden: `apps.json` schreiben und `settings.update { it.withDockPruned(keys) }`. `launch` nutzt `LauncherApps.startMainActivity` in `runCatching`; bei `false` lädt es die Liste neu.
- [ ] **Step 6: `AppDrawer`.** Eigenes Vollbild-Panel (kein Material-BottomSheet), Hintergrund `Term.Background` mit Alpha 0.92. Oben Zeile `> ` plus Suchfeld (`BasicTextField`, Cursor als `_` in `Term.Ink`). Darunter `LazyColumn` mit `rankApps(query, apps, hidden)`; Zeile: optional Symbol 28 dp, dann `> displayName`, Schlüssel der Liste ist `AppEntry.key`. Tipp startet und schließt. Langer Druck klappt unter der Zeile `[info] [uninstall] [to dock] [hide]` auf (bzw. `[from dock]`, `[show]`); `[to dock]` ist bei vollem Dock deaktiviert. Enter im Suchfeld startet den obersten Treffer. Zurück-Taste und Herunterziehen am oberen Rand schließen. Tastatur öffnet sich nicht von selbst.
- [ ] **Step 7: `HomeScreen` (erste Fassung).** Vollbild-`Box` mit Systemleisten-Abständen. Wischgeste nach oben (mehr als 64 dp, überall auf der Fläche) öffnet den Drawer mit 180 ms Einblendung von unten; unten mittig der Hinweis `︿ apps` in `Term.InkDim`, der ihn ebenfalls öffnet. Startet eine App nicht, erscheint 2 s lang die Zeile `> app not found` in `Term.Danger` über dem Hinweis. Wisch nach unten versucht, die Benachrichtigungsleiste zu öffnen (`StatusBarManager.expandNotificationsPanel` per Reflexion in `runCatching`, Berechtigung `EXPAND_STATUS_BAR`); klappt das auf dem Gerät nicht, Geste und Berechtigung wieder entfernen. `MainActivity`: Zurück-Taste schließt nur den Drawer; `onNewIntent` (Home gedrückt, während RootD offen ist) schließt Drawer und Einstellungen.
- [ ] **Step 8: Commit, Push, Bau, Geräteprüfung.** `git commit -am "feat: app repository and terminal app drawer"`. Auf dem Gerät: Drawer per Wisch öffnen, flüssig durch alle Apps scrollen (Symbole dürfen nachladen, die Liste darf nicht ruckeln); suchen; App starten; eine Test-App installieren und deinstallieren, während RootD läuft → Liste folgt ohne Neustart; `[hide]` und Wiederfinden über die Suche.

---

### Task 7: Dock und Befehlszeile

**Files:**
- Create: `ui/home/Dock.kt`, `ui/home/PromptLine.kt`
- Modify: `ui/home/HomeScreen.kt`

**Interfaces:**
- Consumes: `resolvePrompt`, `PromptAction` (Task 2); `triggerCrash` (Task 4); `AppRepository`, `IconCache` (Task 6).
- Produces:

```kotlin
@Composable fun Dock(apps: List<AppEntry>, icons: IconCache, onLaunch: (AppEntry) -> Unit, onLongPress: (AppEntry) -> Unit, modifier: Modifier = Modifier)
@Composable fun PromptLine(apps: List<AppEntry>, onAction: (PromptAction) -> Unit, onCommand: (String) -> Boolean, modifier: Modifier = Modifier)
fun parseCommand(query: String): String?   // in core/PromptAction.kt: ":crash" → "crash"; ohne führenden Doppelpunkt → null
```

- [ ] **Step 1: Test.**

```kotlin
@Test fun colonCommands() {
    assertEquals("crash", parseCommand(" :crash ")); assertEquals("crashloop", parseCommand(":CrashLoop"))
    assertNull(parseCommand("crash")); assertNull(parseCommand(":")); assertNull(parseCommand(""))
}
```

- [ ] **Step 2: Run** → kompiliert nicht. **Step 3: Implementieren.** **Step 4: Run** → `OK (30 tests)`.
- [ ] **Step 5: `Dock`.** Eine Zeile mit den Dock-Apps aus den Einstellungen (über `byKey`, fehlende übersprungen), gleichmäßig verteilt. Jede App ein quadratisches Feld 56 dp: Rahmen 1 dp `Term.InkFaint`, Füllung `Term.Surface` mit `Term.TileAlpha`, Symbol 32 dp. Tipp startet, langer Druck entfernt aus dem Dock nach Bestätigung `[from dock]`. Leeres Dock zeigt `> dock empty: long-press an app in the drawer`.
- [ ] **Step 6: `PromptLine`.** `TermPanel` ohne Titel, eine Zeile `> ` + `BasicTextField` mit Platzhalter `_`. Während getippt wird, stehen direkt darüber die obersten vier Treffer von `rankApps` als antippbare Zeilen; der erste ist mit `▸` markiert. Enter: erst `parseCommand` → `onCommand` (verdrahtet: `crash`, `crashloop` → `triggerCrash`; `settings` → Einstellungen, ab Task 9); sonst `resolvePrompt`. `Launch` startet, `WebSearch` sendet `Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)`, und wenn das niemand annimmt, `ACTION_VIEW` auf `https://www.google.com/search?q=<urlencoded>`. Die Befehle stehen in **einer** Tabelle (Name → Aktion) in `PromptLine.kt`, damit später weitere Befehle und Spielereien an einer Stelle dazukommen; in diesem Plan gibt es nur die drei genannten. Nach jeder Aktion Feld leeren und Tastatur schließen. Die Tastatur darf die Zeile nicht verdecken (`imePadding`).
- [ ] **Step 7: In `HomeScreen` einsetzen.** Von unten nach oben: Hinweis `︿ apps`, `PromptLine`, `Dock`; darüber bleibt die Fläche frei (Platz für Widgets und Claude-Bereich aus Plan 2 und 3).
- [ ] **Step 8: Commit, Push, Bau, Geräteprüfung.** `git commit -am "feat: dock and prompt line"`. Auf dem Gerät: vier Apps über den Drawer ans Dock legen; `spo` + Enter öffnet Spotify; `wetter morgen` + Enter öffnet die Websuche. Dann den Rückfall prüfen: `:crash` → Nothing-Launcher erscheint; RootD erneut öffnen → startet normal. `:crashloop` → nach dem zweiten Absturz öffnet jeder Start sofort den Nothing-Launcher, eine Benachrichtigung `rootd crashed` ist da; `[retry rootd]` bringt RootD zurück.

---

### Task 8: Statuskacheln

**Files:**
- Create: `core/Format.kt`, `core/Weather.kt`, `data/StatusSource.kt`, `data/WeatherRepository.kt`, `ui/home/StatusRow.kt`
- Modify: `ui/home/HomeScreen.kt`, `tools/ktest-src.txt`
- Test: `core/FormatTest.kt`, `core/WeatherTest.kt`

**Interfaces:**
- Consumes: `TileId`, `RootdSettings.tiles` (Task 3); `TermPanel` (Task 5).
- Produces:

```kotlin
fun ramTile(availBytes: Long, totalBytes: Long): String     // "RAM 4.1G"  = frei, GiB, eine Nachkommastelle
fun storageTile(usedBytes: Long, totalBytes: Long): String  // "SD 61%"    = belegt, gerundet
fun batteryTile(percent: Int, charging: Boolean): String    // "BAT 76%" / "BAT 76%+"
fun clockTile(hour: Int, minute: Int): String               // "10:34"
fun dateTile(dayOfWeek: Int, day: Int, month: Int): String  // "mon 14.12."  (1 = Montag)

data class WeatherNow(val tempC: Int, val code: Int)
fun parseWeather(json: String?): WeatherNow?                // Open-Meteo: current.temperature_2m, current.weather_code
fun weatherGlyph(code: Int): String                         // WMO-Code → Kurzwort
fun weatherTile(w: WeatherNow?): String                     // "7° rain" / "--°"
const val WEATHER_MIN_INTERVAL_MS = 30 * 60 * 1000L
fun shouldRefreshWeather(lastAttemptMs: Long, nowMs: Long): Boolean   // true, wenn nie versucht (0), Abstand >= Intervall oder Uhr zurückgestellt

data class StatusSnapshot(val clock: String, val date: String, val battery: String, val ram: String, val storage: String, val weather: String)
class StatusSource(context: Context, weather: WeatherRepository) { fun snapshots(): Flow<StatusSnapshot> }
class WeatherRepository(context: Context, scope: CoroutineScope) { val now: StateFlow<WeatherNow?>; fun refreshIfStale() }
@Composable fun StatusRow(snapshot: StatusSnapshot, tiles: List<TileId>, modifier: Modifier = Modifier)
```

Zahlen immer mit `Locale.ROOT` formatieren (Punkt als Dezimaltrenner).

`weatherGlyph`: 0 `clear` · 1–3 `cloudy` · 45, 48 `fog` · 51–67 und 80–82 `rain` · 71–77 und 85–86 `snow` · 95–99 `storm` · sonst `?`.

- [ ] **Step 1: Tests schreiben.**

```kotlin
private const val GIB = 1024L * 1024 * 1024
@Test fun ram() { assertEquals("RAM 4.1G", ramTile((4.1 * GIB).toLong(), 12 * GIB)); assertEquals("RAM 0.0G", ramTile(0, 0)) }
@Test fun storage() { assertEquals("SD 61%", storageTile(61, 100)); assertEquals("SD --%", storageTile(5, 0)); assertEquals("SD 100%", storageTile(200, 100)) }
@Test fun battery() { assertEquals("BAT 76%", batteryTile(76, false)); assertEquals("BAT 76%+", batteryTile(76, true)); assertEquals("BAT --%", batteryTile(-1, false)) }
@Test fun clockAndDate() { assertEquals("09:05", clockTile(9, 5)); assertEquals("mon 14.12.", dateTile(1, 14, 12)); assertEquals("sun 03.01.", dateTile(7, 3, 1)) }

@Test fun parsesOpenMeteo() =
    assertEquals(WeatherNow(7, 61), parseWeather("""{"current":{"temperature_2m":6.6,"weather_code":61}}"""))
@Test fun badWeatherIsNull() { for (t in listOf(null, "", "{", "{}", """{"current":{}}""", """{"current":{"temperature_2m":"x"}}""")) assertNull(parseWeather(t)) }
@Test fun glyphs() { assertEquals("clear", weatherGlyph(0)); assertEquals("rain", weatherGlyph(61)); assertEquals("rain", weatherGlyph(81));
    assertEquals("snow", weatherGlyph(73)); assertEquals("storm", weatherGlyph(96)); assertEquals("?", weatherGlyph(1234)) }
@Test fun refreshThrottle() { assertTrue(shouldRefreshWeather(0, 5)); assertFalse(shouldRefreshWeather(1_000, 1_000 + WEATHER_MIN_INTERVAL_MS - 1))
    assertTrue(shouldRefreshWeather(1_000, 1_000 + WEATHER_MIN_INTERVAL_MS)); assertTrue(shouldRefreshWeather(9_000, 1_000)) }
@Test fun tileText() { assertEquals("7° rain", weatherTile(WeatherNow(7, 61))); assertEquals("-3° snow", weatherTile(WeatherNow(-3, 71))); assertEquals("--°", weatherTile(null)) }
```

- [ ] **Step 2: Run** → kompiliert nicht. **Step 3: Implementieren** (`core/Format.kt`, `core/Weather.kt`). **Step 4: Run** → `OK (39 tests)`.
- [ ] **Step 5: `WeatherRepository`.** Standort: `LocationManager.getLastKnownLocation` der Anbieter `network`, dann `passive` (kein Play-Services). Abruf mit OkHttp, Zeitgrenze 8 s: `https://api.open-meteo.com/v1/forecast?latitude=<lat>&longitude=<lon>&current=temperature_2m,weather_code`, Koordinaten auf zwei Nachkommastellen gerundet. Letztes Ergebnis samt Zeitstempel in `SharedPreferences("weather")`; `now` startet mit dem gespeicherten Wert. `refreshIfStale` fragt `shouldRefreshWeather` mit dem Zeitpunkt des letzten **Versuchs** (auch eines fehlgeschlagenen) und tut sonst nichts. Fehlende Berechtigung, kein Standort, Netzfehler: `now` bleibt, wie es ist (anfangs `null` → `--°`), keine Ausnahme nach außen. Die Standort-Berechtigung wird einmal angefragt, wenn die Wetterkachel sichtbar ist und der Nutzer sie antippt, nicht beim Start.
- [ ] **Step 6: `StatusSource`.** `snapshots()` liefert sofort einen Wert und danach zu jeder vollen Minute einen neuen; gesammelt wird nur mit `repeatOnLifecycle(RESUMED)`. Akku über den Sticky-Intent `ACTION_BATTERY_CHANGED`, RAM über `ActivityManager.MemoryInfo` (`availMem`, `totalMem`), Speicher über `StatFs(Environment.getDataDirectory())`. Jede Runde ruft `weather.refreshIfStale()`.
- [ ] **Step 7: `StatusRow`.** Kacheln in der Reihenfolge aus `settings.tiles`, als umbrechende Zeile (`FlowRow`) am oberen Rand unter der Statusleiste. Jede Kachel: Rahmen 1 dp, Füllung mit `Term.TileAlpha`, Innenabstand 8×6 dp, Text `bodyMedium` in `Term.Ink`; `CLOCK` in `titleMedium`. Tipp auf Uhr/Datum öffnet die Uhr-App (`AlarmClock.ACTION_SHOW_ALARMS`), auf Akku `Intent.ACTION_POWER_USAGE_SUMMARY`, auf Speicher `Settings.ACTION_INTERNAL_STORAGE_SETTINGS`; jeder Start in `runCatching`.
- [ ] **Step 8: Commit, Push, Bau, Geräteprüfung.** `git commit -am "feat: status tiles for clock, weather, battery, ram and storage"`. Auf dem Gerät: Werte gegen die Systemeinstellungen prüfen; Uhr springt zur vollen Minute; Flugmodus an und Wetterkachel antippen → `--°` oder der alte Wert, nichts hängt; Standort verweigern → `--°`.

---

### Task 9: Einstellungen und Standard-Start-App

**Files:**
- Create: `ui/settings/SettingsScreen.kt`
- Modify: `ui/home/HomeScreen.kt`, `MainActivity.kt`

**Interfaces:**
- Consumes: alles aus Task 3, 5, 6; `findFallback` (Task 4).
- Produces: `@Composable fun SettingsScreen(settings: RootdSettings, apps: List<AppEntry>, onChange: ((RootdSettings) -> RootdSettings) -> Unit, onClose: () -> Unit)`

- [ ] **Step 1: Bildschirm bauen.** Vollbild, scrollbar, `Term.Background` deckend. Abschnitte mit `SectionHeader`:
  - `theme`: ein `TerminalButton` pro Palette, die aktive hervorgehoben.
  - `tiles`: ein `TerminalToggle` pro `TileId` (klein geschrieben: `clock`, `date`, `weather`, `battery`, `ram`, `storage`); `[↑]`/`[↓]` ändern die Reihenfolge. `TerminalSlider("opacity", tileAlpha)`.
  - `dock`: aktuelle Dock-Apps mit `[↑] [↓] [x]`.
  - `drawer`: `TerminalToggle("icons", drawerIcons)`; Liste der versteckten Apps mit `[show]`.
  - `system`: `[set as home app]` → `RoleManager.createRequestRoleIntent(ROLE_HOME)`; Zeile `fallback: <package>` aus `findFallback` oder `fallback: none found` in `Term.Danger`; `[last crash]` zeigt den Inhalt von `filesDir/last-crash.txt` oder `no crash recorded`; Zeile `rootd <versionName>`.
- [ ] **Step 2: Erreichbarkeit.** Langer Druck auf eine freie Stelle der Startseite und die Eingabe `:settings` öffnen die Einstellungen; Zurück-Taste und Home schließen sie.
- [ ] **Step 3: Erster Start.** Ist RootD nicht Standard-Start-App (`RoleManager.isRoleHeld(ROLE_HOME)` falsch), zeigt die Startseite über dem Dock die Zeile `> rootd is not the home app  [set]`.
- [ ] **Step 4: Commit, Push, Bau, Geräteprüfung.** `git commit -am "feat: settings screen and home role"`. Auf dem Gerät: jede Einstellung ändern, RootD über die Einstellungen der App zwangsbeenden, neu öffnen → alles erhalten. RootD als Start-App setzen; Home-Taste/Geste führt aus jeder App zurück zu RootD; die Übersicht der letzten Apps funktioniert.

---

### Task 10: Abnahme und Version 0.1.0

**Files:**
- Create: `README.md`
- Modify: keine Quelltexte, außer es fällt etwas auf

- [ ] **Step 1: README.** Kurz, im Ton von `~/sakura-widgets/README.md`: was RootD ist, was Version 0.1.0 kann, was folgt (Plan 2 Widgets, Plan 3 Claude-Bereich), Abschnitt „Bauen“ (`tools/ktest.sh`, Actions), Abschnitt „Wenn es abstürzt“ (Rückfall, `[retry rootd]`, Standard-Start-App in den Systemeinstellungen zurückstellen), Hinweis „kein Code aus anderen Launchern“.
- [ ] **Step 2: Abnahme auf dem Gerät, als Start-App, mindestens einen halben Tag im Alltag.** Jede Zeile abhaken:
  - Home aus zehn verschiedenen Apps: RootD ist sofort da, kein weißes oder schwarzes Aufblitzen.
  - Handy neu starten: RootD erscheint nach dem Entsperren ohne Fehler.
  - Drawer zwanzigmal öffnen und schließen: kein Ruckeln, kein Hängenbleiben.
  - Alle fünf Punkte aus „Review Focus“ von Hand nachstellen.
  - `:crashloop`, danach `[retry rootd]`: RootD läuft wieder normal.
  - Akku-Temperatur nach einer Stunde Nutzung per `termux-battery-status` unauffällig; RootD taucht in der Akkuübersicht nicht als auffälliger Verbraucher auf.
- [ ] **Step 3: Gefundenes beheben**, jeweils mit Test, wenn es Logik unter `core/` betrifft.
- [ ] **Step 4: Veröffentlichen.**

```bash
git add -A && git commit -m "docs: readme for 0.1.0"
git tag v0.1.0 && git push origin main v0.1.0
gh run watch -R Phioster/rootd --exit-status
gh release view v0.1.0 -R Phioster/rootd --json assets -q '.assets[].name'
```

Expected: `rootd-v0.1.0.apk`

---

## Danach

- **Plan 2 – Widgets:** Seiten zum Wischen, Widget-Host, Raster mit vier Spalten im sichtbaren Nothing-Maß (vorher am Gerät ausmessen), Bearbeiten-Modus.
- **Plan 3 – Claude-Bereich:** Termux-Freischaltung, Skripte unter `termux/`, Liste aus Sitzungen und Projektordnern, `[läuft]`-Erkennung, neues Projekt.
- Nach Plan 1 kann der Ordner `~/nothing-widget-builder` in `~/rootd` umbenannt werden (dabei den Eintrag in `~/.claude-sessions` anpassen). Das macht Philip oder eine neue Sitzung, nicht die laufende.
