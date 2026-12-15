# RootD – Entwurf

Stand: 14. Dezember 2026 · Name: **RootD** [P], Paket `org.phioster.rootd`

Markierung: **[P]** = von Philip so gesagt oder entschieden · **[V]** = mein Vorschlag, noch
nicht ausdrücklich bestätigt.

## 1. Worum es geht und warum

Ein eigener Android-Startbildschirm (Launcher) für Philips Nothing Phone (3) (Modell A024,
Android 17, SDK 37). Er ersetzt den Nothing-Launcher im Alltag. [P]

Warum: Sanctumd, Glyphsmith, Zeichenlicht und die anderen Apps teilen einen Terminal-Look
(Monospace, eckige `[buttons]`, dünne Rahmen, Farbschemas). Der Startbildschirm ist die
einzige Oberfläche, die noch nicht dazu passt. Dazu kommt Philips Alltag: sehr viel Claude
Code, das er in Termux startet und dann in der Claude-App weiterführt. Das soll direkt vom
Startbildschirm gehen. [P]

RootD ist mehr als ein Launcher mit schöner Oberfläche: Es soll mit der Zeit Dinge können,
die ein normaler Startbildschirm nicht kann (Sprünge direkt in App-Bereiche, später
vielleicht Jarvis als Assistent). Version 1 ist der stabile Kern, danach wird
weiterentwickelt. [P]

Es ist ein Werkzeug für ein Gerät und eine Person. Keine Veröffentlichung geplant. [V]

## 2. Ziele

1. **Startseite mit Statuskacheln** [P]: Uhr, Datum, Wetter, Akku, Arbeitsspeicher,
   Speicherplatz als eigene Kacheln des Launchers. Sanctumd-Zahlen kommen über die schon
   vorhandenen Sanctumd-Widgets, die auf derselben Seite liegen können [V].
2. **Fremde Android-Widgets** [P] auf der Startseite und auf weiteren Seiten (seitlich
   wischen). Hinzufügen, verschieben, Größe ändern, entfernen.
3. **App-Drawer von unten** [P], komplett im Terminal-Stil: alle Apps als Liste, sofort
   filterbar.
4. **Claude-Bereich** [P bestätigt]: Liste der Claude-Sitzungen/Projekte. Ein Tipp startet
   `claude` in Termux im passenden Ordner und springt danach in die Claude-App
   (`com.anthropic.claude`). Dazu ein Feld „neues Projekt“.
5. **Befehlszeile** [V, Skizze von Philip abgenickt]: Eingabe unten. Tippen filtert Apps
   (`spo` → Spotify), Enter ohne Treffer öffnet eine Websuche.
6. **Dock** [P, aus dem jetzigen Aufbau]: vier bis fünf feste Apps unten (heute Spotify,
   Brave, WhatsApp, eine weitere).
7. **Farbschemas wie in Sanctumd** [P]: gleiche Voreinstellungen, umschaltbar.
8. **Hintergrundbild bleibt sichtbar** [V]: Das System-Hintergrundbild (Philips ASCII-Bild)
   scheint durch, Kacheln liegen halbtransparent darüber.

## 3. Nicht-Ziele (erste Version)

- Kein KI-Widget-Baukasten (die ursprüngliche Idee, verworfen zugunsten des Launchers). [P]
- Keine Ordner, keine Icon-Packs, keine Benachrichtigungspunkte, kein Arbeitsprofil,
  keine Sicherung/Wiederherstellung des Layouts, kein Tablet-/Querformat-Layout. [V]
- Später, nicht jetzt [P]: Sprünge in einzelne App-Bereiche (Deeplinks), Jarvis als
  Assistent. Der Aufbau soll das nicht verbauen, aber nichts dafür vorbereiten.
- Keine Play-Store- oder F-Droid-Veröffentlichung. [V]
- Kein eigener Abruf von Sanctumd-Daten; das machen die Sanctumd-Widgets. [V]

## 4. Anti-Ziele – daran würde es scheitern

- **Abstürze oder Hänger.** Ein Launcher, der abstürzt, lässt das Handy unbenutzbar wirken.
  Stabilität geht vor Funktionsumfang.
- **Träges Öffnen.** Druck auf Home und Hochwischen des Drawers müssen sich sofort anfühlen.
- **Material-Design-Optik**, die durchscheint: runde Kacheln, Standard-Dialoge, bunte
  Schaltflächen. Der Terminal-Look ist der Sinn des Projekts.

## 5. Randbedingungen

- **Gebaut wird nicht auf dem Handy.** APK über GitHub Actions wie bei `~/sakura-widgets`
  (`build.yml`, signiertes Release aus Repo-Secrets). Auf dem Handy nur leichte Tests.
  Philips Regel: schwere lokale Jobs vorher ansagen, einzeln, mit `nice -n 19`.
- **Termux-Schnittstelle:** Der Launcher kann Termux-Dateien nicht lesen. Alles läuft über
  den Termux-`RUN_COMMAND`-Intent. Dafür nötig: `allow-external-apps = true` in
  `~/.termux/termux.properties` (heute auskommentiert, Zeile 21) und die Berechtigung
  `com.termux.permission.RUN_COMMAND` für den Launcher. Einmalige Einrichtung.
- **Termux ist F-Droid-signiert** (0.119.0-beta.3); Termux:API und Termux:Widget sind da.
- **Nothing-Launcher bleibt installiert** als Rückfallebene. Wechsel über die
  System-Einstellung „Standard-Start-App“.
- **Systemgesten:** Die Übersicht der letzten Apps bleibt beim System. Bei fremden Launchern
  kann die Rückkehr-Animation einfacher ausfallen als beim Nothing-Launcher. Hinnehmen.
- **Nothing-Launcher-Maße** für Widgets sind in `~/sakura-widgets/README.md` notiert
  (1×1 zeigt ~170 px sichtbar bei 220 px gemeldet). Widgets, die darauf abgestimmt sind,
  sollen im neuen Launcher gleich groß erscheinen.

## 6. Wege, die zur Wahl standen

