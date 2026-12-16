# rootd-claude

Kleines Termux-Skript, über das RootD die Claude-Sitzungen anzeigt. Seit RootD 0.7.0 ruft die App
nur noch `list` (die Liste und den Zähler der Kachel `glenn`, mit dem Zustand aus Glenn Codes Statusdatei)
und `folders` (die Auswahl hinter `[+ folder]`) auf; Starten, Öffnen und neue Projekte übernimmt Glenn Code.
`start`, `term`, `new` und `stop` bleiben nur für RootD 0.6.0 und entfallen mit 0.8.0. RootD ruft es per
`RUN_COMMAND` auf; es gibt immer genau ein JSON-Dokument aus (nur `term` nicht: es wird zu `claude` oder schreibt bei einem Fehler eine
lesbare Zeile ins Termux-Fenster, Exit 1).

```
rootd-claude list [<projektordner>…]   # die Ordner aus RootDs Einstellungen (glenn → folders)
rootd-claude start <key>              # key = s:<sitzungs-id> | p:<ordner> (nur noch für RootD 0.6.0, entfällt mit 0.8.0)
rootd-claude term <key>               # Sitzung im Termux-Fenster (nur noch für RootD 0.6.0, entfällt mit 0.8.0)
rootd-claude new <name> <beschreibung> # (nur noch für RootD 0.6.0, entfällt mit 0.8.0)
rootd-claude stop <key>               # beendet genau eine Hintergrund-Sitzung (nur noch für RootD 0.6.0, entfällt mit 0.8.0)
rootd-claude folders                  # nur lesend: die Ordner direkt in ~ für [+ folder]
```

RootD 0.7.0 ruft nur noch `list` und `folders` auf; jeden Tipp übergibt es an Glenn Code. `start`, `term`, `new`
und `stop` bleiben unverändert für eine Version, weil RootD 0.6.0 sie aufruft und `install.sh` vor der neuen App
laufen kann.

**Woher die Liste kommt:** Die Zeilen kommen aus `~/.claude-sessions` und den angehefteten Ordnern, Titel und
`last` aus den Transkripten. Ob eine Sitzung läuft, wartet oder fertig ist, steht in der Statusdatei von Glenn Code,
`~/.glenncode/status.json`, solange dessen Helfer lebt (`pid` aus der Datei, `kill -0`). Lebt er nicht, fehlt die
Datei, ist sie kaputt oder größer als 2 MiB, antwortet `list` Byte für Byte wie in 0.6.0 aus `claude agents --json`
und den Transkripten (siehe unten).
Mit der Datei: `working`, `waiting` und `idle` laufen (`wait` bei `waiting`, `idle` bei `idle`, ein unbekannter
Zustand zählt wie `idle`), `done`, `stopped` und `failed` nicht; `claude agents` wird nicht gefragt, `agents` ist
`true`, `bg` und `term` sind immer `false` (RootD 0.6.0 bietet dann kein `[stop]` und holt Termux nicht nach vorn).
Der Titel ist der Name aus `~/.claude-sessions`, sonst der `title` der Datei, sonst der aus `claude-titel`; `last` ist
das Neuere aus Transkript und Datei. Eine Projektzeile nimmt nur den Zustand der Sitzung mit ihrer eigenen
Kennung (der neuesten im Ordner); hat ihr Ordner kein Transkript, bekommt sie die Kennung der neuesten laufenden
Sitzung dort. Die anderen Sitzungen im Ordner haben eigene Zeilen, so zählt eine wartende Sitzung nur einmal.
Kennungen werden auf beiden Seiten klein verglichen (ausgegeben wird die der Zeile, wie sie ist). Laufende
Sitzungen, die keine Zeile haben, werden eigene Zeilen (Titel darf leer sein); beendete fügen nie Zeilen hinzu. Die Datei ist feindlicher Text: ein
kaputter Eintrag fällt einzeln weg, Titel werden einzeilig und höchstens 200 Zeichen, ein `cwd`, das nicht absolut
ist oder Steuerzeichen enthält, wird leer, gelesen werden höchstens die ersten 500 Einträge; nichts davon kommt nach
stderr.

## Einrichten

```
bash ~/rootd/termux/install.sh
```

