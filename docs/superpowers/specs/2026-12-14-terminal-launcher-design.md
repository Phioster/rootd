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
  keine Sicherung/Wiederherstellung des Layouts (kommt mit 0.6.0, siehe 7.18), kein Tablet-/Querformat-Layout. [V]
- Später, nicht jetzt [P]: Sprünge in einzelne App-Bereiche (Deeplinks), Jarvis als
  Assistent. Der Aufbau soll das nicht verbauen, aber nichts dafür vorbereiten.
  (Die Sprünge kommen mit 0.5.0, siehe 7.17.)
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

Waagerechtes Wischen zwischen Seiten. [V] Entscheidung des Besitzers 2026-12-15 nach Video: ein Wisch geht
weiter, wenn er beim Loslassen schneller als 400 dp/s ist, oder wenn er 12 % der Breite zurückgelegt hat, oder
wenn er 6 % zurückgelegt hat und im Ganzen schneller als 400 dp/s war; sonst geht er zurück; gleich für Seiten
und die Nachrichtenseite (öffnen wie schließen).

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

**Nachtrag 0.5.0 (entschieden 2026-12-15) [P]:** Eine Kachel kann ein Ziel sein (Chat, Playlist, Link, Datei,
Ordner): oben die Herkunft, darunter der Name, ein Tipp öffnet es. Höchstens 6, frei zwischen den vorhandenen
Kacheln; diese bleiben unverändert. Regeln in 7.17.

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
Entscheidung des Besitzers 2026-12-15 (ändert 0.4.1): Eine versteckte App ist ganz raus: nicht im Drawer, nicht
in dessen Suche, nicht in den Treffern der Befehlszeile (Enter startet sie nie), nicht in der App-Auswahl für
den Startbildschirm. Zurück holt sie nur `settings → drawer → hidden apps` mit `[show]`. Liegt sie schon im Dock
oder auf einer Seite, bleibt sie dort und geht weiter; ihre Verknüpfungen und Kontakte bleiben wie in 7.17.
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

**Nachtrag 0.5.0 (entschieden 2026-12-15) [P]:** Die Treffer mischen Apps mit Zielen (Verknüpfungen der Apps,
Links, Dateien, Ordner, Kontakte); rechts steht klein, was ein Treffer ist. `:` allein zeigt die Befehle.
App-Treffer, ihre Reihenfolge und die Websuche ohne Treffer bleiben, wie sie sind. Rangfolge, Befehlstabelle
und alle Regeln in 7.17.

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
- Nachtrag 0.5.0: neuer Bereich `shortcuts` nach `dock` (Stand rechts `none` / `4 own`); Inhalt in 7.17.
- Nachtrag 0.6.0: neuer Bereich `backup` vor `system` (Stand rechts `none` / `5 states`); Inhalt in 7.18.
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

**Befehlszeile: Dock und Zurück (Entscheidung des Besitzers 2026-12-15).** Das Dock tritt zur Seite, solange
über der Zeile Zeilen zu sehen sind (Treffer, `[name] [tile]`, Befehle oder eine Zeile darüber); es kommt zurück,
sobald sie weg sind, nie zusammen mit ihnen. Die erste Zurück-Geste klappt die Tastatur ein (Text, Fokus und
Liste bleiben; ein Tipp ins Feld holt die Tastatur mit dem Text zurück), die zweite leert das Feld und schließt
die Liste. Ist die Tastatur schon zu, genügt eine. Namensmodus und `[name] [tile]` schließt Zurück vorher; ein
leeres Feld ohne Fokus lässt Zurück wie in 0.4.1. Die Befehlsliste reicht nie in die Statuskacheln, auch nicht mit
der Zeile `widgets paused after a crash` oder der Karte für die Start-App darüber.

### 7.14 Claude-Bereich als Kachel mit Liste (Plan 3, entschieden 2026-12-14) (teilweise ersetzt durch 7.19 ab 0.7.0)

Ersetzt die Platzierung aus 7.1 und 7.6 (Liste mitten auf Seite 1). Die Skript-Seite von 7.6 gilt weiter.
**Seit 0.8.0 entfernt:** die Skript-Befehle `start`, `term`, `new` und `stop` von `rootd-claude` (die Wege
unten, die sie brauchten, sind schon seit 0.7.0 durch 7.19 ersetzt). Es bleiben `list` und `folders`; ein Aufruf
der entfernten Befehle antwortet nur `gone` (siehe 7.19).

**Wege, die zur Wahl standen:** A eigene Seite links von Home (Platz für alles, aber eine Seite mehr);
B Feld auf dem Raster (immer sichtbar, kostet Platz, wenige Zeilen); C Statuskachel, deren Tipp eine Liste
aufklappt. **Gewählt [P]: nur C.** Die Startseite bleibt frei, die Seite links bleibt für anderes offen.

- **Kachel `claude` [P]:** eine weitere Statuskachel, zeigt die Zahl laufender Sitzungen (`1 run`, sonst `idle`).
  Wie jede Kachel in `settings → tiles` an- und abschaltbar und sortierbar. [V] (seit 0.7.0 `glenn`, zählt nur `waiting`, siehe 7.19)
- **Liste [P]:** Tipp auf die Kachel klappt ein Feld über dem Dock auf: laufende Sitzungen zuerst, dann
  angeheftete Projekte, dann zuletzt benutzte; darunter `[+ new project]` und `[all N]`. `:c` in der
  Befehlszeile öffnet dieselbe Liste. [V]
- **Tipp auf eine Zeile [P]:** Sitzung im Hintergrund starten (wie `tasks/Auftrag`: `--bg --remote-control`)
  und die Claude-App nach vorne holen. Läuft sie schon (`running`, `waiting` oder `idle`), nur die App öffnen.
  Rechts in der Zeile: `waiting` (eine echte Rückfrage), `idle` (aktiv, Zug beendet, blass; zählt auf der
  Kachel nicht als `run`), `running`, sonst `pinned` oder die Zeitangabe (Entscheidung des Besitzers 2026-12-15).
  → ersetzt durch 7.19
- **Langer Druck auf eine Zeile [P]:** `[terminal]` öffnet die Sitzung im Termux-Fenster; dazu `[pin]`/`[unpin]`. [V]
  → ersetzt durch 7.19
- **Sitzung schon in Termux offen (Entscheidung des Besitzers 2026-12-16) [P]:** Ist eine aktive Sitzung der Zeile
  in einem Termux-Fenster offen (`claude agents --json`: `kind` `interactive`, auch mit `status` `waiting` und
  `waitingFor`, etwa eine Erlaubnis-Frage oder ein Dialog), kann RootD sich nicht an sie hängen. Dann bringen der
  Tipp auf die Zeile und `[terminal]` nur die Termux-App nach vorn (ihr normaler Start, kein neues Fenster, kein
  Befehl), das Feld schließt sich (7.13), unten steht kurz `open in termux`, kein roter Fehler. Lässt sich Termux
  nicht öffnen: rot `termux not reachable`. Welches Termux-Fenster vorn ist, kann RootD nicht wählen: das zuletzt
  benutzte (vom Besitzer so angenommen). Woher RootD es weiß: `rootd-claude list` meldet je Zeile `term` (eine aktive
  Sitzung ist `interactive`), nur aus einer in diesem Prozess gelesenen Liste; ein älteres Skript ohne `term` heißt:
  wie bisher. `term` des Skripts weist so eine Sitzung weiter ab (`running`, Zeile mit dem Hinweis, wie man in Termux
  das Fenster wechselt). `[stop]` gibt es für sie nie (nur Hintergrund-Sitzungen). Hintergrund-Sitzungen, auch
  wartende, bleiben wie bisher (Tipp: Claude-App; `[terminal]`: anhängen). Die Frage „Ordner vertrauen?“ stellt
  Claude nur in einem Termux-Fenster; ein Start im Hintergrund hängt nicht an ihr (am Gerät geprüft 2026-12-16).
  → ersetzt durch 7.19
- **Kurze Wege (7.13):** Die Liste schließt sich nach jeder ausgeführten Aktion selbst, ebenso bei Tipp
  daneben, Zurück und Home. Keine Rückfragen.
- `[all N]` vergrößert das Feld auf die ganze Liste mit Suchzeile. `[+ new project]` fragt Name und
  Beschreibung im selben Feld ab (→ ersetzt durch 7.19). [V]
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

