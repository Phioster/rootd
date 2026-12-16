#!/data/data/com.termux/files/usr/bin/bash
# Installiert rootd-claude und rootd-sys nach ~/.local/bin. Ändert sonst nichts.
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$HERE/rootd-claude"
DEST="$HOME/.local/bin/rootd-claude"
SYS_SRC="$HERE/rootd-sys"
SYS_DEST="$HOME/.local/bin/rootd-sys"
PROPS="$HOME/.termux/termux.properties"
FEHLER=0

command -v jq >/dev/null && echo "ok:     jq gefunden" || { echo "fehlt:  jq (pkg install jq)"; FEHLER=1; }
# Die Startsperre pro Sitzung (nie zwei Prozesse auf einer Sitzung) braucht flock.
command -v flock >/dev/null && echo "ok:     flock gefunden" || { echo "fehlt:  flock (pkg install util-linux)"; FEHLER=1; }
# rootd-claude setzt /data/data/com.termux/files/usr/bin vorne in PATH (RUN_COMMAND bringt
# nicht unbedingt den PATH der Shell mit); claude muss dort zu finden sein.
TBIN=/data/data/com.termux/files/usr/bin
if C=$(PATH="$TBIN:$PATH" command -v claude); then
  echo "ok:     claude gefunden: $C -> $(readlink -f "$C")"
  case $C in "$TBIN"/*) ;; *) echo "achtung: claude liegt nicht in $TBIN; unter RUN_COMMAND evtl. nicht auffindbar."; FEHLER=1 ;; esac
else echo "fehlt:  claude (Claude Code nicht gefunden)"; FEHLER=1; fi
# :wifi restart (rootd-sys) schaltet das WLAN über Termux:API; nur geprüft, nie aufgerufen.
if W=$(PATH="$TBIN:$PATH" command -v termux-wifi-enable); then
  echo "ok:     termux-wifi-enable gefunden: $W"
  echo "        (dazu muss die App Termux:API installiert sein)"
else echo "fehlt:  termux-wifi-enable (pkg install termux-api, dazu die App Termux:API) – nur für :wifi restart"; FEHLER=1; fi
# Glenn Codes Statusdatei: nur nachgesehen, ob es sie gibt (nie gelesen); fehlt sie, ist das kein Fehler.
if [ -f "$HOME/.glenncode/status.json" ]; then echo "ok:     Glenn-Statusdatei gefunden"
else echo "hinweis: keine ~/.glenncode/status.json – RootD zeigt die Sitzungen wie bisher (claude agents)"; fi

# Termux liest seine Einstellungen nur neu ein, wenn sein Fenster offen ist: nach dem Eintragen
# Termux öffnen und dort termux-reload-settings ausführen. Nie "Beenden erzwingen" – das beendet
# alle laufenden Sitzungen.
if grep -Eq '^[[:space:]]*allow-external-apps[[:space:]]*=[[:space:]]*true[[:space:]]*$' "$PROPS" 2>/dev/null; then
  echo "ok:     allow-external-apps = true"
  echo "        Meldet RootD trotzdem 'termux: open termux, run termux-reload-settings': Termux öffnen,"
  echo "        dort 'termux-reload-settings' ausführen (nicht \"Beenden erzwingen\", das beendet laufende Sitzungen)."
else
  echo "fehlt:  in $PROPS die Zeile 'allow-external-apps = true' eintragen,"
  echo "        dann Termux öffnen und dort 'termux-reload-settings' ausführen (wurde nicht geändert)."
  echo "        Nicht \"Beenden erzwingen\": das beendet alle laufenden Sitzungen."
  FEHLER=1
fi

if [ -e "$DEST" ] && ! head -n 3 "$DEST" 2>/dev/null | grep -q '^# rootd-claude:'; then
  echo "abbruch: $DEST gibt es schon und ist kein rootd-claude; nichts überschrieben."
  exit 1
fi
mkdir -p "$HOME/.local/bin"
install -m 755 "$SRC" "$DEST" || { echo "abbruch: kopieren nach $DEST fehlgeschlagen."; exit 1; }
echo "ok:     $DEST installiert"
if [ -e "$SYS_DEST" ] && ! head -n 3 "$SYS_DEST" 2>/dev/null | grep -q '^# rootd-sys:'; then
  echo "abbruch: $SYS_DEST gibt es schon und ist kein rootd-sys; nichts überschrieben."
  exit 1
fi
install -m 755 "$SYS_SRC" "$SYS_DEST" || { echo "abbruch: kopieren nach $SYS_DEST fehlgeschlagen."; exit 1; }
echo "ok:     $SYS_DEST installiert"
[ "$FEHLER" = 0 ] && echo "fertig: RootD kann Sitzungen anzeigen und an Glenn Code übergeben und das WLAN neu starten." \
  || echo "fertig, aber oben fehlt noch etwas."
exit "$FEHLER"