| Weg | Was es heißt | Abwägung |
| --- | --- | --- |
| **A) Eigener Launcher in Kotlin + Compose** | Gleicher Aufbau wie Sanctumd, eigene Grundfunktionen | Volle Kontrolle über die Optik, überschaubarer Code; App-Liste, Widget-Einbindung und Gesten müssen selbst gebaut und stabil gemacht werden |
| B) Bestehenden Launcher umbauen (Lawnchair, KISS) | Fremde Codebasis umfärben | Widgets/Drawer sofort ausgereift; riesiger fremder Code, Kampf gegen dessen Optik, Lizenzpflichten |
| C) Webseite in App-Hülle | wie `~/terminal-homepage` | Verworfen: keine fremden Widgets, träge |

**Gewählt: A.** Philip: „A ist ja eigentlich die einzig richtige Lösung.“ [P]

Zusatz von Philip [P]: Offene Launcher dürfen als **Ideenquelle** dienen – nachschauen, wie
sie Widgets einbinden, die App-Liste laden, Gesten lösen. Geeignete Vorbilder: Lawnchair,
KISS, Olauncher, Kvaesitso. **Ideen und Vorgehen übernehmen, keinen Code kopieren** [V];
so bleibt das Projekt frei von deren Lizenzen, wie es Glyphsmith gegenüber Dither Boy hält.

## 7. Der Aufbau

### 7.1 Seiten

Waagerechtes Wischen zwischen Seiten. [V]

**Seite 1 (Start)**, von oben nach unten:

```
┌────────────┐┌──────┐┌──────┐
│ 10:34  7°☁ ││RAM 4G││SD 61%│    eigene Statuskacheln
└────────────┘└──────┘└──────┘
 ┌ widget-fläche ────────────┐
 │ (z. B. Sanctumd-Kacheln)  │    fremde Widgets, frei belegbar
 └───────────────────────────┘
 ── CLAUDE ──────────────────
 > glyphsmith       [resume]
 > sakura-widgets   [resume]     die letzten paar Sitzungen
 > [+ neues projekt]  [alle]

 [spotify] [youtube] [brave] [wa]  dock
 > _                               befehlszeile
        ︿ apps
```

**Seite 2 und weitere:** reine Widget-Flächen (dort liegen heute Philips Sanctumd-Widgets
„services“ und „upcoming“). Dock und Befehlszeile bleiben auf allen Seiten sichtbar. [V]

Nachtrag 0.1.1 (Besitzer, 2026-12-14): Das Dock wird direkt auf der Startseite umsortiert: langer Druck
hebt ein Feld an, seitliches Ziehen schiebt es, die anderen rücken nach, Loslassen speichert die Reihenfolge.
Langer Druck ohne Ziehen zeigt wie bisher `[from dock]`; ein Tipp irgendwo sonst schließt dieses Feld.

### 7.2 Statuskacheln

Eigene Kacheln, vom Launcher gezeichnet: Uhr, Datum, Wetter (Open-Meteo wie in
Sakura-Widgets), Akku, Arbeitsspeicher (frei/gesamt), Speicherplatz (belegt in %). [P für
RAM und Speicher, Rest V] Aktualisierung nur solange der Launcher sichtbar ist; Wetter
höchstens alle 30 Minuten. Welche Kacheln sichtbar sind und in welcher Reihenfolge, ist
einstellbar. [V]

**Einheiten (0.4.1, entschieden 2026-12-15, Entwürfe `rootd-kacheln-entwurf.png` Variante A und
`rootd-prozent-entwurf.png` Variante 4) [P]:** Die Zahl bleibt wie bisher (Größe, Farbe, DejaVu Mono). Die Einheit
folgt nach einer kleinen Lücke, mit 60 % der Größe (10,8 sp neben 18 sp), blass (`InkDim`), auf derselben
Grundlinie. Das `%` kommt aus der Android-Schrift (Sans-Serif), alles andere (`gb`, das `+` beim Laden) aus der
Mono-Schrift. Akku `37 %` (`37 % +` beim Laden, unbekannt `-- %`); RAM bleibt der freie Arbeitsspeicher (`4.1 gb`);
Speicher zeigt jetzt den freien Platz in GB wie die Systemeinstellungen (Bytes / 1 000 000 000; ab 10 ganze Zahl,
darunter eine Stelle, beides abgerundet; unter 0,1 `0`; unbekannt `-- gb`), Beschriftung weiter `storage`.

### 7.3 Fremde Widgets

Standardweg über Androids Widget-Host. Bearbeiten-Modus per langem Druck auf eine freie
Stelle: `[+ widget]` öffnet eine Auswahlliste im Terminal-Stil, vorhandene Widgets lassen
sich verschieben, in der Größe ändern und entfernen. Raster 4 Spalten. [V] Widgets mit
Einrichtungsbildschirm (z. B. Sanctumds Verknüpfungs-Widget) müssen funktionieren.

**Rastermaß [V]:** Vier Spalten, Zellen so bemessen, dass ein Widget dieselbe *sichtbare*
Größe hat wie im Nothing-Launcher (nicht die gemeldete). Die genauen Maße werden vor dem
Bau am Gerät ausgemessen (Bildschirmfoto der jetzigen Startseite mit einem bekannten
Widget). Das Maß steht fest, bevor Philip den Launcher täglich nutzt, weil das gespeicherte
Layout daran hängt.

**Platz auf Seite 1 [V]:** Die Seite scrollt nicht. Rangfolge, wenn es eng wird: Statuszeile,
Dock und Befehlszeile sind fest; der Claude-Bereich zeigt drei Zeilen; die Widget-Fläche
bekommt den Rest, mindestens eine Reihe (reicht für die vier kleinen Sanctumd-Kacheln).
Große Widgets wie „services“ und „upcoming“ gehören auf Seite 2.

Ein Widget, das beim Laden einen Fehler wirft, zeigt eine Platzhalter-Kachel
`[widget error]` und reißt den Launcher nicht mit.

### 7.4 App-Drawer

Hochwischen irgendwo auf dem Startbildschirm. Alphabetische Liste `> appname`, oben ein
Suchfeld, das sofort filtert. Kleine App-Symbole neben dem Namen, abschaltbar. [V]
Langer Druck auf eine App: `[info] [deinstallieren] [ans dock] [verstecken]`.
Neu installierte und entfernte Apps erscheinen bzw. verschwinden ohne Neustart.

