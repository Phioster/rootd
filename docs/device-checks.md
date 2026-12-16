# Gerätechecks

## Task 1

- [ ] APK aus dem Actions-Artefakt `rootd-apk` installieren (`adb install -r` oder per `termux-open` auf die Datei).
- [ ] RootD aus der App-Liste öffnen: der Startbildschirm erscheint über dem Hintergrundbild.
- [ ] Das RootD-Symbol ist ein grünes `>_` auf dunklem Grund, rund/eckig zugeschnitten wie die anderen Symbole, nichts abgeschnitten.
- [ ] RootD noch nicht als Standard-Start-App setzen.

## Task 4

Erst nach Task 7 prüfbar (dort werden `:crash` und `:crashloop` in der Befehlszeile verdrahtet). RootD dafür als Standard-Start-App setzen.

- [ ] Beim ersten normalen Start fragt RootD einmal nach den Berechtigungen (Android fragt zuerst nach dem Standort, dann nach Benachrichtigungen; siehe Task 8), danach nie wieder.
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

- [ ] Auf dem Startbildschirm nach oben wischen: der Drawer fährt von unten ein; der Pfeil (Chevron) ganz unten öffnet ihn ebenfalls.
- [ ] Flüssig durch alle Apps scrollen: Raster mit vier Spalten, Symbole dürfen nachladen, das Raster darf nicht ruckeln (Stand seit der Drawer-Überarbeitung, siehe unten).
- [ ] Suchen: Treffer erscheinen beim Tippen, Enter startet den obersten Treffer; die Tastatur öffnet sich beim Öffnen des Drawers nicht von selbst.
- [ ] App per Tipp starten: sie öffnet sich, der Drawer ist danach geschlossen.
- [ ] Zurück-Taste und Herunterziehen am oberen Rand schließen den Drawer; Zurück auf dem Startbildschirm tut nichts.
- [ ] Home drücken, während der Drawer offen ist: der Drawer schließt sich.
- [ ] Eine Test-App installieren und deinstallieren, während RootD läuft: die Liste folgt ohne Neustart.
- [ ] Langer Druck auf eine App: unten über dem Suchfeld erscheint ein gefülltes Feld mit dem App-Namen und `[info] [uninstall] [to dock] [hide]`; `[info]` und `[uninstall]` öffnen die Systemdialoge.
- [ ] `[hide]`: die App verschwindet aus dem Raster, ist über die Suche wiederzufinden und zeigt dort `[show]`.
- [ ] Nach unten wischen auf dem Startbildschirm: öffnet sich die Benachrichtigungsleiste? Falls nein, melden (dann fliegen Geste und Berechtigung `EXPAND_STATUS_BAR` wieder raus).

## Task 7

- [ ] Vier Apps über den Drawer (langer Druck, `[to dock]`) ans Dock legen: sie erscheinen gleichmäßig verteilt als quadratische Felder mit Symbol; bei leerem Dock wird nichts angezeigt (kein Hinweistext).
- [ ] Mit belegtem Dock RootD zwangsbeenden und neu öffnen: das Dock verschwindet nicht kurz; die Felder stehen sofort (kurz evtl. ohne Symbol), nichts springt.
- [ ] Tipp auf ein Dock-Symbol startet die App; langer Druck zeigt darunter ein kleines Feld `> <app> [from dock]`, Tipp darauf entfernt sie aus dem Dock.
- [ ] `spo` in die Befehlszeile tippen: darüber erscheinen bis zu vier Treffer, der erste mit `▸`; Enter öffnet Spotify; ein Tipp auf einen Treffer startet ihn. Danach ist das Feld leer und die Tastatur zu.
- [ ] `wetter morgen` + Enter öffnet die Websuche (Fallback: Google im Browser).
- [ ] Die Tastatur verdeckt die Befehlszeile nicht; ohne Eingabe (und ohne Fokus) zeigt das Feld blass `search or :command`.
- [ ] Ein nicht startbarer Dock- oder Prompt-Treffer zeigt für 2 s `> app not found` im Feld der Befehlszeile.
- [ ] `:crash` öffnet den Nothing-Launcher; RootD danach erneut öffnen startet normal. `:crashloop` siehe Task 4 (Rückfall-Prüfungen sind jetzt prüfbar). `:xyz` leert nur das Feld; `:settings` öffnet die Einstellungen (seit Task 9).
- [ ] Eine versteckte App (`[hide]` im Drawer) lässt sich über die Befehlszeile finden: Name tippen zeigt sie als Treffer, Enter startet sie.
- [ ] Tastatur offen in der Befehlszeile, dann nach oben wischen: der Drawer öffnet sich ohne offene Tastatur. Text in der Befehlszeile tippen, Home drücken und zurückkehren: Feld leer, keine Tastatur. Text tippen und Home drücken, während RootD vorne ist: Feld leer, Tastatur zu. Ein einzelnes `:` + Enter leert nur das Feld.

## Task 8

- [ ] Oben unter der Statusleiste stehen die Kacheln `time 10:34`, `date mon 14.12`, `weather …`, `battery 76%`, `ram 4.1G`, `storage 61%` (Beschriftung klein oben, Wert darunter) in der Reihenfolge der Einstellungen, im Raster mit drei Spalten, ohne Rahmen, mit gefüllter Fläche (Stand seit der Überarbeitung, siehe unten).
- [ ] Werte gegen die Systemeinstellungen prüfen: Akku, freier RAM, belegter Speicher; `76%+` in der Akku-Kachel beim Laden.
- [ ] Die Uhr springt genau zur vollen Minute; nach Home-Drücken und Zurückkehren stimmt sie sofort.
- [ ] Tipp auf die Uhr öffnet die Uhr-App (Wecker-Liste), auf das Datum den Kalender (siehe unten), auf Akku die Akkunutzung, auf Speicher die Speichereinstellungen; die RAM-Kachel tut nichts.
- [ ] Wischen nach oben und unten, die an einer Kachel beginnen, öffnet weiter Drawer und Benachrichtigungen.
- [ ] Erster normaler Start (Daten löschen oder frisch installieren): Android fragt nacheinander in zwei Dialogen, zuerst nach dem Standort, dann nach Benachrichtigungen; nach Erlauben erscheint das Wetter innerhalb von etwa einer Minute (`<temp>° <wort>`). Bei späteren Starts kommt keine Anfrage mehr.
- [ ] Standort beim ersten Start verweigern: Wetterkachel zeigt `--°`, nichts hängt; Tipp auf die Kachel fragt erneut, nach Erlauben erscheint das Wetter.
- [ ] Update von einem früheren Build, bei dem die Benachrichtigung schon gefragt wurde: Standort wird einmalig gefragt.
- [ ] Flugmodus an und Wetterkachel antippen: `--°` oder der alte Wert, nichts hängt, kein Absturz.
- [ ] Wetterwert bleibt nach App-Neustart erhalten (gespeicherter Wert) und wird frühestens nach 30 Minuten automatisch erneuert.

## Task 9

- [ ] Langer Druck auf eine freie Stelle der Startseite zeigt das Menü `home` mit `[settings]` und `[wallpaper]`; `[settings]` öffnet die Einstellungen, `[wallpaper]` öffnet die System-Hintergrundauswahl. Das Menü schließt sich bei Auswahl, Tipp daneben, Zurück und Home. Langer Druck auf eine Dock-Kachel zeigt weiter `[from dock]` und nicht das Menü. Wischen nach oben/unten funktioniert weiter. Bei offenem Drawer oder offenen Einstellungen erscheint das Menü nicht.
- [ ] `:settings` in der Befehlszeile öffnet die Einstellungen direkt; Zurück-Taste schließt sie, ohne RootD zu beenden; Home-Taste (bei offenen Einstellungen) schließt sie ebenfalls.
- [ ] Jede Einstellung ändern: Palette (aktive hervorgehoben), Kacheln ein/aus und `[↑]`/`[↓]`, Deckkraft, Dock-Reihenfolge und `[x]`, Drawer-Icons, versteckte App mit `[show]` zurückholen.
- [ ] RootD über die Einstellungen der App zwangsbeenden und neu öffnen: alle Änderungen sind erhalten.
- [ ] Nicht als Start-App gesetzt: über dem Dock steht die Karte `rootd is not your home app yet` (siehe „Startseite (Überarbeitung)“); `set as home` (oder `[set as home app]` in den Einstellungen) öffnet den System-Dialog. Nach Bestätigung verschwindet die Karte sofort.
- [ ] RootD als Start-App gesetzt: Home-Taste/Geste führt aus jeder App zurück zu RootD, die Übersicht der letzten Apps funktioniert.
- [ ] Abschnitt `system`: `fallback: <package>` zeigt ein anderes Launcher-Paket (oder rot `fallback: none found`); `[last crash]` zeigt `no crash recorded` bzw. den letzten Absturztext; unten steht `rootd <version>`.
- [ ] Das `home`-Menü erscheint mittig im freien Bereich (nicht hinter Tastatur oder Dock). Menü öffnen, während die Tastatur oben ist: die Tastatur verschwindet.
- [ ] (entfällt: die Zeile mit `[set]` ist durch die Karte ersetzt.)

## Startseite (Überarbeitung)

Vorlage: Entwurf A („Raster“) in `.superpowers/sdd/2026-12-14-rootd-kern/mockup-home.png`. Mit dem echten, hellen Hintergrundbild prüfen.

- [ ] Gesamteindruck wie Entwurf A: oben die Kacheln, die Mitte bleibt frei, unten Karte (falls sichtbar), Dock, Befehlszeile, Pfeil. Nirgends lose Textzeilen direkt auf dem Hintergrundbild; jeder Text steht auf einer gefüllten dunklen Fläche.
- [ ] Seitenränder überall 16 dp, Abstände zwischen den Elementen 8 dp; Kacheln, Dock und Befehlszeile schließen links und rechts bündig miteinander ab.
- [ ] Kacheln: drei gleich breite Spalten, alle gleich hoch (auch die Uhr: nicht größer, nicht fett); oben klein und blasser die Beschriftung (`time`, `date`, `weather`, `battery`, `ram`, `storage`), darunter der Wert ohne Vorsilbe (`13:35`, `mon 14.12`, `8° rain`, `48%`, `4.1G`, `75%`). Keine Rahmen, keine runden Ecken.
- [ ] Frische Installation (Daten löschen): sechs Kacheln in zwei vollen Reihen, das Datum ist an; Deckkraft in den Einstellungen 0.86. Ein Update über einen alten Build lässt gespeicherte Kacheln und Deckkraft unverändert.
- [ ] Kacheln ein-/ausschalten: bei z. B. vier Kacheln steht die zweite Reihe linksbündig, die Kacheln bleiben gleich breit. Werte passen in die Kachel (Datum, Wetter wie `-10° storm` notfalls mit `…` gekürzt, nicht umgebrochen).
- [ ] Deckkraft-Regler ändert Kacheln, Dock-Felder, Befehlszeile und Karte gleichermaßen.
- [ ] Dock: quadratische Felder (60 dp) ohne Rahmen, Symbole gut sichtbar; das erste Feld bündig am linken, das letzte am rechten Rand, gleichmäßige Lücken. Ein einzelnes Dock-Symbol steht mittig.
- [ ] Dock leeren (in den Einstellungen alle `[x]`): an seiner Stelle ist nichts, auch kein Leerraum; die Befehlszeile rückt nach unten.
- [ ] Langer Druck auf ein Dock-Feld: darunter erscheint ein kleines gefülltes Feld `> <app> [from dock]`; Tipp darauf entfernt die App.
- [ ] Befehlszeile: ein gefülltes Feld, 48 dp hoch, ohne Rahmen; `>` in der Akzentfarbe, dahinter blass `search or :command`. Tipp irgendwo ins Feld öffnet die Tastatur, der Platzhalter verschwindet. Trefferliste darüber im gleichen Stil.
- [ ] Ein nicht startbarer Treffer zeigt `> app not found` in Rot im Feld der Befehlszeile, 2 s lang, danach wieder den Platzhalter.
- [ ] Ganz unten nur ein Pfeil nach oben (kein Wort `apps`), mittig; Tipp darauf (auch knapp daneben) öffnet den Drawer.
- [ ] Solange RootD nicht Start-App ist: über dem Dock die Karte mit Rahmen, `rootd is not your home app yet`, darunter klein `the home button still opens the old launcher`, dann zwei gleich breite Knöpfe `set as home` (gefüllt) und `later` (nur Rahmen). `set as home` öffnet den System-Dialog; nach Bestätigung verschwindet die Karte.
- [ ] `later` antippen: die Karte verschwindet und kommt auch nach Neustart von RootD nicht wieder; `[set as home app]` in den Einstellungen bleibt.
- [ ] Alle neun Paletten durchschalten: Kacheln, Dock, Befehlszeile, Pfeil und Karte nehmen jeweils Akzent- und Flächenfarbe der Palette an; nirgends bleibt Grün hängen.
- [ ] Drawer öffnen: Kacheln, Karte, Dock, Befehlszeile und Pfeil blenden mit dem Einfahren des Drawers aus (beim Schließen wieder ein); dahinter schimmert nur noch das Hintergrundbild, nichts vom Startbildschirm ist zu sehen. Ebenso hinter den Einstellungen.
- [ ] Verhalten unverändert: Wischen nach oben/unten, das auf einer Kachel, einem Dock-Feld oder der Karte beginnt, öffnet Drawer bzw. Benachrichtigungen; langer Druck auf eine freie Stelle öffnet das Menü `home`; Home leert die Befehlszeile; die Tastatur verdeckt die Befehlszeile nicht; nichts liegt unter Statusleiste oder Navigationsleiste.
- [ ] Kaltstart mit belegtem Dock (RootD zwangsbeenden, neu öffnen): die Dock-Felder stehen sofort (kurz evtl. ohne Symbol), nichts springt.
- [ ] Einstellungen: `[last crash]` antippen scrollt so weit, dass der aufgeklappte Text sichtbar ist.
- [ ] Tipp auf die Datumskachel öffnet den Kalender (auf dem heutigen Tag); die Uhrkachel öffnet weiter die Uhr-App.

## Drawer (Überarbeitung)

Vorlage: der bisherige Drawer des Besitzers, `.superpowers/sdd/2026-12-14-rootd-kern/current-nothing-drawer.png`.

- [ ] Raster mit vier Spalten, Seitenränder 16 dp: je App ein quadratisches gefülltes Feld (60 dp, ohne Rahmen, wie die Dock-Felder) mit dem Symbol in der Mitte, darunter der Name klein in der Akzentfarbe, einzeilig, mittig, zu lange Namen mit `…`. Alphabetisch wie bisher.
- [ ] Mit etwa 200 Apps schnell auf und ab scrollen: kein Ruckeln; Symbole dürfen kurz nachladen.
- [ ] Ganz unten das Suchfeld wie die Befehlszeile auf dem Startbildschirm: gefüllt, 48 dp, `>` und blass `search apps`. Es liegt über der Navigationsleiste; beim Öffnen des Drawers geht die Tastatur nicht von selbst auf.
- [ ] Ins Suchfeld tippen: die Tastatur öffnet sich und das Suchfeld steht direkt darüber; die Treffer erscheinen im selben Raster, Enter startet den ersten Treffer.
- [ ] Langer Druck auf ein Feld: über dem Suchfeld erscheint ein gefülltes Feld mit dem App-Namen als Titel und `[info] [uninstall] [to dock] [hide]` (bzw. `[from dock]`, `[show]`). Tipp daneben schließt es; Zurück schließt zuerst nur dieses Feld, ein zweites Zurück den Drawer.
- [ ] Alle vier Aktionen wie bisher: `[info]` und `[uninstall]` öffnen die Systemdialoge, `[to dock]`/`[from dock]` ändert das Dock (bei vollem Dock blass und ohne Wirkung), `[hide]` verbirgt die App, die über die Suche mit `[show]` wiederkommt.
- [ ] Schnell zweimal auf eine App tippen: sie startet nur einmal.
- [ ] Einstellungen, Abschnitt DRAWER: `ICONS` aus zeigt statt des Rasters eine schlichte Liste `> appname` (eine Spalte, ohne Felder); wieder an zeigt das Raster.
- [ ] Einfarbige Symbole: Apps mit einfarbigem Symbol (z. B. Google-Apps, Nothing-Apps) erscheinen im Drawer und im Dock in der Akzentfarbe, ähnlich groß wie die weißen Glyphen im bisherigen Drawer (nicht winzig, nicht abgeschnitten).
- [ ] Apps ohne einfarbiges Symbol (z. B. Alexa, Amazon Shopping, Convini, Copilot, Fit, Flaresmith, Gans) erscheinen jetzt ebenfalls in der Akzentfarbe: ein aus dem bunten Symbol abgeleiteter Umriss, kein buntes Symbol und kein leeres Feld mehr. Bitte notieren, welche schlecht erkennbar sind (z. B. nur ein gefüllter Kreis).
- [ ] Apps, bei denen sich nichts ableiten lässt, zeigen ein halbtransparentes gefülltes Quadrat mit abgerundeten Ecken als Platzhalter; kein Feld ist leer, keines ein voll deckendes Quadrat.
- [ ] `TINT ICONS` aus: alle Symbole wieder im Original bunt, auch die abgeleiteten.
- [ ] Palette wechseln: die einfarbigen Symbole nehmen sofort die neue Akzentfarbe an, ohne Nachladen oder Flackern.
- [ ] Einstellungen, Abschnitt DRAWER: neben `ICONS` der Schalter `TINT ICONS` (an nach frischer Installation und nach Update). Aus: alle Symbole in Drawer und Dock wieder bunt; an: wieder einfarbig.

