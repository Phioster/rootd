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

## 0.2.0

### Task 2

- [ ] Seiten: Auf der Startseite seitlich wischen: es gibt nur Seite 1, solange nirgends etwas liegt; der Pfeil unter der Befehlszeile ist weg, die Befehlszeile sitzt etwas tiefer. Liegt etwas auf Seite 2, wechselt seitliches Wischen dorthin und zurück; die Seite folgt dem Finger, kurzes Schnippen wechselt ebenfalls, halbes Ziehen ohne Schwung springt zur näheren Seite zurück. Statuskacheln gibt es nur auf Seite 1 (sie wandern mit ihr weg), Dock und Befehlszeile bleiben stehen.
- [ ] App über das Homemenü: langer Druck auf eine freie Stelle zeigt `[+ app]`, `[wallpaper]`, `[settings]` (in dieser Reihenfolge). `[+ app]` öffnet die App-Liste im Drawer-Look mit Suche unten; Tipp auf eine App legt sie auf die erste freie Zelle der aktuellen Seite und schließt die Liste. Zurück oder Home schließen die Liste ohne etwas hinzuzufügen.
- [ ] App über den Drawer: langer Druck auf eine App, `[to home]`: Aktionsfeld und Drawer schließen sich, die App liegt auf der Seite, auf der man vorher war (bzw. auf der Seite, auf der sie gelandet ist, wird angezeigt).
- [ ] Aussehen: eine App auf der Fläche hat dasselbe gefüllte Feld wie im Dock, eingefärbtes Symbol, Namen darunter (eine Zeile, zu lange Namen enden mit …), mittig in ihrer Zelle; vier Spalten mit gleichem Rand links und rechts.
- [ ] Tipp auf eine App auf der Fläche startet sie. Langer Druck auf sie (Finger 1–2 s halten, dann loslassen) tut (noch) nichts: keine Vibration, die App startet beim Loslassen nicht, das Homemenü öffnet sich nicht.
- [ ] Seite voll: so lange Apps hinzufügen, bis die aktuelle Seite voll ist; die nächste landet auf einer neuen Seite, und diese wird angezeigt.
- [ ] Auf jeder Seite (auch Seite 2 und 3): Hochwischen öffnet den Drawer und folgt dem Finger, Runterwischen öffnet die Benachrichtigungen, langer Druck auf eine freie Stelle öffnet das Homemenü. Schräg wischen: es passiert nur eines (Seite wechseln oder Drawer/Benachrichtigungen), je nachdem welche Richtung am Anfang überwog.
- [ ] Home auf Seite 2 (RootD im Vordergrund, nichts offen): zurück auf Seite 1. Home bei offenem Drawer/Menü/Einstellungen/App-Liste: schließt nur, die Seite bleibt.
- [ ] Auf Seite 2 eine App starten, dann Home drücken: RootD zeigt wieder Seite 2 (nicht Seite 1).
- [ ] Startkarte (nur sichtbar, solange RootD nicht Standard-Startbildschirm ist, z. B. kurz in den Einstellungen einen anderen Launcher wählen): sie liegt über dem Raster und bleibt antippbar; beim Erscheinen und Verschwinden der Karte verrutscht keine App auf der Fläche.
- [ ] Statuskacheln in den Einstellungen ab- oder zuschalten (eine Reihe mehr/weniger): das Raster auf Seite 1 beginnt direkt darunter; Apps, die keinen Platz mehr haben, wandern auf die nächste freie Stelle, nichts überlappt die Kacheln oder das Dock.
- [ ] Dock: langer Druck auf ein Feld und seitlich ziehen sortiert wie bisher um; dabei wechselt die Seite nicht. Tipp startet, `[from dock]` funktioniert wie bisher.
- [ ] Tastatur: nach Neustart von RootD, nach Rückkehr aus einer App, nach Home und nach dem Schließen der App-Liste öffnet sich die Tastatur nie von selbst.
- [ ] Eine App, die auf der Fläche liegt, deinstallieren: sie verschwindet von der Fläche; war sie das Einzige auf der letzten Seite, verschwindet auch die Seite. RootD neu starten: die übrigen Apps liegen an derselben Stelle wie vorher.