Kopiert das Skript nach `~/.local/bin/rootd-claude` (überschreibt nur ein früheres
`rootd-claude`), prüft `jq`, `flock`, `claude` und `allow-external-apps = true` in
`~/.termux/termux.properties` und sagt, was fehlt; ob `~/.glenncode/status.json` da ist, meldet es nur als
Hinweis. Tests: `termux/test.sh` (laufen nur in einem Wegwerf-HOME, mit falscher Statusdatei und falschem Helfer).

**`allow-external-apps`:** Termux liest `termux.properties` nur neu ein, wenn sein Fenster offen
ist. Nach dem Eintragen von `allow-external-apps = true` also Termux öffnen und dort
`termux-reload-settings` ausführen. Zeigt RootD `termux: open termux, run termux-reload-settings`,
obwohl die Zeile schon drinsteht, ist genau das der Grund. Termux nie „Beenden erzwingen“: das
beendet alle laufenden Claude-Sitzungen.

`list` gibt `{"v":1,"agents":true|false,"items":[…]}` aus, je Eintrag
`{key,kind,id,title,dir,last,running,wait,bg,idle,term}` und wahlweise `alias`. `title` einer Sitzung ist der
Name aus `~/.claude-sessions` (Leerzeichen und Tabs an den Enden abgeschnitten), sonst (Name leer oder nur
Leerzeichen) bei einer aktiven Sitzung der Name,
den `claude agents --json` meldet (wie in der Claude-App; leer zählt nicht), sonst der eigene Titel aus
`claude-titel`. Derselbe Name geht beim Start an `--remote-control` (nie ein leerer oder nur aus Leerzeichen
bestehender: dann `claude`); `new` schneidet den Namen genauso zu. `alias` ist der andere bekannte
Name, wenn er vom gezeigten Titel abweicht: zuerst der Name aus der Claude-App, sonst der Titel aus
`claude-titel` (damit der Filter in RootD die Sitzung auch unter ihm findet). `running`: die Sitzung ist aktiv, bei einer
Projektzeile irgendeine Sitzung in ihrem Ordner. `wait`: eine davon wartet auf den Besitzer, also
`status` = `waiting` (eine Rückfrage, Erlaubnis oder ein Dialog ist offen; dazu `waitingFor`), oder
`state` = `blocked` ohne `status` (der Prozess ist weg). `blocked` mit `status` `idle` oder `busy` wartet nicht
(Entscheidung des Besitzers 2026-12-15). `idle`: aktiv, keine wartet, und jede hat ihren Zug beendet (`status`
`idle`, oder ohne `status` mit `state` `done`); RootD zeigt dann `idle` statt `running` und zählt sie auf der
Kachel nicht mit (ein älteres Skript ohne `idle` heißt für RootD: wie bisher). `bg`: genau eine Sitzung ist aktiv (bei einer
Projektzeile: genau eine in ihrem Ordner), und sie läuft im Hintergrund – nur dann bietet RootD `[stop]` an
(ein älteres Skript ohne `bg` heißt für RootD: kein `[stop]`). `term`: eine der aktiven Sitzungen ist in einem Termux-Fenster offen (`kind` `interactive`, auch wenn sie dort
auf eine Antwort wartet). RootD hängt sich an so eine nicht an, sondern holt bei Tipp und `[terminal]` nur Termux
nach vorn (`open in termux`; Entscheidung des Besitzers 2026-12-16; ein älteres Skript ohne `term` heißt für RootD:
wie bisher). `term <key>` lehnt sie weiter ab (`running`, im Fenster die Zeile `this session is open in another
termux terminal: swipe in from the left edge to switch`). `agents:false` heißt: `claude agents --json` hat
nicht geantwortet, ob etwas läuft, ist unbekannt.

Den Titel aus `claude-titel` merkt sich `list` in `~/.cache/rootd/claude-titles` (je Transkript Pfad,
Änderungszeit, Größe, Titel). Ist das Transkript unverändert (gleiche Zeit und Größe), wird es nicht noch
einmal gelesen. Die Datei hält nur die Transkripte der letzten Liste, wird über eine Temp-Datei ersetzt und
darf fehlen oder kaputt sein: dann werden die Titel einfach neu gelesen. Sie liefert nie mehr als einen Titel.