Geändert am 2026-12-14 (Entscheidung des Besitzers): Der Drawer ist jetzt ein Raster mit vier
Spalten (gefüllte quadratische Felder wie im Dock, Name darunter), das Suchfeld steht unten wie
die Befehlszeile. Die Aktionen nach langem Druck erscheinen als Feld über dem Suchfeld. App-Symbole
mit einfarbiger Ebene werden in der Akzentfarbe gezeichnet, die übrigen bleiben bunt (abschaltbar).
Nachtrag (Besitzer, 2026-12-14): Auch Apps ohne einfarbige Ebene werden getönt (aus dem bunten Symbol abgeleitete Maske), und ganz oben schließt Ziehen nach unten den Drawer.
Nachtrag 0.1.1 (Besitzer, 2026-12-14): Der Drawer folgt beim Hochwischen dem Finger vom ersten Pixel an
und läuft nach dem Loslassen von dort aus fertig auf oder zurück (höchstens 120 ms); Öffnen, Schließen und
Ziehen bewegen dieselbe Position. Die Symbole werden nach dem Start im Hintergrund vorgeladen.

### 7.5 Befehlszeile

Ein Eingabefeld über dem unteren Rand. Tippen zeigt passende Apps direkt darüber, Enter
startet den obersten Treffer. Kein Treffer: Enter öffnet die Websuche im Standardbrowser.
Keine eigene Befehlssprache in Version 1. [V]

### 7.6 Claude-Bereich

Philips heutiger Ablauf steht in Skripten, die weiter die Quelle der Wahrheit bleiben:

- `~/.claude-sessions` – Zeilen `Name|Sitzungs-ID|Ordner`
- `~/.shortcuts/claude` – Sitzungswähler (fortsetzen per `--resume <id>`, sonst
  `--session-id <id>`)
- `~/.local/bin/claude-titel` – liest den in der App vergebenen Titel einer Sitzung
- `~/.local/bin/claude-projekt <ordner>` – `claude --continue` im Projektordner
- `~/.shortcuts/Neue Idee` – legt Ordner + Sitzung an und startet Claude mit der Idee
- `~/.shortcuts/tasks/Auftrag` – Vorbild für den Start ohne Termux-Fenster
  (`claude --bg --remote-control …`)

`~/.local/bin` steht nicht im PATH; immer volle Pfade.

So arbeitet der Launcher damit [V]:

0. **Inhalt der Liste [P bestätigt]:** benannte Sitzungen aus `~/.claude-sessions` *und*
   Projektordner in einer Liste, zuletzt benutzt zuerst. Angeheftete Projektordner
   (anfangs Sanctumd, Glyphsmith, Flaresmith) stehen immer oben. Sitzungen werden per ID
   fortgesetzt, Projektordner per `claude-projekt <ordner>`.
1. **Liste holen:** Ein neues kleines Skript gibt die Sitzungen als JSON aus (Titel über
   `claude-titel`, ID, Ordner, zuletzt benutzt). Der Launcher ruft es per `RUN_COMMAND` im
   Hintergrund auf und liest die Ausgabe. Ergebnis wird zwischengespeichert, damit die
   Liste beim Öffnen sofort da ist; aktualisiert wird beim Zurückkehren auf den
   Startbildschirm.
2. **Fortsetzen:** Tipp auf eine Zeile ruft ein Skript mit der Sitzungs-ID auf, das
   dieselbe Logik wie `~/.shortcuts/claude` benutzt, und öffnet danach die Claude-App.
3. **Neues Projekt:** Der Launcher fragt Name und Beschreibung in einem eigenen
   Terminal-Dialog ab und übergibt beides an eine Variante von „Neue Idee“, die Argumente
   statt `termux-dialog` nimmt.
4. Startseite zeigt die letzten drei bis fünf Sitzungen; `[alle]` öffnet die ganze Liste
   mit Suchfeld.

Die neuen Skripte liegen im Repo unter `termux/` mit einem Einrichtungsskript, das sie nach
`~/.local/bin` kopiert. Bestehende Skripte werden nicht verändert.

**Ziel nach dem Tipp [V]:** Es reicht, die Claude-App in den Vordergrund zu holen; Philip
wählt die Sitzung dort selbst. Kein Sprung in eine bestimmte Sitzung, kein Warten.

**Läuft die Sitzung schon [V]:** Das Listen-Skript erkennt laufende Sitzungen. Die Zeile
zeigt dann `[läuft]` statt `[resume]`, und ein Tipp öffnet nur die Claude-App. Es wird nie
ein zweiter Prozess auf dieselbe Sitzung gestartet.

Ist Termux nicht eingerichtet (Berechtigung fehlt, `allow-external-apps` aus), zeigt der
Bereich eine Zeile mit dem Hinweis, was fehlt, und der Rest des Launchers läuft normal.

### 7.7 Aussehen

- **Farben:** das Palettenmodell aus
  `~/sanctumd/app/src/main/java/org/phioster/sanctumd/ui/theme/Theme.kt` (eine Akzentfarbe,
  drei Flächentöne) samt den Voreinstellungen (Matrix, AE86, Amber CRT, Ice, Synthwave,
  Japan Neon, Tron, Toxic, Solarpunk). Kein Theme-Editor in Version 1. [V]
- **Bausteine:** eckige Rahmen 1 dp, `[label]`-Schaltflächen, `── TITEL ──`-Abschnittslinien
  wie in `~/glyphsmith/app/src/main/java/org/phioster/glyphsmith/ui/TerminalWidgets.kt`.
- **Schrift:** DejaVu Sans Mono wie in Glyphsmith (Lizenzhinweis mit übernehmen).
- **Code wird kopiert und angepasst**, keine gemeinsame Bibliothek zwischen den Apps. [V]
- Kacheln und Listen halbtransparent über dem Hintergrundbild; Deckkraft einstellbar. [V]
- Fremde Widgets behalten ihr eigenes Aussehen; der Launcher färbt sie nicht um.

### 7.8 Stabilität

- Alles Langsame (App-Liste laden, Symbole, Termux-Aufrufe, Wetter) läuft abseits der
  Oberfläche; die Startseite zeigt sofort den zuletzt gespeicherten Stand.