### Task 3

- [ ] Bearbeiten starten: langer Druck auf eine App (oder einen `widget`-Platzhalter) auf der Fläche: das Gerät vibriert einmal, das Element hat einen Rahmen in Akzentfarbe, das Hintergrundbild wird etwas dunkler. Statt Dock und Befehlszeile steht unten das Feld `edit page N` mit `+ widget` (seit Task 5 aktiv, öffnet die Widget-Liste), `remove` und `done` (gefüllt); die Apps auf der Fläche verrutschen dabei nicht. Die Tastatur ist zu.
- [ ] Raster: im Bearbeiten-Modus ist das ganze Raster als einzelne Felder zu sehen, waagerechte und senkrechte Linien (jede Zelle ein eigenes Quadrat), schwach in Akzentfarbe, auf Seite 1 erst unterhalb der Statuskacheln, unten bis über das Feld.
- [ ] Ziehen ohne Loslassen: langer Druck auf eine App und gleich weiterziehen: sie folgt dem Finger genau, ihr alter Platz ist leer, die Zelle(n) unter ihr leuchten in Akzentfarbe. Loslassen über einer freien Zelle: sie liegt dort, auch nach einem Neustart von RootD.
- [ ] Im Bearbeiten-Modus eine App ohne langen Druck anfassen und ziehen: sie folgt sofort; Tipp auf eine andere App wählt diese aus (Rahmen wechselt), startet sie aber nicht. Tipp auf eine freie Stelle hebt die Auswahl auf, `remove` wird blass, das Feld bleibt.
- [ ] Auf eine belegte Zelle ziehen: die Zelle(n) darunter leuchten rot; Loslassen: die App springt kurz (schnell, ohne Ruckeln) an ihren alten Platz zurück, nichts überlappt.
- [ ] Andere Seite: eine App an den rechten Bildschirmrand ziehen und dort halten: nach etwa einer halben Sekunde wechselt die Seite, weiter halten wechselt eine weitere Seite; hinter der letzten Seite kommt genau eine neue leere Seite (`edit page N` zählt mit). Dort ablegen: die Seite bleibt. Nicht dort ablegen: die leere Seite ist danach wieder weg. Liegt die App allein auf der letzten Seite, gibt es keine neue leere Seite dahinter. Ohne Halten am Rand wechselt die Seite beim Ziehen nie von selbst.
- [ ] Auf einer anderen Seite auf eine belegte Zelle ablegen: die App fliegt zurück, die Ansicht geht zurück auf ihre Seite.
- [ ] `remove`: das gewählte Element verschwindet und der Bearbeiten-Modus schließt sich (Dock und Befehlszeile sind wieder da); war es das letzte auf der letzten Seite, verschwindet auch die Seite. Ohne Auswahl bleibt `remove` blass.
- [ ] Beenden: `done`, Zurück, Home (die Seite bleibt dabei, kein Sprung auf Seite 1) und Wechsel in eine andere App beenden den Bearbeiten-Modus; Dock und Befehlszeile sind wieder da. Abgelegte Verschiebungen bleiben erhalten.
- [ ] Im Bearbeiten-Modus: seitliches Wischen auf freier Fläche wechselt die Seite; Hochwischen öffnet den Drawer nicht; Runterwischen öffnet weiter die Benachrichtigungen; langer Druck auf eine freie Stelle öffnet das Homemenü nicht.
- [ ] Nach dem Beenden funktioniert alles wie in 0.1.1 und Task 2: Tipp startet Apps (Fläche und Dock), Dock-Umsortieren, `[from dock]`, Befehlszeile, Hochwischen für den Drawer, Runterwischen, langer Druck auf freie Stelle öffnet das Homemenü, Einstellungen.
- [ ] Langer Druck auf eine App im Drawer: alle fünf Aktionen sind ohne Wischen sichtbar (`[info]`, `[uninstall]`, `[to dock]` bzw. `[from dock]`, `[to home]`, `[hide]` bzw. `[show]`, in dieser Reihenfolge, bei Bedarf in zwei Zeilen linksbündig unter dem App-Namen); jede lässt sich bequem antippen, das Suchfeld darunter bleibt an seinem Platz.

