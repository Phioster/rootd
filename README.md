# RootD

Ein Startbildschirm (Launcher) für Android im Terminal-Stil, gebaut für ein einziges Gerät: das Nothing Phone (3).
Kotlin und Jetpack Compose, eckige Kanten, 1-dp-Rahmen, durchgehend DejaVu Sans Mono.

Ein persönliches Projekt. Das Repo ist öffentlich, damit die Builds laufen; eine Lizenz gibt es nicht,
alle Rechte vorbehalten. Es wird weder Nutzung noch Änderung noch Weitergabe erlaubt.

## Stand 0.4.1

0.4.1 ist ein kleines Nachfolge-Release: Statuskacheln mit kleiner Einheit (Akku in %, Speicher als freier Platz in GB), `hide ads` für die Nachrichtenseite, `[+ folder]` in den Claude-Einstellungen und eine schnellere Claude-Liste. Die Prüfpunkte stehen in `docs/device-checks.md` unter `0.4.1`.

0.4.0 bringt eine Nachrichtenseite links von Seite 1: die neuesten Schlagzeilen aus frei abrufbaren Feeds
(RSS und Atom), mit Bildern. Sie ersetzt den Google-Feed, den Google für andere Launcher nicht freigibt. Die
offenen Prüfpunkte stehen in `docs/device-checks.md` unter `0.4.0`.

- Öffnen: auf Seite 1 nach rechts wischen oder `:news` in der Befehlszeile. Schließen: nach links wischen,
  Zurück oder Home; alle drei führen auf Seite 1. Wer aus der Seite heraus eine andere App öffnet, kommt danach auf
  Seite 1 zurück; nur nach einem geöffneten Artikel führt Zurück im Browser wieder auf die Nachrichtenseite
- Auf der Seite ist das Dock ausgeblendet, die Befehlszeile bleibt. Die Seite gehört nicht zum Raster: keine
  Widgets, kein Bearbeiten-Modus
- Kopf `> news`, rechts `updated HH:MM` (beim Laden `loading…`, ohne Netz `offline` mit der Uhrzeit des
  gespeicherten Stands); ein Tipp darauf lädt neu
- Darunter die Themen: `[all]` und je ein Knopf pro Thema mit mindestens einer eingeschalteten Quelle; die
  Knöpfe brechen in eine zweite Zeile um. Das gewählte Thema bleibt gemerkt
- Die Liste: neueste zuerst, über alle Quellen des Themas gemischt; je Meldung Quelle, Alter und Schlagzeile.
  Die oberste Meldung zeigt ihr Bild groß, die übrigen ein kleines quadratisches Bild rechts; eine Meldung ohne
  Bild ist eine Textzeile. Hat eine Meldung kein eigenes Bild, kommt an seine Stelle, wenn vorhanden, das Logo
  der Quelle (bei den beiden Polizei-Quellen das Behördenlogo) auf weißem Grund
- Ein Tipp auf eine Meldung öffnet den Artikel im Standard-Browser. Dieselbe Meldung aus zwei Quellen (gleicher
  Link oder gleiche Schlagzeile, etwa Ruhr Nachrichten und Hellweger Anzeiger) steht nur einmal da. Viele
  Artikel von Ruhr Nachrichten und Hellweger Anzeiger liegen hinter einer Bezahlschranke
- `hide ads` (in `settings → news`, an ab Werk) blendet Meldungen aus, die der Herausgeber in der Schlagzeile als
  Werbung kennzeichnet (etwa `Anzeige:`); Werbung ohne solche Kennzeichnung erkennt es nicht

**Quellen nach Thema** (alle einzeln abschaltbar):

- `lokal`: Kamenweb; Ruhr Nachrichten Kamen, Unna und Dortmund; Hellweger Anzeiger Kamen und Unna
- `polizei`: Polizei Kreis Unna, Polizei Dortmund (Presseportal)
- `welt`: tagesschau, Spiegel
- `tech`: heise, golem, t3n, Ars Technica
- `android`: Android Authority, 9to5Google, Caschys Blog
- `ai`: The Decoder, The Verge
- `hardware`: Hackaday
- `games`: GameStar

