# RootD

Ein Startbildschirm (Launcher) für Android im Terminal-Stil, gebaut für ein einziges Gerät: das Nothing Phone (3).
Kotlin und Jetpack Compose, eckige Kanten, 1-dp-Rahmen, durchgehend DejaVu Sans Mono.

Ein persönliches Projekt. Das Repo ist öffentlich, damit die Builds laufen; eine Lizenz gibt es nicht,
alle Rechte vorbehalten. Es wird weder Nutzung noch Änderung noch Weitergabe erlaubt.

## Stand 0.8.0

Die Kachel `glenn` zeigt ausgeschriebene Worte: `1 waiting`, `running`, `idle`.

0.8.0 räumt auf. Im Termux-Skript `rootd-claude` sind die Befehle `start`, `term`, `new` und `stop` entfernt.
RootD ruft sie seit 0.7.0 nicht mehr auf (es übergibt jeden Tipp an Glenn Code); 0.7.0 hatte sie nur noch
behalten, damit RootD 0.6.0 nicht bricht. Es bleiben `list` (Liste und Zähler der Kachel `glenn`) und `folders`
(die Auswahl hinter `[+ folder]`); beide antworten genau wie in 0.7.0. Gestartet und beendet werden Sitzungen in
Glenn Code. Die Prüfpunkte stehen in `docs/device-checks.md` unter `0.8.0`.

**Was ein alter Aufruf bekommt:** Wer einen der entfernten Befehle aufruft (eine alte App oder jemand in Termux),
bekommt eine klare Antwort statt eines Fehlers der Shell und sonst nichts – kein Aufruf von `claude`, keine Datei
geschrieben, Exit 1:
`{"ok":false,"error":"gone","hint":"removed in 0.8.0 — sessions are started and stopped in Glenn Code"}`
(`term`, das für ein Termux-Fenster gedacht war, als lesbare Zeile mit demselben Inhalt).

**Update:** zuerst RootD 0.8.0 installieren, dann in Termux noch einmal `bash ~/rootd/termux/install.sh`
ausführen (bringt das neue `rootd-claude`). `flock` braucht das Skript nicht mehr, `install.sh` prüft es nicht mehr.

**In der App ändert sich nichts** am Verhalten: Kachel, Liste, Übergabe an Glenn Code, Gesten, Dock, Widgets und
`settings → backup` bleiben wie in 0.7.0. Nur die Zeile für ein fehlendes Werkzeug heißt jetzt
`claude or jq missing in termux` (ohne `flock`).

## Stand 0.7.0

0.7.0 macht aus der Kachel `claude` die Kachel `glenn`: RootD zeigt die Claude-Sitzungen weiter als Liste und
Zähler, startet, beendet und öffnet aber selbst nichts mehr, sondern übergibt jeden Tipp an Glenn Code
(`org.phioster.glenncode`). Die Prüfpunkte stehen in `docs/device-checks.md` unter `0.7.0`.

**Voraussetzung:** Glenn Code 0.2.0 (mit den Aktionen `OPEN_SESSION` und `NEW_SESSION` und seinem Helfer).
**Reihenfolge beim Update:** zuerst RootD 0.7.0 installieren, erst danach in Termux einmal
`bash ~/rootd/termux/install.sh` ausführen (bringt das neue `rootd-claude`). Umgekehrt könnte die alte App
eine Sitzung, die Glenn Code schon führt, ein zweites Mal starten.

**Namen:** Kachel und Liste heißen `glenn` (`> glenn`), der Befehl `:glenn` (kurz `:g`); `:claude` und `:c`
öffnen dieselbe Liste, `:cl` bis `:claud` schlagen `:glenn` vor. Der Bereich in den Einstellungen heißt
`settings → glenn`. Gespeicherte Einstellungen und Stände aus 0.6.0 laden unverändert.

