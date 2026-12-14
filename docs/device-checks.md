# Gerätechecks

## Task 1

- [ ] APK aus dem Actions-Artefakt `rootd-apk` installieren (`adb install -r` oder per `termux-open` auf die Datei).
- [ ] RootD aus der App-Liste öffnen: der Startbildschirm erscheint über dem Hintergrundbild.
- [ ] Das RootD-Symbol ist ein grünes `>_` auf dunklem Grund, rund/eckig zugeschnitten wie die anderen Symbole, nichts abgeschnitten.
- [ ] RootD noch nicht als Standard-Start-App setzen.

## Task 4

Erst nach Task 7 prüfbar (dort werden `:crash` und `:crashloop` in der Befehlszeile verdrahtet). RootD dafür als Standard-Start-App setzen.

- [ ] Beim ersten normalen Start fragt RootD einmal nach den Berechtigungen (Benachrichtigungen, dann Standort; siehe Task 8), danach nie wieder.
- [ ] `:crash` eingeben → der Nothing-Launcher erscheint; Home drücken → RootD startet danach normal.
- [ ] `:crashloop` eingeben → der Nothing-Launcher erscheint. Home drücken: RootD stürzt sofort wieder ab. Nach dem zweiten schnellen Absturz (innerhalb von 10 s nach Start; der eingetippte zählt nur, wenn RootD da erst kürzer als 10 s lief) leitet jeder Home-Druck sofort zum Nothing-Launcher weiter.
- [ ] Im Umleitungszustand steht die Benachrichtigung `rootd crashed` mit `[retry rootd]`; Antippen (Aktion oder Benachrichtigung selbst) öffnet RootD direkt, RootD läuft normal, die Benachrichtigung verschwindet, und der nächste Home-Druck öffnet wieder RootD.
- [ ] `:crashloop` wiederholen bis zur Umleitung, dann im Nothing-Launcher das RootD-Symbol antippen → RootD startet normal, die Benachrichtigung verschwindet.
- [ ] Nach einem Absturz liegt der Stacktrace in `files/last-crash.txt` (höchstens 64 KB).
- [ ] Home zehnmal drücken, während die Weiterleitung aktiv ist: kein Flackern, nach dem ersten Mal kein Ton/Vibrieren.
- [ ] Der Nothing-Launcher verhält sich normal, wenn er als Rückfall geöffnet wurde.
- [ ] Nur beobachten (von Hand kaum auslösbar): stürzt RootD ab, während es im Hintergrund ist (eine andere App ist offen), öffnet sich NICHT der Nothing-Launcher; die offene App bleibt vorne.

## Task 5

- [ ] In den Einstellungen alle neun Paletten nacheinander antippen: Farben von Text, Rahmen und Panels wechseln jedes Mal.
- [ ] Das Hintergrundbild scheint durch Kacheln und Panels hindurch.
- [ ] Gewähltes Schema bleibt nach vollständigem Beenden und Neustart der App erhalten.
- [ ] Nirgends runde Ecken (Panel, Buttons, Schalter-Rahmen).
- [ ] Schrift ist durchgehend DejaVu Sans Mono; `┌` und `──` werden ohne Lücken dargestellt.

## Task 6

- [ ] Auf dem Startbildschirm nach oben wischen: der Drawer fährt von unten ein; `︿ apps` antippen öffnet ihn ebenfalls.
- [ ] Flüssig durch alle Apps scrollen: Symbole dürfen nachladen, die Liste darf nicht ruckeln.
- [ ] Suchen: Treffer erscheinen beim Tippen, Enter startet den obersten Treffer; die Tastatur öffnet sich beim Öffnen des Drawers nicht von selbst.
- [ ] App per Tipp starten: sie öffnet sich, der Drawer ist danach geschlossen.
- [ ] Zurück-Taste und Herunterziehen am oberen Rand schließen den Drawer; Zurück auf dem Startbildschirm tut nichts.
- [ ] Home drücken, während der Drawer offen ist: der Drawer schließt sich.
- [ ] Eine Test-App installieren und deinstallieren, während RootD läuft: die Liste folgt ohne Neustart.
- [ ] Langer Druck auf eine App: `[info] [uninstall] [to dock] [hide]` klappt darunter auf; `[info]` und `[uninstall]` öffnen die Systemdialoge.
- [ ] `[hide]`: die App verschwindet aus der Liste, ist über die Suche wiederzufinden und zeigt dort `[show]`.
- [ ] Nach unten wischen auf dem Startbildschirm: öffnet sich die Benachrichtigungsleiste? Falls nein, melden (dann fliegen Geste und Berechtigung `EXPAND_STATUS_BAR` wieder raus).

## Task 7

