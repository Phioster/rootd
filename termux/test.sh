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
run() { "$SCRIPT" "$@" 2>>"$T/stderr"; }

# --- stubs ---
cat > "$T/bin/claude" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
printf '%s\n' "$*" >> "$HOME/stub.log"
case $1 in
  agents) if [ "${3:-}" = --all ]; then cat "$HOME/agents-all.json"; else cat "$HOME/agents.json"; fi 2>/dev/null || echo '[]' ;;
  attach|stop|rm) echo "$1 $2" ;;
  *) case " $* " in
       *" --bg "*" --resume aaaaaaaa-0000-0000-0000-000000000007"*)   # claude starts a copy instead
         echo "note: background session aaaaaaaa keeps its own saved options, so the flags you passed started a copy as dddddddd." ;;
       *" --bg "*" --resume "*) printf 'started %s\n' "$PWD" >> "$HOME/stub.log"; echo "backgrounded · aaaaaaaa" ;;
       *" --bg "*) printf 'started %s\n' "$PWD" >> "$HOME/stub.log"; echo "backgrounded · cccccccc" ;;
     esac ;;
esac
EOF
cat > "$T/bin/claude-titel" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
[ "$2" = "--nur-eigener" ] || exit 0
case $1 in *aaaaaaaa-0000-0000-0000-000000000001.jsonl) printf 'Title From App' ;; esac
EOF
chmod +x "$T/bin/claude" "$T/bin/claude-titel"
starts() { grep -c -- '--bg' "$HOME/stub.log" 2>/dev/null || true; }

# --- fixtures ---
ID1=aaaaaaaa-0000-0000-0000-000000000001   # saved transcript, title from app
ID2=aaaaaaaa-0000-0000-0000-000000000002   # hostile name, never saved
ID3=aaaaaaaa-0000-0000-0000-000000000003   # name with a comma, active
ID4=aaaaaaaa-0000-0000-0000-000000000004   # newest session of the pinned project
ID5=aaaaaaaa-0000-0000-0000-000000000005   # older session of the pinned project
ID6=aaaaaaaa-0000-0000-0000-000000000006   # saved, started with --bg earlier (in agents --all)
ID7=aaaaaaaa-0000-0000-0000-000000000007   # saved; claude answers with a copy
NEWID=cccccccc-0000-0000-0000-00000000000c # id the stub's --bg hands out for a fresh session
HOSTILE='Say "hi" \ back $(touch pwned) `id` 🦊 '
while [ ${#HOSTILE} -lt 200 ]; do HOSTILE+=x; done
mkdir -p "$HOME/alpha" "$HOME/proj" "$HOME/named" "$HOME/empty" "$HOME/existing" "$HOME/.claude/projects"
slug() { printf '%s' "$1" | sed 's#[/.]#-#g'; }
P_ALPHA="$HOME/.claude/projects/$(slug "$HOME/alpha")"
P_PROJ="$HOME/.claude/projects/$(slug "$HOME/proj")"
P_NAMED="$HOME/.claude/projects/$(slug "$HOME/named")"
mkdir -p "$P_ALPHA" "$P_PROJ" "$P_NAMED"
echo '{}' > "$P_ALPHA/$ID1.jsonl"; touch -d @1700000000 "$P_ALPHA/$ID1.jsonl"
echo '{}' > "$P_PROJ/$ID5.jsonl"; touch -d @1700000100 "$P_PROJ/$ID5.jsonl"
echo '{}' > "$P_PROJ/$ID4.jsonl"; touch -d @1700000200 "$P_PROJ/$ID4.jsonl"
echo '{}' > "$P_NAMED/$ID3.jsonl"; touch -d @1700000300 "$P_NAMED/$ID3.jsonl"
echo '{}' > "$P_ALPHA/$ID6.jsonl"; echo '{}' > "$P_ALPHA/$ID7.jsonl"
{
  printf 'Alpha fallback|%s|%s\n' "$ID1" "$HOME/alpha"
  printf '%s|%s|%s\n' "$HOSTILE" "$ID2" "$HOME"
  printf 'No id here||%s\n' "$HOME"
  printf '\n'
  printf 'Comma, name|%s|%s' "$ID3" "$HOME/named"     # last line without newline
} > "$HOME/.claude-sessions"
printf '[{"sessionId":"%s","id":"aaaaaaaa","cwd":"%s","kind":"background","state":"working"},
{"sessionId":"bbbbbbbb-0000-0000-0000-000000000009","pid":1,"cwd":"%s","kind":"interactive","status":"idle"}]\n' \
  "$ID3" "$HOME/named" "$HOME/proj" > "$HOME/agents.json"
printf '[{"sessionId":"%s","id":"aaaaaaaa","kind":"background","state":"stopped"},
{"sessionId":"%s","id":"cccccccc","kind":"background","state":"working"}]\n' "$ID6" "$NEWID" > "$HOME/agents-all.json"

