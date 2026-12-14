# Gerätechecks

## Task 1

- [ ] APK aus dem Actions-Artefakt `rootd-apk` installieren (`adb install -r` oder per `termux-open` auf die Datei).
- [ ] RootD aus der App-Liste öffnen: `> rootd_` steht mittig über dem Hintergrundbild.
- [ ] RootD noch nicht als Standard-Start-App setzen.

## Task 4

Erst nach Task 7 prüfbar (dort werden `:crash` und `:crashloop` in der Befehlszeile verdrahtet). RootD dafür als Standard-Start-App setzen.

- [ ] Beim ersten normalen Start fragt RootD einmal nach der Benachrichtigungs-Berechtigung, danach nie wieder.
- [ ] `:crash` eingeben → der Nothing-Launcher erscheint; Home drücken → RootD startet danach normal.
- [ ] `:crashloop` eingeben → der Nothing-Launcher erscheint. Home drücken: RootD stürzt sofort wieder ab. Nach dem zweiten schnellen Absturz (innerhalb von 10 s nach Start; der eingetippte zählt nur, wenn RootD da erst kürzer als 10 s lief) leitet jeder Home-Druck sofort zum Nothing-Launcher weiter.
- [ ] Im Umleitungszustand steht die Benachrichtigung `rootd crashed` mit `[retry rootd]`; Antippen (Aktion oder Benachrichtigung selbst) öffnet RootD direkt, RootD läuft normal, die Benachrichtigung verschwindet, und der nächste Home-Druck öffnet wieder RootD.
- [ ] `:crashloop` wiederholen bis zur Umleitung, dann im Nothing-Launcher das RootD-Symbol antippen → RootD startet normal, die Benachrichtigung verschwindet.
- [ ] Nach einem Absturz liegt der Stacktrace in `files/last-crash.txt` (höchstens 64 KB).

## Task 5

- [ ] Alle neun Schemas in der Liste `themes` nacheinander antippen: Farben von Text, Rahmen und Panel wechseln jedes Mal.
- [ ] Das Hintergrundbild scheint durch das Panel `┌ rootd` hindurch.
- [ ] Gewähltes Schema bleibt nach vollständigem Beenden und Neustart der App erhalten.
- [ ] Nirgends runde Ecken (Panel, Buttons, Schalter-Rahmen).
- [ ] Schrift ist durchgehend DejaVu Sans Mono; `┌` und `──` werden ohne Lücken dargestellt.
