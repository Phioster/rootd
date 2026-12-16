# rootd-claude

Kleines Termux-Skript, über das RootD die Claude-Sitzungen anzeigt. Es liest nur: `list` liefert die Liste und
den Zähler der Kachel `glenn` (mit dem Zustand aus Glenn Codes Statusdatei), `folders` die Auswahl hinter
`[+ folder]`. Gestartet, geöffnet und beendet werden Sitzungen in Glenn Code; RootD übergibt jeden Tipp dorthin.
RootD ruft das Skript per `RUN_COMMAND` auf; es gibt immer genau ein JSON-Dokument aus (außer `term`, siehe unten).

```
rootd-claude list [<projektordner>…]   # die Ordner aus RootDs Einstellungen (glenn → folders)
rootd-claude folders                  # nur lesend: die Ordner direkt in ~ für [+ folder]
```

**Seit 0.8.0 entfernt:** `start`, `term`, `new` und `stop`. Seit RootD 0.7.0 ruft die App sie nicht mehr auf
(0.7.0 hatte sie nur noch für RootD 0.6.0 behalten). Wer sie trotzdem aufruft (eine alte App oder jemand in
Termux), bekommt eine saubere Antwort und sonst nichts – kein Aufruf von `claude`, keine Datei geschrieben, Exit 1:

```
{"ok":false,"error":"gone","hint":"removed in 0.8.0 — sessions are started and stopped in Glenn Code"}
```

`term` war für ein Termux-Fenster gedacht und antwortet deshalb als lesbare Zeile:
`rootd-claude: gone: removed in 0.8.0 — sessions are started and stopped in Glenn Code`. Ein unbekannter Befehl
antwortet wie bisher `{"ok":false,"error":"usage"}`.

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
`rootd-claude`), prüft `jq`, `claude` und `allow-external-apps = true` in
`~/.termux/termux.properties` und sagt, was fehlt; ob `~/.glenncode/status.json` da ist, meldet es nur als
Hinweis. `flock` braucht das Skript seit 0.8.0 nicht mehr. Tests: `termux/test.sh` (laufen nur in einem
Wegwerf-HOME, mit falscher Statusdatei und falschem Helfer).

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
`claude-titel`. `alias` ist der andere bekannte
Name, wenn er vom gezeigten Titel abweicht: zuerst der Name aus der Claude-App, sonst der Titel aus
`claude-titel` (damit der Filter in RootD die Sitzung auch unter ihm findet). `running`: die Sitzung ist aktiv, bei einer
Projektzeile irgendeine Sitzung in ihrem Ordner. `wait`: eine davon wartet auf den Besitzer, also
`status` = `waiting` (eine Rückfrage, Erlaubnis oder ein Dialog ist offen; dazu `waitingFor`), oder
`state` = `blocked` ohne `status` (der Prozess ist weg). `blocked` mit `status` `idle` oder `busy` wartet nicht
(Entscheidung des Besitzers 2026-12-15). `idle`: aktiv, keine wartet, und jede hat ihren Zug beendet (`status`
`idle`, oder ohne `status` mit `state` `done`); RootD zeigt dann `idle` statt `running` und zählt sie auf der
Kachel nicht mit. `bg`: genau eine Sitzung ist aktiv (bei einer Projektzeile: genau eine in ihrem Ordner), und
sie läuft im Hintergrund. `term`: eine der aktiven Sitzungen ist in einem Termux-Fenster offen (`kind`
`interactive`). `bg` und `term` stehen weiter im Dokument (es bleibt Byte für Byte das von 0.6.0), RootD
handelt seit 0.7.0 nach keinem von beiden. `agents:false` heißt: `claude agents --json` hat nicht geantwortet,
ob etwas läuft, ist unbekannt.

Den Titel aus `claude-titel` merkt sich `list` in `~/.cache/rootd/claude-titles` (je Transkript Pfad,
Änderungszeit, Größe, Titel). Ist das Transkript unverändert (gleiche Zeit und Größe), wird es nicht noch
einmal gelesen. Die Datei hält nur die Transkripte der letzten Liste, wird über eine Temp-Datei ersetzt und
darf fehlen oder kaputt sein: dann werden die Titel einfach neu gelesen. Sie liefert nie mehr als einen Titel.

Fehlt `jq` oder (bei `list`) `claude`, antwortet der Befehl `{"ok":false,"error":"jq missing"}` bzw.
`"claude missing"` (Exit 1), nie mit einem nackten Exit 127.

`folders` antwortet `{"ok":true,"folders":["name",…]}`: die Ordner (oder Links auf Ordner) direkt in `~`, ohne
versteckte, ohne `storage` und `claude-aufraeum-sicherung-*`, ohne Namen mit Steuerzeichen oder `|` oder über
200 Zeichen, höchstens 500. Es liest nur und braucht kein `claude`. Ein älteres Skript kennt `folders` nicht und
antwortet `{"ok":false,"error":"usage"}`; RootD zeigt dann `run termux/install.sh in termux`.

## Was es nie anfasst

- Die bestehenden Skripte (`~/.shortcuts/*`, `claude-titel`, `claude-projekt`) werden nur
  gelesen, nie geändert.
- `~/.claude-sessions` und `~/.glenncode/status.json` werden nur gelesen. Geschrieben wird nur der
  Titel-Zwischenspeicher `~/.cache/rootd/claude-titles`.
- Es startet, beendet und löscht keine Sitzung und ruft `claude` nur als `claude agents --json` auf (und das nur,
  wenn Glenns Helfer nicht lebt).

## Grenzen

- Ein Ordner, dessen Pfad `|` enthält, lässt sich in `~/.claude-sessions` nicht darstellen (der Name
  darf `|` enthalten, er wird von rechts gelesen).
- Der Projektordner unter `~/.claude/projects` wird wie bei Claude gebildet: jedes Zeichen außer
  A–Z, a–z, 0–9 wird `-`.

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