## Korrekturrunde 1

- [ ] Wetterkachel mit langem Wert (z. B. `12° cloudy`, `-10° storm`): der Wert steht vollständig in einer Zeile, etwas kleiner als die anderen Werte; erst sehr lange Werte werden mit `…` gekürzt. Kurze Werte (`13:35`, `mon 14.12`, `48%`) bleiben in voller Größe, alle Kacheln gleich hoch.
- [ ] Langer Druck auf die Hinweiskarte (`rootd is not your home app yet`): das Menü `home` öffnet sich nicht. Wischen, das auf der Karte beginnt, öffnet weiter Drawer bzw. Benachrichtigungen.
- [ ] Knöpfe `set as home` und `later` sehen aus wie bisher (36 dp hoch), lassen sich aber auch knapp über oder unter dem Rand antippen.
- [ ] Eine App mit einfarbigem Symbol aktualisieren (z. B. über den Play Store), während RootD läuft: im Drawer und im Dock erscheint danach das neue Symbol, ohne RootD neu zu starten.

## Drawer: Ziehen zum Schließen

- [ ] Drawer ganz oben, nach unten ziehen: der ganze Drawer folgt dem Finger sofort (nicht erst ab einer Schwelle). Loslassen nach mehr als etwa 1 cm (96 dp) schließt ihn, er gleitet von der gezogenen Stelle aus weiter nach unten, ohne Sprung nach oben.
- [ ] Nur ein kurzes Stück ziehen und loslassen: der Drawer federt zurück nach oben. Raster schon ganz oben, kurz und kräftig nach unten wischen (mehr als ein paar Millimeter): er schließt sich.
- [ ] Raster weit unten, schnell nach oben zurückwischen, sodass es mitten im Wisch oben ankommt: der Drawer bleibt offen (er schließt sich nur, wenn danach noch mehr als etwa 1 cm weitergezogen wurde).
- [ ] Während der Drawer zurückfedert, kurz antippen: er federt weiter nach oben und schließt sich nicht.
- [ ] Ziehen, dann ohne loszulassen wieder nach oben: der Drawer geht erst ganz zurück nach oben; das Raster scrollt dabei nicht.
- [ ] Raster weiter unten gescrollt, nach unten wischen: es scrollt normal; erst wenn der Anfang erreicht ist, zieht weiteres Ziehen den Drawer mit.
- [ ] Ziehen funktioniert, wenn der Finger auf einem Symbol, in der Lücke zwischen zwei Feldern oder auf der leeren Fläche unter wenigen Suchtreffern aufsetzt, auch bei null Treffern. Das Symbol, auf dem der Finger aufsetzte, startet dabei nicht.
- [ ] Tastatur offen (ins Suchfeld getippt), dann nach unten ziehen: die Tastatur geht zu.
- [ ] Beim Ziehen nach unten öffnen sich nie die Benachrichtigungen.
- [ ] Unverändert: Tipp startet die App, langer Druck öffnet das Aktionsfeld (während es offen ist, zieht Ziehen den Drawer nicht), Zurück schließt, das Suchfeld funktioniert, Hochwischen auf dem Startbildschirm öffnet den Drawer.
- [ ] Drawer per Ziehen schließen und sofort wieder öffnen: er steht ganz oben, nicht verschoben.

## Korrekturrunde Drawer 1: Tastatur

- [ ] Befehl `:crash` in der Befehlszeile: die Tastatur geht zu, dann stürzt RootD ab; über dem Ersatz-Launcher bzw. nach dem Neustart ist keine Tastatur offen.
- [ ] Ebenso `:crashloop` (danach wie bisher den Absturz-Schutz prüfen): nirgends bleibt eine Tastatur offen.
- [ ] RootD starten, aus einer anderen App zurückkehren, Home drücken: die Tastatur öffnet sich nie von selbst, nur nach Tipp in die Befehlszeile oder ins Suchfeld.

## 0.1.1

- [ ] Drawer: auf dem Startbildschirm langsam nach oben wischen: der Drawer kommt vom unteren Rand und folgt dem Finger ab den ersten Millimetern; die Startseite blendet im selben Maß aus. Nach mehr als etwa 7 mm loslassen: er läuft von dort aus ganz auf; nach weniger: er fällt zurück. Kurz und schnell nach oben schnippen öffnet ihn ebenfalls. Hochziehen und am Ende schnell nach unten zurückwischen: er fällt zurück.
- [ ] Drawer: Tipp auf den Pfeil öffnet ihn spürbar schneller als in 0.1.0; Zurück, Home, Start einer App und Ziehen nach unten schließen ihn ebenso schnell, ohne Sprung. Beim ersten Öffnen nach einem Neustart sind die Symbole sofort da (ICONS an). Nach unten wischen öffnet weiter die Benachrichtigungen, langer Druck weiter das Homemenü; Hochwischen, das auf einem Dock-Feld, einer Statuskachel oder der Befehlszeile beginnt, öffnet weiter den Drawer. Tastatur offen, dann hochwischen: die Tastatur geht zu.
- [ ] Homemenü, `[wallpaper]`: öffnet direkt Nothings Hintergrundbild-Auswahl, ohne vorherige Auswahlliste.
- [ ] Symbole: TeleClinic zeigt im Drawer die Scheibe schwach und das Zeichen darin deutlich; das PewDiePie-Symbol zeigt Gesicht und Haare statt einer vollen Fläche. Einfarbige Symbole (z. B. weiße Logos) sehen aus wie vorher.
- [ ] Dock: langer Druck auf ein Feld, ohne loszulassen seitlich ziehen: das Feld wird etwas größer, folgt dem Finger, das Gerät vibriert beim Anheben, die anderen Felder rücken zur Seite, sobald es ihre Mitte überquert; Loslassen legt es dort ab, die Reihenfolge bleibt nach einem Neustart und steht so auch in den Einstellungen. Dabei öffnen sich weder Drawer noch Benachrichtigungen noch Homemenü. Langer Druck ohne Ziehen zeigt wie bisher `[from dock]`.
- [ ] Dock: `[from dock]` offen, dann irgendwo anders tippen (freie Fläche, Statuskachel, Befehlszeile, anderes Dock-Feld) oder wischen, Zurück oder Home drücken: das Feld schließt sich. Ein Tipp auf ein anderes Dock-Feld startet diese App dabei normal. Tipp auf `[from dock]` selbst entfernt die App wie bisher.
- [ ] Drawer, langer Druck auf eine App, `[to dock]` bzw. `[from dock]`, `[hide]` bzw. `[show]`: das Aktionsfeld schließt sich danach, der Drawer bleibt offen.

## 0.3.0

Eine Liste in der Reihenfolge, in der getestet wird: Einrichtung, Kachel, Liste, Start, Terminal, Anheften, `[all N]`, neues Projekt, Fehlerfälle, dann alles aus 0.2.0.

**Einrichtung**

- [ ] In Termux `bash ~/rootd/termux/install.sh` ausführen: lauter `ok:`-Zeilen, am Ende `fertig: RootD kann Claude-Sitzungen anzeigen und starten.`; danach gibt es `~/.local/bin/rootd-claude`.
- [ ] `allow-external-apps = true` steht in `~/.termux/termux.properties`. Danach Termux **öffnen** und in seinem Fenster `termux-reload-settings` ausführen: Termux liest die Einstellung nur mit offenem Fenster neu ein. Nie „Beenden erzwingen“ – das beendet alle laufenden Claude-Sitzungen.
- [ ] Erster Start von 0.3.0 (Update über 0.2.0 oder frische Installation, Termux installiert): die Abfrage „Befehle in Termux ausführen“ erscheint, bei einer frischen Installation zusammen mit den anderen Abfragen. Bei späteren Starts kommt sie nicht wieder von selbst.
- [ ] (Nur einmal, dann erlauben) Die Abfrage verweigern: RootD läuft normal weiter (Seiten, Widgets, Drawer, Dock, Befehlszeile, Einstellungen), kein Absturz, auch nicht beim Zurückkehren auf den Startbildschirm.

**Kachel**

- [ ] Vorab, wichtig: Die Kachel `claude` schaltet sich beim Update einmal selbst ein (dritte Kachelreihe). Über die Kachel entscheiden (behalten oder in `settings → tiles` abschalten), **bevor** Seite 1 bearbeitet wird: eine Bearbeitung speichert die verschobene Anordnung.

- [ ] Nach dem Update steht auf dem Startbildschirm eine siebte Kachel `claude` als letzte Kachel (dritte Reihe). Die sechs übrigen Kacheln, ihre Reihenfolge und Einstellungen sind unverändert; `claude` lässt sich in den Einstellungen unter `tiles` aus- und wieder einschalten und sortieren und bleibt nach einem Neustart so.
- [ ] Die Kachel zeigt `idle`, mit laufenden Sitzungen `N run` (z. B. `3 run`), ohne Termux-Berechtigung `setup`.
- [ ] Wartet eine Sitzung auf eine Antwort, zeigt die Kachel `1 wait` statt `N run`; wartet keine, wieder `N run`.

**Liste**

- [ ] Tipp auf die Kachel klappt die Liste über dem Dock auf (so breit wie das Dock, Dock und Befehlszeile bleiben frei, der Rest ist abgedunkelt); oben `> claude` und `close`, darunter bis zu sechs Zeilen, dann `[+ new project]` `[all N]`. Die Tastatur geht dabei nicht auf.
- [ ] `:c` und `:claude` in der Befehlszeile öffnen dieselbe Liste, die Befehlszeile ist danach leer.
- [ ] Einträge heißen wie in der eigenen Liste: „Akahana Anime-Opening (alt)“, „973 the human“ und „RootD Launcher“ stehen so in der Liste (nicht „Anime opening“, „973-the-human“, „Nothing widget builder“), auch wenn sie laufen. Unter `[all N]` findet der Filter sie auch unter dem Namen aus der Claude-App.
- [ ] Eine wartende Sitzung zeigt `waiting` (Akzentfarbe) und steht ganz oben, vor den anderen laufenden; die Kachel zeigt `1 wait`.
- [ ] (Erst `bash ~/rootd/termux/install.sh` noch einmal ausführen: neues Skript.) Eine fertige Hintergrund-Sitzung (Zug beendet, keine Frage offen) zeigt `idle` (blass) und zählt auf der Kachel nicht als `run`; erst eine echte Rückfrage (Erlaubnis, Eingabe) zeigt `waiting` und `1 wait`.
- [ ] Eine laufende Sitzung zeigt den aktuellen Namen aus Claude (z. B. „Dead Drop App“, in der Claude-App umbenannt in „flipper zero handy funktionen“: die Zeile zeigt „flipper zero handy funktionen“).
- [ ] Ein angeheftetes Projekt (z. B. Sanctumd), in dessen Ordner mehrere Sitzungen laufen: die Zeile zeigt `running` (oder `idle`, wenn alle ihren Zug beendet haben), und `waiting`, sobald irgendeine davon wartet (nicht nur die erste).
- [ ] Liste ein, zwei Minuten offen lassen: die Zeitangaben laufen mit (aus `now` wird `1m`, aus `59m` wird `1h`), ohne dass man die Liste neu öffnet.
- [ ] Tipp daneben (auch auf Dock oder Befehlszeile), `close`, Zurück und Home schließen die Liste; Home schließt sie, ohne die Seite zu wechseln. In einer anderen App und zurück: die Liste ist zu. `close` (bzw. später `back`) reagiert auch auf einen Tipp knapp links neben dem Wort.
- [ ] Bei offener Liste: kein Seitenwechsel, kein Drawer-Wischen, kein Homemenü durch Wischen oder langen Druck neben der Liste.

**Start**

- [ ] Tipp auf eine Zeile: die Claude-App kommt sofort nach vorne, die Sitzung erscheint dort nach ein paar Sekunden; beim Zurückkommen ist die Liste zu.
- [ ] Eine laufende Zeile zeigt `running` (Akzentfarbe); Tipp darauf (oder auf eine `waiting`-Zeile) öffnet nur die Claude-App und startet nichts. Auf eine nicht laufende Zeile tippen, sofort Home, Liste wieder öffnen: die Zeile zeigt `starting`, ein Tipp darauf tut nichts; in `claude agents` nur eine Sitzung.
- [ ] Eine aus der Liste fortgesetzte Sitzung erscheint in der Claude-App unter ihrem Namen (nicht als unbenannte oder zweite Sitzung).
- [ ] Eine Sitzung, die noch nie benutzt wurde (Zeile `new`; so eine Zeile gibt es nur, wenn in `~/.claude-sessions` eine Sitzung steht, die nie gespeichert wurde, sonst diesen Punkt und die anderen mit `new` auslassen): Tipp lässt die Liste offen, zeigt in der Zeile sofort `[terminal]` `[pin]` (kein langer Druck nötig) und in der Befehlszeile `never used: long press, terminal`.
- [ ] Eine aus RootD gestartete Sitzung, ohne dass ein Termux-Fenster offen ist: nach 10 Minuten läuft sie noch (Claude-App bzw. `claude agents`).
- [ ] Flugmodus an, Tipp auf eine gespeicherte (nicht laufende) Zeile, 40 s warten, noch einmal tippen: `claude agents` zeigt danach höchstens einen Eintrag für diese Sitzung (schlägt der Start ohne Netz sofort fehl, steht zweimal `claude not started` da und es gibt keinen Eintrag; auch das ist richtig). (Dauert ein Start länger als 30 s, steht in der Befehlszeile `still starting, check the list`.)

**Terminal**

- [ ] Langer Druck auf eine Zeile: statt der Zeit stehen `[terminal]` `[pin]` in der Zeile (bei einer im Hintergrund laufenden Zeile `[terminal]` `[stop]` `[pin]`, siehe unten); beim Loslassen startet nichts. `[terminal]` öffnet Termux mit der Sitzung, die Liste ist zu.
- [ ] `[terminal]` nacheinander auf: eine im Hintergrund laufende Sitzung (Termux hängt sich an sie an), eine in einem anderen Termux-Fenster laufende (Termux zeigt eine Zeile `rootd-claude: this session is open in another terminal`, nichts startet), eine gespeicherte nicht laufende (Claude öffnet sie) und eine `new`-Zeile (Claude startet sie neu unter ihrer ID).
- [ ] Tipp auf eine nicht laufende Zeile, sofort Home, Liste öffnen, langer Druck auf die Zeile (`starting`), `[terminal]`: in der Befehlszeile `still starting`, Termux öffnet nichts.

**Beenden (`[stop]`)**

Nur mit einer Sitzung testen, die beendet werden darf (z. B. vorher über die Liste eine gespeicherte Sitzung im Hintergrund starten).

- [ ] Langer Druck auf eine im Hintergrund laufende Zeile (`running`, `idle` oder `waiting`): in der Zeile stehen `[terminal]` `[stop]` `[pin]`, in dieser Reihenfolge, alles ohne seitliches Wischen sichtbar.
- [ ] `[stop]` antippen (keine Rückfrage): die Knöpfe gehen weg, die Zeile zeigt `stopping`, die Liste bleibt offen. Ein Tipp auf die Zeile währenddessen tut nichts. Nach ein paar Sekunden zeigt die Zeile statt `stopping` die Zeitangabe (z. B. `now`; eine angeheftete Zeile zeigt `pinned`), die Kachel zählt eine Sitzung weniger (`N run`), in `claude agents` fehlt sie; in der Befehlszeile erscheint dabei nichts.
- [ ] Danach Tipp auf dieselbe Zeile: die Claude-App kommt nach vorne und setzt dasselbe Gespräch fort (der bisherige Verlauf ist da, keine neue leere Sitzung).
- [ ] Gleich nach dem ersten `[stop]` (Liste noch offen) eine zweite Hintergrund-Sitzung beenden: geht genauso, ohne die Liste neu zu öffnen.
- [ ] Eine Sitzung, die in einem Termux-Fenster läuft (`[terminal]` oder Termux-Widget): langer Druck zeigt nur `[terminal]` `[pin]`, kein `[stop]`.
- [ ] Eine Zeile, die gerade `starting` zeigt (Tipp, sofort Home, Liste öffnen): langer Druck zeigt kein `[stop]`.
- [ ] Ein angeheftetes Projekt, in dessen Ordner mehrere Sitzungen gleichzeitig laufen: langer Druck zeigt kein `[stop]`. Achtung: Läuft dort genau eine Hintergrund-Sitzung, zeigt die Projektzeile `[stop]` und beendet diese eine echte Sitzung. Zum Ausprobieren nur eine Wegwerf-Sitzung nehmen.

**Anheften**

- [ ] `[pin]` schiebt die Zeile nach oben (unter die laufenden), die Liste bleibt offen, die Knöpfe gehen weg und die Zeile zeigt `pinned`. Langer Druck zeigt jetzt `[unpin]`; `[unpin]` stellt die Zeile zurück zwischen die zuletzt benutzten (eine Projektzeile wie Sanctumd bleibt in der Liste) und lässt sich wieder anheften.
- [ ] Einstellungen: zwischen `home` und `system` steht die Zeile `claude` mit `N pinned`. Aufgeklappt: die angehefteten Einträge mit Namen und `[unpin]`; `unpin` wirkt sofort (Zeile weg, `N pinned` stimmt, in der Claude-Liste nicht mehr oben, aber noch da). Darunter `folders` mit den Projektordnern (anfangs `~/sanctumd`, `~/glyphsmith`, `~/flaresmith`), je mit `[remove]`; `remove` wirkt sofort, die Projektzeile fehlt in der Claude-Liste, sobald sie neu geladen ist. Darunter `ready` (bzw. die fehlende Sache in Rot) mit `[check]`; `[check]` zeigt kurz `checking…`.
- [ ] Einstellungen → `claude` direkt nach dem Start von RootD, ohne die Liste geöffnet zu haben (Kachel aus): `not checked`; nach `[check]` `ready`.