`start` antwortet `{"ok":true,"state":"started"|"running"|"starting"}` oder
`{"ok":false,"error":"…"}` (`unknown`, `dir`, `usage`, `agents`, `unsaved`, `start`, `copy`, `lock`),
`new` `{"ok":true,"key":"s:<id>","dir":"<ordner>"}` oder `{"ok":false,"error":"…"}` (`name`, `exists`,
`mkdir`, `dir`, `start`, `noid`). Fehlt `jq`, `claude` oder (bei `start`/`term`) `flock`, antwortet der
Befehl `{"ok":false,"error":"jq missing"}` bzw. `"claude missing"` bzw. `"flock missing"` (Exit 1), nie
mit einem nackten Exit 127.

`folders` antwortet `{"ok":true,"folders":["name",…]}`: die Ordner (oder Links auf Ordner) direkt in `~`, ohne
versteckte, ohne `storage` und `claude-aufraeum-sicherung-*`, ohne Namen mit Steuerzeichen oder `|` oder über
200 Zeichen, höchstens 500. Es liest nur und braucht kein `claude`. Ein älteres Skript kennt `folders` nicht und
antwortet `{"ok":false,"error":"usage"}`; RootD zeigt dann `run termux/install.sh in termux`.

`stop` antwortet `{"ok":true,"state":"stopped"}` (beendet, oder es lief nichts: dann wird nichts
aufgerufen) oder `{"ok":false,"error":"…"}`: `interactive` (läuft in einem Termux-Fenster, wird nie beendet),
`several` (ein Ordner mit mehreren Hintergrund-Sitzungen bzw. eine ID mehrfach gelistet: es wird nie geraten und
nie mehr als eine beendet), `starting` (die Sperre ist belegt, oder ein Start vor weniger als 30 s ist noch nicht
gelistet), `agents`, `stop` (`claude stop` schlug fehl oder `claude agents` nannte keine brauchbare ID), dazu
`unknown`, `dir`, `usage` wie bei `start`. Es läuft unter derselben Sperre wie `start`/`term` und ruft genau
einmal `claude stop <id>` auf, mit der `id` des Eintrags aus `claude agents --json` (der Kurz-ID, die `claude
--bg` als `backgrounded · <id>` meldet und mit der `term` sich per `claude attach` anhängt). Bei einem
Schlüssel `s:` ist es der Eintrag mit dieser Sitzungs-ID, bei `p:` der eine Hintergrund-Eintrag unter denen,
deren `cwd` der Ordner ist. Nie `claude rm`: das Gespräch bleibt gespeichert. Danach wird der Startstempel
gelöscht. Ein älteres Skript ohne `stop` antwortet `usage`, RootD zeigt dann `not stopped`.

**Sperre:** `start` hält je Sitzung (bzw. je Ordner bei einem frischen Start) mit `flock -n` eine
Sperrdatei in `$TMPDIR` (`rootd-claude-<hash>.flock`), und zwar für die ganze Prüfung samt Start. Der
Kernel gibt sie frei, sobald der Aufruf endet, auch wenn er abgeschossen wird; eine Sperre kann also nie
„veralten“, solange ihr Halter lebt (ein hängendes `claude --bg` hält sie, bis es endet; zeigt eine Sitzung dauerhaft `starting`, den hängenden Aufruf in Termux mit `pkill -f 'rootd-claude start'` beenden, das beendet keine Claude-Sitzung). Ein zweiter
Aufruf währenddessen antwortet `starting` (bzw. `running`, wenn die Sitzung schon gelistet ist). Dazu ein
Stempel (Inhalt und Änderungszeit der Sperrdatei, unter der Sperre geschrieben beim Beginn und beim Ende
des Starts): 30 s lang antwortet ein Aufruf für eine Sitzung, die `claude agents` noch nicht zeigt,
`starting` statt sie ein zweites Mal zu starten. Ein fehlgeschlagener Start löscht den Stempel. `term`
nimmt dieselbe Sperre (belegt: Zeile `this session is starting right now`), achtet auf den Stempel und
schreibt ihn selbst, bevor es zu `claude` wird; die Sperre gibt es dabei ab (sonst hielte alles, was
Claude im Hintergrund weiterlaufen lässt, sie für immer). Ein Anhängen (`attach`) an eine laufende
Sitzung braucht keine Sperre.

## Was es nie anfasst

- Die bestehenden Skripte (`~/.shortcuts/*`, `claude-titel`, `claude-projekt`) werden nur
  gelesen bzw. nachgebaut, nie geändert.
