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
- [ ] Im Umleitungszustand steht die Benachrichtigung `rootd crashed` mit `[retry rootd]`; Antippen bringt RootD zurück und RootD läuft normal. Falls Android den Sprung aus der Benachrichtigung blockiert: einmal Home drücken → RootD muss jetzt normal starten (Zustand ist zurückgesetzt). Ergebnis notieren.
- [ ] `:crashloop` wiederholen bis zur Umleitung, dann im Nothing-Launcher das RootD-Symbol antippen → RootD startet normal, die Benachrichtigung verschwindet.
- [ ] Nach einem Absturz liegt der Stacktrace in `files/last-crash.txt` (höchstens 64 KB).