**`[all N]` und Suche**

- [ ] `[all N]` zeigt alle Sitzungen (die Zahl N stimmt), das Feld reicht bis unter die Statusleiste, die Liste scrollt; oben steht `back` statt `close`. Unten die Zeile `> filter`; die Tastatur geht erst beim Antippen der Zeile auf. Mit offener Tastatur liegt die Filterzeile direkt über der Tastatur, die Liste darüber bleibt sichtbar. Der Filter findet per Teilwort (Groß/Klein egal, auch über den Ordnernamen); nichts gefunden: `no match`.
- [ ] Der Filter findet eine umbenannte laufende Sitzung auch über ihren alten Namen aus `~/.claude-sessions` (z. B. `dead drop` findet „flipper zero handy funktionen“).
- [ ] In `[all N]` und im Formular: Zurück bzw. `back` führt zur kurzen Liste, ein zweites Zurück schließt sie; Home schließt sofort, auch bei offener Tastatur (Tastatur und Liste sind weg, die Seite bleibt).
- [ ] In `[all N]` verhalten sich die Zeilen wie in der kurzen Liste (Tipp startet und öffnet die Claude-App, langer Druck `[terminal]` `[pin]`). Mit dem Finger auf einer Zeile seitlich wischen startet nichts; nach oben/unten wischen scrollt nur.

**Neues Projekt**

- [ ] `[+ new project]` einmal mit leerer Beschreibung anlegen: geht, Claude bekommt `Ich erzähle dir gleich mehr.` als erste Nachricht.
- [ ] `[+ new project]`: Felder `name` und `what is it about`, darunter `[create]` `[cancel]`; die Tastatur geht erst beim Antippen eines Feldes auf, und dann sind beide Felder und die Knöpfe über der Tastatur zu sehen. `[create]` mit leerem Namen oder nur `///`: das Namensfeld wird rot mit `name needs letters or digits`, sonst passiert nichts.
- [ ] Sehr langer Name (über 100 Buchstaben): `[create]` markiert das Namensfeld rot mit `name is too long`, es wird nichts angelegt.
- [ ] Schriftgröße in den Android-Einstellungen auf 130 % (oder größer), Formular öffnen, Tastatur auf: passt es nicht, scrollt es im Feld; `[create]` und `[cancel]` sind durch Scrollen erreichbar, nichts ist abgeschnitten, nichts muss seitlich gewischt werden. Danach Schriftgröße zurückstellen.
- [ ] Neues Projekt mit dem Namen `Test "x" | y` und einer Beschreibung anlegen: der Knopf zeigt `creating…` (ein zweiter Tipp tut nichts, die beiden Felder lassen sich nicht ändern), dann kommt die Claude-App nach vorne, die Liste ist zu. Ordner `~/test-x-y` existiert, `~/.claude-sessions` hat eine neue Zeile dafür, in der Claude-App läuft die Sitzung mit der Beschreibung in der ersten Nachricht.
- [ ] Gleicher Name noch einmal: unter dem Namensfeld steht `a folder with that name exists`, das Formular bleibt mit dem Text stehen, nichts wird doppelt angelegt (kein zweiter Ordner, keine zweite Zeile in `~/.claude-sessions`); in der Befehlszeile erscheint dazu nichts.
- [ ] Neues Projekt anlegen und während `creating…` Zurück (oder Home) drücken: das Projekt wird trotzdem angelegt, die Claude-App öffnet sich nicht; in der Befehlszeile steht kurz `project created`. Dasselbe mit einem schon vorhandenen Namen: `a folder with that name exists` in der Befehlszeile.

**Fehlerfälle**

- [ ] Ohne Termux-Berechtigung: erste Zeile `! termux permission missing` mit `[grant]`; `[grant]` fragt die Berechtigung ab, danach lädt die Liste.
- [ ] Termux-Berechtigung einmal verweigert, dann `[grant]`: die Abfrage kommt noch einmal (nicht die Einstellungen). Dort wieder verweigern (Android fragt danach nicht mehr), dann `[grant]`: sofort, ohne Abfrage, öffnet sich die App-Seite von RootD in den Systemeinstellungen; die Berechtigung dort erlauben und zurück: die Liste lädt ohne weiteres Zutun (die Kachel zeigt nicht mehr `setup`). Nach dem Beantworten einer Abfrage öffnet sich nie von selbst die Einstellungsseite.
- [ ] Fehlt `allow-external-apps` (bzw. hat Termux die Einstellung noch nicht neu gelesen): die Zeile lautet `! termux: open termux, run termux-reload-settings`. Termux öffnen, dort `termux-reload-settings` ausführen, zurück: die Liste lädt. (Nicht „Beenden erzwingen“.)
- [ ] Termux antwortet nicht: `! termux did not answer` mit `[retry]`; die alten Zeilen stehen darunter (ohne `running`) und sind benutzbar.
- [ ] Neustart des Handys, Termux **nicht** öffnen: entweder lädt die Liste einfach (Android lässt den Start zu, auch gut), oder die Kachel zeigt `setup` und die Liste `! open termux once` ohne Knopf. Im zweiten Fall Termux öffnen, zurück auf den Startbildschirm: die Liste lädt ohne Tipp, die Kachel zeigt wieder `idle`/`N run`.
- [ ] Skript weg (`mv ~/.local/bin/rootd-claude ~/rootd-claude.bak`), Liste öffnen: `! run termux/install.sh in termux`. Zurückholen (`mv ~/rootd-claude.bak ~/.local/bin/rootd-claude`), Liste schließen und neu öffnen (hier gibt es kein `[retry]`): sie lädt.
- [ ] (Nur wenn ohnehin zur Hand) Fehlt in Termux `jq`, `claude` oder `flock`: die Zeile lautet `! claude, jq or flock missing in termux`, nicht `run termux/install.sh in termux`.
- [ ] Claude-App deinstalliert (nur wenn ohnehin zur Hand): Tipp auf eine Zeile zeigt `claude app not found`, die Sitzung startet trotzdem.
- [ ] Start schlägt fehl – nur eine Projektzeile ergibt `folder is gone`: Liste öffnen, in Termux den Ordner eines aufgeführten Projekts umbenennen (z. B. `mv ~/flaresmith ~/flaresmith.x`), Liste öffnen und sofort, bevor sie neu geladen ist, auf die Projektzeile tippen; danach zurückbenennen. Ein paar Sekunden später, auch wenn schon die Claude-App vorne ist, steht beim Zurückkommen in der Befehlszeile die Meldung (z. B. `folder is gone`).
- [ ] Zwei verschiedene Meldungen kurz hintereinander: `[+ new project]` mit einem vorhandenen Namen (z. B. `sanctumd`), `[create]`, sofort Zurück, sofort auf eine `new`-Zeile tippen: `a folder with that name exists` und `never used: long press, terminal` erscheinen nacheinander in der Befehlszeile, je etwa zwei Sekunden, keine wird übersprungen. (Gleiche Meldungen direkt hintereinander erscheinen nur einmal.)

**Alles aus 0.2.0 geht noch**

- [ ] Seiten: seitlich wischen, Seite 1 mit den Statuskacheln, Seiten entstehen und verschwinden von selbst; die Zeilen füllen die Seite wie bisher (mit der dritten Kachelreihe auf Seite 1 entsprechend weniger).
- [ ] Widgets: `[+ widget]` im Homemenü, Widget platzieren, im Bearbeiten-Modus ziehen, Größe ändern, `remove`; alle Widgets laden nach einem Neustart.
- [ ] Drawer: Hochwischen öffnet ihn, Suche, langer Druck auf eine App (Info, Deinstallieren, Dock, Startseite, Verbergen); Ziehen nach unten schließt ihn.
- [ ] Dock: Apps starten, langer Druck und seitlich ziehen sortiert um, `[from dock]`.
- [ ] Befehlszeile: App-Suche, Websuche, `:settings`.
- [ ] Absturzschutz mit später Termux-Antwort (Kachel `claude` an): RootD läuft schon länger als 10 s. `:crash` eingeben, dann Home (RootD startet frisch). Möglichst schnell (am besten innerhalb von 2 s, spätestens nach 10 s) nach dem Erscheinen des Startbildschirms noch einmal `:crash` eingeben, 20 s warten, Home: RootD startet mit `widgets paused` und `[load widgets]`.
- [ ] `:crashloop`: der Absturzschutz greift wie in 0.2.0 (Rückfall auf den Nothing-Launcher, Benachrichtigung `rootd crashed` mit `[retry rootd]`; danach startet RootD mit `widgets paused` und `[load widgets]`); nirgends bleibt eine Tastatur offen. Danach läuft auch die Claude-Liste wieder.

## 0.2.0

Ein Durchgang von oben nach unten, etwa zehn Minuten. Widgets zuerst, weil davon auf dem Gerät noch nichts
gesehen wurde. Ein „einfaches“ Widget ist eins ohne Einrichtungsbildschirm (z. B. eine Uhr oder eine
Sanctumd-Kachel ohne Auswahl). Die Widgets aus dem Nothing-Launcher müssen einmal neu platziert werden
(Android lässt keinen Launcher das Layout eines anderen übernehmen).

### Widget-Liste

- [ ] Langer Druck auf eine freie Stelle: das Homemenü zeigt `[+ widget] [+ app] [wallpaper] [settings]` in dieser Reihenfolge.
- [ ] `[+ widget]`: über den ganzen Bildschirm oben `widgets`, darunter je App **eine** gefüllte Zeile (etwa so hoch wie ein Dock-Feld, kleine Abstände dazwischen), alphabetisch nach App-Namen (Groß-/Kleinschreibung egal): links ein gezeichneter Pfeil nach rechts, das eingefärbte Symbol (wenn die App im Drawer ist), der Name, rechts blass die Anzahl (`3 widgets`). Beim Öffnen ist alles zu; die Liste ist kurz.
- [ ] Tipp auf eine App-Zeile: sie klappt in etwa 150 ms ohne Nachfedern auf (Pfeil zeigt nach unten), darunter je Widget ein gefülltes Feld mit Namen und rechts der Größe in Zellen (z. B. `2×2`), alphabetisch; die Zeile rollt nach oben, ihre Widgets sind zu sehen (auch bei einer App ganz unten in der Liste). Tipp auf eine andere App: die erste klappt zu, die neue auf. Tipp auf die offene Zeile: sie klappt zu.
- [ ] Eine App mit nur **einem** Widget hat keinen Pfeil: ihre Zeile zeigt nach dem App-Namen blass den Namen des Widgets und rechts seine Größe; ein Tipp fügt es direkt hinzu (kein zweiter Tipp).
- [ ] Zurück oder Home schließen die Liste in einem Schritt, egal was aufgeklappt ist; nichts wird hinzugefügt.
- [ ] Zweimal schnell hintereinander auf Widgets tippen: es kommt nur ein Dialog bzw. ein Widget.

### Widget hinzufügen

- [ ] Einfaches Widget antippen: die Liste schließt sich sofort. Beim allerersten Mal fragt Android, ob RootD Widgets anlegen darf. **Erlauben** (am besten „immer erlauben“): das Widget erscheint auf der aktuellen Seite an der ersten freien Stelle, in der Größe, die die Liste angezeigt hat; ist die Seite voll, auf einer neuen Seite, und die Ansicht springt dorthin. Kein Bearbeiten-Modus danach.
- [ ] Größe: ein 1×1-Widget ist so groß wie im Nothing-Launcher (etwa so breit wie ein Dock-Feld plus Rand, nicht deutlich kleiner). Ebenso ein 2×3-Widget: gleiche Breite und Höhe wie im Nothing-Launcher. Der Inhalt füllt das Widget bis an seinen Rand (kein zusätzlicher innerer Rand) und passt zur Größe (nichts abgeschnitten oder winzig).
- [ ] Systemdialog **ablehnen** (anderes Widget wählen, im Dialog abbrechen bzw. Zurück): nichts wird hinzugefügt, die Ansicht bleibt auf der Seite; kein leeres Feld, kein `widget unavailable`. Erneut versuchen und erlauben: klappt.
- [ ] Widget mit Einrichtungsbildschirm (Sanctumd-Verknüpfungs-Widget): der Einrichtungsbildschirm öffnet sich. **Abschließen**: das Widget erscheint mit der gewählten Verknüpfung. Nochmal, aber mit **Zurück abbrechen**: nichts wird hinzugefügt, RootD steht auf der Seite von vorher.
- [ ] Home während des Systemdialogs bzw. des Einrichtungsbildschirms: beides verschwindet, nichts wird hinzugefügt; ein neuer Versuch klappt gleich danach.
- [ ] Wenn erreichbar: während Dialog oder Einrichtung offen sind, den Dunkelmodus umschalten; danach erlauben bzw. abschließen: das Widget wird trotzdem hinzugefügt; abbrechen: nichts.

### Widgets benutzen

- [ ] Knöpfe im Widget lösen genau einmal pro Tipp aus. Eine Liste im Widget (Kalender-Agenda, Aufgaben) scrollt hoch und runter, ohne dass Drawer, Benachrichtigungen oder Seitenwechsel kommen.
- [ ] Auf einem Widget ohne Liste: seitlich wischen wechselt die Seite (nach einem kurzen Stück Weg folgt sie dem Finger), hoch öffnet den Drawer, runter die Benachrichtigungen. Auf einem Listen-Widget wechselt seitliches Wischen ebenfalls die Seite.
- [ ] App-Update eines Widgets (Play Store): das Widget zeigt danach wieder seinen Inhalt, ohne Neustart von RootD.

### Bearbeiten: Widgets

- [ ] Langer Druck auf ein Widget (auch auf eine Liste oder einen Knopf, Finger still): Vibration, Bearbeiten-Modus mit diesem Widget ausgewählt (Akzentrahmen genau am sichtbaren Rand des Widgets), der Knopf darunter löst nicht aus. Lässt es seine Größe ändern, sitzen kleine Akzent-Quadrate mittig auf den Kanten (nur in den erlaubten Richtungen). Gleich weiterziehen: das Widget folgt dem Finger als es selbst (kein Platzhalter).
- [ ] Im Bearbeiten-Modus reagiert kein Widget auf Tipps oder Wischen (Tipp wählt nur aus); nach `done` funktionieren die Knöpfe wieder.
- [ ] Verschieben auf freie Zellen: es liegt dort; auf belegte: rot, springt zurück. Der Bearbeiten-Modus bleibt danach an.
- [ ] Größe ändern: ein Quadrat ziehen: die Zellen der neuen Größe leuchten in Akzentfarbe, nur diese Kante bewegt sich; loslassen: neue Größe, der Inhalt wird passend neu gezeichnet. Nie kleiner oder größer als das Widget erlaubt; in ein anderes Element hinein oder über den Rasterrand: rot, nichts ändert sich.
- [ ] Kleines 1×1-Widget: aus der Mitte ziehen verschiebt, an einem Quadrat ziehen ändert die Größe.
- [ ] Einziges Element auf Seite 1 an den rechten Rand ziehen und halten: Seite 2 erscheint, loslassen legt es dort ab; Seite 1 bleibt leer erhalten (zurückwischen geht, Home führt nach Ende des Bearbeiten-Modus auf die leere Seite 1). Ebenso mit einem Widget über alle vier Spalten: Finger an den Rand, Seite 2 erscheint.
- [ ] `+ widget` im Bearbeiten-Modus öffnet dieselbe Liste; ein gewähltes Widget landet auf der bearbeiteten Seite (bzw. einer neuen, die Ansicht springt hin) und ist danach ausgewählt. Zurück in der Liste führt zurück in den Bearbeiten-Modus. Dort im Systemdialog abgelehnt bzw. in der Einrichtung abgebrochen: Bearbeiten-Modus wieder an, nichts ausgewählt.
- [ ] Widget auswählen, `remove`: es ist weg, der Bearbeiten-Modus schließt sich von selbst. Danach dasselbe Widget neu hinzufügen: kommt sauber wieder.

### Neustart, Deinstallieren, Absturz

- [ ] RootD in den App-Einstellungen beenden („Beenden erzwingen“), dann Home: alle Widgets und Apps stehen an derselben Stelle in derselben Größe und zeigen ihren Inhalt.
- [ ] Die App eines Widgets deinstallieren, während RootD läuft: das Widget verschwindet (war es das Einzige auf der letzten Seite, auch die Seite).
- [ ] RootD beenden („Beenden erzwingen“), dann die App eines Widgets deinstallieren, dann Home: das Widget ist weg, kein `widget unavailable`-Feld bleibt stehen.
- [ ] Zeigt ein Widget `widget unavailable` mit `remove`: RootD läuft weiter; `remove` entfernt es (auch ohne Bearbeiten-Modus), langer Druck darauf startet den Bearbeiten-Modus.
- [ ] `:crash` in der Befehlszeile (mehr als 10 s nach dem Start von RootD): der Nothing-Launcher öffnet sich wie in 0.1.1; danach Home: RootD startet frisch und zeigt die Widgets.

### Seiten und Apps