**Nachtrag 0.5.0 (entschieden 2026-12-15) [P]:** Derselbe Dienst löst jetzt auch auf Befehl des Besitzers drei Dinge aus: `:lock` (sperren, wie der Doppeltipp), `:shot` (Androids Bildschirmfoto, `GLOBAL_ACTION_TAKE_SCREENSHOT`) und `:power` (Ausschalt-Menü, `GLOBAL_ACTION_POWER_DIALOG`); siehe 7.17. Alle drei sind Auslöser ohne Rückgabe: Das Bildschirmfoto macht und speichert Android, RootD bekommt es nie zu sehen (benutzt wird nicht `takeScreenshot()`, das dem Dienst das Bild gäbe und eine eigene Freigabe bräuchte). Der Dienst verlangt weiter nichts: keinen Fensterinhalt, keine Gesten, keine Tasten, keine Ereignisse, keine Bildschirmfoto-Freigabe. Die Beschreibung, die Android beim Einschalten zeigt, sagt das jetzt ehrlich: „Lets RootD lock the phone (double tap, :lock), take a screenshot (:shot) and open the power menu (:power) when you ask for it. RootD does not read the screen.“ Name („RootD lock“) und Klasse des Dienstes bleiben, damit er eingeschaltet bleibt. Der Schalter `double tap locks` gilt nur für den Doppeltipp, nicht für die Befehle.

### 7.17 Ziele und Befehle in der Befehlszeile (Plan 5, entschieden 2026-12-15)

Vorlage: `~/downloads/rootd/rootd-shortcuts-entwurf.png` (vom Besitzer freigegeben). Löst das „später“ aus
Abschnitt 3 ein (Sprünge direkt in App-Bereiche) und füllt die Befehlstabelle aus Abschnitt 10.

**Warum:** Der Besitzer will von der Startseite nicht nur Apps öffnen, sondern das, was er in ihnen meint: den
Chat mit einer bestimmten Person, eine Playlist, einen Ordner, einen Link. Und er will kleine Handgriffe am
Gerät (WLAN neu starten, Taschenlampe, Timer, Bildschirmfoto) tippen können, statt Menüs zu suchen. Beides
soll sich anfühlen wie die App-Suche, die es schon gibt: tippen, Enter.

**Grundgedanke [P]: Die Apps liefern die Ziele.** Android lässt Apps Verknüpfungen an den Launcher
veröffentlichen (WhatsApp seine Chats samt Gruppen, Spotify Playlists und „Suche“; auf dem Gerät des
Besitzers zusammen rund 200). RootD liest sie als Standard-Start-App und macht sie in der Befehlszeile
findbar. Angelegt werden muss dafür nichts. In RootD selbst landet nur, was der Besitzer umbenennt, auf eine
Kachel legt oder selbst hinzufügt.

**Ziele**
1. Veröffentlichte Verknüpfungen aller Apps sind in der Befehlszeile findbar wie Apps. [P]
2. „Zum Startbildschirm hinzufügen“ aus jeder App wird angenommen, ohne eigene Rückfrage. [P]
3. Eigene Ziele: Link, Datei, Ordner. [P]
4. Eigener Kurzname für ein Ziel; ein Ziel kann eine Statuskachel sein. [P]
5. `:` zeigt die Befehle; die Liste aus der Tabelle unten. [P]
6. Nichts davon verlässt das Handy; die Funktion selbst nutzt kein Netz. [P]

**Nicht-Ziele (0.5.0)**
- Ziele im Dock oder als Feld auf den Seiten (nicht bestätigt). [P]
- Flugmodus-Befehl (vom Besitzer gestrichen). [P]
- Kontakte als benannte Ziele oder Kacheln. Wer einen Anruf als Kachel will, legt einen Link `tel:+49…` an. [V]
- Eigene Kurznamen für Apps, App-Symbole in der Trefferliste (die Liste zeigt heute nur Text und bleibt so). [V]
- Verknüpfungen, die im Nothing-Launcher angeheftet waren: Android zeigt einem Launcher nur die eigenen
  Anheftungen (verifiziert laut Dokumentation: `LauncherApps.ShortcutQuery#FLAG_MATCH_PINNED`, „there's no
  way to get shortcuts pinned by other launchers“). Sie werden einmal neu hinzugefügt.
- Alte Verknüpfungs-Baukästen einzelner Apps (`ACTION_CREATE_SHORTCUT`), angeheftete Widgets auf Zuruf
  (`CONFIRM_PIN_APPWIDGET`), Arbeitsprofil. [V]
- Sicherung/Wiederherstellung; die Speicherform ist aber darauf vorbereitet (siehe Speicherung).

**Anti-Ziele**
- Enter tut etwas, das der Besitzer nicht gemeint hat: ein fremder Chat vor einer App, ein Anruf aus einem
  Tippfehler, ein Absturzbefehl aus zwei getippten Buchstaben.
- Etwas aus einer fremden App (Name, Anzahl, Antwortzeit) bringt den Launcher zum Absturz, Hängen oder
  Aufblähen.
- RootD liest den Bildschirm. Der Bedienungshilfe-Dienst bleibt blind (7.16).

**Wege, die zur Wahl standen**

| Weg | Was es heißt | Abwägung |
|---|---|---|
| **A) Die Apps liefern** | RootD liest die Verknüpfungen, die Apps an Launcher veröffentlichen, und nimmt „Zum Startbildschirm hinzufügen“ an | Nichts anzulegen, immer aktuell, rund 200 Ziele sofort da; geht nur als Standard-Start-App, und was eine App nicht veröffentlicht, gibt es nicht |
| B) Eigener Baukasten | Der Besitzer legt jedes Ziel selbst an (App wählen, Art wählen, Adresse eintragen) | Geht für alles, was eine Adresse hat; aber jeder Chat wäre Handarbeit, und die inneren Adressen der Apps sind nicht dokumentiert und ändern sich |
| C) Bildschirm lesen und in Apps tippen (Bedienungshilfe) | RootD öffnet die App und tippt sich zum Ziel | Verworfen: bräuchte Lesen des Bildschirms, bricht bei jedem App-Update |

**Gewählt [P]: A, dazu aus B nur Link, Datei und Ordner** – die drei Dinge, die keine App veröffentlicht und
für die Android einen festen Weg hat.

#### Was ein Ziel ist

| Art | Woher | Rechts in der Trefferzeile | Tipp öffnet |
|---|---|---|---|
| App | wie bisher | `app` | die App (unverändert) |
| Verknüpfung einer App | von der App veröffentlicht (fest, wechselnd, gemerkt) oder per „Zum Startbildschirm hinzufügen“ angenommen | App-Name klein, dazu ein Wort, wenn es sich ableiten lässt: `whatsapp chat`, `spotify playlist`, sonst nur `spotify`, `chrome` | die Verknüpfung über Android (`LauncherApps.startShortcut`) |
| Link | `[+ link]` | `link` | `ACTION_VIEW` auf die Adresse |
| Datei | `[+ file]` | `file` | die App, die Android für den Dateityp wählt (ein Video z. B. in VLC) |
| Ordner | `[+ folder]` | `folder` | die Dateien-App in diesem Ordner (siehe „Ordner öffnen“) |
| Kontakt | Adressbuch, nur mit erteilter Berechtigung | `call` | die Telefon-App mit eingetragener Nummer |
| Befehl | Tabelle unten | kurze Erklärung | führt aus |

Das Wort hinter dem App-Namen: `chat`, wenn die Verknüpfung eine Unterhaltung ist (Kategorie enthält
`conversation` oder Android hat sie als Unterhaltung gemerkt) oder aus einer bekannten Chat-App kommt
(WhatsApp, WhatsApp Business, Telegram, Signal, Google Messages) und nicht fest im Manifest steht;
`playlist`, `album`, `artist`, `search`, wenn dieses Wort in der Kennung der Verknüpfung vorkommt; sonst kein
Wort. Welche Kennungen WhatsApp und Spotify wirklich liefern: auf dem Gerät zu prüfen (Vorab-Test); fehlt
das Wort, steht dort nur der App-Name, nichts geht kaputt.

Der App-Name rechts: Name der App, klein geschrieben, gesäubert, höchstens 14 Zeichen (länger: 13 und `…`).

#### Treffer in der Befehlszeile

Tippen zeigt wie bisher bis zu 4 Treffer über der Zeile, der oberste ist markiert, Enter öffnet ihn, ein
Tipp auf eine Zeile öffnet diese. Links der Name, rechts klein und blass, was es ist. Aussehen der Zeilen wie
heute (Markierung `▸`, nur Text).

**Rangfolge (genau):** Wie gut ein Name passt, hat vier Stufen wie bisher bei Apps: 0 beginnt damit, 1 ein
Wort darin beginnt damit, 2 enthält es, 3 die Buchstaben kommen in dieser Reihenfolge vor.
1. **Gruppe A – selbst benannt:** Ziele mit eigenem Namen des Besitzers (dazu zählen alle Links, Dateien und
   Ordner), deren *eigener Name* auf Stufe 0 oder 1 passt. Sortiert nach Stufe, dann Name.