**Was welche Zeile bekommt:** Jede Zeile mit einer Sitzung (laufend, wartend, gespeichert, auch in einem
Termux-Fenster offen) öffnet genau diese Sitzung in Glenn Code. Ein Projektordner ohne Sitzung öffnet Glenn
Codes Box „Neue Sitzung“ mit diesem Ordner. `[+ new project]` fragt nur noch den Namen (geprüft wie bisher)
und öffnet dieselbe Box mit `~/<name>`; den Ordner legt Glenns Helfer an, gestartet wird erst nach der
Bestätigung dort. Ein so übergebenes Projekt kommt in die Ordner von `settings → glenn` und bleibt damit in der
Liste, auch wenn seine Sitzung endet. Der in `[+ new project]` getippte Name wird nur zum Ordnernamen
(`Mein Projekt` → Zeile `mein-projekt`), weil Glenn Code kein Titelfeld hat. Die Liste schließt sich nach
jedem Tipp. Langer Druck zeigt nur `[pin]`.
Fehlt Glenn Code: `glenn code not found`; zu alt (ohne die Aktion): `glenn code too old`; verweigert Android
den Start: `glenn code did not open`; ein Ordner außerhalb des Termux-Home: `folder not in termux home`. Nie
wird still auf eine andere App ausgewichen.

**Was RootD nicht mehr tut:** keine Sitzung starten oder beenden (`[stop]` und `[terminal]` sind weg), kein
Termux-Fenster nach vorn holen, die Claude-App nicht mehr öffnen, keine erste Nachricht mitgeben. Beenden geht
nur in Glenn Code.

**Statusdatei und Rückfall:** Solange Glenns Helfer lebt, nimmt `rootd-claude list` den Zustand aus dessen
Datei `~/.glenncode/status.json` (die Kachel zählt nur wartende Sitzungen: `1 waiting`; läuft eine, aber keine
wartet: `running`; sonst `idle`). Eine Projektzeile zeigt nur den Zustand ihrer eigenen Sitzung; weitere
Sitzungen im selben Ordner haben eigene Zeilen, so zählt eine wartende Sitzung nur einmal. Die Kachel
aktualisiert sich, wenn die Liste geöffnet wird oder die Startseite wieder nach vorn kommt (nach einer
Übergabe an Glenn Code sofort, sonst höchstens alle 15 s), nicht während sie vorn bleibt. Neue Zeilen legt
die Datei nur für laufende Sitzungen an. Ist der Helfer aus,
fehlt die Datei oder ist sie kaputt, antwortet das Skript genau wie in 0.6.0 aus `claude agents`; ein Tipp
übergibt trotzdem an Glenn Code. `[all]` zeigt die Namensliste `~/.claude-sessions`, die Ordner aus
`settings → glenn` und die laufenden Sitzungen, nicht alle Verläufe. Eine Sitzung, die in Glenn Code in einem
Ordner gestartet wurde, der weder in der Namensliste noch in `settings → glenn` steht, erscheint deshalb nur,
solange sie läuft.

**Datenschutz:** Titel, Ordner und Sitzungskennungen kommen in kein Protokoll (weder der App noch des
Skripts); nichts Neues verlässt das Handy. Die App liest von Glenn Code nichts direkt, nur über die Liste des
Skripts, und spricht Glenns Helfer nie an.

## Stand 0.6.0

0.6.0 gibt einen Weg zurück, wenn beim Ausprobieren oder Aufräumen etwas danebengeht: RootD merkt sich
frühere Stände von Startbildschirm und Einstellungen, und jeder kommt mit zwei Tipps zurück. Alles steht in
`settings → backup` (vor `system`; rechts der Stand, etwa `none` oder `5 states`). Die Prüfpunkte stehen in
`docs/device-checks.md` unter `0.6.0`. Vor dem ersten Zurückholen einmal `[save now]`, dann ist der jetzige
Stand sicher.