- [ ] Seitlich wischen: ohne Elemente gibt es nur Seite 1; liegt etwas auf Seite 2, folgt die Seite dem Finger, Schnippen wechselt; langsam losgelassen nach mehr als einem Achtel der Breite blättert es weiter, weniger springt zurück. Statuskacheln nur auf Seite 1 (wandern mit weg), Dock und Befehlszeile bleiben stehen. Kein Pfeil unter der Befehlszeile.
- [ ] Auf jeder Seite: hoch = Drawer (folgt dem Finger), runter = Benachrichtigungen, langer Druck auf freie Stelle = Homemenü. Schräg wischen: nur eines passiert, je nach anfangs überwiegender Richtung.
- [ ] `[+ app]` im Homemenü: App-Liste im Drawer-Look, Suche unten; Tipp legt die App auf die erste freie Zelle der aktuellen Seite und schließt die Liste. Zurück oder Home schließen ohne Hinzufügen.
- [ ] Drawer, langer Druck auf eine App: alle fünf Aktionen ohne Wischen sichtbar (`[info]`, `[uninstall]`, `[to dock]`/`[from dock]`, `[to home]`, `[hide]`; seit 0.5.0 erscheint eine versteckte App im Drawer nicht mehr, `[show]` gibt es nur noch in `settings → drawer → hidden apps`; bei Bedarf zwei Zeilen). `[to home]`: Aktionsfeld und Drawer schließen sich, die Seite, auf der die App gelandet ist, wird angezeigt. `[to dock]`/`[hide]`: nur das Aktionsfeld schließt sich.
- [ ] Aussehen: eine App auf der Fläche hat das gefüllte Feld wie im Dock, eingefärbtes Symbol, Namen darunter (zu lange enden mit …), mittig in ihrer Zelle; vier Spalten mit gleichem Rand links und rechts. Tipp startet sie.
- [ ] Seite voll: weiter Apps hinzufügen: die nächste landet auf einer neuen Seite, die angezeigt wird.
- [ ] Home auf Seite 2 (nichts offen): zurück auf Seite 1. Home bei offenem Drawer/Menü/Einstellungen/Liste/Bearbeiten-Modus: schließt nur, die Seite bleibt. Auf Seite 2 eine App starten, dann Home: Seite 2 bleibt.
- [ ] Statuskacheln in den Einstellungen ab- oder zuschalten: das Raster auf Seite 1 beginnt direkt darunter; was keinen Platz mehr hat, wandert auf die nächste freie Stelle, nichts überlappt Kacheln oder Dock.
- [ ] Startkarte (nur solange RootD nicht Standard-Startbildschirm ist): liegt über dem Raster, bleibt antippbar; beim Erscheinen/Verschwinden verrutscht nichts.
- [ ] Eine App auf der Fläche deinstallieren: sie verschwindet; war sie das Einzige auf der letzten Seite, auch die Seite.

### Bearbeiten: Apps

- [ ] Langer Druck auf eine App auf der Fläche: Vibration, Akzentrahmen, Hintergrund etwas dunkler, das ganze Raster als einzelne Felder (waagerechte und senkrechte Linien, auf Seite 1 erst unter den Kacheln). Statt Dock und Befehlszeile das Feld `edit page N` mit `+ widget`, `remove`, `done` (gefüllt), genau an deren Platz; nichts verrutscht, die Tastatur ist zu. Die App startet beim Loslassen nicht.
- [ ] Gleich weiterziehen: die App folgt dem Finger genau, die Zelle darunter leuchtet; Loslassen auf freier Zelle: sie liegt dort (auch nach Neustart). Auf belegter Zelle: rot, springt schnell zurück.
- [ ] Im Bearbeiten-Modus: eine App ohne langen Druck ziehen: folgt sofort; Tipp auf eine andere wählt sie aus (startet nicht); Tipp auf freie Stelle hebt die Auswahl auf, `remove` wird blass, das Feld bleibt.
- [ ] Am rechten Rand halten: nach etwa einer halben Sekunde nächste Seite, hinter der letzten genau eine neue leere (`edit page N` zählt mit). Dort ablegen: die Seite bleibt; sonst ist sie danach weg. Auf einer anderen Seite auf belegte Zelle fallen lassen: die App fliegt zurück, die Ansicht steht danach genau auf ihrer Seite (nicht halb zwischen zwei), gleich danach lässt sich wieder antippen und ziehen.
- [ ] Während des Ziehens Home drücken: die App liegt wieder auf ihrem alten Platz; die Ansicht steht auf einer ganzen Seite.
- [ ] Beenden: `done`, Zurück, Home (Seite bleibt) und Wechsel in eine andere App. Danach funktioniert alles wie vorher (Apps starten, Dock, `[from dock]`, Befehlszeile, Drawer, Homemenü); die Tastatur öffnet sich nicht von selbst. Im Bearbeiten-Modus öffnet Hochwischen den Drawer nicht, langer Druck auf freie Stelle nicht das Homemenü; seitlich wischen wechselt die Seite.
- [ ] Dock leer: im Bearbeiten-Modus nur eine Zeile `+ widget`, `remove`, `done` in Höhe der Befehlszeile (ohne `edit page N`); die unterste Rasterzeile ist ganz sichtbar und bedienbar.
- [ ] Dock: langer Druck und seitlich ziehen sortiert wie bisher um, die Seite wechselt dabei nicht; `[from dock]` wie bisher.

### Einstellungen

- [ ] Einstellungen: zwischen `drawer` und `system` die Zeile `home`; aufgeklappt zeigt sie `pages: N · items: M` (stimmt mit der Fläche überein).
- [ ] `[reset home layout]` antippen: der Knopf wird rot zu `[really reset?]`, sonst passiert nichts. Nochmal antippen: die Zeile zeigt `pages: 1 · items: 0`, die Einstellungen bleiben offen. Zurück (ein Tipp): die Fläche ist leer, nur Seite 1. Danach ein Widget neu hinzufügen: klappt.
- [ ] Tastatur: nach Neustart, Rückkehr aus einer App, Home und dem Schließen der App- oder Widget-Liste öffnet sie sich nie von selbst.

### Task 7

Einstellungen in aufklappbaren Bereichen:

- [ ] Homemenü → `[settings]`: oben `> settings` mit `[close]`, darunter sechs gefüllte Zeilen `theme`, `tiles`, `dock`, `drawer`, `home`, `system`, alle zu (Pfeil nach rechts), mit kleinem Stand rechts: Palettenname (z. B. `japan neon`), `6 shown`, `4 apps`, `icons, tinted`, `2 pages, 7 items`, `home app, v0.2.0`. Die Werte stimmen mit dem Handy überein. Aussehen wie der Entwurf (`mockup-settings.png`).
- [ ] Tipp irgendwo auf eine Zeile (auch rechts auf den Stand): sie klappt in höchstens einem kurzen Moment ohne Nachfedern auf, der Pfeil zeigt nach unten, der Stand rechts verschwindet, der Inhalt steht gefüllt direkt darunter, die Zeile rollt nach oben. Tipp auf eine andere Zeile: die erste klappt zu, die neue auf. Tipp auf die offene Zeile: sie klappt zu.
- [ ] Einen Wert ändern (Kachel aus, Palette wechseln, Regler ziehen): der Bereich bleibt offen. Danach zuklappen: der Stand rechts ist schon neu (z. B. `5 shown`, neuer Palettenname).
- [ ] Zurück (ein Tipp), egal welcher Bereich offen ist: Einstellungen zu. Wieder öffnen: alles zu.
- [ ] Kurzer Weg: Einstellungen öffnen → `theme` → Palette antippen (3 Tipps), die Farben wechseln sofort. In keinem Bereich muss seitlich gewischt werden.

Inhalt der Bereiche wie bisher:

- [ ] `theme`: Palettenliste wie bisher, die aktive mit `> `.
- [ ] `tiles`: Schalter, `↑`/`↓` und `OPACITY`-Regler wirken wie bisher auf die Kacheln.
- [ ] `dock`: Liste mit `↑`/`↓`/`x` wie bisher; Dock leer: `dock empty`, Stand `empty`.
- [ ] `drawer`: `ICONS` und `TINT ICONS` wie bisher, `hidden apps` mit `[show]`; Icons aus: Stand `list`.
- [ ] `home`: `pages: N · items: M` und `[reset home layout]` → `[really reset?]` (rot). Nichts tun: nach etwa 4 s wieder `[reset home layout]`. Nochmal armieren und dann woanders tippen (anderer Bereich, Rollen, leere Stelle): wieder `[reset home layout]`, nichts gelöscht. Armieren und gleich nochmal tippen: die Fläche ist leer, die Einstellungen bleiben offen.
- [ ] `system`: `[set as home app]` (blass, wenn schon Home-App), `fallback: …`, `[last crash]` klappt den Text auf und rollt ihn ins Bild, `rootd 0.2.0`. Stand `not home app, v0.2.0`, wenn RootD nicht Home-App ist.

Hintergrund (`theme` → unter der Palettenliste `background`):

- [ ] Drei Knöpfe `[preset]`, `[OLED black]`, `[anthracite]` in einer Zeile, alle ganz lesbar; der gewählte gefüllt in Akzentfarbe. Darunter ein kurzer erklärender Satz.
- [ ] Ein schwarzes Sanctumd-Widget neben eine Statuskachel legen. `preset`: alles wie bisher (Palettenfarben).
- [ ] `OLED black`: Einstellungen echt schwarz, die Zeilen knapp darüber (wie vorher). Drawer, App-Liste (`[+ app]`) und Widget-Liste (`[+ widget]`) echt schwarz, ihre Zeilen knapp darüber. Die Akzentfarbe bleibt. Stand `theme`: `<palette>, oled`.
- [ ] OLED black + opacity 100 %: Kacheln, Dock und Befehlszeile sind so schwarz wie ein schwarzes Widget daneben. Ebenso schwarz: Apps auf der Fläche, Feld `edit page N`, Home-App-Karte, Homemenü, das `[from dock]`-Feld und `widget unavailable`. Bei kleinerer Deckkraft scheint das Hintergrundbild durch. Ein gehobenes Dock-Symbol und die Knöpfe bleiben erkennbar.
- [ ] `anthracite`: überall neutrales Dunkelgrau statt Palettenfarbe, Akzent bleibt; Stand `<palette>, anthracite`.
- [ ] Bei `OLED black` die Palette wechseln: der Hintergrund bleibt schwarz, nur der Akzent wechselt. App neu starten (oder Handy neu starten): `OLED black` ist noch gewählt.

Kleine Korrekturen:

- [ ] Bearbeiten-Modus mit ausgewählter App: Tipp auf freie Stelle hebt nur die Auswahl auf. Nochmal Tipp auf freie Stelle (nichts ausgewählt): der Bearbeiten-Modus endet (Dock und Befehlszeile wieder da). Seitlich wischen oder eine App ziehen und loslassen beendet ihn nicht; Tipps auf das Feld `edit page N` (auch neben die Knöpfe) beenden ihn nicht.
- [ ] `[reset home layout]` mit Widgets auf der Fläche: danach ein Widget neu hinzufügen klappt; nach einem Neustart tauchen keine alten Widgets wieder auf.
- [ ] Widgets nach dem Zurückkehren auf eine Seite oder nach Rückkehr aus einer App: kein kurzes Neuladen/Flackern; nach Größe ändern passt sich das Widget wie bisher an.

Raster füllt die Höhe:

- [ ] Seite 2 (Widget-Seite): die erste Rasterzeile beginnt direkt unter der Statusleiste, die letzte endet knapp über dem Dock; kein leerer Streifen oben oder unten. Im Bearbeiten-Modus sind es auf diesem Handy 8 Zeilen.
- [ ] Seite 1: die erste Zeile beginnt direkt unter den Kacheln, die letzte endet knapp über dem Dock.
- [ ] Dock leer: die letzte Zeile endet knapp über der Befehlszeile.
- [ ] Bestehende Widgets und Apps bleiben in ihrer Zelle (die unteren stehen jetzt eine Zeile über dem Dock, bis man sie in die neue Zeile zieht).
- [ ] Ziehen: das Leuchtfeld liegt genau unter dem Element; Ablegen landet dort. Größe ändern: die Kante des Widgets folgt dem Griff, die Vorschau passt zu den Rasterlinien.
- [ ] `[+ widget]`: die Größen in der Liste (z. B. `2×3`) passen zu dem, was nach dem Hinzufügen belegt wird.

### Abschlusskorrekturen

- [ ] Ein Video in einer App im Querformat ansehen, dabei Home drücken: RootD kommt im Hochformat, jedes Element steht in seiner Zelle wie vorher (nichts verrutscht, auch nicht nach einem Neustart).
- [ ] Widgets auf Seite 1 und 2 liegen. `:crashloop` in der Befehlszeile: der Nothing-Launcher übernimmt wie in 0.1.1, die Benachrichtigung `rootd crashed` kommt. `[retry rootd]` antippen: RootD startet, jedes Widget zeigt `widget paused` mit `remove`, über dem Dock steht `widgets paused after a crash` mit `[load widgets]`; kein Raster-Feld ist dauerhaft verdeckt (die Zeile liegt wie die Startkarte darüber). Ein Tipp auf `[load widgets]`: alle Widgets zeigen wieder ihren Inhalt, die Zeile ist weg. Nochmal: nach `[retry rootd]` ein pausiertes Widget mit einem Tipp auf `remove` entfernen: es ist weg, die anderen bleiben pausiert, bis `[load widgets]` getippt wird. Während pausiert: `[+ widget]` fügt ein neues Widget hinzu, und es zeigt sofort seinen Inhalt.
- [ ] Nach dem Neustart über `[retry rootd]` RootD mehr als 10 s laufen lassen, dann „Beenden erzwingen“ und Home: die Widgets laden normal, keine Zeile `widgets paused after a crash`.
- [ ] Statuskacheln: in einer Kachelzeile alle drei Kacheln an, Seite 1 hat Elemente in der untersten Zeile. Eine vierte Kachel zuschalten (Seite 1 wird eine Zeile kürzer): die Elemente der letzten Zeile rücken auf freie Felder. Ohne etwas zu bearbeiten die Kachel wieder abschalten: alles steht wieder genau am alten Platz.
- [ ] Bearbeiten-Modus auf Seite 1: Tipp auf eine Statuskachel öffnet weder Uhr noch Kalender noch sonst etwas; er wirkt wie ein Tipp auf eine freie Stelle (Auswahl weg, ohne Auswahl Bearbeiten-Modus aus). Die Kacheln sehen dabei unverändert aus.
- [ ] Widget aus dem Homemenü hinzufügen, das nicht hinzugefügt werden kann (z. B. die App des Widgets während der Liste deinstallieren, dann antippen): in der Befehlszeile steht kurz `widget not added`, wie `app not found`, und verschwindet von selbst. Im Systemdialog mit Zurück abbrechen oder die Einrichtung abbrechen: keine Meldung.
- [ ] `layout.json` kaputt (nur wenn ohnehin per `adb` zur Hand, sonst überspringen): eine leere `layout.json` und Neustart: die Fläche ist leer, aber in `files/` liegt nach der ersten Bearbeitung `layout.json.bad`; die Widget-Ids sind nicht freigegeben (nach Zurückkopieren der alten Datei zeigen die Widgets wieder ihren Inhalt).

## 0.4.0

Eine Liste in der Reihenfolge, in der getestet wird: die Nachrichtenseite öffnen und schließen, Kopf und Laden, Themen, Liste und Artikel, Bilder, die Einstellungen, dann alles, was aus 0.3.0 gleich bleiben muss, zum Schluss die Sonderfälle (ohne Netz, nach einem Absturz). RootD ist dafür Standard-Start-App, das Netz ist an, wo nichts anderes steht.

**Seite öffnen und schließen**

- [ ] Auf Seite 1 nach rechts ziehen und loslassen: die Nachrichtenseite öffnet sich und bleibt offen.
- [ ] Nachrichtenseite schließen; sobald Seite 1 wieder steht, lange auf eine freie Stelle drücken: das Menü öffnet sich.
- [ ] Auf Seite 1, nichts offen: nach rechts wischen. Die Nachrichtenseite zieht mit dem Finger von links herein, Seite 1 rutscht nach rechts weg. Loslassen nach mehr als einem Achtel (oder schnell wischen): die Seite geht ganz auf. Weniger und langsam: sie geht wieder zu. Ebenso beim Schließen.
- [ ] Hoch wischen mit leicht seitlichem Anfang öffnet den Drawer und blättert nicht.
- [ ] In der Liste eines Widgets (z. B. Kalender, Mail) hoch und runter scrollen blättert nicht; erst ein deutlich seitlicher Wisch über das Widget blättert.
- [ ] Ein langsamer, sehr kurzer seitlicher Wisch quer über ein Widget (weniger als ein Achtel der Breite, also unter knapp 1 cm) blättert nicht. Ab etwa 1 cm blättert auch ein langsamer Wisch – das ist gewollt.
- [ ] Kurzer schneller Daumenwisch von der rechten Bildschirmhälfte nach rechts (nur ein paar Zentimeter, am Ende fast stehen bleiben, auch quer über ein Widget) blättert jedes Mal (Seite 2 → 1); auf Seite 1 öffnet derselbe Wisch die Nachrichten. Ein langsamer Wisch über ein Achtel der Breite blättert ebenso. Hin und zurück ziehen (erst ein Stück, dann zurück zum Anfang) lässt alles, wie es war.
- [ ] Beim Hereinziehen verblasst das Dock langsam und ist ab der Hälfte weg, nicht plötzlich.
- [ ] Auf der offenen Nachrichtenseite nach links wischen, auch mitten auf der Liste: sie schließt sich mit dem Finger, Seite 1 kommt zurück.
- [ ] Zurück auf der Nachrichtenseite führt auf Seite 1. Home auf der Nachrichtenseite führt auf Seite 1, die Befehlszeile ist leer.
- [ ] `:news` auf Seite 1 und auf Seite 2 öffnet die Nachrichtenseite. Zurück landet danach auf Seite 1, auch wenn vorher Seite 2 offen war.
- [ ] Auf der Nachrichtenseite sind kein Dock und keine Karte „als Startbildschirm“ zu sehen; die Befehlszeile steht an ihrem Platz. Die Liste endet über der Befehlszeile, keine Meldung liegt dahinter; die letzte Meldung lässt sich ganz über die Befehlszeile scrollen, auch bei offener Tastatur. Meldungen und Themen-Knöpfe sind undurchsichtig, auch wenn die Kacheln durchscheinen.
- [ ] Die Befehlszeile auf der Nachrichtenseite antippen: die Tastatur geht auf, die Zeile steht über der Tastatur, die App-Suche findet Apps und startet sie. `:settings` öffnet die Einstellungen, Zurück führt wieder auf die Nachrichtenseite. Die Tastatur geht nie von selbst auf.
- [ ] `:c` auf der Nachrichtenseite: der Claude-Bereich erscheint über der Seite, direkt über der Befehlszeile. Zurück schließt ihn, die Nachrichtenseite ist noch da.
- [ ] Auf der Nachrichtenseite nach oben oder unten wischen: nur die Liste scrollt, es kommen weder der Drawer noch die Benachrichtigungen. Ein langer Druck auf eine leere Stelle öffnet kein Homemenü.
- [ ] Auf der Nachrichtenseite eine App über die Befehlszeile starten, dann Home: Seite 1 erscheint, nicht die Nachrichtenseite. Ebenso nach Bildschirm aus und wieder an.
- [ ] Auf der Nachrichtenseite eine App über die Befehlszeile starten und in dieser App mit Zurück wieder zu RootD gehen: Seite 1 steht sofort da; man sieht die Nachrichtenseite nicht erst hinausgleiten.