**Was geladen wird und wann:** RootD lädt die Feeds selbst, ohne Termux und ohne fremden Dienst dazwischen.
Geladen wird nur, wenn die Seite sichtbar wird und der letzte Versuch älter als 15 Minuten ist, wenn man am
Listenanfang nach unten zieht oder den Kopf antippt, und wenn in den Einstellungen eine Quelle dazukommt oder
wieder eingeschaltet wird. Im Hintergrund lädt nichts, es gibt keine Benachrichtigungen. Der letzte Stand
(Meldungen, nicht die Bilder) liegt in `files/news.json` und erscheint sofort; ohne Netz bleibt er stehen.
Fällt eine Quelle aus, behält sie ihre alten Meldungen, die anderen werden trotzdem neu geladen. Bilder
werden erst geladen, wenn ihre Zeile ins Bild kommt. Nach einem Absturz-Neustart lädt die Seite weder Meldungen
von selbst (nur auf Herunterziehen) noch Bilder, bis `[load widgets]` getippt ist oder, ohne pausierte
Widgets, die ersten 10 Sekunden nach dem Start vorbei sind; danach lädt sie wieder wie gewohnt, wenn sie sichtbar
wird.

**Grenzen:** Meldungen älter als 3 Tage werden nicht gezeigt, je Quelle höchstens 30. Ein Feed darf höchstens
2 MB groß sein (der Rest wird abgeschnitten), ein Bild höchstens 4 MB. Höchstens 4 Feeds werden gleichzeitig
geladen, jeder Abruf darf 10 Sekunden dauern, ein ganzes Neuladen 25 Sekunden. Die Bilder liegen in einem
Speicher auf dem Gerät, der nie größer als 30 MB wird (die ältesten fliegen zuerst raus). Zählpixel und
winzige Bilder (unter 100 Pixel Kantenlänge) gelten als „kein Bild“.

**Datenschutz:** RootD fragt nur bei diesen Adressen an:

- der Feed-Adresse jeder eingeschalteten Quelle
- den Bildadressen, die in diesen Feeds stehen, und den Logos der Quellen: dem Logo, das der Feed selbst
  angibt, den beiden Behördenlogos (`cache.pressmailing.net`) und einmal je Quelle
  `https://<Host des Feeds>/apple-touch-icon.png` (ein Fehlschlag wird 7 Tage gemerkt)

Alles nur über `https`: eine Adresse mit `http://` wird als `https://` abgerufen, unverschlüsselter Verkehr
bleibt gesperrt. Bilder werden nicht von IP-Adressen geladen, und eine Weiterleitung beim Bild wird nur zu
einer `https`-Adresse mit richtigem Hostnamen gefolgt. Bei Feeds folgt RootD Weiterleitungen nur innerhalb von
`https`; auf welchen Host sie führen, prüft es dort nicht. Von RootD selbst geht nur die Kennung
`User-Agent: RootD (feed reader)` mit, bei einem Feed außerdem die Versionsangabe, die derselbe Server beim
letzten Mal geliefert hat (damit er „nicht geändert“ antworten kann); dazu nur, was jede Anfrage technisch
braucht. Keine Cookies, keine Herkunftsseite, keine Gerätekennung.

**Eigene Quelle hinzufügen:** `:settings`, Bereich `news`, `[+ feed]`. Name, Thema (einer der Knöpfe oder ein
eigenes Wort; `all` geht nicht) und die Adresse des Feeds eintragen, `[add]`. RootD ruft die Adresse einmal ab:
ist es ein lesbarer Feed, steht die Quelle sofort in der Liste und ihre Meldungen erscheinen auf der Seite;
sonst kommt `not a feed` oder `not reachable`, und das Formular bleibt offen. Eigene Quellen haben `[remove]`;
`[reset sources]` (zweimal tippen) stellt die Startliste wieder her und entfernt alle eigenen Quellen.

**Abschalten:** `:settings`, Bereich `news`, Schalter `NEWS PAGE` aus. Dann gibt es die Seite nicht, der Wisch
nach rechts auf Seite 1 tut nichts, und RootD lädt keine Feeds und keine Bilder.

