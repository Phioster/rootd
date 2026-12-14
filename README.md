# RootD

Ein Startbildschirm (Launcher) für Android im Terminal-Stil, gebaut für ein einziges Gerät: das Nothing Phone (3).
Kotlin und Jetpack Compose, eckige Kanten, 1-dp-Rahmen, durchgehend DejaVu Sans Mono.

Ein persönliches Projekt. Das Repo ist öffentlich, damit die Builds laufen; eine Lizenz gibt es nicht,
alle Rechte vorbehalten. Es wird weder Nutzung noch Änderung noch Weitergabe erlaubt.

## Stand 0.2.0

0.2.0 bringt Seiten zum seitlichen Wischen mit einem Raster aus vier Spalten, auf das Widgets anderer
Apps und einzelne Apps gelegt werden. Die Widgets aus dem Nothing-Launcher müssen einmal neu platziert
werden: Android lässt keinen Launcher das Layout eines anderen übernehmen. Die offenen Prüfpunkte stehen
in `docs/device-checks.md`.

- Seiten: seitlich wischen; Seite 1 behält oben die Statuskacheln, Dock und Befehlszeile stehen auf allen Seiten; Seiten entstehen und verschwinden von selbst
- Widgets: `[+ widget]` im Homemenü zeigt je App eine aufklappbare Zeile mit ihren Widgets und deren Größe in Zellen; das Widget landet auf der ersten freien Stelle der Seite, Einrichtungsbildschirme laufen mit, Abbrechen fügt nichts hinzu; ein Widget, das nicht lädt, zeigt `widget unavailable` mit `remove`
- Apps auf der Fläche: `[+ app]` im Homemenü oder `[to home]` im Drawer
- Bearbeiten-Modus: langer Druck auf ein Element; ziehen (auch über den Seitenrand), Widgets an den Kanten in der Größe ändern, `+ widget`, `remove`, `done`; das ganze Raster ist dabei als Felder zu sehen
- Einstellungen, Bereich `home`: Seiten und Elemente zählen, `[reset home layout]`
- Der Drawer öffnet nur noch durch Hochwischen (der Pfeil entfällt)

Aus 0.1.1 bleibt:

- Statuskacheln im Raster mit drei Spalten: Uhr, Datum (Tipp öffnet den Kalender), Wetter (Open-Meteo, grober Standort), Akku, RAM, Speicher; Reihenfolge und Deckkraft einstellbar
- Dock mit bis zu fünf Apps; leeres Dock wird nicht angezeigt; langer Druck und seitlich ziehen sortiert um
- Befehlszeile: App-Suche, sonst Websuche; dazu `:settings`, `:crash` und `:crashloop` (die beiden letzten nur zum Testen des Absturzschutzes)
- App-Drawer: Raster mit vier Spalten, Suchfeld unten; je App (langer Druck) Info, Deinstallieren, Dock, Startseite, Verbergen
- App-Symbole in Drawer und Dock einfarbig in der Akzentfarbe: das einfarbige Symbol der App (Android 13+), sonst ein aus dem bunten Symbol abgeleiteter Umriss; abschaltbar
- Homemenü per langem Druck: Widget, App, Hintergrundbild (direkt Nothings eigene Auswahl), Einstellungen
- Neun Farbschemas
- Einstellungen: Schema, Kacheln, Dock, Drawer-Symbole und Einfärbung, verborgene Apps, Startseite, Standard-Start-App, letzter Absturz
- Hinweiskarte, solange RootD nicht Start-App ist (`set as home` / `later`)
- Alle Berechtigungen werden beim ersten Start einmalig abgefragt (Android fragt zuerst nach dem Standort, dann nach Benachrichtigungen)

## Was folgt

- Einstellungen in aufklappbaren Bereichen
- Plan 3: Claude-Bereich (Termux-Freischaltung, Liste aus Sitzungen und Projektordnern, neues Projekt)

## Bauen

- `nice -n 19 tools/ktest.sh` – Logiktests (`core/`) auf dem Handy
- Die APK baut nur GitHub Actions (`build.yml`); ein Tag `v*` löst zusätzlich das Release aus

## Wenn es abstürzt

RootD fängt Abstürze ab und fällt auf den Nothing-Launcher zurück. Stürzt es kurz nach dem Start
mehrfach hintereinander ab, leitet jeder Home-Druck dorthin um. Dann steht die Benachrichtigung
`rootd crashed` mit `[retry rootd]` da; Antippen öffnet RootD wieder. Das RootD-Symbol im
Nothing-Launcher anzutippen versucht es ebenfalls erneut. Die Benachrichtigung gibt es nur, wenn die
Benachrichtigungs-Berechtigung erteilt wurde; sonst ist das Antippen des RootD-Symbols der Weg zurück.
Beim Absturz-Rückfall wird kein Widget geladen. Der Stacktrace liegt in `files/last-crash.txt`; in den Einstellungen zeigt „last crash“ die ersten
4000 Zeichen davon.

Standard-Start-App zurückstellen: Systemeinstellungen, Apps, Standard-Apps, Start-App, dort wieder den
Nothing-Launcher wählen.

## Herkunft

Es wurde kein Code aus anderen Launchern übernommen. Farbschemas und Bausteine stammen aus den eigenen
Apps Sanctumd und Glyphsmith. Die Schrift ist DejaVu Sans Mono; ihre Lizenz liegt in
`app/src/main/assets/fonts/`.