2. **Gruppe B – Apps:** genau die heutige Liste in genau der heutigen Reihenfolge (alle vier Stufen).
3. **Gruppe C – alles andere,** nur Stufen 0 bis 2 (keine Buchstabenfolge): selbst benannte Ziele, die nur
   auf Stufe 2 oder nur über ihren ursprünglichen Namen passen; die übrigen Verknüpfungen der Apps; Kontakte
   (nur Stufe 0 und 1). Sortiert nach Stufe, dann in dieser Reihenfolge der Arten, dann Name.
   **Entscheidung 2026-12-15 nach Gerätetest** (`engel` zeigte vier Zeilen von Nachrichten, Kontakte und Telefon,
   aber nicht den WhatsApp-Chat): Bei gleicher Stufe zählt, was die Zeile tut, nicht der Paketname: zuerst
   selbst eingetragene Ziele, dann Chats der Messenger in fester Reihenfolge (WhatsApp, WhatsApp Business,
   Telegram, Signal, Discord, Teams, Messenger), dann die Zeile `call …` des Kontakts, dann SMS-Chats
   (Nachrichten), dann alles andere (Kontakte-App, Telefon-App …). Für denselben Namen (Emoji-Varianten
   wie ❤ und ❤️ gelten als gleich) zeigt jede App höchstens eine Zeile, ein Chat vor ihren anderen Einträgen.

**Entscheidung 2026-12-15 nach Gerätetest: gute Treffer vor verstreuten Buchstaben, danach die abgesprochene
Reihenfolge.** (`enge` zeigte MeinMagenta und NextDNS Manager über dem Chat „Engel“.) Gute Treffer sind Stufe 0
bis 2 (Anfang, Wortanfang, enthalten), schwache Stufe 3 (Buchstaben verstreut in dieser Reihenfolge; das gibt es
nur bei Apps). Alle guten Treffer aller Gruppen kommen vor allen schwachen; innerhalb der guten gilt A, B, C wie
oben, die schwachen Apps folgen in ihrer heutigen Reihenfolge.

Folgen, die so gewollt sind: Kein fremder Chat und kein Kontakt steht vor einer App, die gut passt (nur vor
Apps, die nur über verstreute Buchstaben passen). Ohne Ziele und
Kontakte ist die Liste Zeichen für Zeichen die heutige. Ein selbst benanntes Ziel schlägt eine App nur, wenn
sein Name mit dem Getippten beginnt (der Besitzer hat den Namen so gewählt); `pla` öffnet weiter den Play
Store und nicht das Ziel `fahrplan`. Eine Verknüpfung mit eigenem Eintrag erscheint einmal, nicht doppelt.
Verknüpfungen versteckter Apps (`settings → drawer`) erscheinen nicht, außer sie sind benannt oder auf einer
Kachel. Kein Treffer: Enter öffnet die Websuche wie bisher. Weil jetzt mehr Namen passen können, gibt es
`:web <text>` für die Websuche auf Wunsch.

**Kontakte:** Ein Kontakt-Treffer in der normalen Suche öffnet die Telefon-App mit der Nummer, er wählt
nicht (ein Tippfehler plus Enter darf niemanden anrufen). Direkt gewählt wird nur ein per Namen gewählter Kontakt hinter `:call`. Ohne erteilte
Kontakte-Berechtigung gibt es in der normalen Suche keine Kontakt-Treffer und keinen Hinweis.

**Langer Druck auf einen Treffer** (Verknüpfung, Link, Datei, Ordner; nicht App, Kontakt, Befehl): Die
Trefferliste zeigt nur noch diese Zeile und darunter `[name] [tile]`.
- `[tile]` legt das Ziel als letzte Kachel an, meldet `tile: <name>`, die Zeile leert sich, die Tastatur
  schließt. Liegt es schon auf einer Kachel, steht dort `[untile]` (`tile removed: <name>`). Sind 6
  Ziel-Kacheln belegt: `tiles full (6)`.
- `[name]` leert das Eingabefeld, davor steht `name>`, als Platzhalter der bisherige Name. Enter speichert
  (`named: <name>`), die Zeile leert sich. Enter mit leerem Feld nimmt einer App-Verknüpfung den eigenen
  Namen wieder (`name removed`); bei Link, Datei, Ordner bleibt der alte.
- Tipp daneben, Zurück, Home, Verlassen der App schließen das Feld ohne Änderung (7.13).

**Namensregeln:** höchstens 24 Zeichen; Steuerzeichen und Richtungszeichen (U+202A–202E, U+2066–2069)
entfernt, Leerraum zu einem Leerzeichen gefaltet, Ränder ab; Groß/klein bleibt, wie getippt. Zwei Ziele dürfen
gleich heißen (`mama` als Chat und `mama` als Link). Derselbe Säuberer gilt für jeden Namen, den eine fremde
App liefert (dort höchstens 60 Zeichen); eine Verknüpfung ohne lesbaren Namen wird übergangen.

#### Eigene Ziele: `[+ link] [+ file] [+ folder]`

Stehen unten im Bereich `shortcuts` der Einstellungen. Jedes klappt an Ort und Stelle auf und nach dem
Hinzufügen von selbst zu; ein zweiter Tipp auf den Knopf klappt ohne Hinzufügen zu.

- **`[+ link]`:** zwei Felder, `name` und `link`, daneben `[paste]` (liest die Zwischenablage nur bei diesem
  Tipp), darunter `[add]`. Ohne Schema wird `https://` davorgesetzt (`host:8080/x` gilt als Adresse ohne
  Schema; ein Name ohne Punkt mit Port 1–65535 und danach nichts oder `/`, etwa `serverhandy:8080`, bekommt
  `http://`, weil er im Heimnetz steht; Schemas, die eine bloße Zahl nehmen, bleiben Schemas: `tel:123`,
  `sms:5`, `geo:52`, `fax:`, `sip:`, `callto:` …). Erlaubt ist jedes Schema, das Android öffnen kann (`https`, `http`, `tel`, `mailto`, `geo`,
  `spotify`, `vlc`, `obsidian` …), außer `javascript`, `file`, `content`, `intent`, `android-app`, `data`,
  `blob`, `about`, `vbscript` (führen Code aus, greifen an RootDs Stelle auf Dateien zu oder lassen sich nicht
  sicher öffnen). Höchstens 2000 Zeichen, kein Leerraum. Meldungen im Formular: `name and link needed`,
  `this kind of link is not allowed`, `link too long`, `already there`. Ob eine App den Link öffnet, zeigt
  erst der Tipp darauf.
- **`[+ file]`:** öffnet Androids Dateiauswahl (`ACTION_OPEN_DOCUMENT`, alle Typen). RootD nimmt das dauerhafte
  Leserecht an dieser einen Datei (`takePersistableUriPermission`, nur lesen) und merkt sich Namen und Typ.
  Danach steht das Ziel in der Liste, das Feld `name` ist mit dem Dateinamen ohne Endung vorbelegt und
  markiert; Enter oder ein Tipp woandershin lässt ihn stehen.
- **`[+ folder]`:** öffnet Androids Ordnerauswahl (`ACTION_OPEN_DOCUMENT_TREE`), sonst wie `[+ file]`.
  Android lässt den Download-Ordner selbst, die oberste Ebene des Speichers und `Android/data` nicht als
  Ordner wählen (verifiziert laut Dokumentation:
  developer.android.com/training/data-storage/shared/documents-files, „Access restrictions“); Unterordner von
  Download gehen.
- Höchstens 100 Einträge im Bereich `shortcuts` (Android hält je App nur eine begrenzte Zahl dauerhafter
  Dateirechte); danach `list is full (100)`.

**Datei öffnen:** `ACTION_VIEW` mit Adresse und Typ, Leserecht für die geöffnete App für diesen einen Aufruf.
Android wählt die App (oder fragt einmal). Gibt es keine: `nothing opens this: <name>`. Ist die Datei
verschoben oder gelöscht, ist auch das Recht weg (verifiziert laut Dokumentation, dieselbe Seite, „Persist
permissions“): `gone: <name>`; der Eintrag bleibt stehen, bis der Besitzer ihn entfernt.

**Ordner öffnen – ehrlich:** Android hat keinen dokumentierten Weg, die Dateien-App in einem bestimmten
Ordner zu öffnen. Zwei Wege, in dieser Reihenfolge:
1. `ACTION_VIEW` auf die Dokument-Adresse des Ordners mit dem Typ `vnd.android.document/directory`. Die
   Dateien-App von Android und mehrere Dateimanager nehmen das an, zugesichert ist es nicht: **auf dem Gerät
   zu prüfen** (Vorab-Test; dort mit drei Formen der Adresse).