- **Bei einem Absturz öffnet sich der Nothing-Launcher** (`com.nothing.launcher`). [P]
  RootD fängt den Fehler ab, merkt sich Zeitpunkt und Fehlertext und startet den
  Nothing-Launcher. Der nächste Druck auf Home startet RootD frisch. Stürzt RootD kurz
  nach dem Start erneut ab (Absturzschleife), leitet es bei den folgenden Starts sofort an
  den Nothing-Launcher weiter und zeigt eine Benachrichtigung mit `[rootd erneut
  versuchen]`, bis Philip das antippt. Der Fehlertext ist in den Einstellungen nachlesbar.
  [Ablauf der Schleifenerkennung: V]
- Kein Bereich darf einen anderen mitreißen (Widget-Fehler, Termux-Fehler, kein Netz).

### 7.9 Einstellungen

Ein Bildschirm im Terminal-Stil, erreichbar über langen Druck auf eine freie Stelle:
Farbschema, sichtbare Statuskacheln, Dock-Apps, versteckte Apps, Deckkraft, Symbole im
Drawer an/aus, Termux-Einrichtung prüfen. [V]

### 7.10 Startseite (überarbeitet 2026-12-14)

Philip hat das Aussehen der ersten Startseite verworfen und Entwurf A („Raster“) gewählt:
- Wenige gefüllte dunkle Flächen rahmen das Hintergrundbild oben und unten, die Mitte bleibt frei; keine losen Textzeilen auf dem Bild.
- Ränder 16 dp, Abstände 8 dp, eckig, Flächen in der Flächenfarbe mit der eingestellten Deckkraft (Standard 0.86), ohne Rahmen.
- Statuskacheln: Raster mit drei gleichen Spalten, alle 62 dp hoch; oben klein die Beschriftung (`time`, `date` …), darunter der Wert ohne Vorsilbe in 18 sp, auch die Uhr nicht größer oder fett. Datum standardmäßig an (sechs Kacheln, zwei Reihen).
- Dock: quadratische Felder 60 dp über die volle Breite verteilt; leeres Dock zeigt gar nichts.
- Befehlszeile: ein gefülltes Feld, 48 dp, Platzhalter `search or :command`; `> app not found` erscheint darin statt als eigene Zeile.
- Drawer-Griff: nur ein gezeichneter Pfeil, das Wort `apps` entfällt.
- Ist RootD nicht Start-App, steht über dem Dock eine Karte mit `set as home` und `later`; `later` blendet sie dauerhaft aus.
- Der Drawer deckt die Startseite fast ganz ab (Hintergrund 0.96), damit nichts durchscheint.
- Terminal-Kennung bleibt: DejaVu Sans Mono, Akzentfarbe der Palette, alle neun Paletten.

### 7.11 Seiten, Widgets und Apps auf der Fläche (Plan 2, entschieden 2026-12-14)

Ersetzt die Skizze in 7.1 und ergänzt 7.3. Vorlage: `~/downloads/rootd/rootd-widgets-entwurf.png`.

**Was Philip entschieden hat**
- Seite 1 bleibt, wie sie ist: Statuskacheln oben, Dock und Befehlszeile unten, die Mitte frei. Dort liegt
  nur etwas, wenn er es selbst hinlegt.
- Auf die freie Fläche jeder Seite lassen sich Widgets **und einzelne Apps** legen (Apps außerhalb des Docks).
- Weitere Seiten per seitlichem Wischen; dort gehört die ganze Fläche zwischen Statusleiste und Dock dem Raster.
  Statuskacheln gibt es nur auf Seite 1. Dock und Befehlszeile stehen auf allen Seiten.
- Keine Seitenpunkte. Der Pfeil unter der Befehlszeile entfällt; der Drawer öffnet nur noch durch Hochwischen.
- Fremde Widgets behalten ihr Aussehen. Der Bearbeiten-Modus sieht aus wie im Entwurf.

**Ansätze**
1. *Androids Widget-Host (`AppWidgetHost`) in einem eigenen Raster* – gewählt. Der übliche Weg jedes
   Launchers; Widgets laufen im Prozess der anbietenden App, RootD zeigt nur deren Ansicht.
2. *Nur eigene, in RootD gebaute Kacheln* – verworfen: Philips Sanctumd-Widgets gäbe es dann nicht.
3. *Widget-Fläche als scrollende Liste statt Raster* – verworfen: Widgets sähen anders aus als heute.

**Verhalten**
- Raster: 4 Spalten; Zeilenzahl ergibt sich aus der Höhe. Zellmaß so, dass ein Widget dieselbe sichtbare
  Größe hat wie im Nothing-Launcher. Gemessen wird vor dem Bau an Philips Bildschirmfotos und an den Größen,
  die Android für die dort liegenden Widgets meldet. Auf Seite 1 beginnt das Raster unter den Statuskacheln.
- Eine App auf der Fläche belegt eine Zelle: Feld wie im Dock, eingefärbtes Symbol, Name darunter.
- Hinzufügen: langer Druck auf eine freie Stelle → Menü `[+ widget] [+ app] [wallpaper] [settings]`.
  `[+ widget]` zeigt alle Widgets nach App geordnet im RootD-Stil, mit Größe in Zellen; `[+ app]` die App-Liste.
  Im Drawer kommt bei langem Druck `[to home]` dazu. Das neue Element landet auf der ersten freien Stelle der
  aktuellen Seite; ist sie voll, auf einer neuen Seite.
- Bearbeiten: langer Druck auf ein Element wählt es aus (Rahmen in Akzentfarbe, Griffe bei Widgets), es lässt
  sich ziehen; über den Seitenrand ziehen wechselt die Seite. Unten erscheint statt Dock und Befehlszeile das
  Feld `+ widget · remove · done`. Im Bearbeiten-Modus ist das ganze Raster als einzelne 1×1-Felder zu sehen
  (waagerechte und senkrechte Linien, nicht nur Spalten), damit klar ist, wohin ein Element fällt; das Feld
  unter dem gezogenen Element ist hervorgehoben. Größe ändern nur in den Grenzen, die das Widget selbst angibt. Elemente
  überlappen nie; ein Ziel, das belegt ist, wird nicht angenommen.
