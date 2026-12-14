#!/data/data/com.termux/files/usr/bin/bash
# Tests for termux/rootd-claude. Runs only against a throwaway HOME under $TMPDIR with a stub
# `claude` and a stub `claude-titel`; the real HOME and the real claude are never touched.
set -u
cd "$(dirname "$0")"
SCRIPT="$PWD/rootd-claude"
T=$(mktemp -d "${TMPDIR:-/tmp}/rootd-claude-test.XXXXXX")
trap 'rm -rf "$T"' EXIT
export HOME="$T/home" TMPDIR="$T/tmp" ROOTD_CLAUDE_BIN="$T/bin/claude" ROOTD_TITLE_BIN="$T/bin/claude-titel"
mkdir -p "$HOME" "$TMPDIR" "$T/bin"
PASS=0; FAIL=0
ok()   { PASS=$((PASS + 1)); echo "ok   $1"; }
bad()  { FAIL=$((FAIL + 1)); echo "FAIL $1"; [ -n "${2:-}" ] && printf '     %s\n' "$2"; }
# check <name> <json> [--arg k v ...] <jq filter>: passes when the filter is true on the JSON
check() { local n=$1 j=$2; shift 2
  if printf '%s' "$j" | jq -e "$@" >/dev/null 2>&1; then ok "$n"; else bad "$n" "$j"; fi; }
# yes <name> <command...>: passes when the command succeeds
yes_() { local n=$1; shift; if "$@" >/dev/null 2>&1; then ok "$n"; else bad "$n" "$(cat "$HOME/stub.log" 2>/dev/null)"; fi; }
run() { "$SCRIPT" "$@" 2>>"$T/stderr"; }

# --- stubs ---
# Stub claude: logs its argv; `agents` prints fixture files; `--bg` prints what the real one does
# ("backgrounded · <short> · <name>"). Special ids and flag files trigger the failure cases.
cat > "$T/bin/claude" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
printf '%s\n' "$*" >> "$HOME/stub.log"
case $1 in
  agents) [ -e "$HOME/agents-fail" ] && exit 1
          if [ "${3:-}" = --all ]; then cat "$HOME/agents-all.json"; else cat "$HOME/agents.json"; fi; exit 0 ;;
  attach|stop|rm) echo "$1 $2"; exit 0 ;;
esac
name="" resume=""
while [ $# -gt 0 ]; do case $1 in
  --remote-control=*) name=${1#*=} ;; --resume) resume=$2; shift ;; esac; shift; done
printf 'started %s\n' "$PWD" >> "$HOME/stub.log"
if [ -e "$HOME/fail-next" ]; then rm "$HOME/fail-next"; echo "error: could not start"; exit 1; fi
if [ -e "$HOME/noid-next" ]; then rm "$HOME/noid-next"; echo "backgrounded · eeeeeeee"; exit 0; fi
case $resume in
  00000007-*)   # claude starts a real copy instead of resuming
    echo "note: background session 00000007 keeps its own saved options, so the flags you passed started a copy as dddddddd. Without flags, the same command continues 00000007 itself."
    echo "backgrounded · dddddddd"
    jq '. + [{"sessionId":"dddddddd-0000-0000-0000-00000000000d","id":"dddddddd","kind":"background"}]' \
      "$HOME/agents.json" > "$HOME/a.tmp" && mv "$HOME/a.tmp" "$HOME/agents.json" ;;
  0000000a-*)   # claims a copy that is in fact an already active session
    echo "note: background session 0000000a keeps its own saved options, so the flags you passed started a copy as 00000003."
    echo "backgrounded · 00000003" ;;
  ?*) echo "backgrounded · ${resume:0:8}${name:+ · $name}" ;;
  *)  echo "backgrounded · cccccccc${name:+ · $name}" ;;
esac
EOF
cat > "$T/bin/claude-titel" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
[ "$2" = "--nur-eigener" ] || exit 0
case $1 in *00000001-aaaa-0000-0000-000000000001.jsonl) printf 'Title From App' ;; esac
EOF
chmod +x "$T/bin/claude" "$T/bin/claude-titel"
starts() { grep -c '^started ' "$HOME/stub.log" 2>/dev/null || true; }

