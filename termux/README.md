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

## Was es nie anfasst

- Die bestehenden Skripte (`~/.shortcuts/*`, `claude-titel`, `claude-projekt`) werden nur
  gelesen bzw. nachgebaut, nie geändert.
- `~/.claude-sessions` wird nur von `new` beschrieben: eine angehängte Zeile, genau wie
  „Neue Idee“.
- Es startet nie einen zweiten Prozess auf eine laufende Sitzung und hält, stoppt oder
  löscht keine Sitzung.