**Kopf und Laden**

- [ ] Der Kopf zeigt `> news`, rechts `updated HH:MM` mit der Uhrzeit des letzten Stands. Ein Tipp darauf zeigt `loading…`, danach eine neue Uhrzeit.
- [ ] Die Seite schließen und innerhalb von 15 Minuten wieder öffnen: der Kopf zeigt dieselbe Uhrzeit, und es wird nicht neu geladen; es blitzt auch kein `loading…` auf. Nach mehr als 15 Minuten öffnen: kurz `loading…`, dann eine neue Uhrzeit.
- [ ] Am Anfang der Liste deutlich nach unten ziehen: die Liste geht ein Stück mit, der Kopf zeigt `loading…`, dann eine neue Uhrzeit. Es erscheint kein Kreis-Symbol, und einmal Ziehen löst nur ein Laden aus.
- [ ] Nach dem Herunterziehen steht die neueste Meldung oben, wenn die Liste vorher ganz oben war. Ist die Liste weiter unten und wird über den Kopf neu geladen, bleibt sie an ihrer Stelle.
- [ ] Auf der Nachrichtenseite einen Artikel antippen und im Browser vorher eine halbe Minute warten. Dann aus dem Browser heraus in den Systemeinstellungen bei RootD den Datenverbrauch ansehen und die Zahl merken, dann einige Minuten im Browser lesen und noch einmal nachsehen: die Zahl ist gleich geblieben (während der Browser vorne ist, lädt RootD weder Meldungen noch Bilder).

**Themen**

- [ ] Die Themenzeile `[all] [lokal] [polizei] …` bricht in eine zweite Zeile um und scrollt nicht seitlich.
- [ ] Ein Tipp auf `[tech]` zeigt nur Tech-Meldungen, `[tech]` ist umrandet hervorgehoben. Ist die Liste vorher etwas gescrollt, wechselt das Thema trotzdem beim ersten Tipp, und die Liste beginnt oben.
- [ ] RootD neu starten (in den Systemeinstellungen „Beenden erzwingen“, dann Home) und die Seite öffnen: `[tech]` ist noch gewählt.

**Liste und Artikel**

- [ ] Jede Meldung zeigt in einer gedimmten Zeile links die Quelle und rechts das Alter, darunter die Schlagzeile: lange Überschriften stehen ganz da (bis sechs Zeilen), das Bild bleibt oben rechts. Zwischen den Meldungen sind 8 dp Abstand, die Seitenränder sind dieselben wie bei den Statuskacheln.
- [ ] 20-mal mit schrägem Daumen scrollen, langsam und schnell, auch schräg nach rechts oben oder rechts unten: die Liste folgt jedes Mal.
- [ ] Ein Tipp auf eine Meldung öffnet den Artikel im Browser. Zurück im Browser führt wieder auf die Nachrichtenseite an dieselbe Stelle der Liste, auch nach mehreren Minuten Lesen. Ein schneller Doppeltipp öffnet den Artikel nur einmal.
- [ ] Einen Artikel öffnen und im Browser Home drücken: Seite 1 steht sofort da; man sieht die Nachrichtenseite nicht erst hinausgleiten.
- [ ] Auf einer Meldung kurz waagerecht nach rechts wischen: es öffnet sich nichts.
- [ ] Finger eine Sekunde auf einer Meldung liegen lassen, dann nach oben ziehen: die Liste scrollt.
- [ ] Dasselbe in der Lücke zwischen zwei Meldungen beginnen: Finger eine Sekunde liegen lassen, dann nach oben ziehen: die Liste scrollt.
- [ ] Finger eine Sekunde auf einer Meldung liegen lassen und loslassen: es öffnet sich nichts. Ein kurzer Tipp öffnet den Artikel, und die Meldung wird dabei kurz hervorgehoben; beim Scrollen blitzen die Meldungen nicht auf.
- [ ] Mit zwei Fingern gleichzeitig auf eine Meldung tippen: es öffnet sich nichts.
- [ ] Ebenso auf einem Themen-Knopf und auf der Uhrzeit im Kopf kurz seitlich wischen: das Thema wechselt nicht, es wird nicht neu geladen. Ein normaler Tipp wirkt weiter beim ersten Mal.
- [ ] Unter `[lokal]` nach einer Meldung suchen, die Ruhr Nachrichten und Hellweger Anzeiger beide bringen (oft dieselbe Schlagzeile): sie steht nur einmal in der Liste.
- [ ] Viele Artikel von Ruhr Nachrichten und Hellweger Anzeiger liegen hinter einer Bezahlschranke. Ein Tipp darauf öffnet trotzdem die Seite im Browser; was der Browser dann zeigt (Anmeldung oder Abo-Hinweis), kommt von der Zeitung und ist kein Fehler von RootD.

**Bilder**

- [ ] Die oberste Meldung zeigt, wenn sie ein eigenes Bild hat, dieses groß über die Breite und in echten Farben. Die übrigen Meldungen mit Bild zeigen rechts ein quadratisches Bild.
- [ ] Beim Scrollen erscheinen die Bilder der neu sichtbaren Zeilen und blenden kurz ein. Zeilen ohne Bild sind reine Textzeilen über die volle Breite; es bleiben keine grauen Kästen stehen.
- [ ] Unter `[polizei]` zeigt eine Polizeimeldung ohne eigenes Bild rechts das Behördenlogo ganz sichtbar auf weißem Grund (ein breiter Streifen in der Mitte des Quadrats), nie groß oben.
- [ ] Eine Quelle ohne Bilder (zum Beispiel eine eigene Quelle) zeigt rechts ihr Logo oder das Symbol ihrer Webseite, eingepasst auf weißem Grund. Gibt es keins, ist die Zeile eine Textzeile.
- [ ] Eine Zeile springt beim Laden höchstens einmal (vom Platzhalter zum Bild oder vom Platzhalter zur Textzeile) und flackert beim Hoch- und Zurückscrollen nicht wieder um.
- [ ] Schnell weit hinunter und wieder hinauf scrollen: die Liste bleibt flüssig, RootD stürzt nicht ab.
- [ ] Die Nachrichtenseite mit Bildern ansehen, schließen. In den Systemeinstellungen bei RootD den Cache leeren, Flugmodus an, die Seite wieder öffnen: wo ein Bild war, steht das Logo der Quelle oder eine Textzeile, kein leerer grauer Kasten. Flugmodus aus, die Seite schließen und wieder öffnen: die eigenen Bilder sind wieder da, jede Zeile ändert dabei höchstens einmal ihre Form.
- [ ] Ein Thema antippen, dessen neueste Meldung unter `[all]` schon als kleines Bild zu sehen war: oben erscheint das große Bild scharf, kein gestreckter Ausschnitt.
- [ ] Die Einstellungen über der offenen Nachrichtenseite öffnen: währenddessen laden keine Bilder; danach geht es weiter.
- [ ] Nach langem Scrollen über alle Themen in den Systemeinstellungen nachsehen (Apps, RootD, Speicher): der Cache bleibt unter etwa 30 MB.
- [ ] In den Systemeinstellungen bei RootD den Cache leeren und ohne Neustart zur Nachrichtenseite zurückkehren: die Bilder laden wieder.
- [ ] Nach einer Stunde mit anderen Apps zu RootD zurückkehren und die Nachrichtenseite öffnen: sie funktioniert, die Bilder laden wieder.

**Einstellungen, Bereich `news`**

- [ ] `:settings`: der Bereich `news` steht zwischen `claude` und `system`, zugeklappt steht rechts `21 sources`. Das Öffnen der Einstellungen und des Bereichs lädt nichts; der Kopf der Nachrichtenseite zeigt danach dieselbe Uhrzeit wie vorher.
- [ ] Den Bereich `news` öffnen: oben der Schalter `NEWS PAGE`, darunter die Quellen unter gedimmten Themenzeilen in der Reihenfolge `lokal`, `polizei`, `welt`, `tech`, `android`, `ai`, `hardware`, `games`. Jede Zeile zeigt den Namen, darunter gedimmt die Adresse der Seite (zum Beispiel `tagesschau.de`) und rechts `[on]`. Nichts scrollt seitlich, die Liste scrollt mit den Einstellungen (kein zweiter Scrollbereich).
- [ ] Eine Quelle (zum Beispiel `golem`) irgendwo auf ihrer Zeile antippen: sofort `[off]`, die Liste springt nicht und klappt nicht zu. Ein zweiter Tipp: wieder `[on]`. Unter der Liste erscheint `[reset sources]`, sobald eine Quelle aus ist.
- [ ] Eine Quelle ausschalten, die Einstellungen schließen und die Nachrichtenseite öffnen: ihre Meldungen sind sofort weg, ohne Herunterziehen. Wieder einschalten: ihre Meldungen kommen ohne Herunterziehen zurück (kurz `loading…`).
- [ ] Alle Quellen eines Themas (zum Beispiel `polizei`) ausschalten: in den Einstellungen bleibt die Themenzeile stehen, auf der Nachrichtenseite verschwindet der Knopf `[polizei]`.
- [ ] Alle Quellen ausschalten: die Nachrichtenseite zeigt `no sources enabled` und darunter `settings > news`. Danach mit `[reset sources]` (siehe unten) alles wieder einschalten.

**Eigene Quelle mit `[+ feed]`**

- [ ] `[+ feed]` antippen: an seiner Stelle erscheinen `name`, die Themen-Knöpfe, `topic`, `address` sowie `[add]` und `[cancel]`. Die Tastatur geht nicht von selbst auf, das Formular rollt ins Bild.
- [ ] In ein Feld tippen: die Tastatur geht auf, das Feld steht über der Tastatur, auch das unterste (`address`). Die Liste rollt einmal, wenn die Tastatur steht, und ruckelt nicht, während sie aufgeht. „Weiter“ auf der Tastatur springt von `name` zu `topic` zu `address`.
- [ ] Den Themen-Knopf `[tech]` antippen: im Feld `topic` steht `tech`, der Knopf ist gefüllt. Freier Text (zum Beispiel `kamen`) geht auch.
- [ ] Zurück bei offenem Formular schließt nur das Formular, die Einstellungen bleiben offen; noch einmal Zurück schließt die Einstellungen. `[cancel]` schließt das Formular ebenso.
- [ ] Ein Feld leer lassen und `[add]` tippen: es erscheint `name, topic and address needed`, der eingegebene Text bleibt stehen.
- [ ] Name `tagesschau 2`, Thema `welt`, Adresse `https://www.tagesschau.de/index~rss2.xml`, dann `[add]`: es erscheint `already in the list`, ohne dass etwas geladen wird.
- [ ] Adresse `ftp://example.org/feed`: es erscheint `address must start with https://`.
- [ ] Thema `all` (mit gültigem Namen und gültiger Adresse): es erscheint `topic all is taken`, kein `checking…`.
- [ ] Adresse einer normalen Webseite (zum Beispiel `https://www.kamen.de`): kurz `checking…`, die Felder sind gesperrt und ein zweiter Tipp auf `[add]` tut nichts; dann `not a feed`. Das Formular bleibt mit seinem Text offen.
- [ ] Adresse `https://gibt-es-nicht.example.invalid/feed`: `checking…`, dann `not reachable`.
- [ ] Die Nachrichtenseite herunterziehen und sofort `:settings` öffnen und mit `[+ feed]` eine echte Feed-Adresse prüfen lassen (zum Beispiel die aus dem nächsten Punkt): `checking…` steht höchstens etwa 10 Sekunden da, auch wenn oben noch `loading…` steht.
- [ ] Name `heise security`, Thema `tech`, Adresse `www.heise.de/security/rss/news-atom.xml` (ohne `https://`), dann `[add]`: `checking…`, dann schließt sich das Formular von selbst. Die Quelle steht unter `tech` am Ende, mit `heise.de`, `[on]` und `[remove]`. Die Nachrichtenseite zeigt ihre Meldungen ohne Herunterziehen, unter `[tech]` und unter `[all]`.
- [ ] Eine echte Feed-Adresse eintragen, `[add]` und sofort `[cancel]` tippen: das Formular ist zu, und die Quelle taucht auch nach einigen Sekunden nicht in der Liste auf.
- [ ] Eine eigene Quelle mit neuem Thema (zum Beispiel `kamen`) hinzufügen: in den Einstellungen steht eine eigene Themenzeile `kamen` am Ende, auf der Nachrichtenseite ein Knopf `[kamen]` am Ende der Themenzeile.
- [ ] `[remove]` an einer eigenen Quelle: sie ist sofort weg (keine Rückfrage), ihre Meldungen verschwinden von der Seite.

**`[reset sources]` und der Schalter `NEWS PAGE`**

- [ ] Eine eigene Quelle anlegen und eine Startquelle ausschalten. `[reset sources]` einmal antippen: der Knopf heißt jetzt `[tap again to reset]` (rot) und nach 3 Sekunden wieder `[reset sources]`; es passiert nichts. Einmal antippen und dann irgendwo anders in den Einstellungen tippen: sofort wieder `[reset sources]`. Zweimal kurz hintereinander: alle 21 Startquellen sind an, die eigene Quelle ist weg, der Knopf verschwindet.
- [ ] Den Schalter `NEWS PAGE` ausschalten: der zugeklappte Bereich zeigt `off`. Die Einstellungen schließen und auf Seite 1 nach rechts wischen: es passiert nichts. `:news` meldet `news page is off`.
- [ ] Die Nachrichtenseite öffnen, gleich herunterziehen (`loading…`), sofort `:settings` öffnen und `NEWS PAGE` ausschalten: die Seite ist zu, kein `loading…` bleibt hängen. Wieder einschalten: die Seite lässt sich öffnen, der gespeicherte Stand ist noch da.

**Was aus 0.3.0 gleich bleiben muss**

- [ ] Seitenwechsel: auf Seite 1 nach links wischen führt auf Seite 2; auf Seite 2 nach rechts führt auf Seite 1 (nicht auf die Nachrichtenseite). Erst ein weiterer Wisch nach rechts auf Seite 1 öffnet sie.
- [ ] Auf Seite 2 (und 3) nach rechts wischen, gleich nachdem man von Seite 1 dorthin gewischt hat: die Seite folgt dem Finger wie gewohnt, nichts von der Nachrichtenseite erscheint.
- [ ] Hochwischen auf Seite 1 und 2 öffnet den Drawer wie bisher, Herunterwischen die Benachrichtigungen.
- [ ] Ein langer Druck auf eine freie Stelle öffnet das Homemenü. Bei offenem Homemenü nach rechts wischen: keine Nachrichtenseite.
- [ ] Bearbeiten-Modus auf Seite 1 (langer Druck auf ein Element): nach rechts wischen öffnet nicht die Nachrichtenseite. Ein Element an den rechten Rand ziehen wechselt die Seite wie bisher, an den linken Rand von Seite 2 zurück auf Seite 1.
- [ ] Bearbeiten-Modus auf Seite 1: ein Element an den linken Rand ziehen: keine Nachrichtenseite, außer dem Ziehen passiert nichts.
- [ ] Die Claude-Kachel antippen (der Bereich ist offen), dann nach rechts wischen: keine Nachrichtenseite. Den Drawer halb hochziehen und seitlich bewegen: keine Nachrichtenseite.
- [ ] Auf Seite 1 in einem Zug nach rechts und gleich wieder nach links wischen: Seite 1 bleibt stehen (die Nachrichtenseite geht kurz auf und wieder zu). Das ist ein gewollter Unterschied zu 0.3.0: dieser Zug führt nicht mehr auf Seite 2.
- [ ] Die Befehlszeile antippen (die Tastatur ist offen), dann auf Seite 1 nach rechts wischen: die Nachrichtenseite öffnet sich, die Befehlszeile bleibt über der Tastatur bedienbar.
- [ ] Ein Dock-Symbol lange drücken (`[from dock]`), dann nach rechts wischen: das Feld schließt sich, die Nachrichtenseite öffnet sich. Nach dem Schließen ist das Dock wieder da.
- [ ] Eine Statuskachel (Wetter, Claude) reagiert auf Seite 1 weiter auf einen Tipp.
- [ ] Ein Widget, das selbst seitlich scrollt, behält auf Seite 1 seine Geste (nur prüfen, wenn so ein Widget vorhanden ist).
- [ ] Nur wenn TalkBack ohnehin benutzt wird: auf der offenen Nachrichtenseite liest TalkBack nichts von Seite 1 vor (keine Kacheln, keine Widgets).