# --- fixtures ---
id() { printf '0000000%s-aaaa-0000-0000-00000000000%s' "$1" "$1"; }
ID1=$(id 1)    # saved transcript, title from app
ID2=$(id 2)    # hostile name, never saved
ID3=$(id 3)    # name with a comma, active in the background
ID4=$(id 4)    # newest session of the pinned project
ID5=$(id 5)    # older session of the pinned project
ID6=$(id 6)    # saved, started with --bg earlier (in agents --all)
ID7=$(id 7)    # saved; claude answers with a real copy
ID8=$(id 8)    # saved, the only session in folder beta
ID9=$(id 9)    # saved; its title contains the copy phrase
IDA=$(id a)    # saved; claude claims a "copy" that is an active session
IDB=$(id b)    # name containing '|'
NEWID=cccccccc-0000-0000-0000-00000000000c # id the stub's --bg hands out for a fresh session
HOSTILE='Say "hi" \ back $(touch pwned) `id` 🦊 '
while [ ${#HOSTILE} -lt 200 ]; do HOSTILE+=x; done
mkdir -p "$HOME"/{alpha,proj,named,empty,existing,beta} "$HOME/.claude/projects"
slug() { printf '%s' "$1" | sed 's#[/.]#-#g'; }
P_ALPHA="$HOME/.claude/projects/$(slug "$HOME/alpha")"
P_PROJ="$HOME/.claude/projects/$(slug "$HOME/proj")"
P_NAMED="$HOME/.claude/projects/$(slug "$HOME/named")"
P_BETA="$HOME/.claude/projects/$(slug "$HOME/beta")"
mkdir -p "$P_ALPHA" "$P_PROJ" "$P_NAMED" "$P_BETA"
echo '{}' > "$P_ALPHA/$ID1.jsonl"; touch -d @1700000000 "$P_ALPHA/$ID1.jsonl"
echo '{}' > "$P_PROJ/$ID5.jsonl"; touch -d @1700000100 "$P_PROJ/$ID5.jsonl"
echo '{}' > "$P_PROJ/$ID4.jsonl"; touch -d @1700000200 "$P_PROJ/$ID4.jsonl"
echo '{}' > "$P_NAMED/$ID3.jsonl"; touch -d @1700000300 "$P_NAMED/$ID3.jsonl"
echo '{}' > "$P_BETA/$ID8.jsonl"
for i in "$ID6" "$ID7" "$ID9" "$IDA" "$IDB"; do echo '{}' > "$P_ALPHA/$i.jsonl"; done
{
  printf 'Alpha fallback|%s|%s\n' "$ID1" "$HOME/alpha"
  printf '%s|%s|%s\n' "$HOSTILE" "$ID2" "$HOME"
  printf 'No id here||%s\n' "$HOME"
  printf 'garbage line without separators\n'
  printf '\n'
  printf 'a|b|%s|%s\n' "$IDB" "$HOME/alpha"
  printf 'Beta|%s|%s\n' "$ID8" "$HOME/beta"
  printf 'Comma, name|%s|%s' "$ID3" "$HOME/named"     # last line without newline
} > "$HOME/.claude-sessions"
printf '[{"sessionId":"%s","id":"00000003","cwd":"%s","kind":"background","state":"blocked","name":"Live Name"},
{"sessionId":"bbbbbbbb-0000-0000-0000-000000000009","pid":1,"cwd":"%s","kind":"interactive","status":"idle","name":"other"},
{"sessionId":"%s","pid":2,"cwd":"%s","kind":"interactive","status":"blocked","name":""},
42, null, "x"]\n' "$ID3" "$HOME/named" "$HOME/proj" "$IDB" "$HOME/alpha" > "$HOME/agents.json"
cp "$HOME/agents.json" "$T/agents.orig"
printf '[{"sessionId":"%s","id":"00000006","kind":"background","state":"stopped"},
{"sessionId":"%s","id":"cccccccc","kind":"background","state":"working"}, {"id":"ffffffff"}, 7]\n' \
  "$ID6" "$NEWID" > "$HOME/agents-all.json"