#### Task 3, Korrekturrunde 1

- [ ] Eine App auf eine andere Seite ziehen (am Rand halten) und dort auf eine belegte Zelle fallen lassen: die App springt zurück, die Ansicht steht danach genau auf ihrer Seite (nicht halb zwischen zwei Seiten). Gleich danach lässt sich jede App antippen (Auswahl wechselt) und wieder ziehen.
- [ ] Dasselbe, aber direkt nach dem Loslassen Home drücken: der Bearbeiten-Modus endet, die Ansicht steht auf einer ganzen Seite.
- [ ] Während des Ziehens (Finger noch auf dem Glas) die Home-Geste bzw. Home drücken: die App liegt danach wieder auf ihrem alten Platz, nicht auf der Zelle, über der sie gerade war.
- [ ] Dock leer (alle Apps aus dem Dock nehmen), Bearbeiten-Modus: unten steht nur eine Zeile mit `+ widget`, `remove`, `done` in der Höhe der Befehlszeile (ohne `edit page N`); die unterste Rasterzeile ist ganz sichtbar, ihre Apps lassen sich antippen und ziehen. Mit Dock: das Feld nimmt genau den Platz von Dock und Befehlszeile ein, keine Rasterzelle liegt darunter.
- [ ] Nach dem Beenden des Bearbeiten-Modus (done, Zurück, Home) ist die Tastatur zu und öffnet sich nicht von selbst; erst ein Tipp in die Befehlszeile öffnet sie.

### Task 4

**Erst prüfbar, wenn Task 5 installiert ist** (vorher gibt es keinen Weg, ein Widget hinzuzufügen). Bis dahin nur: RootD startet und verhält sich wie nach Task 3.

- [ ] Widget zeigt sich: ein Widget hinzufügen (z. B. eine Sanctumd-Kachel, ein Kalender- oder Uhr-Widget): es erscheint mit seinem eigenen Aussehen in seinen Zellen, rundum mit dem gleichen Abstand zum Zellrand wie ein Widget im Nothing-Launcher; sein Inhalt passt zur Größe (keine abgeschnittene oder winzige Darstellung).
- [ ] Tippen: Knöpfe im Widget funktionieren (öffnen ihre App bzw. lösen ihre Aktion aus), genau einmal pro Tipp.
- [ ] Liste: in einem Widget mit Liste (z. B. Kalender-Agenda, Aufgabenliste) lässt sich die Liste hoch und runter scrollen; dabei öffnet sich weder der Drawer noch die Benachrichtigungsleiste, und die Seite wechselt nicht.
- [ ] Langer Druck auf ein Widget (auch mitten auf eine Liste oder einen Knopf, Finger still halten): das Gerät vibriert, der Bearbeiten-Modus beginnt mit diesem Widget ausgewählt; der Knopf darunter löst beim Loslassen nicht aus. Gleich weiterziehen: das Widget folgt dem Finger und sieht dabei aus wie es selbst (kein grauer Platzhalter), ablegen funktioniert wie bei Apps.
- [ ] Im Bearbeiten-Modus reagiert kein Widget auf Tipps oder Wischen (Tipp wählt es nur aus); nach `done` funktionieren seine Knöpfe wieder.
- [ ] Seite wechseln vom Widget aus: auf einem Widget ohne Liste seitlich wischen: die Seite wechselt (nach einem kurzen Stück Weg folgt sie dem Finger). Auf einem Listen-Widget seitlich wischen wechselt ebenfalls die Seite.
- [ ] Auf einem Widget ohne Liste hochwischen öffnet den Drawer, runterwischen die Benachrichtigungen. Auf einem Listen-Widget scrollt dabei die Liste (Drawer nur von außerhalb des Widgets).
- [ ] Deinstallieren: die App eines Widgets deinstallieren: das Widget verschwindet von der Fläche (war es das Einzige auf der letzten Seite, auch die Seite). RootD läuft weiter.
- [ ] Neustart: RootD in den App-Einstellungen beenden („Beenden erzwingen“), dann Home drücken: alle Widgets sind an derselben Stelle und zeigen ihren Inhalt.
- [ ] App-Update: die App eines Widgets aktualisieren (Play Store): das Widget zeigt danach wieder seinen Inhalt, ohne dass RootD neu gestartet werden muss.
- [ ] Kaputtes Widget: zeigt ein Widget statt seines Inhalts das Feld `widget unavailable` mit `remove`, läuft RootD weiter; `remove` entfernt es (auch ohne Bearbeiten-Modus), langer Druck darauf startet den Bearbeiten-Modus.
- [ ] Absturz-Rückfall: `:crash` in der Befehlszeile: der Nothing-Launcher öffnet sich wie in 0.1.1; danach Home: RootD startet frisch und zeigt die Widgets.