- Seiten entstehen und verschwinden von selbst: Es gibt immer Seite 1; eine leere letzte Seite wird entfernt.
- Widgets mit Einrichtungsbildschirm werden nach dem Platzieren eingerichtet; bricht man ab, wird es entfernt.
- Gesten: seitlich = Seite wechseln, hoch = Drawer, runter = Benachrichtigungen, wie bisher. Ein Widget, das
  selbst scrollt, behält seine senkrechte Geste; Hochwischen öffnet den Drawer dann nur von außerhalb.

**Stabilität (wie 7.8)**
- Ein Widget, das nicht lädt oder dessen App fehlt, zeigt ein Platzhalterfeld `widget unavailable` mit
  `remove`; RootD läuft weiter. Wird die App deinstalliert, verschwindet das Element.
- Das Layout liegt in einer eigenen Datei (`layout.json`), atomar geschrieben, tolerant gelesen wie die
  Einstellungen. Beim Absturz-Rückfall wird kein Widget geladen.
- Sicherer Start (Abschlusskorrektur 0.2.0): Folgt ein Start direkt auf einen Absturz oder ist er Philips
  `[retry rootd]`, legt RootD keine Widget-Ansicht an. Jede Widget-Zelle zeigt `widget paused` mit `remove`,
  über dem Dock steht `widgets paused after a crash` mit `[load widgets]` (ein Tipp lädt alle für diesen
  Prozess). Ein neu hinzugefügtes Widget lädt sofort. Läuft RootD länger als das Absturzfenster, ist der
  nächste Start wieder normal.
- Das gespeicherte Layout und das gezeigte sind zweierlei: Passen Elemente bei weniger Zeilen nicht mehr,
  rücken sie nur in der Anzeige; geschrieben wird erst mit Philips nächster Bearbeitung.
- Die Rasterlogik (freie Stelle finden, verschieben, Größe ändern, Seiten aufräumen) ist reines Kotlin mit Tests.

**Nicht in Plan 2:** Ordner, Widgets aus dem Nothing-Launcher übernehmen (Android erlaubt das nicht – Philip
platziert sie einmal neu), eigene RootD-Widgets, Claude-Bereich (Plan 3).

### 7.12 Einstellungen in aufklappbaren Bereichen (entschieden 2026-12-14)

Philip will die Einstellungen nicht mehr als eine lange Liste. Vorlage: `~/downloads/rootd/rootd-einstellungen-entwurf.png`.

- Sechs Bereiche untereinander als gefüllte Zeilen (56 dp): `theme`, `tiles`, `dock`, `drawer`, `home`, `system`.
  Links ein gezeichneter Pfeil (zu: nach rechts, offen: nach unten) und der Name, rechts klein der aktuelle Stand
  (`japan neon`, `6 shown`, `4 apps`, `icons, tinted`, `2 pages, 7 items`, `home app, v0.2.0`).
- Ein Tipp auf die Zeile klappt den Bereich auf; der vorher offene klappt zu (immer höchstens einer offen). Ein
  Tipp auf die offene Zeile klappt sie zu. Beim Öffnen der Einstellungen ist alles zu. Der aufgeklappte Bereich
  rollt so ins Bild, dass seine Kopfzeile oben sichtbar ist.
- Der Inhalt der Bereiche bleibt, was er heute ist; `home` enthält die Zeile zu Seiten/Elementen und
  `[reset home layout]`. Neue Einstellungen kommen als weitere Zeile oder in einen bestehenden Bereich.
- Verworfen: Reiter oben (sechs und mehr Namen passen in der Schrift nicht nebeneinander, man müsste seitlich
  wischen); eigene Unterseiten je Bereich (ein Tipp mehr hin und einer zurück).

### 7.12a Hintergrund-Auswahl (entschieden 2026-12-14)

Philip nutzt Sanctumd auf „OLED black" und will dieselbe Wahl im Launcher, damit dessen Flächen zu seinen
schwarzen Widgets passen (Widgets selbst werden nicht umgefärbt – das hat er abgelehnt). Eigene Themes gibt es
in RootD nicht.

- Im Bereich `theme` unter der Palettenliste eine Zeile `background` mit drei Knöpfen: `preset`, `OLED black`,
  `anthracite`. Der gewählte ist gefüllt in Akzentfarbe. Standard `preset` (heutiges Verhalten).
- `preset`: Hintergrund und Flächen der gewählten Palette. `OLED black`: große Flächen (Drawer, Einstellungen,
  Auswahllisten, Menühintergrund) und die Felder der Startseite über dem Hintergrundbild (Kacheln, Dock,
  Befehlszeile, Karte, Bearbeiten-Feld) echt schwarz, passend zu schwarzen Widgets daneben; nur die Zeilen und
  Felder in den Listen (Drawer, Einstellungen, Auswahllisten) eine Stufe darüber, damit sie nicht verschwinden.
  `anthracite`: neutrales Dunkelgrau. Die Akzentfarbe bleibt immer die der Palette.
- Vorlage ist Sanctumds `BackgroundMode` (`~/sanctumd/.../ui/theme/Theme.kt`); gleiche Namen, gleiche Logik.
- Darunter ein kurzer erklärender Satz wie in Sanctumd.

### 7.13 Kurze Wege (Regel des Besitzers, 2026-12-14)

Gilt für jede Fläche der App: Ein Feld, Menü oder Modus schließt sich von selbst, sobald die Aktion erledigt ist,
für die es geöffnet wurde; nichts muss doppelt getan oder bestätigt werden, wo nichts kaputtgehen kann; nach einer
Aktion landet man im sinnvollen Folgezustand; nichts muss seitlich gewischt oder erst gesucht werden, um eine
Aktion zu erreichen. Jede neue Fläche legt fest, was sie schließt (Aktion erledigt, Tipp daneben, Zurück, Home).

### 7.14 Claude-Bereich als Kachel mit Liste (Plan 3, entschieden 2026-12-14)

Ersetzt die Platzierung aus 7.1 und 7.6 (Liste mitten auf Seite 1). Die Skript-Seite von 7.6 gilt weiter.

**Wege, die zur Wahl standen:** A eigene Seite links von Home (Platz für alles, aber eine Seite mehr);
B Feld auf dem Raster (immer sichtbar, kostet Platz, wenige Zeilen); C Statuskachel, deren Tipp eine Liste
aufklappt. **Gewählt [P]: nur C.** Die Startseite bleibt frei, die Seite links bleibt für anderes offen.