**Doppeltipp sperrt:** Ein Doppeltipp auf eine freie Stelle einer Startseite sperrt das Handy und schaltet das
Display aus; Fingerabdruck und Gesichtserkennung entsperren danach wie gewohnt. Nicht auf Widgets, Kacheln mit
eigener Funktion (die RAM-Kachel hat keine und zählt wie die freie Fläche), Dock oder Befehlszeile, nicht im
Bearbeiten-Modus, nicht bei offenem Menü, `[from dock]`-Feld, Drawer, Einstellungen, Claude-Bereich oder auf der
Nachrichtenseite; galt eine dieser Sperren beim ersten Tipp, sperrt der Doppeltipp nicht. Scheitert das Sperren,
steht `lock failed` in der Befehlszeile. Einmalig nötig: in den Android-Einstellungen unter
Bedienungshilfen „RootD lock“ einschalten (Android fragt dabei mit einem eigenen Warnhinweis einmal nach). Der
erste Doppeltipp öffnet diese Seite selbst; meldet Android dort
„eingeschränkte Einstellung“, zuerst in den App-Infos von RootD über ⋮ „eingeschränkte Einstellungen
zulassen“. Abschalten: `:settings`, Bereich `home`, Schalter `DOUBLE TAP LOCKS`. Datenschutz: Der Dienst
„RootD lock“ wird nur zum Sperren benutzt; er liest nichts vom Bildschirm, bekommt keine Ereignisse und
keine Tasten.

## Stand 0.3.0

0.3.0 bringt den Claude-Bereich: eine Statuskachel `claude` und eine Liste der Claude-Code-Sitzungen, die über
dem Dock aufklappt. RootD fragt die Sitzungen über Termux ab; dafür braucht es einmal den Termux-Teil (unten).
Die offenen Prüfpunkte stehen in `docs/device-checks.md` unter `0.3.0`.

- Kachel `claude` (siebte Kachel, dritte Reihe; in `tiles` abschaltbar und sortierbar): `N run`, `N wait`, sobald
  eine Sitzung auf eine Antwort wartet, sonst `idle`; `setup`, wenn in Termux etwas fehlt
- Tipp auf die Kachel oder `:c` öffnet die Liste: wartende Sitzungen zuerst, dann laufende, angeheftete Projekte,
  zuletzt benutzte; jede Sitzung trägt den Namen aus der eigenen Liste `~/.claude-sessions`, nur wenn der
  dort leer ist, den Namen aus der Claude-App (laufend) oder ihren eigenen Titel
- Tipp auf eine Zeile startet die Sitzung im Hintergrund und holt die Claude-App nach vorne; läuft sie schon, nur
  die App. Nie zwei Prozesse auf einer Sitzung, mit einer Lücke: startet das Termux-Widget bzw. ein Shortcut
  dieselbe Sitzung in denselben zwei Sekunden, kennt es RootDs Sperre nicht (siehe `termux/README.md`)
- Langer Druck: `[terminal]` (die Sitzung im Termux-Fenster) und `[pin]`/`[unpin]`; bei einer Sitzung, die im
  Hintergrund läuft, dazwischen `[stop]`: beendet genau diese eine Sitzung ohne Rückfrage (der lange Druck ist die
  Sicherung), die Zeile zeigt `stopping`, die Liste bleibt offen. Das Gespräch bleibt erhalten, ein Tipp auf die
  Zeile setzt es fort. Kein `[stop]` für eine Sitzung im Termux-Fenster, für eine Zeile, die gerade startet, und
  für eine Projektzeile mit mehreren laufenden Sitzungen
- `[all N]`: die ganze Liste mit Filterzeile (Titel, Name aus der Claude-App oder eigener Titel, Ordnername)
- `[+ new project]`: Name und Beschreibung; legt Ordner, Sitzung und die Zeile in `~/.claude-sessions` an wie
  „Neue Idee“ und öffnet die Claude-App
- Fehlt etwas (Termux, Berechtigung, `allow-external-apps`, das Skript, `claude`, `jq` oder `flock`), sagt eine
  Zeile oben in der Liste, was; läuft Termux nicht (nach einem Neustart), `open termux once`. Der Rest von
  RootD läuft normal weiter
- Die Liste schließt sich nach jeder Aktion (außer `[pin]` und `[stop]`), bei Tipp daneben, Zurück und Home von
  selbst
- Einstellungen, Bereich `claude`: angeheftete Einträge mit `[unpin]` (Anheften ordnet nur; eine abgeheftete
  Projektzeile bleibt in der Liste), darunter `folders`, die Projektordner der Liste, je mit `[remove]`, dann der
  Termux-Zustand mit `[check]`. Anfangs sind es Sanctumd, Glyphsmith und Flaresmith plus jeder vorher angeheftete
  Ordner; `[+ new project]` fügt seinen Ordner hinzu. `[remove]` wirkt sofort. `[+ folder]` unter der Liste klappt
  die Ordner direkt im Termux-Home auf, die noch fehlen (ohne versteckte, `storage` und
  `claude-aufraeum-sicherung-*`); ein Tipp auf einen fügt ihn hinzu und klappt zu, ein zweiter Tipp auf
  `[+ folder]` klappt ohne Hinzufügen zu; das Feld `filter` über den Ordnern kürzt die lange Liste beim Tippen. Meldet es `run termux/install.sh in termux`, ist das Termux-Skript älter
  als RootD: `install.sh` noch einmal laufen lassen