# --- list ---
L=$(run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing" ""); rc=$?
[ $rc = 0 ] && ok "list exits 0 (non-objects in agents, empty folder argument)" || bad "list exits 0" "rc=$rc"
check "list is v1, agents known" "$L" '.v == 1 and .agents == true and (.items | type) == "array"'
check "title from claude-titel" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .title == "Title From App" and .key == "s:"+$id and .kind == "session"'
check "hostile title byte-identical" "$L" --arg id "$ID2" --arg t "$HOSTILE" '.items[] | select(.id == $id) | .title == $t'
[ -e "$HOME/pwned" ] || [ -e pwned ] && bad "no command substitution" || ok "no command substitution"
check "active session: title is the agents name" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .title == "Live Name"'
check "active session with empty agents name keeps its title" "$L" --arg id "$IDB" '.items[] | select(.id == $id) | .title == "a|b"'
check "blocked background session waits (state)" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .wait == true and .running == true'
check "blocked interactive session waits (status)" "$L" --arg id "$IDB" '.items[] | select(.id == $id) | .wait == true'
check "idle project does not wait, keeps its folder title" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .wait == false and .title == "proj"'
check "inactive session does not wait" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .wait == false'
check "name with | parsed from the right" "$L" --arg id "$IDB" --arg d "$HOME/alpha" '.items[] | select(.id == $id) | .title == "a|b" and .dir == $d'
check "lines without id skipped" "$L" '[.items[] | select(.kind == "session")] | length == 5'
check "active session running" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .running == true'
check "inactive session not running" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .running == false'
check "last = transcript mtime" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .last == 1700000000'
check "never saved: last 0" "$L" --arg id "$ID2" '.items[] | select(.id == $id) | .last == 0 and .dir == env.HOME'
check "pinned folder is a project row" "$L" --arg d "$HOME/proj" --arg id "$ID4" '.items[] | select(.key == "p:"+$d) | .kind == "project" and .id == $id and .title == "proj" and .dir == $d and .last == 1700000200'
check "project running by cwd" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .running == true'
check "folder with named session: no project row" "$L" --arg d "$HOME/named" '[.items[] | select(.key == "p:"+$d)] | length == 0'
check "pinned folder without history" "$L" --arg d "$HOME/empty" '.items[] | select(.key == "p:"+$d) | .id == "" and .last == 0 and .running == false'
check "missing pinned folder skipped" "$L" --arg d "$HOME/missing" '[.items[] | select(.dir == $d)] | length == 0'
check "every item has all fields (alias optional)" "$L" '[.items[] | (keys - ["alias"] == ["dir","id","key","kind","last","running","title","wait"])] | all'
# alias: the name from ~/.claude-sessions, only where it differs from the title shown
check "alias: map name under a live name" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .alias == "Comma, name"'
check "alias: map name under a claude-titel title" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .alias == "Alpha fallback"'
check "alias: none where the title is the map name" "$L" --arg id "$ID2" '.items[] | select(.id == $id) | has("alias") | not'
check "alias: none on project rows" "$L" '[.items[] | select(.kind == "project") | has("alias")] | any | not'

# A live name of only whitespace keeps the title; a project with several active sessions in its folder
# runs if any does and waits if any waits (not only the first match).
jq --arg id "$ID1" --arg d "$HOME/proj" '. + [{"sessionId":$id,"id":"00000001","kind":"background","state":"working","name":" \t "},
  {"sessionId":"eeeeeeee-0000-0000-0000-00000000000e","id":"eeeeeeee","cwd":$d,"kind":"background","state":"blocked"}]' \
  "$T/agents.orig" > "$HOME/agents.json"
L=$(run list "$HOME/proj")
check "whitespace-only live name keeps the title" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .title == "Title From App" and .running == true'
check "project: waits if any session in its folder waits" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .running == true and .wait == true'
cp "$T/agents.orig" "$HOME/agents.json"

touch "$HOME/agents-fail"; L=$(run list "$HOME/proj"); rc=$?; rm "$HOME/agents-fail"
check "agents failing: list still printed, agents false, nothing running" "$L" '.agents == false and (.items | length) > 0 and ([.items[].running, .items[].wait] | any | not)'
[ $rc = 0 ] && ok "agents failing: exit 0" || bad "agents failing: exit 0"
check "comma name survives (agents unknown: the map's name)" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .title == "Comma, name"'

E=$(mv "$HOME/.claude-sessions" "$T/map"; run list); check "missing map: empty list" "$E" '. == {"v":1,"agents":true,"items":[]}'
: > "$HOME/.claude-sessions"; E=$(run list); check "empty map: empty list" "$E" '. == {"v":1,"agents":true,"items":[]}'
mv "$T/map" "$HOME/.claude-sessions"