**Was ein Stand enthält:** den ganzen Inhalt von `settings.json` und `layout.json` – Farben, Kacheln, Dock,
versteckte Apps, eigene Ziele, Nachrichtenquellen, Claude-Ordner, Schalter, die Seiten mit Apps und Widgets
samt Platz und Größe –, dazu Zeitpunkt, Art und RootD-Version. Nicht dabei: das Hintergrundbild (gehört dem
System), Nachrichten, Wetter, Symbole und die Claude-Liste (lädt RootD neu), Dateirechte und Anheftungen (hängen
am Gerät).

**Wann RootD von selbst sichert:** vor der ersten Änderung eines Tages (Ortszeit) an Einstellungen oder
Anordnung den Stand davor als `auto`; ein Tag ohne Änderung legt nichts ab, ein Stand gleich dem zuletzt
abgelegten auch nicht. Vor jedem `[restore]` und `[import]` den Stand von eben als `before restore`. Nie
beim sicheren Start nach einem Absturz und nie, solange `layout.json` nicht lesbar war. Schlägt das Sichern
fehl (Speicher voll), bleibt die Änderung trotzdem; im Bereich steht `could not save a state`.

**Wie viele:** die letzten 7 `auto` und die letzten 3 `before restore`, ältere fallen weg. `[save now]` legt
einen Stand `saved by you` ab; die löscht RootD nie von selbst, höchstens 20, danach sagt `[save now]`
`20 saved – delete one first`. Weil nur die letzten drei `before restore` bleiben, ist nach vier Zurückholen
hintereinander der Ausgangsstand weg – außer er wurde vorher mit `[save now]` abgelegt.

**Zurückholen:** eine Zeile antippen → `[restore] [delete]`. `[restore]` legt zuerst den Stand von eben als
`before restore` ab, setzt dann Einstellungen und Anordnung als Ganzes (nie halb) auf den gewählten Stand,
schließt die Einstellungen, und unten steht kurz `restored`. Keine Rückfrage: der Weg zurück ist die oberste
Zeile `before restore`. Geht etwas schief, bleibt alles wie vorher (`could not save a state` oder
`could not restore`). Ein Stand einer neueren RootD-Version kommt nicht zurück (`made by a newer version`).
`[delete]` entfernt eine Zeile sofort. Apps, die nicht mehr installiert sind, fallen weg; eigene Ziele ohne
Anheftung oder Dateirecht zeigen `gone` bzw. `no access`.

**Widgets:** ein Widget, das noch auf dem Startbildschirm liegt, bleibt einfach. Ein inzwischen entferntes
verbindet RootD neu, wo Android das ohne Nachfrage erlaubt. Sonst, oder wenn das Widget seine Einrichtung
braucht, steht an seinem Platz `tap to restore` mit seinem Namen klein darunter: ein Tipp startet das normale
Hinzufügen für genau diesen Platz (Erlauben-Dialog, Einrichtung), `remove` nimmt das Feld weg. Ist die App
des Widgets nicht mehr installiert, fällt es weg. Ein Widget, das ein Zurückholen entfernt hat, kommt beim
nächsten Zurückholen frisch verbunden wieder; seine eigene Einrichtung (etwa die gewählte Stadt) ist dann weg.

**Datei zum Mitnehmen:** `[export]` schreibt den Stand von eben über Androids „Speichern unter“
(`rootd-backup-2026-12-16.json`), danach steht `exported` im Bereich; gelingt es nicht, steht
`could not save a state`, und eine angefangene Datei wird wieder entfernt (ließ sie sich gar nicht erst öffnen, kann eine leere Datei zurückbleiben). `[import]` liest eine solche Datei und
holt sie zurück wie `[restore]`, mit `before restore` davor. Eine Datei über 1 MB, kaputt oder kein Stand ergibt
`not a rootd backup`, und nichts ändert sich. Nach einer Neuinstallation kommen Widgets als `tap to restore`,
angeheftete Verknüpfungen als `gone` und Datei-Ziele als `no access` zurück – mehr erlaubt Android nicht.
Beim sicheren Start gibt es kein `[restore]` und kein `[import]` (`not during safe start`), `[export]` und
`[save now]` schon.