2. Rückfall, zugesichert: Androids Dateiauswahl, die in diesem Ordner beginnt (`ACTION_OPEN_DOCUMENT` mit
   `DocumentsContract.EXTRA_INITIAL_URI`; verifiziert laut Dokumentation:
   developer.android.com/reference/android/provider/DocumentsContract#EXTRA_INITIAL_URI). Der Besitzer tippt
   dort eine Datei an, RootD öffnet sie wie eine Datei. Ein Tipp mehr, dafür verlässlich.
Der Vorab-Test entscheidet, ob Weg 1 gebaut wird. Landet er auf dem Gerät nicht im Ordner, gilt nur Weg 2,
und die Trefferzeile sagt rechts weiter `folder`.

#### Annehmen von „Zum Startbildschirm hinzufügen“

Android schickt die Anfrage an die Standard-Start-App (`LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT`,
`PinItemRequest`; verifiziert laut Dokumentation:
developer.android.com/reference/android/content/pm/LauncherApps.PinItemRequest). RootD nimmt sie sofort an
(`accept()`), ohne eigenes Fenster mit Knöpfen, trägt das Ziel im Bereich `shortcuts` ein und zeigt am unteren
Rand für 1,5 Sekunden eine Zeile in RootDs Schrift über der App, in der der Besitzer gerade ist:
`added: <name>`. Ein Tipp schließt sie früher. Die Startseite kommt dabei nicht nach vorn.
- Schon vorhanden: trotzdem annehmen (die App erwartet es), Zeile `already there: <name>`.
- Anfrage ungültig oder zurückgezogen (`isValid` falsch, `accept()` falsch): `could not add`.
- Liste voll: nicht annehmen, `list is full (100)`.
- Anfrage für ein Widget: nicht annehmen, `widgets: long press on the home screen`.
- Prüfung beim System (Abschlussprüfung, Task 9): RootDs Fenster für die Anfrage ist von außen aufrufbar, eine
  App könnte also eine gefälschte Anfrage schicken. Nach `accept()` fragt RootD deshalb das System, ob diese
  Verknüpfung (Paket und Kennung) jetzt wirklich bei RootD angeheftet ist (eine begrenzte Abfrage), und trägt
  nur dann ein, mit Paket, Kennung und Namen aus der Antwort des Systems, nicht aus der Anfrage. Fehlt sie:
  `could not add`, nichts eingetragen. Ist RootD nicht die Standard-Start-App, darf es das System nicht fragen
  (und echte Anfragen gehen dann gar nicht an RootD): `set rootd as home app first`, nichts eingetragen.
- Ob die Zeile über der fremden App erscheint, ohne dass RootDs Startseite nach vorn kommt, hängt an der
  Fensterverwaltung des Geräts: **auf dem Gerät zu prüfen** (Vorab-Test). Rückfall, falls nicht: dieselbe
  Worte als Android-Kurzmeldung (Toast), ohne eigenes Fenster.

#### Kachel als Ziel (ergänzt 7.2)

Oben die Herkunft klein (`whatsapp`, `spotify`, `chrome`, `link`, `file`, `folder`), darunter der Name des
Besitzers, sonst der ursprüngliche Name. Ein Tipp öffnet das Ziel. Höchstens 6 solche Kacheln, beliebig
zwischen den sieben vorhandenen; in `settings → tiles` stehen sie in derselben Liste mit denselben Pfeilen
(Zeile `whatsapp: mama`), der Schalter dort nimmt die Kachel weg (das Ziel bleibt, wenn es benannt oder
selbst hinzugefügt ist). Die sieben vorhandenen Kacheln bleiben, wie sie sind. Eine Ziel-Kachel braucht keine
Abfrage: Herkunft und Name stehen im Eintrag. Im Bearbeiten-Modus reagiert sie wie die anderen nicht.

#### Einstellungen, Bereich `shortcuts` (ergänzt 7.12)

Neuer Bereich nach `dock`; rechts in der zugeklappten Zeile `none` oder `4 own`. Er listet nur, was der
Besitzer umbenannt, auf eine Kachel gelegt oder selbst hinzugefügt hat (angenommene Anfragen zählen als
selbst hinzugefügt). Je Zeile der Name, darunter klein die Art (`whatsapp chat`, `link` …) und, wenn etwas
nicht stimmt, der Zustand (`gone`, `app missing`, `no access`); rechts `[name] [tile] [remove]`. Passen die
Knöpfe nicht neben den Namen, rücken sie unter ihn (nichts scrollt seitlich).
- `[name]`: klappt ein Feld mit dem jetzigen Namen auf; Enter speichert und klappt zu.
- `[tile]`: gefüllt in Akzentfarbe, wenn das Ziel auf einer Kachel liegt; ein Tipp schaltet um.
- `[remove]`: wirkt sofort, ohne Rückfrage (wie `remove` bei eigenen Feeds). Bei einer App-Verknüpfung
  vergisst RootD Name und Kachel und gibt die Anheftung zurück; solange die App sie veröffentlicht, bleibt sie
  findbar. Eine angenommene Verknüpfung, die die App sonst nicht veröffentlicht, ist danach weg (aus der App
  neu hinzufügen). Bei Datei und Ordner gibt RootD das Leserecht zurück.
- Darunter `[+ link] [+ file] [+ folder]`. Ohne Einträge steht über den Knöpfen blass
  `nothing yet: long press a hit, or add below`.
- Ist RootD nicht Start-App: oben eine Zeile `not the home app: app shortcuts are off`, darunter
  `[set as home]`.

#### Befehle

Ein `:` allein zeigt die Befehle als Treffer in der Reihenfolge der Tabelle, rechts blass die Erklärung;
sichtbar sind 6 Zeilen, die Liste rollt senkrecht. Weitertippen filtert (Anfang des Namens oder eines Wortes
darin). Enter führt den obersten aus; ein Tipp auf eine Zeile führt diese aus.
- Braucht der Befehl eine Angabe und fehlt sie, schreibt Enter oder Tipp nur `:name ` ins Feld, die Tastatur
  bleibt offen.
- Ist der getippte Text genau ein Befehl (auch das Kürzel `:c`), steht dieser oben, egal was sonst passt.
- `:crash` und `:crashloop` laufen nur, wenn sie ganz ausgeschrieben sind; als oberster Treffer einer
  Abkürzung oder per Tipp schreiben sie sich nur ins Feld.
- **Entscheidung des Besitzers 2026-12-15:** Auch `:wifi restart` und `:call` laufen nur ausgeschrieben.
  `:wifi restart` wie `:crash`: `:r`, `:re`, `:wifi r` + Enter oder ein Tipp auf die Zeile schreiben nur
  `:wifi restart` ins Feld; erst Enter auf dem ausgeschriebenen Befehl (Groß/klein und doppelte Leerzeichen
  egal) startet ihn. `:w` und `:wifi` öffnen weiter das WLAN-Feld. `:call`: Enter wählt sofort, wenn das
  Getippte der ganze Name des obersten gezeigten Kontakts ist (Groß/klein egal); sonst schreibt
  Enter `:call <ganzer Name>` ins Feld (Tastatur bleibt offen) und das nächste Enter wählt. Ein Tipp auf eine
  Kontaktzeile wählt sofort (genau diese Zeile und Nummer). Zwei Kontakte mit demselben Namen: Enter wählt die
  oberste Zeile. Sind die Kontakte noch nicht gelesen, steht blass `loading contacts`, und Enter tut nichts.
  Ein Enter innerhalb von 400 ms nach so einem Ausschreiben wird überhört (schnelles Doppel-Enter).
- **Entscheidung des Besitzers 2026-12-15: eine getippte Nummer öffnet nur die Wähltaste.** `:call` mit einer
  Nummer (auch kurz, Notruf oder MMI-Code wie `*100#`) + Enter öffnet die Telefon-App mit genau der getippten
  Nummer (`ACTION_DIAL`) und wählt nie; keine Anruf-Berechtigung, kein Kontakt, gleich ob Kontakte gelesen oder
  erlaubt sind. Als Nummer gilt (Festlegung 2026-12-15, Task 9), was nur aus Ziffern, `*`, `#`, einem `+` am
  Anfang und den Trennzeichen Leerzeichen `-` `/` `(` `)` `.` besteht und mindestens eine Ziffer enthält,
  höchstens 30 Zeichen: also auch `:call 1`, `:call 12`, `:call *#06#`, `:call #31#`; `:call +` oder `:call -`
  allein sind keine Nummer. Direkt gewählt wird nur ein per Namen gewählter Kontakt (ausgeschriebener Name +
  Enter oder Tipp auf die Zeile). Ein Kontakt, dessen Name nur aus solchen Zeichen besteht (`110`, `0800 123`):
  Enter auf diesen Namen öffnet nur die Wähltaste mit dem Namen als Nummer; seine Zeile mit der gespeicherten
  Nummer erscheint hinter `:call` nicht (das Getippte ist eine Nummer), wohl aber in der normalen Suche, wo ein
  Tipp die Wähltaste mit der gespeicherten Nummer öffnet (nie ein Anruf).
- Ein Tipp auf die Befehlszeile `:call …`, während schon `:call` mit Angabe im Feld steht (`:call 0171…`), tut
  dasselbe wie Enter und löscht die Angabe nicht; ebenso bei `:timer 5`, `:alarm 7:30`, `:yt …` usw.
- Unbekannter Text hinter `:` und Enter: das Feld leert sich, sonst nichts (wie bisher).
- Erfolg sagt eine kurze Zeile in normaler Farbe, ein Fehler eine in der Warnfarbe (wie `app not found`).
- Befehle gehen auch auf der Nachrichtenseite.

| Befehl | rechts | Was er tut | Braucht | Sagt, wenn es nicht geht |
|---|---|---|---|---|
| `:wifi` | `open switch` | öffnet Androids WLAN-Feld über RootD (`Settings.Panel.ACTION_WIFI`), sonst die WLAN-Einstellungen | nichts | `no wifi settings` |
| `:wifi restart` | `off + on` | WLAN aus, 2 s, wieder an – über Termux (siehe unten). Sagt `wifi restarting…`, dann `wifi back on`. Nur ausgeschrieben (Entscheidung des Besitzers 2026-12-15) | Termux erreichbar, Termux:API, Skript `rootd-sys` | siehe unten |
| `:bt` | `bluetooth` | öffnet die Bluetooth-Einstellungen (ein Schnellfeld wie beim WLAN hat Android nicht; verifiziert laut Dokumentation: `Settings.Panel` kennt nur Internet, NFC, Lautstärke, WLAN) | nichts | `no bluetooth settings` |
| `:torch` | `flashlight` | Taschenlampe an oder aus (`CameraManager.setTorchMode`, ohne Kamera-Berechtigung) | Blitz-LED | `no flashlight`, `flashlight busy` (Kamera offen) |
| `:lock` | `screen off` | sperrt wie der Doppeltipp (7.16), unabhängig von dessen Schalter | Dienst „RootD lock“ | Dienst aus: öffnet die Bedienungshilfen; `lock failed` |
| `:shot` | `screenshot` | leert die Zeile, schließt die Tastatur, löst nach 450 ms Androids Bildschirmfoto aus (`GLOBAL_ACTION_TAKE_SCREENSHOT`) – das Bild macht und speichert Android, RootD bekommt es nie | Dienst „RootD lock“ | Dienst aus: öffnet die Bedienungshilfen; `screenshot failed` |
| `:timer 5` | `minutes` | startet einen Timer in der Uhr-App ohne Zwischenbild (`ACTION_SET_TIMER`, `EXTRA_SKIP_UI`); 1 bis 1440 Minuten. Sagt `timer: 5 min` | Uhr-App | `usage: :timer 1-1440`, `no clock app` |
| `:alarm 7:30` | `time` | stellt einen Wecker (`ACTION_SET_ALARM`); `7:30`, `07.30`, `730`, `7` (= 7:00). Sagt `alarm: 07:30` | Uhr-App | `usage: :alarm 7:30`, `no clock app` |
| `:call name` | `contact, dial pad` | hinter `:call ` sind die Treffer Kontakte (rechts `mobile`, `home`, `work`, `other`); Enter ruft den obersten direkt an, wenn sein Name ausgeschrieben ist, sonst schreibt Enter den ganzen Namen ins Feld (Entscheidung des Besitzers 2026-12-15); ein Tipp auf eine Zeile ruft sofort an. `:call 0231…` öffnet nur die Wähltaste mit genau dieser Nummer (Entscheidung des Besitzers 2026-12-15: eine getippte Nummer wird nie gewählt) | Kontakte lesen, Anrufen (siehe Berechtigungen) | `no contact: <text>`, `no phone app` |
| `:maps place` | `place` | Kartensuche (`geo:0,0?q=…`; verifiziert laut Dokumentation: developer.android.com/guide/components/intents-common, „Maps“); öffnet keine App `geo:`, die Google-Maps-Suche im Browser | Karten-App | `no maps app` |
| `:yt query` | `youtube morphe` | Suche in YouTube Morphe (`app.morphe.android.youtube`), nicht in der YouTube-App von Google; fehlt Morphe: dieselbe Suche als YouTube-Adresse (öffnet, was auf dem Gerät YouTube-Links nimmt), rechts steht dann `youtube` | – | `nothing opens youtube` |
| `:sp query` | `spotify` | Suche in Spotify (`spotify:search:…`), sonst `open.spotify.com/search/…` | – | `nothing opens spotify` |
| `:web text` | `web search` | Websuche wie Enter ohne Treffer, aber auf Wunsch | Browser | (wie bisher still) |
| `:claude` (`:c`) | `sessions` | wie bisher | | |
| `:news` | `news page` | wie bisher | | `news page is off` |
| `:settings` | `rootd settings` | wie bisher | | |
| `:power` | `power menu` | öffnet Androids Ausschalt-Menü (`GLOBAL_ACTION_POWER_DIALOG`) | Dienst „RootD lock“ | Dienst aus: öffnet die Bedienungshilfen; `power menu failed` |
| `:crash` | `test: crash fallback` | wie bisher, nur ausgeschrieben | | |
| `:crashloop` | `test: crash loop` | wie bisher, nur ausgeschrieben | | |

Von mir ergänzt [V]: `:web` (weil mit Zielen und Kontakten öfter etwas passt, wo früher die Websuche kam)
und `:power` (derselbe Dienst, ein Aufruf, nichts Neues an Rechten). Beide lesen nichts.

**`:wifi restart` genau:** RootD darf das WLAN seit Android 10 nicht selbst schalten (verifiziert laut
Dokumentation: `WifiManager#setWifiEnabled`, „For applications targeting Q or above, this API will always fail
… If apps are targeting an older SDK (P or below), they can continue to use this API“). Termux:API 0.53.0 zielt
auf SDK 28 und bringt `termux-wifi-enable` mit. RootD ruft über die vorhandene Termux-Brücke das neue Skript
`rootd-sys wifi-restart`: aus, 2 s warten, an; das Wiedereinschalten wird in jedem Fall versucht, auch wenn
das Skript vorher scheitert oder abgebrochen wird. Danach fragt RootD Android selbst, ob das WLAN an ist
(lesen darf es das), und sagt die Wahrheit: `wifi back on` oder `wifi is still off: use :wifi` (lässt sich der
Zustand nicht lesen: `wifi restart sent`). Ein zweites `:wifi restart`, während eines läuft: `wifi restart is
running`. Ob Android 15/16
dem Termux:API-Programm das Schalten wirklich noch erlaubt: **auf dem Gerät zu prüfen** (Vorab-Test, nur auf
Tipp des Besitzers). Geht es nicht, bleibt `:wifi restart` in der Liste, öffnet aber das WLAN-Feld und sagt
`wifi restart not possible here: switch opened`.
Zustände, wenn Termux nicht mitspielt (Wortlaut wie im Claude-Bereich): `termux is not installed`,
`termux permission missing`, `open termux once`, `termux: open termux, run termux-reload-settings`,
`run termux/install.sh in termux` (Skript fehlt), `termux:api app missing`, `termux did not answer`,
`wifi restart failed`. In keinem dieser Fälle wurde das WLAN ausgeschaltet, außer bei den beiden letzten; dort
gilt die Rückfrage an Android (`wifi is still off: use :wifi`).

**`:yt` und `:sp`:** Wie Morphe und Spotify eine Suche von außen annehmen, steht in keiner Dokumentation:
**auf dem Gerät zu prüfen** (Vorab-Test mit je zwei Formen). Die Reihenfolge der Versuche legt der Test fest.

#### Berechtigungen

Für diesen Plan gilt abweichend von Abschnitt 10: gefragt wird beim ersten Gebrauch, nicht beim ersten Start.
[P]
- **Kontakte lesen (`READ_CONTACTS`):** Hinter `:call ` steht ohne Berechtigung eine einzige Trefferzeile
  `allow contacts`; Tipp oder Enter öffnet Androids Frage. Erlaubt: die Kontakte erscheinen sofort, auch in
  der normalen Suche. Abgelehnt: die Zeile bleibt; fragt Android nicht mehr, öffnet der Tipp RootDs Seite in
  den Android-Einstellungen. `:call` mit einer Nummer öffnet immer die Wähltaste.
- **Anrufen (`CALL_PHONE`):** gefragt beim ersten Anruf eines Kontakts über `:call` (nie bei einer getippten Nummer). Erlaubt: der Anruf geht sofort hinaus
  (nichts muss doppelt getippt werden). Abgelehnt: die Telefon-App öffnet sich mit der Nummer, der Besitzer
  drückt dort selbst. Notrufnummern öffnet Android immer nur in der Telefon-App.
- **Dateien:** keine Berechtigung; Androids Auswahl gibt RootD das Recht an genau dem Gewählten.
- **WLAN-Zustand lesen (`ACCESS_WIFI_STATE`):** ohne Frage (normale Berechtigung), nur für die ehrliche
  Rückmeldung nach `:wifi restart`.
- Bedienungshilfe-Dienst: siehe 7.16 (Nachtrag).

#### Wenn RootD nicht die Standard-Start-App ist

Android gibt die Verknüpfungen nur der Start-App (`LauncherApps#hasShortcutHostPermission`). Dann gilt:
die übrigen Verknüpfungen der Apps fehlen in den Treffern; Anfragen „Zum Startbildschirm hinzufügen“ kommen
nicht an (sie gehen an die andere Start-App); Apps, Links, Dateien, Ordner, Kontakte und alle Befehle gehen
weiter. Benannte und auf Kacheln gelegte App-Verknüpfungen bleiben stehen und sollen laut Dokumentation
weiter öffnen („If the calling launcher application contains pinned shortcuts, they will still work, even
though the caller no longer has the shortcut host permission“; RootD heftet deshalb an, was der Besitzer
benennt oder auf eine Kachel legt): **auf dem Gerät zu prüfen**. Öffnet eine doch nicht:
`set rootd as home app first`. Der Bereich `shortcuts` sagt es oben (siehe dort). Nichts wird gelöscht.

#### Was passiert, wenn etwas verschwindet

| Fall | Was der Besitzer sieht |
|---|---|
| Chat gelöscht, Playlist weg, Verknüpfung von der App abgeschaltet | Tipp: `gone: <name>`; im Bereich `shortcuts` steht `gone` |
| App deinstalliert | Tipp: `app missing: <name>`; der Eintrag bleibt (nach Neuinstallation kann die App dieselbe Verknüpfung wieder liefern) |
| Datei oder Ordner gelöscht, verschoben, Recht entzogen | `gone: <name>` bzw. `no access: <name>` |
| Keine App für den Link oder Dateityp | `nothing opens this: <name>` |
| RootD nicht Start-App | siehe oben |
| Handy noch nicht entsperrt (nach Neustart) | `unlock first` |
| Irgendein anderer Fehler beim Öffnen | `could not open: <name>` |

In keinem Fall ein Absturz, ein Dialog oder ein leerer Bildschirm. Eine verschwundene, nicht benannte
Verknüpfung fällt beim nächsten Lesen einfach aus den Treffern.

#### Laden, Grenzen, Stabilität (7.8 gilt)

- Gelesen wird nie beim Start des Prozesses und nie auf dem Oberflächen-Thread. Die Verknüpfungen werden
  gelesen, wenn die Befehlszeile den Fokus bekommt oder der Bereich `shortcuts` aufgeht, und nur, wenn noch
  nie gelesen wurde, eine App Änderungen gemeldet hat oder der Stand älter als 10 Minuten ist. Eine Abfrage
  für alle Apps, höchstens 5 Sekunden; scheitert sie, bleibt der alte Stand. Meldungen der Apps über geänderte
  Verknüpfungen lösen selbst nichts aus (WhatsApp meldet bei jeder Nachricht), sie merken nur „veraltet“.
- Die Liste der Verknüpfungen und die Kontakte liegen nur im Arbeitsspeicher, nicht in einer Datei.
- Sicherer Start (7.11): Solange die Pause nach einem Absturz gilt, liest RootD weder Verknüpfungen noch
  Kontakte von selbst. Apps, benannte Ziele, Kacheln und Befehle gehen (sie brauchen keine Abfrage).
- Grenzen: je App höchstens 40 Verknüpfungen, zusammen 600; Kennung höchstens 200 Zeichen (längere werden
  übergangen); Name 60 Zeichen; höchstens 3000 Zeilen aus dem Adressbuch, 2000 Kontakte; 100 eigene Einträge;
  6 Ziel-Kacheln.
- Namen aus fremden Apps und aus dem Adressbuch sind feindliche Eingaben: gesäubert wie oben, immer einzeilig
  mit `…`, nie als Formatierung gedeutet, nie ins Protokoll geschrieben.
- Ein Fehler beim Lesen, Öffnen oder Annehmen wird zu einer Zeile, nie zu einem Absturz; der Absturz-Rückfall
  (7.8) fasst nichts davon an.

#### Speicherung

Die eigenen Einträge stehen in `settings.json` unter `targets` (Art, eigener Name, ursprünglicher Name,
Paket und Kennung bzw. Adresse, Herkunft), die Ziel-Kacheln in der vorhandenen Liste `tiles` als `t:<kennung>`
zwischen den Namen der festen Kacheln. Alte Dateien laden unverändert (kein `targets` = keine Einträge); eine
neue Datei in einer älteren Version: 0.4.1 kennt `targets` nicht und schreibt die Datei bei der ersten
Änderung in den Einstellungen ohne `targets` neu, damit gehen alle eigenen Einträge (und die Ziel-Kacheln) verloren;
die festen Kacheln bleiben. Anheftungen beim System und Dateirechte bleiben dann verwaist zurück. Gelesen wird wie immer
nachsichtig: ein kaputter Eintrag fällt einzeln weg, eine Adresse mit verbotenem Schema auch (wichtig für die
spätere Wiederherstellung aus einer Sicherung, die damit `targets` und `tiles` einfach mitnimmt). Dauerhafte
Dateirechte und Anheftungen hängen am Gerät und kommen aus keiner Sicherung zurück; solche Einträge zeigen
dann `no access` bzw. `gone`.

#### Privatsphäre [P]

Namen von Chats, Kontakten, Dateien und Links bleiben auf dem Gerät: Diese Funktion öffnet keine
Netzverbindung, schreibt keine Namen ins Protokoll und legt außer den eigenen Einträgen in `settings.json`
(privater App-Speicher, von Androids Sicherung ausgenommen) nichts ab. `:yt`, `:sp`, `:maps`, `:web` und Links
übergeben den getippten Text an die jeweilige App; was diese damit tut, ist deren Sache. Der Dienst „RootD
lock“ liest weiter nichts.

#### Vorab-Test am Gerät

Fünf Dinge entscheiden über den Bau und stehen in keiner Dokumentation. Der Plan beginnt deshalb mit einem
kleinen Testbefehl `:spike`, den der Besitzer einmal durchgeht: (1) liefert Android RootD als Start-App die
Verknüpfungen, wie viele, wie schnell, mit welchen Kategorien; (2) kommt „Zum Startbildschirm hinzufügen“ an
und bleibt die fremde App dabei vorn; (3) welche Form öffnet einen Ordner in der Dateien-App; (4) welche Form
öffnet die Suche in Morphe und in Spotify; (5) schaltet `termux-wifi-enable` über die Brücke das WLAN. Der
Test liest nur und nimmt nichts an; nur (5) ändert etwas, und nur auf Tipp. Er verschwindet vor 0.5.0 wieder. (Erledigt: die Antworten stehen im Plan unter „Spike results“; `:spike` ist in 0.5.0 entfernt.)

#### Dem Bauenden überlassen

Innerer Aufbau, Zustandsverwaltung, Namen der Dateien; wie das Feld `[name] [tile]` gezeichnet wird, solange
es die Regeln oben hält; die Reihenfolge der Versuche bei `:yt`, `:sp` und beim Ordner nach dem Vorab-Test.
Nicht überlassen: die Rangfolge, die Grenzen, die Wortlaute, die Liste der verbotenen Schemata, „kein direkter
Anruf aus der normalen Suche“, „Absturzbefehle nur ausgeschrieben“, „nichts beim Start, nichts beim sicheren
Start“.

### 7.18 Stände sichern und zurückholen (Plan 6, 2026-12-16)

**Wozu.** Philip will einen Weg zurück, wenn er am Handy etwas ausprobiert oder beim Aufräumen des
Startbildschirms danebentippt. Es geht um dasselbe Handy und dieselbe Installation, nicht um einen Umzug.
Ordner für Apps (ursprünglich 0.6.0) hat er am 2026-12-16 zurückgestellt: Sein einziger Anwendungsfall, die
Termux-Skripte, ist durch die Claude-Kachel erledigt.

**Ziele**
- Ein früherer Stand von Startbildschirm und Einstellungen kommt mit zwei Tipps zurück.
- RootD merkt sich Stände von selbst; Philip muss vorher an nichts denken.
- Vor einem Test kann er einen Stand von Hand ablegen.
- Jedes Zurückholen ist selbst umkehrbar.
- Eine Datei zum Mitnehmen als Schutz, falls RootD deinstalliert wird.

**Nicht-Ziele.** Sicherung in eine Cloud; zeitgesteuerte Sicherung im Hintergrund; das Hintergrundbild
(gehört dem System); Nachrichten, Wetter, Symbole, die Claude-Liste (lädt RootD neu); Stände benennen;
einzelne Teile eines Stands zurückholen (nur das Dock o. Ä.).

**Anti-Ziele.** Ein Zurückholen, das etwas unwiederbringlich überschreibt. Eine Rückfrage vor dem
Zurückholen (7.13). Ein kaputter oder fremder Stand, der RootD abstürzen lässt oder den Absturz-Rückfall (7.8)
auslöst. Namen von Chats, Kontakten oder Dateien, die ohne Philips Zutun den privaten Speicher verlassen.

**Ansätze**
1. *Stände nur von Hand* – allein verworfen: hilft nicht beim Verklicken, das plant man nicht.
2. *RootD merkt sich Stände von selbst* – gewählt, zusammen mit 1 (`[save now]` für den Moment vor einem Test).
3. *Nur eine Datei zum Mitnehmen (Export/Import)* – als einziger Weg verworfen (zu umständlich für „eben
   zurück“), als Zusatz gewählt.
Philip am 2026-12-16: „Ja so klingt es gut, 1 und 2 plus die Zusätze“ (Zusätze = Sichern vor jedem
Zurückholen und `[export]`).

**Was ein Stand enthält.** Den vollständigen Inhalt von `settings.json` und `layout.json` (also Farben,
Kacheln, Dock, versteckte Apps, eigene Ziele, Nachrichtenquellen, Claude-Ordner, Schalter; Seiten mit Apps und
Widgets samt Platz und Größe), dazu Zeitpunkt, Art (`auto` / `saved by you` / `before restore`) und die
RootD-Version. Sonst nichts. [V]

**Wann RootD von selbst sichert** [V]
- Vor der ersten Änderung eines Kalendertags (Ortszeit) an Einstellungen oder Anordnung legt RootD den Stand
  *vor* dieser Änderung als `auto` ab. Ein Tag ohne Änderung erzeugt nichts. Gleicht der Stand dem zuletzt
  abgelegten, wird nichts abgelegt.
- Vor jedem Zurückholen und vor jedem Import den Stand von eben als `before restore`.
- Behalten werden die letzten 7 `auto` und die letzten 3 `before restore`; ältere fallen weg. Stände
  `saved by you` löscht RootD nie von selbst; es gibt höchstens 20, danach sagt `[save now]` in der Zeile
  darunter `20 saved – delete one first`.
- Das Sichern läuft nie auf dem Haupt-Thread und nie beim sicheren Start (7.8). Schlägt es fehl (Speicher
  voll), bleibt die Änderung trotzdem bestehen; im Bereich steht dann `could not save a state`.

**Der Bereich `backup`** in den Einstellungen, vor `system`; rechts in der Kopfzeile der Stand (`none` /
`5 states`):

```
backup
  [save now]   [export]   [import]
  today 14:02      before restore
  today 09:31      saved by you
  yesterday        auto
  mon 14 dec       auto
```

- Neueste oben. Links der Zeitpunkt (`today 14:02`, `yesterday 18:40`, sonst `mon 14 dec`), rechts klein die Art.
- `[save now]` legt den Stand ab; die neue Zeile erscheint oben, sonst passiert nichts.
- Ein Tipp auf eine Zeile klappt darunter `[restore] [delete]` auf (höchstens eine offen; Zeilen mind. 48 dp).
- `[delete]` entfernt die Zeile sofort, ohne Rückfrage.
- `[restore]`: RootD sichert den Stand von eben (`before restore`), setzt Einstellungen und Anordnung als Ganzes
  auf den gewählten Stand, schließt die Einstellungen und zeigt den Startbildschirm; in der Befehlszeile steht
  kurz `restored`. Keine Rückfrage – der Weg zurück ist die oberste Zeile.

**Was beim Zurückholen mit den Teilen geschieht**
- Einstellungen und Anordnung werden gemeinsam ersetzt, nie halb (erst beide prüfen, dann beide schreiben).
- *Widgets.* Ein Widget des Stands, das noch auf dem Startbildschirm liegt (gleiche Widget-Nummer), bleibt
  einfach, mit Platz und Größe des Stands. Eines, das inzwischen gelöscht wurde, verbindet RootD neu (neue
  Nummer, `bindIfAllowed`). Geht das nicht ohne Nachfrage oder braucht das Widget seine Einrichtung, steht an
  seinem Platz ein Feld `tap to restore` (Name des Widgets klein darunter, `remove` wie bei
  `widget unavailable`); ein Tipp startet den normalen Weg des Hinzufügens für genau diesen Platz. Ist die App
  des Widgets nicht mehr installiert, fällt es weg.
- Widgets, die im Stand nicht vorkommen, verschwinden und werden wie beim normalen Entfernen freigegeben.
- *Apps*, die nicht mehr installiert sind, fallen weg (wie heute beim Laden). *Eigene Ziele*, deren Anheftung
  oder Dateirecht fehlt, zeigen `gone` bzw. `no access` (7.17). Das Dock und die Kacheln kommen vollständig.
- Ein Stand aus einer älteren RootD-Version lädt wie eine alte Datei (fehlende Felder = Vorgabe). Ein Stand
  aus einer *neueren* Version wird nicht angenommen: `made by a newer version`.

**Datei zum Mitnehmen**
- `[export]` öffnet Androids „Speichern unter“ (kein Speicherrecht nötig), Vorschlag
  `rootd-backup-2026-12-16.json`; geschrieben wird der Stand von eben. Danach steht `exported` im Bereich.
- `[import]` (mein Zusatz [V]: ohne ihn wäre die Datei nutzlos) öffnet Androids Dateiauswahl, prüft die Datei
  und holt sie zurück wie `[restore]` (also mit `before restore` davor). Die Datei ist eine feindliche
  Eingabe: höchstens 1 MB, gelesen mit denselben nachsichtigen Lesern wie die eigenen Dateien (kaputte
  Einträge fallen einzeln weg, verbotene Schemata auch); ist sie gar kein RootD-Stand: `not a rootd backup`.
- Schlägt `[export]` fehl, steht `could not save a state` im Bereich; eine schon angefangene (geöffnete) Datei
  entfernt RootD wieder, eine nur gewählte, noch unberührte bleibt (sie kann ein früherer Export sein). Der
  Export läuft zu Ende, auch wenn sich die Einstellungen dabei schließen.
- Jedes Element eines Stands muss in festen Grenzen liegen, sonst fällt es beim Lesen einzeln weg: Spalte 0–3
  und Breite bis zum Rand der vier Spalten, Zeile 0–1000, Höhe 1–100, Seite 0–100 (keine echte Anordnung kommt
  dorthin; so kann keine Summe aus Platz und Größe überlaufen).
- Nach einer Neuinstallation oder auf einem anderen Gerät kommen Widgets als `tap to restore`, angeheftete
  Verknüpfungen als `gone`, Datei-Ziele als `no access` zurück – Android erlaubt nichts anderes.

**Privatsphäre [P].** Stände liegen im privaten Speicher (`files/backups/`, von Androids Sicherung
ausgenommen). Sie enthalten die Namen der eigenen Ziele (Chats, Dateien, Links). Den privaten Speicher
verlässt ein Stand nur durch `[export]`, an den Ort, den Philip wählt. Nichts davon geht ins Protokoll oder
ins Netz.

**Grenzen, die Philip kennen muss.** Wird RootD deinstalliert oder werden seine Daten gelöscht, sind alle
gemerkten Stände weg; nur eine exportierte Datei überlebt das. Das Hintergrundbild ist nie dabei.

**Festlegungen nach dem Gegenlesen [V]**
- Ein Stand wird aus dem Zustand im Speicher genommen (das, was RootD gerade zeigt), nicht aus den Dateien,
  die einen Moment nachhängen können.
- „Beide oder keine“ heißt: erst beide Teile prüfen, dann beide Zustände im Speicher setzen; die Dateien
  schreiben die Speicher wie immer. Stirbt RootD genau dazwischen, kann ein halber Stand auf der Platte
  liegen – deshalb ist `before restore` schon vorher fertig auf die Platte geschrieben.
- Als Änderung für die Tagesregel zählt jede, die den Zustand wirklich verändert, auch eine, die RootD selbst
  auslöst (eine deinstallierte App fällt vom Startbildschirm). Nicht gesichert wird beim sicheren Start und
  solange die Anordnung nicht lesbar war (sonst verdrängte ein leerer Stand die echten). „Gleicht dem zuletzt
  abgelegten“ vergleicht nur Einstellungen und Anordnung, nicht Zeit und Version.
- Beim sicheren Start bietet der Bereich `backup` kein `[restore]` und kein `[import]` an (Zeile
  `not during safe start`); Widgets sind dann angehalten.
- Widgets beim Zurückholen: „liegt noch da“ heißt gleiche Nummer **und** gleicher Anbieter. Neu verbunden
  wird vor dem Umschalten, damit die Anordnung nie eine tote Nummer trägt; die neue Nummer ist bis dahin vor
  dem Aufräumen verwaister Nummern geschützt. Bei einer importierten Datei gilt dasselbe (fremde Nummern
  passen praktisch nie, also `tap to restore` oder neu verbunden).
- Das Zurückholen läuft zu Ende, auch wenn sich die Einstellungen dabei schließen. Die 1 MB werden beim Lesen
  geprüft, nicht danach.

**Geprüft wird** (Tests laufen über GitHub, nicht auf dem Handy): Hin- und Rückweg eines Stands ohne Verlust;
die Tagesregel und die Aufbewahrung (7 / 3 / 20); kaputte, zu große, fremde und „neuere“ Dateien; das
Zurückholen als Ganzes (kein halber Stand nach einem Fehler); der Plan für Widgets (bleibt / neu verbinden /
`tap to restore` / fällt weg). Am Gerät: die Zeilen in `docs/device-checks.md`.

**Dem Bauenden überlassen.** Dateinamen und inneres Format der Stände, solange Art, Zeit und Version
drinstehen; wie die Zeile aufklappt; wo die Meldungen im Bereich stehen. Nicht überlassen: die Wortlaute, die
Zahlen 7 / 3 / 20 / 1 MB, „keine Rückfrage“, „immer erst `before restore`“, „beide Dateien oder keine“.

### 7.19 Die Kachel `glenn` statt `claude` (2026-12-16)

Seit 0.8.0: `rootd-claude` kennt nur noch `list` und `folders`; `start`, `term`, `new` und `stop` sind entfernt und
antworten `{"ok":false,"error":"gone","hint":"removed in 0.8.0 — sessions are started and stopped in Glenn Code"}`
(`term` als lesbare Zeile), Exit 1, sonst nichts; `flock` wird nicht mehr gebraucht. Am Verhalten der App ändert
sich nichts (nur die Zeile für ein fehlendes Werkzeug nennt `flock` nicht mehr).

Festlegungen im Bauplan: Kachel `running` ohne Zahl (seit 0.8.0 ausgeschrieben: `1 waiting`, `running`), `glenn code did not open`, `folder not in termux home`, Projektformular nur mit Namen; `:cl` bis `:claud` schlagen `:glenn` vor; ein über `[+ new project]` übergebenes Projekt wird in die Ordner aus `settings → glenn` eingetragen; die Statusdatei legt neue Zeilen nur für laufende Sitzungen an; `[all]` zeigt die Namensliste, die Ordner und laufende Sitzungen (nicht alle Verläufe); der in `[+ new project]` getippte Name wird nur zum Ordnernamen (`Mein Projekt` → Zeile `mein-projekt`), weil Glenn Code kein Titelfeld hat; die Kachel aktualisiert sich, wenn die Liste geöffnet wird oder die Startseite wieder nach vorn kommt (nach einer Übergabe sofort, sonst höchstens alle 15 s), nicht während sie vorn bleibt; eine Projektzeile nimmt nur den Zustand ihrer eigenen Sitzung, die anderen Sitzungen im Ordner haben eigene Zeilen (eine wartende Sitzung zählt einmal).

**Wozu.** Philip baut mit Glenn Code (`org.phioster.glenncode`) seine eigene Oberfläche für Claude-Sitzungen.
Seine Vorgabe vom 2026-12-16: „Es sollen am Ende alle Sitzungen über Glenn Code laufen.“ RootD zeigt dann nur
noch Liste und Zähler und übergibt; es startet selbst nichts mehr in Termux und öffnet die Claude-App nicht mehr.
Ersetzt die betroffenen Teile von 7.14.

**Ansätze**
1. *Nur das Ziel des Tipps tauschen (Claude-App → Glenn Code), Starten bleibt bei RootD* – verworfen: zwei
   Stellen, die Sitzungen starten, ohne gemeinsame Sperre; eine Sitzung könnte doppelt laufen.
2. *RootD übergibt nur noch, Glenn Code startet und führt* – gewählt (Philip). Die Sperre gegen Doppelstart
   liegt allein bei Glenns Helfer.
3. *Kachel ganz entfernen, Glenn Code liefert ein eigenes Widget* – verworfen: Liste und Zähler im RootD-Stil
   sollen bleiben.

**Was sich ändert**
- Beschriftungen: Kachel und Liste heißen `glenn` (`> glenn`), der Befehl `:glenn` (Kurzform `:g`); `:claude`
  und `:c` bleiben als zweite Namen. Meldungen, die die App meinen, sagen `glenn code` (`glenn code not found`).
  Meldungen, die das Programm `claude` in Termux meinen (`claude, jq or flock missing in termux`; seit 0.8.0
  `claude or jq missing in termux`), bleiben.
- Tipp auf eine Sitzung: RootD schickt `org.phioster.glenncode.action.OPEN_SESSION` an das Paket
  `org.phioster.glenncode`, über Paket und Aktion ohne feste Activity (so fällt ein zu altes Glenn Code ohne die
  Aktion auf), mit `session_id` (Pflicht), `cwd` und `title` (optional); die Liste
  schließt sich (7.13). Das gilt für jede Zeile mit Kennung – laufend, wartend, gespeichert, in Termux offen.
  Die Sonderfälle aus 7.14 (im Hintergrund starten, Claude-App öffnen, Termux nach vorn holen, „nie
  gespeichert“) entfallen.
- Tipp auf einen Projektordner ohne Sitzung und `[+ new project]`: `…action.NEW_SESSION` mit `cwd` (Pflicht,
  unter dem Termux-Home), `title` (optional), `create` = true beim neuen Projekt. Glenn Code zeigt seine
  vorausgefüllte „Neue Sitzung“-Box; gestartet wird erst nach Philips Bestätigung dort. Den Ordner legt Glenns
  Helfer an; RootDs Anlege-Weg entfällt (der Name wird weiter in RootD geprüft, wie in 7.14).
- Langer Druck: nur noch `[pin]`. `[stop]` und `[terminal]` entfallen (Philip, 2026-12-16: „Passt so“). Beenden
  geht nur in Glenn Code. Bekannte Grenze: Die Ordner-Vertrauensfrage eines Hintergrund-Jobs in einem neuen
  Ordner kann nur ein Termux-Fenster beantworten; das öffnet Philip dann selbst.
- Kein stiller Weg von außen: RootD gibt nie eine erste Nachricht mit und beendet nichts; Glenn Code bietet
  dafür bewusst keinen Intent (sonst könnte jede App Sitzungen starten oder beenden).
- Fehlt Glenn Code, steht `glenn code not found`. Ist es installiert, löst aber die Aktion nicht auf (älter als
  0.2.0), steht `glenn code too old`. Auf die Claude-App wird nie still ausgewichen.

**Liste und Zähler**
- Quelle ist die Statusdatei von Glenns Helfer, `~/.glenncode/status.json`, gelesen von `rootd-claude list`
  (die App selbst kann sie nicht lesen): oben `at`, `pid`, `version`; je Sitzung `id`, `cwd`, `title`, `state`
  (`working` / `waiting` / `idle` / `done` / `stopped` / `failed`), `last`, `source`.
- Die Kachel zählt nur `waiting`. `working` und `idle` gelten als „läuft“ (`idle` steht als `idle` da),
  `done` / `stopped` / `failed` als nicht laufend. Ein unbekannter Wert zählt wie `idle`.
- Lebt der Helfer nicht (`pid` tot) oder fehlt die Datei oder ist sie kaputt, nimmt das Skript die heutige
  Erkennung (`claude agents --json` und die Verläufe); ein Tipp übergibt trotzdem an Glenn Code.
- Namen kommen weiter zuerst aus `~/.claude-sessions`, dann aus `title` der Datei, dann wie bisher. `[all]`,
  `[pin]`, die Ordner aus `settings → glenn` und die Sortierung (nach `last`) bleiben.
- Titel und Ordner aus der Datei sind feindlicher Text: gesäubert, einzeilig, nie im Protokoll; ein kaputter
  Eintrag fällt einzeln weg; höchstens die ersten 500 Einträge.

**Nicht-Ziele.** Die Claude-App als zweite Wahl; Sitzungen aus RootD beenden; eine Nachricht aus RootD
mitgeben; Glenns Helfer direkt ansprechen (sein Zugang gehört der Glenn-App).

**Voraussetzung.** Glenn Code 0.2.0 mit beiden Aktionen (eigene Intent-Filter) und der Statusdatei. RootD
wird erst gebaut, wenn diese Version auf Philips Handy liegt. Der Bereich `settings → claude` behält seinen
Namen nicht: er heißt `glenn`.

**Geprüft wird** (Tests über GitHub): welche Übergabe welche Zeile bekommt; das Lesen der Statusdatei im
Skript mit Attrappen (lebender/toter Helfer, kaputte Datei, unbekannter `state`, feindliche Titel); der
Zähler; alte App mit neuem Skript und umgekehrt. Am Gerät: die Zeilen in `docs/device-checks.md`.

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
- Rangfolge der Treffer in der Befehlszeile. (Seit 0.5.0 festgelegt, siehe 7.17.)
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
  Ausnahme 0.5.0 [P]: Kontakte lesen und Anrufen fragt RootD beim ersten Gebrauch (7.17).
- **Langer Druck auf eine freie Stelle öffnet ein Menü** [P], nicht direkt die
  Einstellungen. Version 0.1.0: `[settings]` und `[wallpaper]`. Mit den Widgets (Plan 2)
  kommt `[+ widget]` dazu. Ordner bleiben für später (siehe Nicht-Ziele).