# --- start ---
: > "$HOME/stub.log"
S=$(run start "s:$ID3"); check "start active: running" "$S" '. == {"ok":true,"state":"running"}'
[ "$(starts)" = 0 ] && ok "start active: no start call" || bad "start active: no start call" "$(cat "$HOME/stub.log")"
S=$(run start "p:$HOME/proj"); check "start active project: running" "$S" '.state == "running"'
[ "$(starts)" = 0 ] && ok "start active project: no start call" || bad "start active project: no start call"

: > "$HOME/stub.log"
S1=$(run start "s:$ID1"); sleep 1; S2=$(run start "s:$ID1")
check "first start: started" "$S1" '. == {"ok":true,"state":"started"}'
check "second start within lock, not listed yet: starting" "$S2" '. == {"ok":true,"state":"starting"}'
[ "$(starts)" = 1 ] && ok "lock: start called once" || bad "lock: start called once" "$(cat "$HOME/stub.log")"
yes_ "saved: --resume with title" grep -qxF -- "--bg --remote-control=Title From App --resume $ID1" "$HOME/stub.log"
yes_ "start runs in the session folder" grep -qxF "started $HOME/alpha" "$HOME/stub.log"
jq --arg id "$ID1" '. + [{"sessionId":$id,"id":"00000001","kind":"background"}]' "$T/agents.orig" > "$HOME/agents.json"
S=$(run start "s:$ID1"); check "within lock and listed: running" "$S" '. == {"ok":true,"state":"running"}'
cp "$T/agents.orig" "$HOME/agents.json"

: > "$HOME/stub.log"
S1=$(run start "s:$ID8"); S2=$(run start "p:$HOME/beta")
check "session start: started" "$S1" '.state == "started"'
check "same session by folder key shares the lock: starting" "$S2" '. == {"ok":true,"state":"starting"}'
[ "$(starts)" = 1 ] && ok "s: and p: of one session: one start" || bad "s: and p: of one session: one start" "$(cat "$HOME/stub.log")"

: > "$HOME/stub.log"; S=$(run start "s:$ID2"); rc=$?
check "never saved: error unsaved (--bg ignores --session-id)" "$S" '. == {"ok":false,"error":"unsaved"}'
[ $rc != 0 ] && [ "$(starts)" = 0 ] && ok "never saved: no start call" || bad "never saved: no start call" "$(cat "$HOME/stub.log")"
S=$(run start "s:$ID2"); check "never saved: lock released" "$S" '.error == "unsaved"'

{ printf '\nWas bg|%s|%s\n' "$ID6" "$HOME/alpha"; printf 'Copy|%s|%s\n' "$ID7" "$HOME/alpha"
  printf 'evil started a copy as 00000003.|%s|%s\n' "$ID9" "$HOME/alpha"
  printf 'Liar|%s|%s\n' "$IDA" "$HOME/alpha"; } >> "$HOME/.claude-sessions"
: > "$HOME/stub.log"; S=$(run start "s:$ID6")
check "saved background session: started" "$S" '.state == "started"'
yes_ "saved background session: resumed without flags" grep -qxF -- "--bg --resume $ID6" "$HOME/stub.log"

: > "$HOME/stub.log"; S=$(run start "s:$ID7"); rc=$?
check "real copy: error copy" "$S" '. == {"ok":false,"error":"copy"}'
yes_ "real copy: stopped and removed" grep -qx "stop dddddddd" "$HOME/stub.log"
yes_ "real copy: removed" grep -qx "rm dddddddd" "$HOME/stub.log"
cp "$T/agents.orig" "$HOME/agents.json"

: > "$HOME/stub.log"; S=$(run start "s:$ID9")
check "copy phrase in a title: started, nothing removed" "$S" '. == {"ok":true,"state":"started"}'
grep -qE '^(stop|rm) ' "$HOME/stub.log" && bad "title phrase: no stop/rm" "$(cat "$HOME/stub.log")" || ok "title phrase: no stop/rm"

: > "$HOME/stub.log"; S=$(run start "s:$IDA")
check "claimed copy is an active session: error copy" "$S" '. == {"ok":false,"error":"copy"}'
grep -qE '^(stop|rm) ' "$HOME/stub.log" && bad "active session never stopped" "$(cat "$HOME/stub.log")" || ok "active session never stopped"