- **Kachel `claude` [P]:** eine weitere Statuskachel, zeigt die Zahl laufender Sitzungen (`1 run`, sonst `idle`).
  Wie jede Kachel in `settings → tiles` an- und abschaltbar und sortierbar. [V]
- **Liste [P]:** Tipp auf die Kachel klappt ein Feld über dem Dock auf: laufende Sitzungen zuerst, dann
  angeheftete Projekte, dann zuletzt benutzte; darunter `[+ new project]` und `[all N]`. `:c` in der
  Befehlszeile öffnet dieselbe Liste. [V]
- **Tipp auf eine Zeile [P]:** Sitzung im Hintergrund starten (wie `tasks/Auftrag`: `--bg --remote-control`)
  und die Claude-App nach vorne holen. Läuft sie schon (`running`), nur die App öffnen.
- **Langer Druck auf eine Zeile [P]:** `[terminal]` öffnet die Sitzung im Termux-Fenster; dazu `[pin]`/`[unpin]`. [V]
- **Kurze Wege (7.13):** Die Liste schließt sich nach jeder ausgeführten Aktion selbst, ebenso bei Tipp
  daneben, Zurück und Home. Keine Rückfragen.
- `[all N]` vergrößert das Feld auf die ganze Liste mit Suchzeile. `[+ new project]` fragt Name und
  Beschreibung im selben Feld ab. [V]
- **Termux:** `allow-external-apps = true` ist seit 2026-12-14 gesetzt [P freigegeben]. Fehlt die
  Berechtigung `RUN_COMMAND` oder ein Skript, zeigt die Liste eine Zeile mit dem, was fehlt.
- **Ordner hinzufügen (0.4.1, entschieden 2026-12-15) [P]:** In `settings → claude` steht unter der Liste
  `folders` der Knopf `[+ folder]`. Ein Tipp klappt darunter die Ordner direkt im Termux-Home auf, die noch nicht
  in der Liste sind (nach Namen, Groß/klein egal sortiert; keine versteckten, nicht `storage`, keine
  `claude-aufraeum-sicherung-*`). Ein Tipp auf einen fügt ihn hinzu und klappt zu; ein zweiter Tipp auf
  `[+ folder]` klappt ohne Hinzufügen zu (7.13: keine Rückfrage, kein Pfad tippen, nichts seitlich). Die Namen
  liefert `rootd-claude folders` (nur lesend), gefragt nur durch diesen Tipp. Solange die Antwort fehlt:
  `loading…`; nichts mehr da: `no more folders`; ist Termux oder das Skript nicht erreichbar (auch ein älteres
  Skript ohne `folders`), dieselbe Zeile wie sonst im Bereich, mit `[check]` darunter.

### 7.15 Nachrichtenseite links von Home (Plan 4, entschieden 2026-12-15)

**Warum:** Der Besitzer wollte links von Home den Google-Discover-Feed. Das geht nicht (Google lässt nur System-Apps zu, am Gerät geprüft). Den Ersatz „Wischen öffnet die Google-App“ hat er abgelehnt. Stattdessen eine eigene Seite aus frei abrufbaren Feeds (RSS/Atom) mit wählbaren Quellen.

**Vom Besitzer entschieden:**
- Aussehen nach Entwurf B (`~/downloads/rootd/rootd-news-entwurf.jpg`): oberste Meldung mit großem Bild über die Breite, darunter Quelle, Alter, Schlagzeile; die übrigen Meldungen mit kleinem quadratischem Bild rechts. Bilder behalten ihre echten Farben. Bilder sind ihm wichtig.
- Auf dieser Seite ist das Dock ausgeblendet, die Befehlszeile bleibt.
- Kein Sport. Regionales (Kamen, Kreis Unna, Dortmund) und Polizeiberichte gehören dazu, außerdem tagesschau und Spiegel als allgemeine Portale und die Tech-Quellen.

**Aufbau:**
- Die Seite liegt links von Seite 1 und ist mit einem Wisch nach rechts erreichbar. Sie gehört nicht zum Raster: keine Widgets, kein Bearbeiten-Modus, sie zählt nicht als Widget-Seite. Home und Zurück führen auf Seite 1.
- Kopf: `> news`, rechts `updated HH:MM` (bzw. `loading…`, `offline`). Darunter die Themenzeile mit `[all]` und je einem Knopf pro Thema, das mindestens eine eingeschaltete Quelle hat. Passen die Knöpfe nicht in eine Zeile, umbrechen sie (kein seitliches Scrollen, 7.13). Das gewählte Thema bleibt gemerkt.
- Liste: senkrecht scrollend, neueste zuerst, über alle eingeschalteten Quellen des gewählten Themas gemischt. Je Meldung Quelle, Alter (`12 min`, `3 h`, `2 d`), Schlagzeile (bis zu 6 Zeilen, das Bild bleibt oben rechts). Eine Meldung ohne Bild zeigt nur Text über die volle Breite; die oberste Meldung bekommt das große Format nur, wenn sie ein Bild hat.
- Tipp auf eine Meldung öffnet ihren Link im Standard-Browser. Kein eigener Leser.
- Dieselbe Meldung aus zwei Quellen (gleicher Link oder gleiche Schlagzeile, z. B. Ruhr Nachrichten und Hellweger Anzeiger) erscheint einmal.

**Laden:**
- RootD lädt die Feeds selbst (kein Termux, kein fremder Dienst dazwischen). Geladen wird nur, wenn die Seite sichtbar wird und der letzte Stand älter als 15 Minuten ist, oder wenn der Besitzer am Listenanfang nach unten zieht. Nichts lädt im Hintergrund, keine Benachrichtigungen.
- Der letzte Stand (Meldungen, nicht die Bilder) wird gespeichert und sofort gezeigt; ohne Netz bleibt er stehen, der Kopf zeigt `offline` und die Uhrzeit des Stands. Fällt eine einzelne Quelle aus, bleiben ihre alten Meldungen, die anderen werden aktualisiert; kein Fehlerdialog.
- Meldungen älter als 3 Tage werden nicht gezeigt, je Quelle höchstens 30.
- Bilder werden erst geladen, wenn ihre Zeile sichtbar wird, verkleinert dekodiert und in einem begrenzten Speicher auf dem Gerät gehalten (Obergrenze 30 MB, älteste zuerst gelöscht). Zählpixel und winzige Bilder (unter 100 px Kante) gelten als „kein Bild“.