**Doppeltipp sperrt**

- [ ] Erster Doppeltipp auf eine freie Stelle von Seite 1: die Bedienungshilfen von Android öffnen sich, ohne Rückfrage. Dort „RootD lock“ einschalten; Android zeigt dabei einen eigenen Warnhinweis, den man einmal bestätigt (meldet Android „eingeschränkte Einstellung“: App-Infos von RootD, ⋮, „eingeschränkte Einstellungen zulassen“, dann noch einmal). Zurück zu RootD.
- [ ] Doppeltipp auf eine freie Stelle von Seite 1 und Seite 2: das Display geht aus, das Handy ist gesperrt. Der Fingerabdruck entsperrt danach wie gewohnt (keine PIN erzwungen).
- [ ] Doppeltipp auf ein Widget, eine Statuskachel mit eigener Funktion (zum Beispiel Wetter oder Claude), das Dock und die Befehlszeile: es wird nicht gesperrt. Die RAM-Kachel hat keine eigene Funktion und zählt wie die freie Fläche.
- [ ] Doppeltipp im Bearbeiten-Modus, bei offenem Homemenü, offenem `[from dock]`-Feld, Drawer, Einstellungen oder Claude-Bereich und auf der Nachrichtenseite: es wird nicht gesperrt.
- [ ] Bearbeiten-Modus, Auswahl aufheben, dann Doppeltipp auf eine freie Stelle: der Bearbeiten-Modus endet, das Handy bleibt an. Ebenso mit Auswahl viermal schnell tippen: die Auswahl geht weg, der Modus endet, das Handy bleibt an.
- [ ] Nach einem Absturz oder „Beenden erzwingen“ kann der erste Doppeltipp noch einmal die Einstellungsseite öffnen; steht „RootD lock“ dort auf aus, wieder einschalten.
- [ ] Ein einzelner Tipp und der lange Druck auf eine freie Stelle wirken wie vorher: der lange Druck öffnet das Homemenü, ein Doppeltipp öffnet es nie und wechselt keine Seite. Im Bearbeiten-Modus hebt ein Tipp auf eine freie Stelle die Auswahl sofort auf (keine spürbare Verzögerung).
- [ ] `:settings`, Bereich `home`, Schalter `DOUBLE TAP LOCKS` aus: ein Doppeltipp tut nichts. Wieder an: er sperrt.

**Sonderfälle**

- [ ] Flugmodus an und die Nachrichtenseite öffnen: der gespeicherte Stand bleibt stehen. Nach dem Herunterziehen zeigt der Kopf `offline HH:MM` mit der Uhrzeit des Stands; es erscheint kein Fehlerdialog. Schon geladene Bilder kommen aus dem Speicher, die übrigen Zeilen werden zu Textzeilen, es bleiben keine grauen Kästen.
- [ ] Flugmodus an lassen, RootD per „Beenden erzwingen“ beenden, Home drücken und die Nachrichtenseite öffnen: wieder derselbe gespeicherte Stand, der Kopf zeigt `offline` mit der Uhrzeit des Stands.
- [ ] Noch im Flugmodus die Seite mehrmals schließen und öffnen: geladen wird höchstens alle 15 Minuten einmal (der Kopf zeigt nicht jedes Mal `loading…`).
- [ ] Flugmodus an, die Nachrichtenseite öffnen (Meldungen mit eigenem Bild zeigen das Logo ihrer Quelle oder sind Textzeilen), dann Flugmodus aus. Jetzt die Seite schließen und innerhalb weniger Minuten wieder öffnen (genauso: herunterziehen, oder einen Artikel öffnen und zurückkehren): die Zeilen stehen zuerst genau wie vorher da, dann zeigen Meldungen mit eigenem Bild ihr Bild. Jede Zeile ändert dabei höchstens einmal ihre Form. Nach dem Herunterziehen laden auch die Meldungen neu. Gegenprobe: bleibt der Flugmodus an, ändert sich beim Schließen und Öffnen nichts Sichtbares (die oberste Zeile mit Logo bleibt eine Zeile mit kleinem Bild).
- [ ] Sicherer Start: RootD läuft schon länger als 10 Sekunden. `:crash` eingeben, dann Home (RootD startet frisch). Möglichst schnell (spätestens 10 Sekunden nach dem Erscheinen des Startbildschirms) noch einmal `:crash` eingeben, 20 Sekunden warten, Home: RootD startet mit `widgets paused after a crash`. Jetzt die Nachrichtenseite öffnen: die Zeile `widgets paused after a crash` bleibt sichtbar, die Seite zeigt den gespeicherten Stand und lädt nichts von selbst (der Kopf zeigt keine neue Uhrzeit). Herunterziehen lädt.
- [ ] Im sicheren Start zeigt die Nachrichtenseite zuerst nur Textzeilen, keine leeren Bildkästen. Nach `[load widgets]` erscheinen die Bilder. Liegen keine Widgets auf den Seiten, kommen die Bilder etwa 10 Sekunden nach dem Start (Seite offen) von selbst.
- [ ] Im sicheren Start mit pausierten Widgets diese Widgets entfernen (die Zeile `[load widgets]` verschwindet), die Nachrichtenseite offen lassen: nach wenigen Sekunden kommen die Bilder.
- [ ] Sicherer Start wie oben, dann `[load widgets]` tippen (oder ohne Widgets auf den Seiten 10 Sekunden warten). Die Nachrichtenseite schließen und nach mehr als 15 Minuten wieder öffnen: kurz `loading…`, dann eine neue Uhrzeit im Kopf, ohne Herunterziehen; die Bilder laden.

Nebenbei beobachten (lässt sich nicht gezielt herbeiführen): Antwortet eine einzelne Quelle einmal nicht, bleiben ihre alten Meldungen stehen, die anderen Quellen werden trotzdem neu geladen, und es erscheint keine Fehlermeldung. Eine eigene Quelle mit einer toten Adresse lässt sich dafür nicht anlegen, weil `[+ feed]` die Adresse beim Hinzufügen prüft und `not reachable` meldet.

## 0.4.1

Vorher in Termux `bash ~/rootd/termux/install.sh` laufen lassen (neues Skript mit `folders`).

- [ ] Claude-Liste: die Kachel `claude` antippen. Die Liste ist spürbar schneller da als in 0.4.0 (beim zweiten Öffnen, wenn die Titel schon gemerkt sind); Titel und Reihenfolge sind dieselben wie vorher.
- [ ] Namen mit Leerzeichen: in `~/.claude-sessions` vor und hinter einen Namen ein Leerzeichen setzen. In der Liste steht der Name ohne die Leerzeichen; nach einem Tipp auf die Zeile heißt die Sitzung in der Claude-App genauso (ohne Leerzeichen). Danach die Zeile wieder zurücksetzen.
- [ ] Langer Druck auf eine laufende Hintergrund-Sitzung: zwischen `[terminal]`, `[stop]` und `[pin]` sind die Abstände gleich groß; der Titel steht einzeilig davor und endet bei Platzmangel mit `…`, die Knöpfe werden nicht gequetscht.
- [ ] Sicherer Start ohne Widgets auf den Seiten (wie im Abschnitt 0.4.0), die Nachrichtenseite gleich öffnen und offen lassen: nach etwa 10 Sekunden kommen die Bilder, und wenn der letzte Abruf älter als 15 Minuten ist, zeigt der Kopf kurz `loading…` und dann eine neue Uhrzeit, ohne Herunterziehen.
- [ ] `[+ folder]` klappt die Ordner aus dem Termux-Home auf, ein Tipp fügt hinzu und klappt zu; der Ordner steht danach in der Liste und als Zeile im Claude-Bereich. Ein zweiter Tipp auf `[+ folder]` klappt ohne Hinzufügen zu.
- [ ] Im Feld `filter` ein paar Buchstaben tippen: die Ordnerliste wird sofort kürzer; ein Tipp auf einen Ordner fügt ihn hinzu, die Liste klappt zu und das Feld ist wieder leer.
- [ ] Akku zeigt ein kleines, blasses % (beim Laden `% +`); Speicher zeigt den freien Platz in GB (kleines, blasses `gb`), ungefähr wie „frei“ in den Android-Einstellungen unter Speicher. RAM zeigt weiter den freien Arbeitsspeicher, jetzt als Zahl mit kleinem `gb` (kein %: RAM hatte nie einen Prozentwert).
- [ ] Meldungen, deren Überschrift mit ‚Anzeige:' beginnt, erscheinen nicht; mit `hide ads` aus erscheinen sie wieder (`settings → news`).

## 0.5.0

Eine Liste in der Reihenfolge zum Durchgehen, etwa 25–30 Minuten.

- [ ] Vorher einmal in Termux: `bash ~/rootd/termux/install.sh` (legt `rootd-sys` neben `rootd-claude`; meldet `fehlt: termux-wifi-enable`, falls Termux:API fehlt).

**Achtung:** `:call` mit einem Kontaktnamen ruft wirklich an (einen Kontakt mit der eigenen Zweitnummer oder Mailbox nehmen, gleich auflegen); eine getippte Nummer öffnet nur die Wähltaste und wählt nie. `:wifi restart` (ausgeschrieben, Enter) trennt kurz das WLAN (währenddessen nichts laden, kein WLAN-Anruf). `:r` und `:call ma` schreiben nur ins Feld; erst das zweite Enter handelt.

**Wie in 0.4.1**
- [ ] `spo` + Enter öffnet Spotify wie immer.
- [ ] Ein Wort ohne jeden Treffer + Enter öffnet die Websuche.
- [ ] `:settings`, `:claude` und `:news` öffnen wie in 0.4.1.
- [ ] Startseiten-Gesten bei geschlossener Tastatur: langer Druck auf eine freie Stelle öffnet das Menü, Doppeltipp auf eine freie Stelle sperrt.
- [ ] Dasselbe, während `ma` getippt ist und die Treffer zu sehen sind: langer Druck auf eine freie Stelle öffnet weiter das Menü, Doppeltipp auf eine freie Stelle sperrt weiter.
- [ ] `:spike` gibt es nicht mehr: `:spike` zeigt keine Zeile, Enter leert nur das Feld.

**Verknüpfungen der Apps in der Befehlszeile**
- [ ] `ma` zeigt Apps, deren Name mit `ma` beginnt (oder ein Wort darin) oder `ma` enthält, zuerst, darunter Chats mit `whatsapp chat` rechts (klein, blass); rechts neben jeder App steht `app`. Sonst sieht die Trefferliste aus wie in 0.4.1 (`▸` vor dem obersten Treffer).
- [ ] `engel` (eine Person, die in WhatsApp, Nachrichten, Kontakte und Telefon vorkommt): oben steht der WhatsApp-Chat (`whatsapp chat`, Enter öffnet ihn), darunter die Kontaktzeile (`call`), dann `messages chat`; keine App steht zweimal da.
- [ ] Versteckte Apps sind ganz raus (ändert 0.4.1): im Drawer `[hide]` auf einer App, dann ihren Namen im Drawer-Suchfeld und in der Befehlszeile tippen: sie erscheint nirgends, Enter startet sie nicht (ohne andere Treffer: Websuche), auch nicht unter `+ app` im Startbildschirm-Menü. Lag sie im Dock, geht sie dort weiter. Zurück holt sie `settings → drawer → hidden apps` → `[show]`.
- [ ] `enge` (mit Apps wie MeinMagenta oder NextDNS Manager, die nur über verstreute Buchstaben passen): oben der WhatsApp-Chat „Engel“, dann `call`, erst danach diese Apps; Enter öffnet den Chat. `spo` zeigt Spotify weiter vor einem Chat „Sport“.
- [ ] Ein Tipp auf einen Chat öffnet genau diesen Chat.
- [ ] `pla` + Enter öffnet weiter den Play Store, auch wenn später ein Ziel `fahrplan` heißt.
- [ ] Ein Wort, das zufällig einen Chat-Namen trifft (aber keine App), öffnet mit Enter diesen Chat statt der Websuche. Für die Websuche dann `:web <wort>`. Bitte sagen, ob das im Alltag stört.
- [ ] `:sc` gibt es nicht mehr: `:sc` + Enter leert nur die Zeile.

**„Zum Startbildschirm hinzufügen“**
- [ ] In Chrome eine Seite öffnen, Menü → „Zum Startbildschirm hinzufügen“ → „Hinzufügen“: unten erscheint etwa 1,5 Sekunden `added: <name>`, Chrome bleibt vorn, RootDs Startseite kommt **nicht** nach vorn. Ein Tipp oder Zurück schließt die Zeile sofort.
- [ ] Dasselbe mit derselben Seite noch einmal: `already there: <name>`.
- [ ] In den Kontakten oder in WhatsApp (Chat → Menü → „Verknüpfung hinzufügen“): `added: …`.
- [ ] Zwei Seiten sehr schnell nacheinander hinzufügen (innerhalb einer Sekunde): die erste sagt `added: …`; die zweite darf `could not add` sagen (dann einfach noch einmal hinzufügen). RootD stürzt nicht ab, die Startseite kommt nicht nach vorn.
- [ ] Das Hinzugefügte steht in `settings → shortcuts` und mit `ma`/seinem Namen in der Befehlszeile.

**Eigene Ziele (`settings → shortcuts`)**
- [ ] `settings → shortcuts` öffnen ohne Einträge: blass `nothing yet: long press a hit, or add below`, darunter `[+ link] [+ file] [+ folder]`. Die Tastatur geht nicht von selbst auf. (Stehen schon Einträge aus dem Hinzufügen oben da, fehlt diese Zeile; das ist richtig.)
- [ ] `[+ link]` klappt `name`, `link` mit `[paste]` daneben und `[add]` auf; ein zweiter Tipp auf `[+ link]` klappt es ohne Hinzufügen wieder zu; Zurück auch.
- [ ] `[+ link]` mit `bahn.de` und Namen `fahrplan` → `[add]`: das Formular klappt zu, die Zeile `fahrplan` steht in der Liste, darunter blass `link`.
- [ ] Dieselbe Adresse noch einmal (anderer Name) → im Formular `already there`, der Text bleibt stehen.
- [ ] `javascript:alert(1)` als Link → `this kind of link is not allowed`; `a b.de` → `links cannot contain spaces`; leerer Name → `name and link needed`.
- [ ] Eine Adresse kopieren, `[+ link]` → `[paste]`: die Adresse steht im Feld `link`. (Android zeigt dabei kurz seine eigene Meldung zum Einfügen; das ist richtig so.) Auch eine aus einer App kopierte Adresse mit unsichtbarem Zeichen am Ende (etwa aus einem Messenger) wird angenommen.
- [ ] `[+ file]` → ein Video wählen: die Zeile erscheint mit dem Dateinamen ohne Endung, darunter blass `file`; darunter ist das Feld mit dem Namen aufgeklappt, der Name markiert, die Tastatur offen. Enter lässt den Namen stehen und klappt zu.
- [ ] `[+ file]` und in der Auswahl Zurück: nichts ändert sich.
- [ ] Dieselbe Datei noch einmal mit `[+ file]` wählen → unter den Knöpfen `already there`.
- [ ] `[+ folder]` → einen Unterordner wählen und „Zugriff erlauben“: Zeile mit dem Ordnernamen (wie im Dateimanager), darunter `folder`, Namensfeld wie bei der Datei. Den Download-Ordner selbst (und die oberste Ebene des Speichers) bietet Android nicht zur Auswahl an – das ist erwartet; ein Unterordner von Download geht.
- [ ] Einstellungen schließen, `shortcuts` neu öffnen: die neue Datei- und die neue Ordnerzeile zeigen kein `· no access`.
- [ ] `[name]` an einer Zeile: ein Feld mit dem jetzigen Namen klappt auf (Tastatur erst nach Tipp ins Feld); neuen Namen tippen, Enter → die Zeile heißt so, das Feld ist zu. Noch einmal `[name]`, dann Zurück: das Feld klappt zu, der Name bleibt.
- [ ] `[tile]` an einer Zeile: der Knopf ist danach gefüllt (Akzentfarbe), oben erscheint die Kachel. Noch ein Tipp: wieder leer, die Kachel ist weg.
- [ ] `[remove]` nimmt die Zeile sofort weg, ohne Rückfrage.
- [ ] Auf schmalem Bildschirm oder mit großer Schrift (Android → Anzeige → Schriftgröße) und einem langen Namen: die Knöpfe rutschen unter den Namen, nichts scrollt seitlich. Bitte sagen, ob es stört, dass Zeilen mal ein-, mal zweizeilig sind.
- [ ] Mit einem Ordner aus einem Cloud-Speicher (falls vorhanden): der Bereich öffnet sich trotzdem sofort; ein Zustand erscheint höchstens nach ein paar Sekunden.