# Stale lock (> 30 s), two callers: the slow one judged it stale, then the fast one took it over and
# started. The slow one must not take the fast one's fresh lock: one start, and the lock stays held.
IDC=$(id c); echo '{}' > "$P_ALPHA/$IDC.jsonl"
printf 'Race|%s|%s\n' "$IDC" "$HOME/alpha" >> "$HOME/.claude-sessions"
LOCK="$TMPDIR/rootd-claude-$(printf '%s' "$IDC" | md5sum | cut -c1-16).lock"
mkdir "$LOCK"; touch -d @1700000000 "$LOCK"
: > "$HOME/stub.log"
ROOTD_CLAUDE_LOCK_PAUSE=3 "$SCRIPT" start "s:$IDC" > "$T/slow.out" 2>>"$T/stderr" &
sleep 1.5
S=$(run start "s:$IDC"); wait
check "stale lock: the fast caller takes it over and starts" "$S" '. == {"ok":true,"state":"started"}'
check "stale lock: the slow caller only says starting" "$(cat "$T/slow.out")" '. == {"ok":true,"state":"starting"}'
[ "$(starts)" = 1 ] && ok "stale lock race: one start" || bad "stale lock race: one start" "$(cat "$HOME/stub.log")"
[ -d "$LOCK" ] && ok "stale lock race: the fresh lock is still held" || bad "stale lock race: the fresh lock is still held"
S=$(run start "s:$IDC"); check "stale lock race: a third call within 30 s says starting" "$S" '. == {"ok":true,"state":"starting"}'
mkdir -p "$LOCK"; touch -d @1700000000 "$LOCK"; rm -f "$HOME/stub.log"
S=$(run start "s:$IDC"); check "a stale lock alone is taken over" "$S" '. == {"ok":true,"state":"started"}'
ls -d "$LOCK".* >/dev/null 2>&1 && bad "takeover leaves no renamed lock behind" "$(ls -d "$LOCK".*)" || ok "takeover leaves no renamed lock behind"

S=$(run start "s:aaaaaaaa-0000-0000-0000-00000000dead"); rc=$?
check "unknown key: error" "$S" '. == {"ok":false,"error":"unknown"}'
[ $rc != 0 ] && ok "unknown key: non-zero exit" || bad "unknown key: non-zero exit"
S=$(run start "s:-n"); check "id with leading -: error unknown" "$S" '. == {"ok":false,"error":"unknown"}'
S=$(run start "p:"); check "empty folder key: error dir" "$S" '. == {"ok":false,"error":"dir"}'

# --- term ---
: > "$HOME/stub.log"; O=$(run term "s:$ID3")
yes_ "term on background session attaches" grep -qx "attach 00000003" "$HOME/stub.log"
: > "$HOME/stub.log"; O=$(run term "s:$ID1")
yes_ "term on saved session resumes" grep -qx -- "--resume $ID1" "$HOME/stub.log"