**Stabilität (7.8 gilt):** Ein kaputter Feed, ein riesiges oder defektes Bild oder feindlicher Text in einer Schlagzeile darf RootD nie zum Absturz bringen. Feed-Text wird als reiner Text gezeigt (HTML und Entities aufgelöst, nichts interpretiert), Links werden nur mit `http`/`https` geöffnet. Bei einem sicheren Start (`widgets paused`) lädt die Seite nichts von selbst.

**Einstellungen, Bereich `news`:** Schalter `news page` (aus: die Seite gibt es nicht, der Wisch tut nichts); die Quellen nach Thema, jede mit an/aus; `[+ feed]` für eine eigene Adresse mit Name und Thema (wird beim Hinzufügen einmal abgerufen; `not a feed`, wenn nichts Lesbares kommt); eigene Quellen mit `remove`; `[reset sources]` stellt die Startliste wieder her.

**Startliste (alle am 2026-12-15 abgerufen und erreichbar):**

| Thema | Quelle | Adresse |
|---|---|---|
| `lokal` | Kamenweb | `https://www.kamen-web.de/index.php?format=feed&type=rss` |
| `lokal` | Ruhr Nachrichten Kamen | `https://www.ruhrnachrichten.de/kamen/feed/` |
| `lokal` | Ruhr Nachrichten Unna | `https://www.ruhrnachrichten.de/unna/feed/` |
| `lokal` | Ruhr Nachrichten Dortmund | `https://www.ruhrnachrichten.de/dortmund/feed/` |
| `lokal` | Hellweger Anzeiger Kamen | `https://www.hellwegeranzeiger.de/kamen/feed/` |
| `lokal` | Hellweger Anzeiger Unna | `https://www.hellwegeranzeiger.de/unna/feed/` |
| `polizei` | Polizei Kreis Unna | `https://www.presseportal.de/rss/dienststelle_65856.rss2` |
| `polizei` | Polizei Dortmund | `https://www.presseportal.de/rss/dienststelle_4971.rss2` |
| `welt` | tagesschau | `https://www.tagesschau.de/index~rss2.xml` |
| `welt` | Spiegel | `https://www.spiegel.de/schlagzeilen/index.rss` |
| `tech` | heise | `https://www.heise.de/rss/heise-atom.xml` |
| `tech` | golem | `https://rss.golem.de/rss.php?feed=RSS2.0` |
| `tech` | t3n | `https://t3n.de/rss.xml` |
| `tech` | Ars Technica | `https://feeds.arstechnica.com/arstechnica/index` |
| `android` | Android Authority | `https://www.androidauthority.com/feed/` |
| `android` | 9to5Google | `https://9to5google.com/feed/` |
| `android` | Caschys Blog | `https://stadt-bremerhaven.de/feed/` |
| `ai` | The Decoder | `https://the-decoder.de/feed/` |
| `ai` | The Verge | `https://www.theverge.com/rss/index.xml` |
| `hardware` | Hackaday | `https://hackaday.com/blog/feed/` |
| `games` | GameStar | `https://www.gamestar.de/news/rss/news.rss` |

**Standardbild je Quelle (Wunsch des Besitzers, 2026-12-15):** Eine Quelle kann ein Standardbild haben, das im kleinen Bildfeld rechts erscheint, wenn die Meldung kein eigenes Bild hat. Es wird eingepasst (ganz sichtbar, nicht beschnitten) auf weißem Grund gezeigt, nie im großen Format oben, und ist von der 100-px-Regel ausgenommen. Startwerte: Polizei Kreis Unna `https://cache.pressmailing.net/thumbnail/big/0f919d5c-58c7-47c1-afcc-f390d8f43e4a/logo`, Polizei Dortmund `https://cache.pressmailing.net/thumbnail/big/524aa9bc-98d5-4cd8-b05c-298c700011d2/logo` (die Behörden-Logos von ihren Presseportal-Seiten, 204×65 px). Lädt das Standardbild nicht, bleibt die Zeile eine Textzeile. **Reihenfolge für jede Quelle (Wunsch des Besitzers, 2026-12-15, z. B. für Eilmeldungen ohne Bild):** eigenes Bild der Meldung; sonst das für die Quelle eingetragene Standardbild; sonst das Logo, das der Feed selbst angibt (RSS-Kanalbild, Atom `logo`/`icon`), wenn es nach dem Laden mindestens 48 px Kante hat; sonst das Seitensymbol `https://<Host des Feeds>/apple-touch-icon.png` (ein Abruf je Quelle, das Ergebnis wird gemerkt, auch ein Fehlschlag für 7 Tage); sonst Textzeile. Logos erscheinen immer nur im kleinen Bildfeld, eingepasst auf weißem Grund. Themen-Logos liefern die Feeds nicht.

Bekannt: Die Polizei-Feeds haben fast nie Bilder (ohne Standardbild reine Textzeilen). Bei Ruhr Nachrichten und Hellweger Anzeiger liegen viele Artikel hinter der Bezahlschranke. Bilder stecken bei den meisten Quellen im Meldungstext (`<img>`), nicht in einem eigenen Bildfeld; golem bettet zusätzlich Zählpixel ein.

**Wege, die zur Wahl standen:** (a) Feeds in RootD selbst laden und lesen (gewählt: läuft ohne Termux, ein Teil weniger, der ausfallen kann); (b) ein Termux-Skript lädt und RootD zeigt nur an (verworfen: Termux ist nach einem Neustart oft nicht erreichbar, siehe 7.14); (c) Google-News-Stichwortsuche (verworfen für den ersten Wurf: liefert keine Bilder).

**Nicht in dieser Version:** Stichwort-Suchen, Gelesen-Markierung, Benachrichtigungen, eigener Artikel-Leser, Laden im Hintergrund.

