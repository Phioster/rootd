# rootd-claude

Kleines Termux-Skript, über das RootD die Claude-Sitzungen anzeigt, im Hintergrund startet
und neue Projekte anlegt. RootD ruft es per `RUN_COMMAND` auf; es gibt immer genau ein
JSON-Dokument aus.

```
rootd-claude list [<angehefteter-ordner>…]
rootd-claude start <key>              # key = s:<sitzungs-id> | p:<ordner>
rootd-claude term <key>               # Sitzung im Termux-Fenster
rootd-claude new <name> <beschreibung>
```

## Einrichten

```
bash ~/rootd/termux/install.sh
```

Kopiert das Skript nach `~/.local/bin/rootd-claude` (überschreibt nur ein früheres
`rootd-claude`), prüft `jq`, `claude` und `allow-external-apps = true` in
`~/.termux/termux.properties` und sagt, was fehlt. Tests: `nice -n 19 termux/test.sh`
(laufen nur in einem Wegwerf-HOME).

**`allow-external-apps`:** Termux liest `termux.properties` nur neu ein, wenn sein Fenster offen
ist. Nach dem Eintragen von `allow-external-apps = true` also Termux öffnen und dort
`termux-reload-settings` ausführen. Zeigt RootD `termux: open termux, run termux-reload-settings`,
obwohl die Zeile schon drinsteht, ist genau das der Grund. Termux nie „Beenden erzwingen“: das
beendet alle laufenden Claude-Sitzungen.

`list` gibt `{"v":1,"agents":true|false,"items":[…]}` aus, je Eintrag
`{key,kind,id,title,dir,last,running,wait}` und wahlweise `alias`. Bei einer aktiven Sitzung kommt
`title` aus dem Namen, den `claude agents --json` meldet (wie in der Claude-App; ein leerer oder nur
aus Leerzeichen bestehender Name zählt nicht), sonst aus `claude-titel` bzw. `~/.claude-sessions`.
`alias` ist der Name aus `~/.claude-sessions`, wenn er vom gezeigten Titel abweicht (damit der Filter
in RootD die Sitzung auch unter ihm findet). `running`: die Sitzung ist aktiv, bei einer
Projektzeile irgendeine Sitzung in ihrem Ordner. `wait`: eine davon wartet auf den Besitzer
(`state`/`status` = `blocked`). `agents:false` heißt: `claude agents --json` hat nicht geantwortet,
ob etwas läuft, ist unbekannt.

`start` und `new` antworten mit `{"ok":true,…}` oder `{"ok":false,"error":"…"}`. Fehlt `jq` oder
`claude`, antwortet jeder Befehl `{"ok":false,"error":"jq missing"}` bzw. `"claude missing"` (Exit 1),
nie mit einem nackten Exit 127.

`start` hält je Sitzung (bzw. je Ordner bei einem frischen Start) eine Sperre für 30 s, damit ein
doppelter Tipp nie zwei Prozesse startet. Eine ältere Sperre wird atomar übernommen: umbenannt auf
einen eigenen Namen (das gelingt nur einem Aufrufer) und nur behalten, wenn es noch genau die als alt
erkannte ist.

## Was es nie anfasst

- Die bestehenden Skripte (`~/.shortcuts/*`, `claude-titel`, `claude-projekt`) werden nur
  gelesen bzw. nachgebaut, nie geändert.
- `~/.claude-sessions` wird nur von `new` beschrieben: eine angehängte Zeile im Format von
  „Neue Idee“, in einem einzigen Schreibvorgang (fehlt am Dateiende der Zeilenumbruch, wird er
  in demselben Schreibvorgang vorangestellt). Zeilenumbrüche (`\n`, `\r`) und Tabulatoren im
  Namen werden vorher zu Leerzeichen, `|` und `,` wie in „Neue Idee“ ebenfalls.
- Es startet nie einen zweiten Prozess auf eine laufende Sitzung. Es stoppt oder löscht nur
  eine einzige Art von Sitzung: eine Kopie, die Claude beim Fortsetzen gerade selbst angelegt
  hat und die nachweislich vorher nicht da war. Andere Sitzungen fasst es nie an.

## Grenzen

- Ein Ordner, dessen Pfad `|` enthält, lässt sich in `~/.claude-sessions` nicht darstellen (der Name
  darf `|` enthalten, er wird von rechts gelesen).
- Eine Sitzung, die nie gespeichert wurde, kann nicht im Hintergrund starten (`--bg` übergeht
  `--session-id`): `start` antwortet `unsaved`, `term` öffnet sie im Termux-Fenster.