# --- new ---
printf 'No newline|%s|%s' "$ID5" "$HOME" >> "$HOME/.claude-sessions"   # map ends without newline
before=$(md5sum < "$HOME/.claude-sessions")
N=$(run new "" "x"); check 'new "": error name' "$N" '. == {"ok":false,"error":"name"}'
N=$(run new "///" "x"); check 'new "///": error name' "$N" '. == {"ok":false,"error":"name"}'
N=$(run new ".." "x"); check 'new "..": error name' "$N" '. == {"ok":false,"error":"name"}'
N=$(run new "Existing" "x"); check "new existing folder: error exists" "$N" '. == {"ok":false,"error":"exists"}'
[ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "refused new appends nothing" || bad "refused new appends nothing"

touch "$HOME/fail-next"; N=$(run new "Fail Start" "x")
check "failing start: error start" "$N" '. == {"ok":false,"error":"start"}'
[ ! -e "$HOME/fail-start" ] && ok "failing start: folder removed again" || bad "failing start: folder removed again"
[ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "failing start: nothing appended" || bad "failing start: nothing appended"
touch "$HOME/noid-next"; N=$(run new "No Id" "x")
check "started but id unknown: error noid" "$N" '. == {"ok":false,"error":"noid"}'
[ -d "$HOME/no-id" ] && ok "noid: folder stays" || bad "noid: folder stays"
[ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "noid: nothing appended" || bad "noid: nothing appended"

: > "$HOME/stub.log"; lines=$(wc -l < "$HOME/.claude-sessions")
N=$(run new "Fail Start" "Eine Idee."); D="$HOME/fail-start"
check "retry after failed start: ok, key is the id --bg gave" "$N" --arg d "$D" --arg id "$NEWID" '. == {"ok":true,"key":("s:"+$id),"dir":$d}'
[ -d "$D" ] && ok "new: folder created" || bad "new: folder created"
[ "$(tail -n 2 "$HOME/.claude-sessions")" = "No newline|$ID5|$HOME
Fail Start|$NEWID|$D" ] && ok "new: line appended after a map without final newline" || bad "new: line appended" "$(tail -n 2 "$HOME/.claude-sessions")"
yes_ "new: background start with prompt" grep -qxF -- "--bg --remote-control=Fail Start Neue Projektidee „Fail Start“ (Ordner $D). Eine Idee." "$HOME/stub.log"

N=$(run new "Mein Projekt, neu" ""); D="$HOME/mein-projekt-neu"
check "new with comma: ok" "$N" --arg d "$D" '.ok == true and .dir == $d'
yes_ "new: comma folded as in Neue Idee" grep -qxF "Mein Projekt  neu|$NEWID|$D" "$HOME/.claude-sessions"
yes_ "new: empty description gets the default" grep -qF "(Ordner $D). Ich erzähle dir gleich mehr." "$HOME/stub.log"

lines=$(wc -l < "$HOME/.claude-sessions")
N=$(run new $'Zeile1\nZeile2\r\tx' $'erste\nzweite'); D="$HOME/zeile1-zeile2-x"
check "newline in name: ok" "$N" --arg d "$D" '.ok == true and .dir == $d'
[ "$(wc -l < "$HOME/.claude-sessions")" = $((lines + 1)) ] && ok "newline in name: exactly one line appended" || bad "newline in name: exactly one line appended" "$(tail -n 3 "$HOME/.claude-sessions")"
yes_ "newline in name: folded to spaces" grep -qxF "Zeile1 Zeile2  x|$NEWID|$D" "$HOME/.claude-sessions"
yes_ "newline in description: folded" grep -qF "(Ordner $D). erste zweite" "$HOME/stub.log"
N=$(run new "-n" "x"); check 'new "-n": ok in folder n' "$N" --arg d "$HOME/n" '.ok == true and .dir == $d'
yes_ 'new "-n": name kept in the line' grep -qxF -- "-n|$NEWID|$HOME/n" "$HOME/.claude-sessions"
N=$(run new '$(touch pwned)' "x"); check 'new "$(touch pwned)": ok' "$N" --arg d "$HOME/touch-pwned" '.ok == true and .dir == $d'
yes_ 'new "$(touch pwned)": name verbatim' grep -qxF -- "\$(touch pwned)|$NEWID|$HOME/touch-pwned" "$HOME/.claude-sessions"
[ -e "$HOME/pwned" ] || [ -e "$HOME/touch-pwned/pwned" ] && bad "new: no command substitution" || ok "new: no command substitution"

# --- missing tools: the script says so itself (never a bare exit 127) ---
before=$(md5sum < "$HOME/.claude-sessions")
for c in "list" "start s:$ID1" "new Gone x"; do
  O=$(ROOTD_CLAUDE_BIN="$T/bin/no-claude" "$SCRIPT" $c 2>>"$T/stderr"); rc=$?
  check "claude missing: $c answers claude missing" "$O" '. == {"ok":false,"error":"claude missing"}'
  [ $rc = 1 ] && ok "claude missing: $c exits 1" || bad "claude missing: $c exits 1" "rc=$rc"
done
[ ! -e "$HOME/gone" ] && [ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "claude missing: nothing created" || bad "claude missing: nothing created"
sed 's#^PATH=.*#PATH=/nonexistent#' "$SCRIPT" > "$T/nojq"
O=$(PATH=/nonexistent /data/data/com.termux/files/usr/bin/bash "$T/nojq" list 2>/dev/null); rc=$?
check "jq missing: answers jq missing" "$O" '. == {"ok":false,"error":"jq missing"}'
[ $rc = 1 ] && ok "jq missing: exits 1" || bad "jq missing: exits 1" "rc=$rc"

echo "--- $PASS passed, $FAIL failed"
[ "$FAIL" = 0 ]