**Werbung ausblenden (0.4.1, Wunsch des Besitzers 2026-12-15) [P]:** Meldungen, deren Schlagzeile mit einer
Werbe-Kennzeichnung des Herausgebers beginnt (`Anzeige:`, `Anzeige |`, `Anzeige -`, `Anzeige –`, `[Anzeige]`,
`(Anzeige)`, `Werbung:`, `[Werbung]`, `Sponsored:`, `[Sponsored]`, `Sponsored Post`, `Gesponsert:`,
`Advertorial`, `Promoted:`, `[Ad]`, `Partnerinhalt`; Groß/klein egal), erscheinen nicht. Gefiltert wird erst
beim Aufbau der Liste aus dem Speicher, vor der Wahl der großen Meldung oben; die Polizei-Quellen sind
ausgenommen (dort heißt „Anzeige" Strafanzeige). Schalter `hide ads` in `settings → news`, an ab Werk. Die
Kategorien der Feeds werden nicht gelesen; Werbung ohne Kennzeichnung im Titel erkennt das nicht.

### 7.16 Doppeltipp sperrt (Wunsch des Besitzers, 2026-12-15)

Ein Doppeltipp auf eine freie Stelle einer Startseite sperrt das Handy und schaltet das Display aus, so dass Fingerabdruck und Gesichtserkennung danach entsperren (Bedienungshilfe-Dienst „RootD lock“ mit `GLOBAL_ACTION_LOCK_SCREEN`, nicht `lockNow`, das die PIN erzwingt; keine neue Berechtigung). Der Dienst verlangt nichts: keinen Fensterinhalt, keine Gesten, keine Tasten, keine Ereignisse. Er wird nur zum Sperren benutzt, hält keinen Zustand, und RootD hängt nie von ihm ab (sicherer Start und Absturz-Rückfall bleiben unberührt). Gehört wird nur auf der freien Fläche (derselbe Tipp-Erkenner wie der lange Druck, mit denselben Sperren): nicht auf Widgets, Kacheln mit eigener Funktion (die RAM-Kachel hat keine und zählt wie die freie Fläche), Dock und Befehlszeile, nicht im Bearbeiten-Modus, nicht bei offenem Homemenü, `[from dock]`-Feld, Drawer, Einstellungen oder Claude-Bereich, nicht auf der Nachrichtenseite. Keine dieser Sperren darf beim ersten Tipp gelten und auch nicht beim Loslassen des zweiten (ein Tipp im Bearbeiten-Modus kann ihn selbst beenden: dann endet nur der Modus). Scheitert das Sperren, meldet die Befehlszeile `lock failed`. Ist der Dienst nicht eingeschaltet, öffnet der Doppeltipp die Bedienungshilfen von Android, ohne Rückfrage (7.13); danach sperrt der nächste Doppeltipp. Schalter `double tap locks` im Bereich `home` der Einstellungen, an ab Werk; aus heißt: der Doppeltipp tut nichts.

## 8. Technik – meine Festlegungen [V]

- Kotlin + Jetpack Compose, ein Modul, Paket `org.phioster.<name>`, Stand der Bibliotheken
  wie Sanctumd. `minSdk 31`, weil nur dieses eine Gerät zählt.
- GitHub-Repo `Phioster/rootd`, eigener neuer Signierschlüssel [P einverstanden], Bau und
  Release nach dem Muster von `~/sakura-widgets/.github/workflows`.
- **Actions-Minuten sind knapp:** im Dezember 2026 noch rund 90 Freiminuten für private
  Repos. Ein Bau dauert erfahrungsgemäß 2–4 Minuten (Sakura-Widgets). Deshalb: Logik-Tests
  auf dem Gerät, Bau nur bei fertigen Abschnitten, kein Bau bei jedem Push, Gradle-Cache
  an. Das Repo ist öffentlich, damit zählen die Minuten nicht (siehe Entschieden).
- Tests für die reine Logik (Suche/Rangfolge, Rasterbelegung, Auswertung der
  Sitzungsliste), schnell auf dem Gerät lauffähig wie `tools/ktest.sh` in Sakura-Widgets.
- Einstellungen und Layout in einer lokalen Datei (DataStore oder JSON), keine Datenbank.

## 9. Dem Bauenden überlassen

- Innerer Aufbau des Codes, Zustandsverwaltung, Wahl der Speicherform.
- Genaue Umsetzung des Widget-Rasters (Ziehen, Größe ändern) und der Gesten.
- Ob Fortsetzen mit oder ohne sichtbares Termux-Fenster läuft – am echten Gerät prüfen,
  was mit Philips Ablauf (Start in Termux, Weiterarbeit in der Claude-App) zuverlässig
  funktioniert; `tasks/Auftrag` ist das Vorbild für den fensterlosen Weg.
- Rangfolge der Treffer in der Befehlszeile.
- Reihenfolge der Bauabschnitte. Empfehlung: erst ein stabiler Kern (Startseite, Drawer,
  Dock, Absturz-Rückfall auf den Nothing-Launcher) als täglich nutzbare Version, dann Widgets, dann Claude-Bereich.
- Herunterwischen für die Benachrichtigungsleiste: einbauen, wenn es ohne
  Bedienungshilfen-Dienst geht, sonst weglassen.

## 10. Entschieden

- Repo `Phioster/rootd` ist **öffentlich** [P], damit die Actions-Minuten nicht zählen.
  Sparsam bauen bleibt trotzdem die Regel.
- Entwurf von Philip freigegeben am 14. Dezember 2026.
- **Beschriftungen in der App sind englisch** [P], wie in Sanctumd und den Glyph-Apps. Die
  deutschen Beispiele in diesem Entwurf (`[deinstallieren]`, `[ans dock]` …) sind nur
  Beschreibung; die genauen englischen Texte stehen im Bauplan.
- **Befehlszeile wächst später** [P]: weitere Befehle, kleine Spielereien und Easter Eggs,
  auch wichtige Funktionen. Version 1 bringt nur das Gerüst dafür (eine Befehlstabelle).
- **Berechtigungen fragt RootD alle zusammen beim ersten Start ab** [P], nicht erst bei
  Bedarf. Das gilt auch für Berechtigungen, die spätere Versionen dazubringen.
- **Langer Druck auf eine freie Stelle öffnet ein Menü** [P], nicht direkt die
  Einstellungen. Version 0.1.0: `[settings]` und `[wallpaper]`. Mit den Widgets (Plan 2)
  kommt `[+ widget]` dazu. Ordner bleiben für später (siehe Nicht-Ziele).