- `~/.claude-sessions` wird nur von `new` beschrieben: eine angehängte Zeile im Format von
  „Neue Idee“, in einem einzigen Schreibvorgang (fehlt am Dateiende der Zeilenumbruch, wird er
  in demselben Schreibvorgang vorangestellt). Zeilenumbrüche (`\n`, `\r`) und Tabulatoren im
  Namen werden vorher zu Leerzeichen, `|` und `,` wie in „Neue Idee“ ebenfalls.
- Es startet nie einen zweiten Prozess auf eine laufende Sitzung, soweit es selbst startet. Die eine
  Lücke: das Termux-Widget bzw. ein Shortcut (`~/.shortcuts/claude`) kennt die Sperre nicht; startet
  es dieselbe Sitzung in denselben zwei Sekunden wie RootD (bevor `claude agents` sie zeigt), laufen
  zwei. Von sich aus stoppt oder löscht es nur eine einzige Art von Sitzung: eine Kopie, die Claude beim
  Fortsetzen gerade selbst angelegt hat und die nachweislich vorher nicht da war (geht `claude agents --all`
  schief, fehlt der Nachweis, und die Kopie bleibt). Sonst beendet nur `stop` etwas, und nur die eine
  Hintergrund-Sitzung, nach der gefragt wurde (ohne sie zu löschen). Andere Sitzungen fasst es nie an.

## Grenzen

- Ein Ordner, dessen Pfad `|` enthält, lässt sich in `~/.claude-sessions` nicht darstellen (der Name
  darf `|` enthalten, er wird von rechts gelesen).
- Der Projektordner unter `~/.claude/projects` wird wie bei Claude gebildet: jedes Zeichen außer
  A–Z, a–z, 0–9 wird `-`.
- Eine Sitzung, die nie gespeichert wurde, kann nicht im Hintergrund starten (`--bg` übergeht
  `--session-id`): `start` antwortet `unsaved`, `term` öffnet sie im Termux-Fenster.

# rootd-sys

Zweites Skript, für kleine Handgriffe am Gerät, die RootD selbst nicht darf. RootD ruft es über dieselbe
Termux-Brücke auf (`RUN_COMMAND`), `install.sh` legt es neben `rootd-claude` nach `~/.local/bin/rootd-sys`.
Es gibt immer genau ein JSON-Dokument aus; was die Termux-Werkzeuge selbst schreiben, geht nach stderr.

```
rootd-sys wifi-restart   # WLAN aus, 2 s warten, WLAN an (:wifi restart in RootD)
```

`wifi-restart` braucht `termux-wifi-enable` (`pkg install termux-api` und die App Termux:API). Es prüft
erst seine Werkzeuge und schaltet nur, wenn alles da ist; fehlt `termux-wifi-enable`, antwortet es
`{"ok":false,"error":"api missing"}` und schaltet nichts (RootD zeigt dann `run pkg install termux-api in
termux`). Ist das Ausschalten einmal geschickt, wird das Einschalten in jedem Fall geschickt: auch wenn das
Ausschalten scheitert oder hängt (jeder Aufruf wird nach 6 s abgebrochen) und auch wenn das Skript
währenddessen `TERM`, `INT` oder `HUP` bekommt (eine `trap`; der laufende Aufruf wird erst beendet, dann
kommt das Einschalten). Nur ein `kill -9` kann das verhindern.

Antworten: `{"ok":true}` (Exit 0) oder `{"ok":false,"error":"…"}` (Exit 1) mit `off failed`, `on failed`,
`api missing`, `usage` (unbekannter Befehl oder ein Argument zu viel), `interrupted` (Signal, Exit 143),
ohne `jq` die feste Zeile `{"ok":false,"error":"jq missing"}`. Ob das WLAN danach wirklich an ist, fragt
RootD Android selbst (`wifi back on` oder `wifi is still off: use :wifi`); der Exit-Code beweist nur, dass
ein Befehl geschickt wurde. Die Wartezeit lässt sich für die Tests mit `ROOTD_WIFI_WAIT` (Sekunden, 0–99)
ändern, das Werkzeug mit `ROOTD_WIFI_BIN`; `termux/test.sh` benutzt nur falsche Werkzeuge und schaltet
nie wirklich.