- [ ] Vier Apps über den Drawer (langer Druck, `[to dock]`) ans Dock legen: sie erscheinen gleichmäßig verteilt als quadratische Felder mit Symbol; bei leerem Dock steht `> dock empty: long-press an app in the drawer`.
- [ ] Mit belegtem Dock RootD zwangsbeenden und neu öffnen: der Hinweis `> dock empty …` blitzt nicht auf; die Felder stehen sofort (kurz evtl. ohne Symbol), nichts springt.
- [ ] Tipp auf ein Dock-Symbol startet die App; langer Druck zeigt darunter `[from dock]`, Tipp darauf entfernt sie aus dem Dock.
- [ ] `spo` in die Befehlszeile tippen: darüber erscheinen bis zu vier Treffer, der erste mit `▸`; Enter öffnet Spotify; ein Tipp auf einen Treffer startet ihn. Danach ist das Feld leer und die Tastatur zu.
- [ ] `wetter morgen` + Enter öffnet die Websuche (Fallback: Google im Browser).
- [ ] Die Tastatur verdeckt die Befehlszeile nicht; ohne Eingabe zeigt das Feld `_`.
- [ ] Ein nicht startbarer Dock- oder Prompt-Treffer zeigt kurz `> app not found`.
- [ ] `:crash` öffnet den Nothing-Launcher; RootD danach erneut öffnen startet normal. `:crashloop` siehe Task 4 (Rückfall-Prüfungen sind jetzt prüfbar). `:xyz` leert nur das Feld; `:settings` öffnet die Einstellungen (seit Task 9).
- [ ] Eine versteckte App (`[hide]` im Drawer) lässt sich über die Befehlszeile finden: Name tippen zeigt sie als Treffer, Enter startet sie.
- [ ] Tastatur offen in der Befehlszeile, dann nach oben wischen: der Drawer öffnet sich ohne offene Tastatur. Text in der Befehlszeile tippen, Home drücken und zurückkehren: Feld leer, keine Tastatur. Text tippen und Home drücken, während RootD vorne ist: Feld leer, Tastatur zu. Ein einzelnes `:` + Enter leert nur das Feld.

## Task 8

- [ ] Oben unter der Statusleiste stehen die Kacheln `10:34`, `mon 14.12.`, Wetter, `BAT 76%`, `RAM 4.1G`, `SD 61%` in der Reihenfolge der Einstellungen, umbrechend, mit 1-dp-Rahmen und durchscheinender Füllung.
- [ ] Werte gegen die Systemeinstellungen prüfen: Akku, freier RAM, belegter Speicher; `BAT 76%+` beim Laden.
- [ ] Die Uhr springt genau zur vollen Minute; nach Home-Drücken und Zurückkehren stimmt sie sofort.
- [ ] Tipp auf Uhr oder Datum öffnet die Uhr-App (Wecker-Liste), auf Akku die Akkunutzung, auf Speicher die Speichereinstellungen; die RAM-Kachel tut nichts.
- [ ] Wischen nach oben und unten, die an einer Kachel beginnen, öffnet weiter Drawer und Benachrichtigungen.
- [ ] Erster normaler Start (Daten löschen oder frisch installieren): Android fragt nacheinander in zwei Dialogen nach Benachrichtigungen und Standort; nach Erlauben erscheint das Wetter innerhalb von etwa einer Minute (`<temp>° <wort>`). Bei späteren Starts kommt keine Anfrage mehr.
- [ ] Standort beim ersten Start verweigern: Wetterkachel zeigt `--°`, nichts hängt; Tipp auf die Kachel fragt erneut, nach Erlauben erscheint das Wetter.
- [ ] Update von einem früheren Build, bei dem die Benachrichtigung schon gefragt wurde: Standort wird einmalig gefragt.
- [ ] Flugmodus an und Wetterkachel antippen: `--°` oder der alte Wert, nichts hängt, kein Absturz.
- [ ] Wetterwert bleibt nach App-Neustart erhalten (gespeicherter Wert) und wird frühestens nach 30 Minuten automatisch erneuert.

## Task 9

- [ ] Langer Druck auf eine freie Stelle der Startseite zeigt das Menü `home` mit `[settings]` und `[wallpaper]`; `[settings]` öffnet die Einstellungen, `[wallpaper]` öffnet die System-Hintergrundauswahl. Das Menü schließt sich bei Auswahl, Tipp daneben, Zurück und Home. Langer Druck auf eine Dock-Kachel zeigt weiter `[from dock]` und nicht das Menü. Wischen nach oben/unten funktioniert weiter. Bei offenem Drawer oder offenen Einstellungen erscheint das Menü nicht.
- [ ] `:settings` in der Befehlszeile öffnet die Einstellungen direkt; Zurück-Taste schließt sie, ohne RootD zu beenden; Home-Taste (bei offenen Einstellungen) schließt sie ebenfalls.
- [ ] Jede Einstellung ändern: Palette (aktive hervorgehoben), Kacheln ein/aus und `[↑]`/`[↓]`, Deckkraft, Dock-Reihenfolge und `[x]`, Drawer-Icons, versteckte App mit `[show]` zurückholen.
- [ ] RootD über die Einstellungen der App zwangsbeenden und neu öffnen: alle Änderungen sind erhalten.
- [ ] Nicht als Start-App gesetzt: Zeile `> rootd is not the home app  [set]` über dem Dock; Tipp darauf (oder `[set as home app]`) öffnet den System-Dialog. Nach Bestätigung verschwindet die Zeile sofort.
- [ ] RootD als Start-App gesetzt: Home-Taste/Geste führt aus jeder App zurück zu RootD, die Übersicht der letzten Apps funktioniert.
- [ ] Abschnitt `system`: `fallback: <package>` zeigt ein anderes Launcher-Paket (oder rot `fallback: none found`); `[last crash]` zeigt `no crash recorded` bzw. den letzten Absturztext; unten steht `rootd <version>`.
- [ ] Das `home`-Menü erscheint mittig im freien Bereich (nicht hinter Tastatur oder Dock). Menü öffnen, während die Tastatur oben ist: die Tastatur verschwindet.
- [ ] Tipp auf `[set]` in der Zeile über dem Dock trifft auch knapp daneben (mindestens 48 dp hohe Fläche).