### Termux-Teil einrichten

Einmal in Termux (das Repo liegt unter `~/rootd`):

```
pkg install jq util-linux          # jq und flock, falls noch nicht da
bash ~/rootd/termux/install.sh
```

`install.sh` kopiert `termux/rootd-claude` nach `~/.local/bin/rootd-claude`, prüft `jq`, `flock`, `claude` und die
Zeile `allow-external-apps = true` in `~/.termux/termux.properties` und sagt, was fehlt. Es ändert sonst
nichts, auch keine bestehenden Skripte. Nach jedem Update des Repos wieder ausführen.

**Die Falle bei `allow-external-apps`:** Termux liest `termux.properties` nur neu ein, wenn sein Fenster offen
ist. Nach dem Eintragen also Termux **öffnen** und dort `termux-reload-settings` ausführen. Zeigt RootD
`termux: open termux, run termux-reload-settings`, obwohl die Zeile schon drinsteht, ist genau das der Grund.
Termux nie „Beenden erzwingen“: das beendet alle laufenden Claude-Sitzungen.

Beim ersten Start von 0.3.0 fragt RootD einmal nach der Berechtigung „Befehle in Termux ausführen“. Wurde sie
verweigert, holt `[grant]` in der Liste sie nach (oder öffnet die App-Seite in den Systemeinstellungen, wenn
Android nicht mehr fragt).

Mehr zum Skript (Befehle, Ausgabe, was es nie anfasst): `termux/README.md`.

## Stand 0.2.0

0.2.0 bringt Seiten zum seitlichen Wischen mit einem Raster aus vier Spalten, auf das Widgets anderer
Apps und einzelne Apps gelegt werden. Die Widgets aus dem Nothing-Launcher müssen einmal neu platziert
werden: Android lässt keinen Launcher das Layout eines anderen übernehmen. Die offenen Prüfpunkte stehen
in `docs/device-checks.md`.

- Seiten: seitlich wischen; Seite 1 behält oben die Statuskacheln, Dock und Befehlszeile stehen auf allen Seiten; Seiten entstehen und verschwinden von selbst
- Die Zeilen füllen die freie Höhe jeder Seite genau aus (auf diesem Gerät 8 Zeilen auf den weiteren Seiten), ohne Rest oben oder unten
- Wird eine Seite vorübergehend kleiner (mehr Statuskacheln, erste Dock-App, eine Querformat-App), rücken Elemente, die nicht mehr passen, nur in der Anzeige auf freie Felder; `layout.json` bleibt unverändert, und mit der alten Höhe steht alles wieder an seinem Platz. Geschrieben wird die angepasste Anordnung erst mit der nächsten eigenen Bearbeitung
- Widgets: `[+ widget]` im Homemenü zeigt je App eine aufklappbare Zeile mit ihren Widgets und deren Größe in Zellen; das Widget landet auf der ersten freien Stelle der Seite, Einrichtungsbildschirme laufen mit, Abbrechen fügt nichts hinzu; ein Widget, das nicht lädt, zeigt `widget unavailable` mit `remove`
- Apps auf der Fläche: `[+ app]` im Homemenü oder `[to home]` im Drawer
- Bearbeiten-Modus: langer Druck auf ein Element; ziehen (auch über den Seitenrand), Widgets an den Kanten in der Größe ändern, `+ widget`, `remove`, `done`; das ganze Raster ist dabei als Felder zu sehen; `remove` beendet den Modus gleich mit; ein Tipp auf eine freie Stelle hebt die Auswahl auf, ohne Auswahl beendet er den Modus; die Statuskacheln reagieren darin nicht
- Einstellungen in aufklappbaren Bereichen (`theme`, `tiles`, `dock`, `drawer`, `home`, `system`), immer höchstens einer offen; im Bereich `home` Seiten und Elemente zählen und `[reset home layout]`
- Hintergrund im Bereich `theme`: `preset`, `OLED black` (große Flächen und die Felder der Startseite echt schwarz, Listenzeilen eine Stufe darüber) oder `anthracite`
- Ein Widget-Hinzufügen aus dem Homemenü, das scheitert, meldet `widget not added` in der Befehlszeile (Abbrechen durch den Besitzer bleibt still)
- Der Drawer öffnet nur noch durch Hochwischen (der Pfeil entfällt)