**Langer Druck, Namen und Kacheln in der Befehlszeile**
- [ ] Langer Druck auf einen Chat → nur noch diese Zeile, darunter `[name] [tile]`. Langer Druck auf einen Treffer öffnet nicht das Menü der Startseite.
- [ ] Langer Druck auf eine App-Zeile tut nichts (kein Menü, kein `[name] [tile]`).
- [ ] `[name]`, `mama`, Enter → links steht dabei `name>`, im leeren Feld blass der bisherige Name; nach Enter unten `named: mama` (in normaler Schrift, nicht rot), das Feld ist zu.
- [ ] Jetzt steht `mama` bei `ma` ganz oben, und Enter öffnet den Chat.
- [ ] Bei einem Chat mit Namen: langer Druck → `[name]`, das Feld leer lassen, Enter → unten `name removed`; der Chat heißt wieder wie in WhatsApp. (Danach wieder `mama` nennen.)
- [ ] `:wifi` als Name im Namens-Modus eingeben (langer Druck auf einen Chat → `[name]` → `:wifi` → Enter): benennt um, führt nichts aus. (Danach zurückbenennen.)
- [ ] Zurück schließt das Feld `[name] [tile]`; die Eingabe und die Treffer sind wieder da. Weitertippen schließt es auch.
- [ ] Zurück im Namensmodus bei offener Tastatur: das erste Zurück schließt die Tastatur, das zweite bringt `> ma` mit seinen Treffern zurück; der Name ist unverändert.
- [ ] Im Namensmodus die Tastatur mit Zurück schließen und dann warten: links steht weiter `name>`, bis Zurück oder Home gedrückt wird. Bitte sagen, ob das hängend wirkt.
- [ ] Langer Druck auf `mama` → `[tile]` → unten `tile: mama`; oben erscheint die Kachel `whatsapp` / `mama`, ein Tipp darauf öffnet den Chat. Noch einmal langer Druck: der Knopf heißt jetzt `[untile]`.
- [ ] In `settings → tiles` steht die Kachel als `whatsapp: mama` in der Liste, lässt sich mit ↑ nach oben schieben und ausschalten (dann ist sie aus der Liste und von oben weg).
- [ ] Langer Druck auf `mama` → `[untile]` → unten `tile removed: mama` (normale Schrift), die Kachel oben ist weg.
- [ ] Bei sechs Ziel-Kacheln sagt ein siebtes `[tile]` rot `tiles full (6)`; das Feld schließt sich trotzdem.
- [ ] Doppeltipp auf eine Ziel-Kachel sperrt nicht, Doppeltipp daneben sperrt.
- [ ] Ordner-Kachel oder -Treffer öffnet den Ordner in der Dateien-App. In der Dateien-App geht Zurück erst die Ordner hinauf, bevor es zu RootD zurückkommt; Home kommt sofort zurück. Das ist das Verhalten der Dateien-App, kein Fehler.
- [ ] Während ein Ordner aus einem langsamen Speicher noch öffnet, ein zweiter Tipp auf einen Treffer oder eine Kachel → unten rot `busy`, die Zeile schließt sich, sonst passiert nichts.

**Befehle** (die Berechtigungs-Prüfungen für `:call` stehen vor den Anrufen, weil sie nach dem Erlauben nicht mehr gehen)
- [ ] `:` zeigt die Liste aller Befehle mit der Erklärung rechts; sechs Zeilen sind zu sehen, die Liste rollt nur senkrecht (nichts seitlich). `:` + Enter leert nur die Zeile.
- [ ] Solange über der Zeile eine Liste steht (`:`, Treffer wie bei `ma` oder `[name] [tile]`), sind die Dock-Symbole weg; sie kommen zurück, sobald die Liste zu ist. Beim Tippen blitzen sie nie oben über den Kacheln auf: erstes Zeichen tippen, letztes löschen, `zzzz` (keine Treffer: Dock wieder da), `[name] [tile]` öffnen und schließen, eine App starten und zurückkommen. Ein Tipp in eine Lücke zwischen zwei Zeilen startet nie eine Dock-App.
- [ ] Die Liste reicht nie in die Statuskacheln oder unter die Statusleiste, auch nicht mit `widgets paused after a crash` oder der Start-App-Karte darüber: passen keine sechs Zeilen dazwischen, sind es weniger, und die Liste rollt.
- [ ] Zurück in zwei Schritten: `:` tippen (Tastatur offen), einmal Zurück → nur die Tastatur geht zu, `:` und die Liste bleiben; ein Tipp ins Feld holt die Tastatur mit dem Text zurück. Noch einmal Zurück (Tastatur zu) → Feld leer, Liste zu. Ebenso mit `ma` und seinen Treffern. Mit leerem Feld tut Zurück wie bisher nichts.
- [ ] Gegenprobe: `:call ma` ohne Kontakte-Berechtigung, Tipp auf `allow contacts` → Androids Frage erscheint → „Nicht zulassen“: danach steht `:call ma` noch im Feld mit seiner Zeile.
- [ ] Die Liste mit `:` öffnen, nach unten rollen, dann `w` tippen und wieder löschen: die Liste steht jedes Mal oben, die Zeile mit `▸` ist zu sehen. Beim ersten Öffnen springt die Höhe der Liste nicht.
- [ ] `:wifi` + Enter: Androids WLAN-Feld geht auf (unten am Bildschirm), die Zeile ist leer und die Tastatur zu. `:w` + Enter ebenso.
- [ ] `:r` + Enter schreibt nur `:wifi restart` ins Feld (Cursor am Ende, Tastatur offen), das WLAN bleibt an; ein Tipp auf die Zeile `:wifi restart` ebenso.
- [ ] `:wifi restart` (ganz ausgeschrieben) + Enter: unten `wifi restarting…` (normale Schrift), das WLAN-Symbol geht aus und nach etwa 2 Sekunden wieder an, spätestens etwa 5 Sekunden nach dem Wiedereinschalten unten `wifi back on`. Kommt rot `wifi is still off: use :wifi`, obwohl das WLAN-Symbol an ist, bitte melden. (Ohne `install.sh` steht `run termux/install.sh in termux`.)
- [ ] Ein zweites `:wifi restart`, während das erste läuft: rot `wifi restart is running`.
- [ ] `:bt` + Enter: die Bluetooth-Einstellungen gehen auf.
- [ ] `:torch` + Enter: die Taschenlampe geht an; noch einmal `:torch`: sie geht aus. `:to` + Enter schaltet ebenso. Ein Tipp auf `:torch` in der Liste schaltet die Lampe, die Zeile leert sich und die Tastatur geht zu.
- [ ] Mit offener Kamera-App (Bild im Splitscreen) sagt `:torch` rot `flashlight busy`.
- [ ] Taschenlampe mit `:torch` an, dann eine andere App öffnen: die Lampe bleibt an, bis man sie ausschaltet (`:torch` oder Schnelleinstellungen).
- [ ] `:lock` + Enter: das Handy sperrt wie beim Doppeltipp, auch wenn `double tap locks` in den Einstellungen aus ist; Fingerabdruck entsperrt.
- [ ] `:shot` + Enter: die Zeile leert sich, die Tastatur geht zu, dann macht Android ein Bildschirmfoto. Auf dem Bild sind weder Tastatur noch getippter Text.
- [ ] `:power` + Enter: Androids Ausschalt-Menü geht auf.
- [ ] Kurze Wege, bitte sagen, ob das zu eifrig ist: `:s` + Enter macht sofort ein Bildschirmfoto, `:t` + Enter schaltet die Lampe, `:p` + Enter öffnet das Ausschalt-Menü, `:l` + Enter sperrt den Bildschirm.
- [ ] `:timer 5` + Enter: unten `timer: 5 min` (normale Schrift); in der Uhr-App läuft ein Timer über 5 Minuten, ohne dass die Uhr-App sich öffnet. `:timer 0` + Enter: rot `usage: :timer 1-1440` über der Liste, der Text bleibt im Feld; weitertippen (z. B. die `0` löschen) lässt die rote Zeile sofort verschwinden.
- [ ] `:timer` + Enter schreibt `:timer ` (mit Leerzeichen) und lässt die Tastatur offen, der Cursor steht am Ende; ein Tipp auf die Zeile `:timer 5` ebenso. Steht schon `:timer 3` im Feld, startet ein Tipp auf die Zeile den Timer über 3 Minuten (wie Enter).
- [ ] `:alarm 7:30` + Enter: unten `alarm: 07:30`; in der Uhr-App steht ein Wecker auf 7:30. `:alarm 730`, `:alarm 07.30` und `:alarm 7` (= 7:00) gehen genauso. `:alarm 25` + Enter: rot `usage: :alarm 7:30`, der Text bleibt.
- [ ] Danach die Test-Wecker (und den Timer) in der Uhr-App löschen.
- [ ] Ohne Kontakte-Berechtigung zeigt die normale Suche keine Kontakte und keinen Hinweis; `:call 0231…` mit Nummer öffnet trotzdem die Wähltaste mit dieser Nummer.
- [ ] Noch ohne Kontakte-Berechtigung: `:call ma` zeigt nur die Zeile `allow contacts`. Tipp darauf → Androids Frage → „Nicht zulassen“: die Zeile `allow contacts` bleibt.
- [ ] Noch einmal Tipp auf `allow contacts` → „Nicht zulassen“: rot über der Zeile `allow contacts` steht `contacts denied: tap again for settings` (das Feld behält `:call ma`); tippt man jetzt weiter, verschwindet die rote Zeile. Der nächste Tipp auf `allow contacts` öffnet RootDs Seite in den Android-Einstellungen; dort Kontakte erlauben und zurück: das Feld ist leer; `:call ma` noch einmal tippen: die Kontakte stehen sofort da, und `ma` in der normalen Suche zeigt jetzt auch Kontakte mit `call` rechts.
- [ ] Gleich nach dem Erlauben (oder nach einem Neustart von RootD) `:call ma`: kurz kann blass `loading contacts` stehen (nicht antippbar), dann kommen die Kontakte. Enter in diesem Moment tut nichts (kein Anruf, keine Zeile).
- [ ] Erster Anruf über `:call` (Kontakt mit der Zweitnummer, per Namen): Android fragt nach der Anruf-Berechtigung; „Nicht zulassen“ → statt eines Anrufs öffnet sich die Telefon-App mit der Nummer; man drückt dort selbst (oder nicht).
- [ ] Danach noch einmal `:call` mit diesem Kontakt: Android fragt wieder; nach „Zulassen“ geht der Anruf sofort hinaus, ohne zweites Tippen.
- [ ] `:call ma` zeigt die passenden Kontakte, rechts `mobile`, `home`, `work` oder `other` (hat ein Kontakt mehrere Nummern, dahinter die letzten vier Ziffern, z. B. `mobile …4567`). Enter schreibt nur `:call Mama` (den ganzen Namen des obersten Kontakts) ins Feld, die Tastatur bleibt offen; das zweite Enter (nach einer kurzen Pause) ruft an. Ein Tipp auf eine Kontaktzeile ruft sofort genau diese Nummer an.
- [ ] `:call ma` + Enter und sofort noch einmal Enter (schnell hintereinander): es wird nicht angerufen, im Feld steht `:call Mama`.
- [ ] `:call` + eine Nummer + Enter öffnet die Wähltaste mit genau dieser Nummer und wählt nicht (auch `:call 017`, `:call *100#`; ohne Anruf-Berechtigung, und auch wenn ein Kontakt so heißt). Die Zeile ist danach leer und zu.
- [ ] Auch ganz kurze Nummern und Codes öffnen nur die Wähltaste mit genau dem Getippten: `:call 1`, `:call 12`, `:call *#06#`, `:call #31#` (nie `no contact`, nie ein Anruf). `:call +` allein ist keine Nummer.
- [ ] `:call 0171…` tippen und dann auf die Zeile `:call name` in der Liste tippen: die Wähltaste öffnet sich mit der Nummer (wie Enter); die getippte Nummer wird nicht gelöscht.
- [ ] `:call zzz` (kein solcher Kontakt) + Enter: unten rot `no contact: zzz`, niemand wird angerufen.
- [ ] Ein Kontakt mit Emoji oder Flagge im Namen (z. B. „Anna 👩‍💻“; sonst kurz so einen anlegen): `:call an` + Enter schreibt den ganzen Namen ins Feld, das zweite Enter ruft genau diesen Kontakt an (nie `no contact`).
- [ ] `mama` in der normalen Suche: der Treffer mit `call` rechts öffnet die Telefon-App mit der Nummer und wählt nicht (auch mit Enter nicht).
- [ ] `:maps dortmund hbf` + Enter: die Karten-App zeigt die Suche.
- [ ] `:yt katzen` + Enter: YouTube Morphe öffnet die Suche nach „katzen“. Rechts in der Liste steht bei `:yt` `youtube morphe`.
- [ ] `:sp queen` + Enter: Spotify öffnet die Suche nach „queen“.
- [ ] `:web wetter` + Enter: die Websuche nach „wetter“ geht auf, auch wenn „wetter“ eine App trifft.
- [ ] `:claude` + Enter öffnet die Claude-Liste wie in 0.4.1; `:c` + Enter auch (nicht `:call`, nicht `:crash`).
- [ ] `:news` + Enter öffnet die Nachrichtenseite (ist sie aus: rot `news page is off`).
- [ ] Die Befehle gehen auch, während die Nachrichtenseite offen ist.
- [ ] `:shot`, `:lock`, `:power` bei ausgeschaltetem Dienst „RootD lock“: Androids Bedienungshilfen gehen auf, ohne Rückfrage. (Danach den Dienst wieder einschalten.)
- [ ] In den Android-Bedienungshilfen steht bei „RootD lock“ der neue Satz („Lets RootD lock the phone (double tap, :lock), take a screenshot (:shot) and open the power menu (:power) when you ask for it. RootD does not read the screen.“), und der Dienst ist nach dem Update noch eingeschaltet.
- [ ] Kontakte in den Android-Einstellungen wieder entziehen, zurück zu RootD: `ma` in der normalen Suche zeigt keine Kontakte mehr, `:call ma` wieder `allow contacts`. (Danach wieder erlauben, wenn gewünscht.)

**Wenn etwas fehlt oder verschwindet**
- [ ] Die gewählte Datei in der Dateien-App umbenennen oder löschen, Einstellungen schließen und `shortcuts` neu öffnen → an der Zeile steht ` · gone` oder ` · no access`; ein Tipp auf den Treffer sagt rot `gone: …` bzw. `no access: …`.
- [ ] Einen als Ziel angelegten Ordner im Dateimanager löschen: in den Einstellungen steht `· gone`; beim Öffnen meldet die Dateien-App selbst das Fehlen.
- [ ] Einen Chat, der als Kachel oder mit Namen angelegt ist, in WhatsApp löschen (oder die App deinstallieren), dann auf die Kachel oder den Treffer tippen → unten rot `gone: …` bzw. `app missing: …`; RootD stürzt nicht ab.
- [ ] Hält man einen Treffer lange (`[name] [tile]` offen), während die Liste der Verknüpfungen gerade neu geladen wird und dieser Treffer dabei wegfällt, schließt sich das Feld von selbst. Kaum gezielt herbeizuführen; nur melden, falls `[name] [tile]` einmal unter einem Treffer steht, den es nicht mehr gibt.

**Nicht Start-App, Neustart, sicherer Start**
- [ ] Den Nothing-Launcher als Start-App wählen, RootD über sein App-Symbol öffnen. `settings → shortcuts`: oben `not the home app: app shortcuts are off` mit `[set as home]`. In der Zeile bleiben Apps, eigene Ziele, benannte Chats und Kontakte; die übrigen Chats verschwinden erst, wenn RootD die Liste neu liest: beim nächsten Tipp in die Zeile (oder Öffnen von `settings → shortcuts`), falls inzwischen eine App eine Änderung gemeldet hat (etwa WhatsApp nach einer neuen Nachricht) oder das letzte Lesen über 10 Minuten her ist – bis dahin können sie noch stehen. Ein Tipp auf so einen Chat sagt dann rot `set rootd as home app first`.
- [ ] Noch als Nicht-Start-App: die Kachel `mama` und der Treffer `mama` öffnen den Chat weiterhin (laut Android-Dokumentation; nur am Gerät prüfbar). Öffnet er nicht: rot `set rootd as home app first`. Befehle, Links, Dateien und Ordner gehen weiter.
- [ ] `[set as home]` führt zur Auswahl der Start-App; RootD wählen, danach ist die Zeile weg, und nach dem nächsten Tipp in die Befehlszeile zeigt `ma` wieder die Chats (sofort, nicht erst nach 10 Minuten).
- [ ] Das Handy neu starten und die Startseite öffnen: sie ist sofort da, nichts hängt; `ma` zeigt nach dem ersten Tipp in die Zeile wieder die Chats.
- [ ] `:wifi restart` nach dem Neustart, ohne Termux zu öffnen: unten rot `open termux once`, das WLAN bleibt an. Mit laufendem Termux: `wifi restarting…`, dann `wifi back on`.
- [ ] Ohne Termux:API (falls zum Probieren deinstalliert): `termux:api app missing`, das WLAN bleibt an.
- [ ] `:yt katzen` mit deinstalliertem oder deaktiviertem Morphe: öffnet die Suche im Browser oder der YouTube-App; geht gar nichts, steht rot `nothing opens youtube` (nie gar nichts).
- [ ] `:cr` + Enter schreibt nur `:crash` ins Feld (Cursor am Ende, Tastatur bleibt offen); es stürzt nichts ab. Ein Tipp auf die Zeile `:crash` ebenso.
- [ ] `:cr` + Enter und sofort noch einmal Enter (schnell hintereinander): es stürzt nichts ab, im Feld steht `:crash`. Erst ein Enter nach einer kurzen Pause löst den Absturz-Test aus (das ist der nächste Punkt).
- [ ] `:crash` (ganz ausgeschrieben) + Enter: die Tastatur geht zu, RootD stürzt ab, RootD kommt normal wieder (war es länger als 10 Sekunden offen, ist das kein schneller Absturz und kein sicherer Start).
- [ ] `:crashloop` (ganz ausgeschrieben) + Enter: wie in 0.4.1 (am Ende über `[retry rootd]` zurück).
- [ ] Gleich nach `[retry rootd]` (sicherer Start, mit Widgets auf dem Startbildschirm, oben `widgets paused after a crash`): die Zeile findet Apps und `mama`, aber keine anderen Chats, bis `[load widgets]` getippt ist.
- [ ] Ohne Widgets auf dem Startbildschirm (gibt es kein `[load widgets]`): nach `[retry rootd]` mehr als 10 Sekunden warten, dann in die Zeile tippen und `ma` schreiben: die Chats sind wieder da.
- [ ] Noch im sicheren Start: in Chrome „Zum Startbildschirm hinzufügen“ mit einer neuen Seite → `added: <name>` wie sonst; die App, in der man ist, bleibt vorn.