# --- list ---
L=$(run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing"); rc=$?
[ $rc = 0 ] && ok "list exits 0" || bad "list exits 0" "rc=$rc"
check "list is v1" "$L" '.v == 1 and (.items | type) == "array"'
check "title from claude-titel" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .title == "Title From App" and .key == "s:"+$id and .kind == "session"'
check "hostile title byte-identical" "$L" --arg id "$ID2" --arg t "$HOSTILE" '.items[] | select(.id == $id) | .title == $t'
[ -e "$HOME/pwned" ] || [ -e pwned ] && bad "no command substitution" || ok "no command substitution"
check "comma name survives" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .title == "Comma, name"'
check "line without id skipped" "$L" '[.items[] | select(.kind == "session")] | length == 3'
check "active session running" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .running == true'
check "inactive session not running" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .running == false'
check "last = transcript mtime" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .last == 1700000000'
check "never saved: last 0" "$L" --arg id "$ID2" '.items[] | select(.id == $id) | .last == 0 and .dir == env.HOME'
check "pinned folder is a project row" "$L" --arg d "$HOME/proj" --arg id "$ID4" '.items[] | select(.key == "p:"+$d) | .kind == "project" and .id == $id and .title == "proj" and .dir == $d and .last == 1700000200'
check "project running by cwd" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .running == true'
check "folder with named session: no project row" "$L" --arg d "$HOME/named" '[.items[] | select(.key == "p:"+$d)] | length == 0'
check "pinned folder without history" "$L" --arg d "$HOME/empty" '.items[] | select(.key == "p:"+$d) | .id == "" and .last == 0 and .running == false'
check "missing pinned folder skipped" "$L" --arg d "$HOME/missing" '[.items[] | select(.dir == $d)] | length == 0'
check "every item has all fields" "$L" '[.items[] | (keys == ["dir","id","key","kind","last","running","title"])] | all'

E=$(mv "$HOME/.claude-sessions" "$T/map"; run list); check "missing map: empty list" "$E" '. == {"v":1,"items":[]}'
: > "$HOME/.claude-sessions"; E=$(run list); check "empty map: empty list" "$E" '. == {"v":1,"items":[]}'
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
check "second start within lock: running" "$S2" '. == {"ok":true,"state":"running"}'
[ "$(starts)" = 1 ] && ok "lock: start called once" || bad "lock: start called once" "$(cat "$HOME/stub.log")"
grep -qxF -- "--bg --remote-control=Title From App --resume $ID1" "$HOME/stub.log" && ok "saved: --resume with title" || bad "saved: --resume with title" "$(cat "$HOME/stub.log")"
grep -qxF "started $HOME/alpha" "$HOME/stub.log" && ok "start runs in the session folder" || bad "start runs in the session folder"

: > "$HOME/stub.log"; S=$(run start "s:$ID2"); rc=$?
check "never saved: error unsaved (--bg ignores --session-id)" "$S" '. == {"ok":false,"error":"unsaved"}'
[ $rc != 0 ] && [ "$(starts)" = 0 ] && ok "never saved: no start call" || bad "never saved: no start call" "$(cat "$HOME/stub.log")"
S=$(run start "s:$ID2"); check "never saved: lock released" "$S" '.error == "unsaved"'

{ printf '\nWas bg|%s|%s\n' "$ID6" "$HOME/alpha"; printf 'Copy|%s|%s\n' "$ID7" "$HOME/alpha"; } >> "$HOME/.claude-sessions"
: > "$HOME/stub.log"; S=$(run start "s:$ID6")
check "saved background session: started" "$S" '.state == "started"'
grep -qxF -- "--bg --resume $ID6" "$HOME/stub.log" && ok "saved background session: resumed without flags" || bad "saved background session: resumed without flags" "$(cat "$HOME/stub.log")"
: > "$HOME/stub.log"; S=$(run start "s:$ID7"); rc=$?
check "copy instead of resume: error copy" "$S" '. == {"ok":false,"error":"copy"}'
grep -qx "stop dddddddd" "$HOME/stub.log" && grep -qx "rm dddddddd" "$HOME/stub.log" && ok "copy is stopped and removed" || bad "copy is stopped and removed" "$(cat "$HOME/stub.log")"

S=$(run start "s:aaaaaaaa-0000-0000-0000-00000000dead"); rc=$?
check "unknown key: error" "$S" '.ok == false and (.error | type) == "string"'
[ $rc != 0 ] && ok "unknown key: non-zero exit" || bad "unknown key: non-zero exit"

# --- term ---
: > "$HOME/stub.log"; O=$(run term "s:$ID3")
grep -qx "attach aaaaaaaa" "$HOME/stub.log" && ok "term on background session attaches" || bad "term on background session attaches" "$(cat "$HOME/stub.log")"
: > "$HOME/stub.log"; O=$(run term "s:$ID1")
grep -qx -- "--resume $ID1" "$HOME/stub.log" && ok "term on saved session resumes" || bad "term on saved session resumes" "$(cat "$HOME/stub.log")"

# --- new ---
before=$(md5sum < "$HOME/.claude-sessions")
N=$(run new "" "x"); check 'new "": error name' "$N" '. == {"ok":false,"error":"name"}'
N=$(run new "///" "x"); check 'new "///": error name' "$N" '. == {"ok":false,"error":"name"}'
N=$(run new "Existing" "x"); check "new existing folder: error exists" "$N" '. == {"ok":false,"error":"exists"}'
[ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "failed new appends nothing" || bad "failed new appends nothing"
: > "$HOME/stub.log"
N=$(run new "Mein Projekt, neu" "Eine Idee."); D="$HOME/mein-projekt-neu"; NID=$NEWID
check "new: key is the id --bg gave" "$N" --arg d "$D" --arg id "$NEWID" '. == {"ok":true,"key":("s:"+$id),"dir":$d}'
[ -d "$D" ] && ok "new: folder created" || bad "new: folder created"
[ "$(tail -n 1 "$HOME/.claude-sessions")" = "Mein Projekt  neu|$NID|$D" ] && ok "new: line appended" || bad "new: line appended" "$(tail -n 2 "$HOME/.claude-sessions")"
grep -qxF -- "--bg --remote-control=Mein Projekt  neu Neue Projektidee „Mein Projekt  neu“ (Ordner $D). Eine Idee." "$HOME/stub.log" \
  && ok "new: background start with prompt" || bad "new: background start with prompt" "$(cat "$HOME/stub.log")"

echo "--- $PASS passed, $FAIL failed"
[ "$FAIL" = 0 ]