**Grenze:** Die gemerkten Stände liegen in der App. Wird RootD deinstalliert oder werden seine Daten gelöscht,
sind sie alle weg; nur eine exportierte Datei überlebt das.

**Datenschutz:** Stände liegen nur im privaten Speicher (`files/backups/`, von Androids Sicherung
ausgenommen). Sie enthalten die Namen der eigenen Ziele (Chats, Dateien, Links); den privaten Speicher
verlassen sie nur durch `[export]`, an den Ort, den man selbst wählt. Kein Netz; ins Protokoll gehen nur Arten,
Anzahlen, Widget-Nummern und Fehlerklassen, nie Namen, Adressen, Inhalte oder der Ort eines Exports.

## Stand 0.5.0

0.5.0 macht die Befehlszeile zu mehr als einer App-Suche: sie findet auch, was die Apps selbst an den
Launcher veröffentlichen (Chats, Playlists, …), eigene Links, Dateien und Ordner, und mit `:` kleine
Handgriffe am Gerät. Die Prüfpunkte stehen in `docs/device-checks.md` unter `0.5.0`; vorher in Termux einmal
`bash ~/rootd/termux/install.sh` (legt das neue Skript `rootd-sys` an, siehe `termux/README.md`).

**Was die Befehlszeile findet:** Apps wie bisher; die Verknüpfungen, die Apps veröffentlichen (WhatsApp-Chats
samt Gruppen, Spotify-Playlists und anderes; höchstens 40 je App, 600 zusammen), rechts klein der App-Name und,
wo es sich ableiten lässt, ein Wort (`whatsapp chat`, `spotify playlist`); eigene Ziele aus `settings →
shortcuts` (`link`, `file`, `folder`); mit erteilter Kontakte-Berechtigung auch Kontakte (`call`). Ein Tipp
oder Enter öffnet den obersten Treffer; ein Kontakt aus der normalen Suche öffnet nur die Telefon-App mit der
Nummer und wählt nie. Ohne Treffer öffnet Enter die Websuche wie bisher, `:web <text>` immer.

**Reihenfolge:** Ganz oben stehen Ziele, denen der Besitzer selbst einen Namen gegeben hat, aber nur, wenn
dieser Name (oder ein Wort darin) mit dem Getippten beginnt. Danach kommen die Apps genau in der Reihenfolge
von 0.4.1. Alles andere – fremde Verknüpfungen, Kontakte, Ziele, die nur irgendwo passen – steht darunter und
passt nie über bloße Buchstabenfolge, sodass ohne eigene Ziele und Kontakte die Liste dieselbe ist wie in 0.4.1.

**Langer Druck auf einen Treffer** (Verknüpfung, Link, Datei, Ordner): nur diese Zeile bleibt, darunter
`[name] [tile]`. `[name]` gibt ihm einen eigenen Namen (höchstens 24 Zeichen; leer lassen nimmt einer
App-Verknüpfung den Namen wieder), `[tile]` legt ihn als Kachel oben in die Kachelreihe (höchstens 6
Ziel-Kacheln, sortierbar in `settings → tiles`). Zurück, Weitertippen oder Home schließen das Feld ohne
Änderung.

**`settings → shortcuts`:** listet, was benannt, auf eine Kachel gelegt oder selbst hinzugefügt ist (höchstens
100 Einträge), je Zeile `[name] [tile] [remove]`; darunter `[+ link] [+ file] [+ folder]`. Links mit
gefährlichen Schemata (`javascript:`, `file:`, `content:`, `intent:` und ähnliche) werden abgelehnt; ein
unsichtbares Zeichen am Ende einer eingefügten Adresse fällt weg. „Zum Startbildschirm hinzufügen“ aus jeder
App wird ohne Rückfrage angenommen und landet hier; unten erscheint kurz `added: <name>` über der App, in der man
gerade ist.

**Ordner:** öffnen die Dateien-App direkt in diesem Ordner (so auf dem Gerät des Besitzers geprüft). Nimmt
keine App den Ordner an, öffnet sich ersatzweise Androids Dateiauswahl in diesem Ordner; die gewählte Datei
öffnet RootD dann wie eine Datei.