**Claude: Sitzung schon in Termux offen (Entscheidung des Besitzers 2026-12-16)**
- [ ] Vorher einmal in Termux `bash ~/rootd/termux/install.sh` ausführen (das Skript liefert jetzt `term` in der Liste; ohne das bleibt alles wie bisher: die Claude-App öffnet sich).
- [ ] Eine Claude-Sitzung in Termux öffnen (z. B. `claude` in `~/rootd`), zurück zu RootD, Kachel `claude`: die Zeile steht oben mit `running`/`idle`/`waiting`. Ein Tipp darauf bringt Termux nach vorn (das Fenster, das in Termux zuletzt vorne war; RootD kann es nicht auswählen), das Feld ist zu, unten steht kurz `open in termux` – kein roter Fehler, keine neue Termux-Sitzung, keine Zeile `this session is open in another terminal`.
- [ ] Dieselbe Zeile lange drücken: kein `[stop]`; `[terminal]` bringt ebenfalls nur Termux nach vorn (`open in termux`), statt ein neues Termux-Fenster mit einer Fehlzeile zu öffnen.
- [ ] Dieselbe Sitzung wartet in Termux auf eine Antwort (Erlaubnis-Frage oder Dialog, Zeile `waiting`): Tipp bringt Termux nach vorn, dort die Frage beantworten.
- [ ] Gegenprobe Hintergrund-Sitzung: Tipp auf eine im Hintergrund laufende Sitzung öffnet weiter die Claude-App; `[terminal]` hängt sich in Termux an sie an (wie bisher).
- [ ] Sollte Termux sich nicht öffnen lassen: rot `termux not reachable`.

## 0.6.0

- [ ] Achtung: vor dem ersten Zurückholen einmal [save now], dann ist der jetzige Stand sicher.
- [ ] `settings → backup` steht vor `system` und zeigt rechts in der Kopfzeile `none` bzw. die Anzahl (`1 state`, `5 states`).
- [ ] Oben im Bereich stehen `[save now]   [export]   [import]` (bricht bei wenig Platz um, nichts scrollt seitlich).
- [ ] `[save now]` → oben erscheint `today <uhrzeit>` mit `saved by you`, sonst passiert nichts (keine Zeile).
- [ ] Eine Zeile antippen → darunter `[restore] [delete]`. Eine andere Zeile antippen verschiebt sie dorthin, dieselbe Zeile noch einmal klappt sie zu.
- [ ] `[delete]` → die Zeile ist weg, ohne Rückfrage.
- [ ] Eine andere Einstellung ändern (etwa das Farbschema) und den Bereich neu öffnen → eine Zeile `auto` mit dem Stand davor (nur bei der ersten Änderung des Tages).
- [ ] Liegt der Stand vor der ersten Änderung des Tages schon als oberste Zeile da (etwa direkt nach `[save now]`, ohne Änderung seitdem), kommt bei dieser Änderung keine neue `auto`-Zeile; das ist richtig so.
- [ ] Vorher `[save now]`; dann eine App auf die Startseite legen, ein Widget entfernen, das Farbschema ändern.
- [ ] Die `saved by you`-Zeile antippen → `[restore] [delete]`; `[restore]` → die Einstellungen schließen sich, unten steht kurz `restored`; Farbschema, App und Widget sind wie vorher, ohne Rückfrage.
- [ ] Das Widget zeigt wieder seinen Inhalt, oder an seinem Platz steht `tap to restore`.
- [ ] `tap to restore` ist kein Fehler: es kommt immer, wenn das Widget eine Einrichtung braucht oder Android RootD das Verbinden ohne Nachfrage nicht erlaubt (das erlaubt Android erst, wenn im Erlauben-Dialog einmal „immer erlauben“ angehakt wurde).
- [ ] Nach `[restore]` das Handy neu starten (oder RootD aus den letzten Apps wegwischen und neu öffnen) → der zurückgeholte Stand ist noch da.
- [ ] Nach dem Neustart zeigen die neu verbundenen Widgets ihren Inhalt.
- [ ] Nach dem Neustart steht ein `tap to restore`-Feld noch an seinem Platz.
- [ ] Den schweren Rückweg vorbereiten: `[save now]`, danach ein Widget hinzufügen.
- [ ] Die `saved by you`-Zeile zurückholen → das neue Widget verschwindet.
- [ ] Jetzt die oberste Zeile `before restore` zurückholen → das Widget ist wieder da, neu verbunden mit Inhalt oder als `tap to restore`.
- [ ] Dabei steht nirgends `widget unavailable`.
- [ ] Hinweis: Ein Widget, das ein Zurückholen erst entfernt und dann neu verbindet, ist ein frisches Widget; seine eigene Einrichtung (etwa gewählte Stadt) ist weg und wird neu gemacht.
- [ ] Oben im Bereich steht jetzt `before restore`; dessen `[restore]` holt den Stand von eben zurück.
- [ ] Ein Widget mit Einrichtung (etwa ein Sanctumd-Widget) auf die Startseite, `[save now]`, das Widget entfernen, die Zeile zurückholen → an seinem Platz `tap to restore`, darunter klein sein Name.
- [ ] `tap to restore` antippen → Androids Erlauben-Dialog bzw. die Einrichtung, danach sitzt das Widget genau dort (gleicher Platz, gleiche Größe).
- [ ] Schnelles Doppel-Tippen vorbereiten: einen Stand mit zwei Widgets ohne Einrichtung ablegen, beide entfernen, den Stand zurückholen, solange Android RootD das Verbinden noch nicht ohne Nachfrage erlaubt → zwei `tap to restore`-Felder.
- [ ] Das erste Feld antippen → Androids Erlauben-Dialog; „immer erlauben“ anhaken und erlauben → das Widget sitzt an seinem Platz.
- [ ] Das zweite Feld jetzt zweimal schnell hintereinander antippen → kein Dialog (Android erlaubt es nun ohne Nachfrage), das Widget sitzt an seinem Platz.
- [ ] Dabei steht unten kein `widget not added`.
- [ ] Erlauben-Dialog oder Einrichtung abbrechen → das Feld `tap to restore` bleibt unverändert an seinem Platz.
- [ ] `remove` nimmt das Feld weg.
- [ ] Ein 1×1-Widget als `tap to restore`: `remove` ist sichtbar und mit dem Finger erreichbar und nimmt das Feld weg.
- [ ] Langer Druck auf die freie Fläche des Feldes (nicht auf die beiden Kästen) startet den Bearbeiten-Modus wie bei jedem Widget.
- [ ] Im Bearbeiten-Modus lässt sich ein `tap to restore`-Feld verschieben.
- [ ] Im Bearbeiten-Modus zeigt ein `tap to restore`-Feld keine Griffe zum Ändern der Größe.
- [ ] `[export]` öffnet Androids „Speichern unter“ mit `rootd-backup-<heutiges datum>.json`; speichern → im Bereich `exported`; in der Dateien-App liegt die Datei.
- [ ] `[export]` nach Google Drive (im „Speichern unter“ Drive wählen) → entweder `exported` und die Datei liegt in Drive, oder `could not save a state` und in Drive liegt keine halb geschriebene `rootd-backup-*.json`.
- [ ] `[export]` und im „Speichern unter“ eine frühere Export-Datei zum Überschreiben wählen → `exported`, die Datei enthält den Stand von jetzt.
- [ ] `[export]` wählen, speichern und die Einstellungen sofort schließen → beim nächsten Öffnen steht `exported`, die Datei ist vollständig (ein `[import]` von ihr klappt).
- [ ] Etwas ändern, `[import]` → diese Datei → die Einstellungen schließen sich, `restored`, alles wie beim Export, oben `before restore`.
- [ ] Gleich nach einem `[export]` ohne jede Änderung `[import]` derselben Datei → alle Widgets bleiben, wie sie waren (Inhalt, kein `tap to restore`).
- [ ] `[import]` mit einem Foto → `not a rootd backup`, die Einstellungen bleiben offen.
- [ ] Abbrechen in der Auswahl (bei `[export]` wie bei `[import]`) ändert nichts, keine Zeile.
- [ ] Nach `:crash` (sicherer Start), ohne vorher `[load widgets]` zu tippen, `settings → backup` öffnen → im Bereich steht `not during safe start`.
- [ ] Im sicheren Start bietet eine aufgeklappte Zeile nur `[delete]` (kein `[restore]`).
- [ ] Im sicheren Start gibt es oben `[export]`, aber kein `[import]`.
- [ ] Hinweis: Ob nach einer Änderung im sicheren Start eine `auto`-Zeile fehlt, sagt nichts (heute kann es schon eine geben); geprüft wird an den drei Zeilen oben.
- [ ] 0.5.0 unverändert: Startseiten-Gesten bei geschlossener Tastatur: langer Druck auf eine freie Stelle öffnet das Menü, Doppeltipp auf eine freie Stelle sperrt; Wischen zwischen den Seiten und zur Nachrichtenseite wie bisher.
- [ ] 0.5.0 unverändert: Widget hinzufügen (Menü → `+ widget`, auch eines mit Einrichtung) setzt es wie bisher auf die Startseite.
- [ ] 0.5.0 unverändert: sicherer Start mit Widgets auf dem Startbildschirm (oben `widgets paused after a crash`) → `[load widgets]` lädt sie alle wieder.

## 0.7.0

- [ ] Zuerst RootD 0.7.0 installieren, erst danach in Termux `bash ~/rootd/termux/install.sh` ausführen (nicht umgekehrt: die alte App könnte sonst eine Sitzung doppelt starten, die Glenn Code schon führt).
- [ ] Glenn Code 0.2.0 ist installiert und sein Helfer läuft. Alle folgenden Prüfungen damit, außer wo anders gesagt.
- [ ] Die Kachel heißt `glenn`, die Liste `> glenn`.
- [ ] `settings → tiles` nennt die Kachel `glenn`; Kachel an/aus und ihre Stelle sind nach dem Update unverändert.
- [ ] `:glenn`, `:g`, `:claude` und `:c` öffnen dieselbe Liste.
- [ ] `:cl` (wie in 0.6.0) zeigt die Zeile `:glenn`; Enter öffnet dieselbe Liste.
- [ ] `settings → glenn` (früher `claude`) zeigt angeheftete Einträge, `folders` und `[+ folder]` wie bisher.
- [ ] Kachel: `1 waiting`, wenn eine Sitzung in Glenn Code wartet, sonst `running`, solange eine läuft, sonst `idle`; eine `idle`-Sitzung steht blass als `idle` in der Liste. Die Kachel ändert sich, wenn die Startseite wieder nach vorn kommt oder die Liste geöffnet wird (nicht, während die Startseite vorn bleibt).
- [ ] Tipp auf eine laufende Sitzung → Glenn Code öffnet genau diese Sitzung, die Liste ist zu, nichts startet von selbst.
- [ ] Tipp auf eine wartende Sitzung → Glenn Code öffnet genau diese Sitzung, die Liste ist zu, nichts startet von selbst.
- [ ] Tipp auf eine gespeicherte (nicht laufende) Sitzung → Glenn Code öffnet genau diese Sitzung, die Liste ist zu, nichts startet von selbst.
- [ ] Tipp auf eine Sitzung, die in einem Termux-Fenster offen ist → Glenn Code (nicht Termux) öffnet genau diese Sitzung, die Liste ist zu, nichts startet von selbst.
- [ ] Tipp auf einen Projektordner ohne Sitzung → Glenn Codes „Neue Sitzung“-Box mit diesem Ordner; gestartet wird erst dort nach Bestätigung, die Liste ist zu.
- [ ] `[+ new project]` → nur noch das Feld `name` und `[create]` `[cancel]` (kein `what is it about`).
- [ ] `!!!` eintragen, `[create]` → das Feld wird rot, darunter `name needs letters or digits`; Glenn Code öffnet sich nicht.
- [ ] Ein guter Name (etwa `Mein Projekt`), `[create]` → Glenn Codes „Neue Sitzung“-Box zeigt nur den Ordner `~/<name>` (hier `~/mein-projekt`; die Box hat kein Namensfeld); die Liste ist zu.
- [ ] `[+ new project]` mit einem guten Namen (etwa `Foo`), in Glenn Codes Box bestätigen, die Sitzung dort beenden (bzw. enden lassen) → das Projekt `foo` steht auch nach dem Ende seiner Sitzung weiter in RootDs Liste (kurze Liste bzw. `[all]`) und in `settings → glenn` bei den Ordnern.
- [ ] `[+ new project]` mit einem neuen Namen, Glenn Codes Box abbrechen (nichts bestätigen) → in der Liste erscheint keine Zeile für diesen Ordner (das Skript überspringt Ordner, die es nicht gibt); in `settings → glenn` steht der Ordner trotzdem; `[remove]` entfernt ihn.
- [ ] Langer Druck auf eine Zeile → nur `[pin]` (bzw. `[unpin]`), kein `[terminal]`, kein `[stop]`.
- [ ] Mit angehaltenem Helfer: den Helfer in Glenn Code beenden → die Liste zeigt die Sitzungen wie in 0.6.0 aus `claude agents`; ein Tipp übergibt trotzdem an Glenn Code. Helfer wieder an → beim Öffnen der Liste oder beim nächsten Zurückkommen auf die Startseite wieder dessen Stand.
- [ ] Wartende Sitzung antippen, in Glenn Code beantworten, sofort zurück zur Startseite → die Kachel zeigt nicht mehr `1 waiting`.
- [ ] Zwei Sitzungen im selben Ordner, eine wartet → Kachel `1 waiting`, genau eine Zeile `waiting`.
- [ ] In Glenn Code eine Sitzung in einem Ordner starten, der weder in der Namensliste noch in `settings → glenn` steht → eigene Zeile, solange sie läuft, danach nicht mehr.
- [ ] Ordner ohne Verlauf, in dem gerade eine Sitzung läuft → Tipp öffnet diese Sitzung, keine „Neue Sitzung“-Box.
- [ ] Ein Titel mit Emoji und Anführungszeichen steht einzeilig in der Liste.
- [ ] Glenn Code aktualisieren, während RootD läuft → ein Tipp übergibt weiter.
- [ ] Namen in `[+ new project]` tippen, Haken auf der Tastatur → Glenn Codes Box öffnet sich.
- [ ] Ein Stand aus 0.6.0 (`settings → backup`) lässt sich zurückholen und die Kachel ist danach da.
- [ ] Aus 0.6.0 unverändert: die Gesten der Startseite (Wischen zu den Seiten, Doppeltipp sperrt, langer Druck), das Dock, die Widgets (eins hinzufügen), `settings → backup` `[save now]` und `[restore]`; Pins und Ordner aus 0.6.0 sind noch da.
- [ ] Glenn Code deinstalliert (Achtung: das Deinstallieren löscht Glenn Codes App-Daten) → Tipp auf eine Zeile → unten rot `glenn code not found`, die Liste ist zu; weder die Claude-App noch Termux öffnet sich.
- [ ] Glenn Code deinstalliert → `[+ new project]` mit gutem Namen → ebenso `glenn code not found`, keine andere App öffnet sich.
- [ ] (Falls zur Hand) Glenn Code 0.1.x installiert → Tipp auf eine Zeile → unten rot `glenn code too old`, keine andere App öffnet sich. Danach Glenn Code 0.2.0 wieder installieren.

## 0.8.0

- [ ] Zuerst RootD 0.8.0 installieren, dann in Termux `bash ~/rootd/termux/install.sh` ausführen; es prüft kein `flock` mehr und endet mit `fertig`.
- [ ] Die Kachel `glenn` zeigt Zähler und Liste wie in 0.7.0 (`1 waiting` / `running` / `idle`, dieselben Zeilen).
- [ ] Tipp auf eine Zeile → Glenn Code öffnet genau diese Sitzung, die Liste ist zu.
- [ ] `[+ new project]` mit einem guten Namen → Glenn Codes „Neue Sitzung“-Box öffnet sich.
- [ ] Mit angehaltenem Helfer (in Glenn Code beendet) zeigt die Liste weiter Sitzungen (wie in 0.6.0 aus `claude agents`).
- [ ] In Termux `rootd-claude start x` → eine Zeile `{"ok":false,"error":"gone","hint":"removed in 0.8.0 — sessions are started and stopped in Glenn Code"}`; es startet nichts (keine neue Sitzung in Glenn Code oder `claude agents`).
- [ ] Gesten der Startseite, Dock, Widgets und `settings → backup` (`[save now]`, `[restore]`) unverändert.