Aus 0.1.1 bleibt:

- Statuskacheln im Raster mit drei Spalten: Uhr, Datum (Tipp öffnet den Kalender), Wetter (Open-Meteo, grober Standort), Akku, RAM, Speicher; Reihenfolge und Deckkraft einstellbar. Akku zeigt `37 %` (beim Laden `37 % +`), RAM den freien Arbeitsspeicher (`4.1 gb`), Speicher den freien Platz
  in GB wie die Systemeinstellungen (`133 gb`, unter 10 mit einer Stelle hinter dem Punkt, abgerundet); die Einheit
  steht klein und blass hinter der Zahl, das `%` in der Android-Schrift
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

- 0.4.1 (kleine Reste): die Claude-Liste kommt schneller (Titel der Transkripte zwischengespeichert, gleiche
  Ausgabe); Namen in `~/.claude-sessions` ohne Leerzeichen an den Enden; gleiche Abstände zwischen `[terminal]`
  `[stop]` `[pin]`; die Nachrichten laden einmal nach, wenn die Pause nach einem sicheren Start bei offener Seite
  endet; `[+ folder]` in `settings → claude`; Statuskacheln mit kleiner, blasser Einheit und freiem Speicher in GB;
  `hide ads` blendet als Werbung gekennzeichnete Meldungen aus. Gerätetest: `docs/device-checks.md`, Abschnitt
  `0.4.1`
- Ein Google-Feed (Discover) links vom Startbildschirm kommt nicht: Google gibt ihn nur für ausgewählte
  Launcher frei. An seiner Stelle steht seit 0.4.0 die eigene Nachrichtenseite.
- Für die Nachrichtenseite nicht in dieser Version: Suche nach Stichworten, Gelesen-Markierung,
  Benachrichtigungen, ein eigener Artikel-Leser, Laden im Hintergrund

## Bauen

- `nice -n 19 tools/ktest.sh` – Logiktests (`core/`) auf dem Handy
- `nice -n 19 termux/test.sh` – Tests des Termux-Skripts (nur in einem Wegwerf-HOME, mit Platzhalter-`claude`)
- Die APK baut nur GitHub Actions (`build.yml`); ein Tag `v*` löst zusätzlich das Release aus

## Wenn es abstürzt

RootD fängt Abstürze ab und fällt auf den Nothing-Launcher zurück. Stürzt es kurz nach dem Start
mehrfach hintereinander ab, leitet jeder Home-Druck dorthin um. Dann steht die Benachrichtigung
`rootd crashed` mit `[retry rootd]` da; Antippen öffnet RootD wieder. Das RootD-Symbol im
Nothing-Launcher anzutippen versucht es ebenfalls erneut. Die Benachrichtigung gibt es nur, wenn die
Benachrichtigungs-Berechtigung erteilt wurde; sonst ist das Antippen des RootD-Symbols der Weg zurück.
Beim Absturz-Rückfall wird kein Widget geladen. Startet RootD direkt nach einem Absturz oder über
`[retry rootd]`, legt es keine Widget-Ansicht an: jede Widget-Zelle zeigt `widget paused` mit `remove`,
über dem Dock steht `widgets paused after a crash` mit `[load widgets]`, das alle wieder lädt (für diesen
Prozess). So lässt sich ein Widget, das RootD abstürzen lässt, ohne erneuten Absturz entfernen. Der Stacktrace liegt in `files/last-crash.txt`; in den Einstellungen zeigt „last crash“ die ersten
4000 Zeichen davon.

Standard-Start-App zurückstellen: Systemeinstellungen, Apps, Standard-Apps, Start-App, dort wieder den
Nothing-Launcher wählen.

## Herkunft

Es wurde kein Code aus anderen Launchern übernommen. Farbschemas und Bausteine stammen aus den eigenen
Apps Sanctumd und Glyphsmith. Die Schrift ist DejaVu Sans Mono; ihre Lizenz liegt in
`app/src/main/assets/fonts/`.