**Befehle:** `:` allein zeigt die Liste (sechs Zeilen sichtbar, rollt senkrecht), Weitertippen filtert, Enter
führt den obersten aus. Braucht ein Befehl eine Angabe, schreibt Enter nur seinen Namen ins Feld.

| Befehl | Was er tut |
|---|---|
| `:wifi` | öffnet Androids WLAN-Feld |
| `:wifi restart` | WLAN aus, 2 s, wieder an, über Termux (`rootd-sys`); nur ganz ausgeschrieben |
| `:bt` | Bluetooth-Einstellungen |
| `:torch` | Taschenlampe an/aus |
| `:lock` | sperrt wie der Doppeltipp |
| `:shot` | Androids Bildschirmfoto (ohne Tastatur und Text) |
| `:timer 5` | Timer in der Uhr-App, 1 bis 1440 Minuten |
| `:alarm 7:30` | Wecker in der Uhr-App |
| `:call name` | ruft einen Kontakt an (Name ganz ausgeschrieben + Enter oder Tipp auf die Zeile); eine getippte Nummer öffnet nur die Wähltaste |
| `:maps ort` | Kartensuche |
| `:yt suche` | Suche in YouTube Morphe, sonst als YouTube-Adresse |
| `:sp suche` | Suche in Spotify |
| `:web text` | Websuche |
| `:claude` (`:c`), `:news`, `:settings` | wie bisher |
| `:power` | Androids Ausschalt-Menü |
| `:crash`, `:crashloop` | Absturz-Test wie bisher, nur ganz ausgeschrieben |

`:lock`, `:shot` und `:power` brauchen den Dienst „RootD lock“ (ist er aus, öffnen sie die Bedienungshilfen).

**Berechtigungen:** zwei neue, beide erst beim ersten Gebrauch gefragt, nicht beim Start: *Kontakte lesen*
beim ersten Tipp (oder Enter) auf `allow contacts` hinter `:call name`; *Anrufen* beim ersten Anruf eines Kontakts über
`:call` (abgelehnt: die Telefon-App öffnet sich mit der Nummer, man wählt selbst). Dazu ohne Frage
*WLAN-Zustand lesen*, nur für die ehrliche Rückmeldung nach `:wifi restart`.

**Datenschutz:** Nichts davon verlässt das Handy. Die Funktion öffnet keine Netzverbindung und schreibt keine
Namen, Nummern, Links oder Kennungen ins Protokoll. Verknüpfungen und Kontakte liegen nur im Arbeitsspeicher;
gespeichert werden nur die eigenen Einträge in `settings.json` (privater App-Speicher). `:yt`, `:sp`,
`:maps`, `:web` und Links übergeben den getippten Text an die jeweilige App. Der Dienst „RootD lock“ liest
weiterhin nichts vom Bildschirm.

**Wann gelesen wird:** nie beim Start und nie bei jedem Tastendruck. Die Verknüpfungen werden gelesen, wenn die
Befehlszeile den Fokus bekommt oder `settings → shortcuts` aufgeht, und nur, wenn noch nie gelesen wurde, eine
App Änderungen gemeldet hat oder der Stand älter als 10 Minuten ist (eine Abfrage, höchstens 5 Sekunden);
Kontakte ebenso, aber ohne die Änderungsmeldung. Nach einem Absturz-Neustart liest RootD beides nicht von
selbst, solange die Pause gilt, die auch die Widgets und Nachrichtenbilder anhält (sie endet mit `[load widgets]`;
ohne pausierte Widgets beim ersten Tipp in die Zeile oder Öffnen der Nachrichtenseite nach den ersten 10
Sekunden). `settings → shortcuts` liest auch während der Pause, weil man die Liste dann sehen will. Ein `:call name` liest die Kontakte trotzdem, weil man sie dann will.