### Task 5

Reihenfolge zum Durchgehen von oben nach unten. Ein „einfaches“ Widget ist eins ohne Einrichtungsbildschirm (z. B. eine Uhr oder eine Sanctumd-Kachel ohne Auswahl).

- [ ] Homemenü: langer Druck auf eine freie Stelle zeigt `[+ widget] [+ app] [wallpaper] [settings]` in dieser Reihenfolge.
- [ ] Widget-Liste: `[+ widget]` öffnet über den ganzen Bildschirm eine Liste im Drawer-Stil: oben `widgets`, darunter je App eine Zeile mit ihrem eingefärbten Symbol (wenn die App im Drawer ist) und ihrem Namen, alphabetisch; darunter je Widget ein gefülltes Feld mit dem Namen und rechts der Größe in Zellen (z. B. `2×2`). Die Liste lässt sich scrollen. Zurück und Home schließen sie, ohne etwas hinzuzufügen.
- [ ] Einfaches Widget hinzufügen: in der Liste antippen: die Liste schließt sich sofort. Beim allerersten Mal fragt Android, ob RootD Widgets anlegen darf (Systemdialog). **Erlauben** (am besten mit „immer erlauben“ für diese App): das Widget erscheint auf der aktuellen Seite an der ersten freien Stelle, in der Größe, die die Liste angezeigt hat; ist die Seite voll, auf einer neuen Seite, und die Ansicht springt dorthin.
- [ ] Systemdialog **ablehnen** (anderes Widget derselben oder einer anderen App wählen, im Dialog abbrechen bzw. Zurück): nichts wird hinzugefügt, die Ansicht bleibt auf der Seite, auf der du warst; kein leeres Feld, kein `widget unavailable`. Danach erneut versuchen und erlauben: klappt.
- [ ] Widget mit Einrichtungsbildschirm (Sanctumd-Verknüpfungs-Widget): antippen, ggf. erlauben, der Einrichtungsbildschirm von Sanctumd öffnet sich. Einrichtung **abschließen**: das Widget erscheint mit der gewählten Verknüpfung.
- [ ] Dasselbe, aber im Einrichtungsbildschirm mit **Zurück abbrechen**: nichts wird hinzugefügt, keine leere Stelle, kein `widget unavailable`; RootD steht wieder auf der Seite von vorher.
- [ ] Zweimal schnell hintereinander auf Widgets in der Liste tippen: es kommt nur ein Dialog bzw. ein Widget.
- [ ] Größe: die Widgets, die auch im Nothing-Launcher liegen, haben in RootD dieselbe sichtbare Größe (Breite und Höhe, Abstand zum Rand) wie dort; die Größe in der Liste passt zu der, die danach auf der Fläche belegt wird.
- [ ] Tippen und Scrollen im neuen Widget: Knöpfe lösen genau einmal aus; eine Liste im Widget scrollt, ohne dass Drawer, Benachrichtigungen oder Seitenwechsel kommen.
- [ ] Langer Druck auf das Widget: Bearbeiten-Modus, das Widget hat den Akzentrahmen und – wenn es seine Größe ändern lässt – kleine Akzent-Quadrate in der Mitte der Kanten (nur an den Kanten, in deren Richtung es sich ändern lässt; ein Widget mit fester Größe hat keine).
- [ ] Verschieben: das Widget ziehen und auf freien Zellen ablegen: es liegt dort; auf belegte Zellen: rot, springt zurück.
- [ ] Größe ändern, größer: ein Quadrat (z. B. rechts) ziehen: die Zellen der neuen Größe leuchten in Akzentfarbe, nur diese Kante bewegt sich (die gegenüberliegende bleibt stehen); loslassen: das Widget hat die neue Größe und zeichnet seinen Inhalt passend dazu neu. Mit dem linken bzw. oberen Quadrat wächst es nach links bzw. oben.
- [ ] Größe ändern, kleiner: ein Quadrat nach innen ziehen: das Widget wird kleiner, aber nie kleiner, als das Widget selbst erlaubt (und nie größer als erlaubt).
- [ ] Größe ändern, blockiert: in Richtung eines anderen Elements ziehen, bis die neue Größe es überdecken würde: die Zellen leuchten rot; loslassen: nichts ändert sich. Über den Rasterrand hinaus geht es nicht.
- [ ] `+ widget` im Bearbeiten-Modus ist jetzt aktiv (nicht mehr blass) und öffnet dieselbe Liste; ein dort gewähltes Widget landet auf der gerade bearbeiteten Seite (bzw. einer neuen, die Ansicht springt hin) und ist danach im Bearbeiten-Modus ausgewählt. Zurück in der Liste führt zurück in den Bearbeiten-Modus.
- [ ] Element auswählen, `remove`: das Element ist weg und der Bearbeiten-Modus schließt sich von selbst
- [ ] Kleines Widget (1×1, in der Größe änderbar): im Bearbeiten-Modus aus der Mitte ziehen verschiebt es; an einem Kanten-Quadrat ziehen ändert seine Größe.
- [ ] `+ widget` im Bearbeiten-Modus, dann im Systemdialog ablehnen bzw. im Einrichtungsbildschirm mit Zurück abbrechen: der Bearbeiten-Modus ist danach wieder an, auf der bearbeiteten Seite, nichts ausgewählt. Aus dem Homemenü abgebrochen: kein Bearbeiten-Modus.
- [ ] Entfernen eines Widgets: danach `[+ widget]` mit demselben Widget: kommt sauber wieder (keine Reste).
- [ ] Neustart: RootD in den App-Einstellungen beenden („Beenden erzwingen“), dann Home: alle hinzugefügten Widgets stehen an derselben Stelle in derselben Größe und zeigen ihren Inhalt.
- [ ] Wenn erreichbar: während der Systemdialog oder der Einrichtungsbildschirm offen ist, das Design wechseln (Schnelleinstellungen: Dunkelmodus an/aus). Danach erlauben bzw. abschließen: das Widget wird trotzdem hinzugefügt; abbrechen: nichts wird hinzugefügt.
- [ ] Home während des Systemdialogs bzw. des Einrichtungsbildschirms: Dialog/Einrichtung verschwinden, nichts wird hinzugefügt; danach klappt ein neuer Versuch.
- [ ] Absturz-Rückfall: `:crash` in der Befehlszeile: der Nothing-Launcher öffnet sich wie in 0.1.1; danach Home: RootD startet frisch und zeigt die Widgets.