**Wenn RootD nicht die Standard-Start-App ist:** Android gibt die Verknüpfungen der Apps nur der Start-App. Die
nicht benannten Verknüpfungen fallen dann beim nächsten Lesen aus den Treffern, und „Zum Startbildschirm
hinzufügen“ kommt bei RootD nicht an. Apps, Links, Dateien, Ordner, Kontakte und alle Befehle gehen weiter.
Benannte oder auf eine Kachel gelegte Verknüpfungen sollen laut Android-Dokumentation weiter öffnen (auf dem
Gerät noch zu prüfen); sonst steht `set rootd as home app first`. `settings → shortcuts` sagt oben `not the
home app: app shortcuts are off`.

**Bekannte Grenzen:**

- Jede App kann RootD eine Anfrage „Zum Startbildschirm hinzufügen“ schicken, und RootD nimmt sie ohne
  Rückfrage an. Eingetragen wird aber nur, was das System danach wirklich als bei RootD angeheftet meldet, mit
  dem Namen, den das System nennt; eine gefälschte Anfrage legt also nichts an. Ist RootD nicht die
  Standard-Start-App, kommt `set rootd as home app first` und es wird nichts eingetragen. Kommen zwei Anfragen
  innerhalb eines Augenblicks, sagt die zweite `could not add` (noch einmal hinzufügen).
- Verknüpfungen, die im Nothing-Launcher angeheftet waren, sieht RootD nicht (Android zeigt jedem Launcher nur
  die eigenen); sie werden einmal neu hinzugefügt.
- Groß- und Kleinschreibung zählt beim Suchen nicht, Umlaute werden aber nicht gleichgesetzt (`a` findet
  kein `ä`).
- Ein Kontakt, dessen Name nur aus Zeichen einer Telefonnummer besteht (Ziffern, `*`, `#`, ein `+` am Anfang,
  Leerzeichen `-` `/` `(` `)` `.`, mindestens eine Ziffer; etwa `110`, `(1)`, `1-2`), ist hinter `:call` nicht per
  Namen erreichbar (das Getippte gilt als Nummer und öffnet nur die Wähltaste); in der normalen Suche ist er zu
  finden, ein Tipp öffnet dort die Wähltaste mit seiner Nummer.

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
pkg install jq                     # falls noch nicht da
bash ~/rootd/termux/install.sh
```

`install.sh` kopiert `termux/rootd-claude` nach `~/.local/bin/rootd-claude`, prüft `jq`, `claude` und die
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

- 0.8.0 (Aufräumen: Start- und Stopp-Befehle aus dem Termux-Skript entfernt) wartet auf den Gerätetest des
  Besitzers (`docs/device-checks.md`, Abschnitt `0.8.0`); erst danach Tag und Release
- 0.7.0 (Kachel `glenn`, Übergabe an Glenn Code) ist am 2026-12-16 erschienen (Tag `v0.7.0`)
- 0.6.0 (Stände sichern und zurückholen) ist am 2026-12-16 erschienen (Tag `v0.6.0`)
- Nicht in 0.6.0: Sicherung in eine Cloud, zeitgesteuerte Sicherung im Hintergrund, Stände benennen, nur
  einzelne Teile eines Stands zurückholen
- Ordner für Apps (ursprünglich als 0.6.0 geplant) sind zurückgestellt: der einzige Anwendungsfall, die
  Termux-Skripte auf dem Startbildschirm, ist durch die Claude-Kachel erledigt
- Nicht in 0.5.0: Ziele im Dock oder als Feld auf den Seiten, Kontakte als Kacheln (dafür einen Link
  `tel:+49…` anlegen), eigene Kurznamen für Apps, Symbole in der Trefferliste, ein Flugmodus-Befehl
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

- Tests laufen nur auf GitHub Actions, nie auf dem Handy: Änderung hochladen (`git push`), dann den Lauf lesen
  (`gh run watch <id> --exit-status`, bei Fehlern `gh run view <id> --log-failed`). Der Lauf führt die
  Logik-/Unit-Tests (`gradle testReleaseUnitTest`) und die Tests des Termux-Skripts (`termux/test.sh`) aus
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
