#!/data/data/com.termux/files/usr/bin/bash
# Tests for termux/rootd-claude and termux/rootd-sys. Run only against a throwaway HOME under $TMPDIR with a stub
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
          [ "${3:-}" = --all ] && [ -e "$HOME/agents-all-fail" ] && exit 1
          if [ "${3:-}" = --all ]; then cat "$HOME/agents-all.json"; else cat "$HOME/agents.json"; fi; exit 0 ;;
  stop) [ -e /proc/$$/fd/9 ] && echo "fd9 open" >> "$HOME/stub.log"
        [ -e "$HOME/stop-fail" ] && { echo "error: no such session"; exit 1; }; echo "$1 $2"; exit 0 ;;
  attach|rm) echo "$1 $2"; exit 0 ;;
esac
name="" resume=""
while [ $# -gt 0 ]; do case $1 in
  --remote-control=*) name=${1#*=} ;; --resume) resume=$2; shift ;; esac; shift; done
printf 'started %s\n' "$PWD" >> "$HOME/stub.log"
# Forced interleaving: with the gate (a fifo) in place, --bg hangs until the test opens it.
[ -p "$HOME/bg-gate" ] && read -r _ < "$HOME/bg-gate"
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
printf '%s\n' "$1" >> "$HOME/titel.log"
[ "$2" = "--nur-eigener" ] || exit 0
[ -e "$HOME/titel-override" ] && case $1 in *00000001-aaaa-0000-0000-000000000001.jsonl) cat "$HOME/titel-override"; exit 0 ;; esac
case $1 in *00000001-aaaa-0000-0000-000000000001.jsonl) printf 'Title From App' ;;
  *1000000c-bbbb-0000-0000-00000000001c.jsonl) printf 'Own Title C' ;;
  *1000000d-bbbb-0000-0000-00000000001d.jsonl) printf 'Own Title D' ;; esac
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
IDN=1000000c-bbbb-0000-0000-00000000001c   # blank name in the map, saved with its own title
IDR=1000000d-bbbb-0000-0000-00000000001d   # blank name in the map, saved with its own title, running with a live name
NEWID=cccccccc-0000-0000-0000-00000000000c # id the stub's --bg hands out for a fresh session
HOSTILE='Say "hi" \ back $(touch pwned) `id` 🦊 '
while [ ${#HOSTILE} -lt 200 ]; do HOSTILE+=x; done
mkdir -p "$HOME"/{alpha,proj,named,empty,existing,beta} "$HOME/.claude/projects"
slug() { printf '%s' "$1" | sed 's#[^A-Za-z0-9]#-#g'; }
P_ALPHA="$HOME/.claude/projects/$(slug "$HOME/alpha")"
P_PROJ="$HOME/.claude/projects/$(slug "$HOME/proj")"
P_NAMED="$HOME/.claude/projects/$(slug "$HOME/named")"
P_BETA="$HOME/.claude/projects/$(slug "$HOME/beta")"
mkdir -p "$P_ALPHA" "$P_PROJ" "$P_NAMED" "$P_BETA"
echo '{}' > "$P_ALPHA/$ID1.jsonl"; touch -d @1700000000 "$P_ALPHA/$ID1.jsonl"
echo '{}' > "$P_PROJ/$ID5.jsonl"; touch -d @1700000100 "$P_PROJ/$ID5.jsonl"
echo '{}' > "$P_PROJ/$ID4.jsonl"; touch -d @1700000200 "$P_PROJ/$ID4.jsonl"
echo '{}' > "$P_NAMED/$ID3.jsonl"; touch -d @1700000300 "$P_NAMED/$ID3.jsonl"
echo '{}' > "$P_BETA/$ID8.jsonl"; touch -d @1700000500 "$P_BETA/$ID8.jsonl"
for i in "$ID6" "$ID7" "$ID9" "$IDA" "$IDB" "$IDN" "$IDR"; do echo '{}' > "$P_ALPHA/$i.jsonl"; touch -d @1700000600 "$P_ALPHA/$i.jsonl"; done
{
  printf 'Alpha fallback|%s|%s\n' "$ID1" "$HOME/alpha"
  printf '%s|%s|%s\n' "$HOSTILE" "$ID2" "$HOME"
  printf 'No id here||%s\n' "$HOME"
  printf 'garbage line without separators\n'
  printf '\n'
  printf 'a|b|%s|%s\n' "$IDB" "$HOME/alpha"
  printf 'Beta|%s|%s\n' "$ID8" "$HOME/beta"
  printf ' |%s|%s\n' "$IDN" "$HOME/alpha"
  printf '|%s|%s\n' "$IDR" "$HOME/alpha"
  printf 'Comma, name|%s|%s' "$ID3" "$HOME/named"     # last line without newline
} > "$HOME/.claude-sessions"
printf '[{"sessionId":"%s","id":"00000003","cwd":"%s","kind":"background","state":"blocked","name":"Live Name"},
{"sessionId":"bbbbbbbb-0000-0000-0000-000000000009","pid":1,"cwd":"%s","kind":"interactive","status":"idle","name":"other"},
{"sessionId":"%s","pid":2,"cwd":"%s","kind":"interactive","status":"waiting","waitingFor":"permission prompt","name":""},
{"sessionId":"%s","id":"1000000d","cwd":"%s","kind":"background","state":"working","name":"Live D"},
42, null, "x"]\n' "$ID3" "$HOME/named" "$HOME/proj" "$IDB" "$HOME/alpha" "$IDR" "$HOME/alpha" > "$HOME/agents.json"
cp "$HOME/agents.json" "$T/agents.orig"
printf '[{"sessionId":"%s","id":"00000006","kind":"background","state":"stopped"},
{"sessionId":"%s","id":"cccccccc","kind":"background","state":"working"}, {"id":"ffffffff"}, 7]\n' \
  "$ID6" "$NEWID" > "$HOME/agents-all.json"

# --- list ---
L=$(run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing" ""); rc=$?
[ $rc = 0 ] && ok "list exits 0 (non-objects in agents, empty folder argument)" || bad "list exits 0" "rc=$rc"
# Pinned output (0.4.0's bytes plus `idle` and `term` from 0.5.0; HOME written as @H). Fills the title cache.
GOLDEN=$(cat <<'GOLDEN_END'
{"v":1,"agents":true,"items":[{"key":"s:00000001-aaaa-0000-0000-000000000001","kind":"session","id":"00000001-aaaa-0000-0000-000000000001","title":"Alpha fallback","dir":"@H/alpha","last":1700000000,"running":false,"wait":false,"bg":false,"idle":false,"term":false,"alias":"Title From App"},{"key":"s:00000002-aaaa-0000-0000-000000000002","kind":"session","id":"00000002-aaaa-0000-0000-000000000002","title":"Say \"hi\" \\ back $(touch pwned) `id` 🦊 xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx","dir":"@H","last":0,"running":false,"wait":false,"bg":false,"idle":false,"term":false},{"key":"s:0000000b-aaaa-0000-0000-00000000000b","kind":"session","id":"0000000b-aaaa-0000-0000-00000000000b","title":"a|b","dir":"@H/alpha","last":1700000600,"running":true,"wait":true,"bg":false,"idle":false,"term":true},{"key":"s:00000008-aaaa-0000-0000-000000000008","kind":"session","id":"00000008-aaaa-0000-0000-000000000008","title":"Beta","dir":"@H/beta","last":1700000500,"running":false,"wait":false,"bg":false,"idle":false,"term":false},{"key":"s:1000000c-bbbb-0000-0000-00000000001c","kind":"session","id":"1000000c-bbbb-0000-0000-00000000001c","title":"Own Title C","dir":"@H/alpha","last":1700000600,"running":false,"wait":false,"bg":false,"idle":false,"term":false},{"key":"s:1000000d-bbbb-0000-0000-00000000001d","kind":"session","id":"1000000d-bbbb-0000-0000-00000000001d","title":"Live D","dir":"@H/alpha","last":1700000600,"running":true,"wait":false,"bg":true,"idle":false,"term":false,"alias":"Own Title D"},{"key":"s:00000003-aaaa-0000-0000-000000000003","kind":"session","id":"00000003-aaaa-0000-0000-000000000003","title":"Comma, name","dir":"@H/named","last":1700000300,"running":true,"wait":true,"bg":true,"idle":false,"term":false,"alias":"Live Name"},{"key":"p:@H/proj","kind":"project","id":"00000004-aaaa-0000-0000-000000000004","title":"proj","dir":"@H/proj","last":1700000200,"running":true,"wait":false,"bg":false,"idle":true,"term":true},{"key":"p:@H/empty","kind":"project","id":"","title":"empty","dir":"@H/empty","last":0,"running":false,"wait":false,"bg":false,"idle":false,"term":false}]}
GOLDEN_END
)
[ "${L//"$HOME"/@H}" = "$GOLDEN" ] && ok "list output byte-identical to the pinned document" || bad "list output pinned" "${L//"$HOME"/@H}"
check "list is v1, agents known" "$L" '.v == 1 and .agents == true and (.items | type) == "array"'
check "map name beats the transcript title" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .title == "Alpha fallback" and .key == "s:"+$id and .kind == "session"'
check "blank map name: the transcript title" "$L" --arg id "$IDN" '.items[] | select(.id == $id) | .title == "Own Title C" and (has("alias") | not)'
check "blank map name, running: the live name, alias the transcript title" "$L" --arg id "$IDR" '.items[] | select(.id == $id) | .title == "Live D" and .alias == "Own Title D"'
check "hostile title byte-identical" "$L" --arg id "$ID2" --arg t "$HOSTILE" '.items[] | select(.id == $id) | .title == $t'
if [ -e "$HOME/pwned" ] || [ -e pwned ]; then bad "no command substitution"; else ok "no command substitution"; fi
check "active session: map name beats the live name" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .title == "Comma, name"'
check "active session with empty agents name keeps its title" "$L" --arg id "$IDB" '.items[] | select(.id == $id) | .title == "a|b"'
check "blocked background session waits (state)" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .wait == true and .running == true'
check "interactive session with an open question waits (status waiting)" "$L" --arg id "$IDB" '.items[] | select(.id == $id) | .wait == true'
check "idle project does not wait, keeps its folder title" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .wait == false and .title == "proj"'
check "inactive session does not wait" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .wait == false'
check "name with | parsed from the right" "$L" --arg id "$IDB" --arg d "$HOME/alpha" '.items[] | select(.id == $id) | .title == "a|b" and .dir == $d'
check "lines without id skipped" "$L" '[.items[] | select(.kind == "session")] | length == 7'
check "active session running" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .running == true'
check "inactive session not running" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .running == false'
check "last = transcript mtime" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .last == 1700000000'
check "never saved: last 0" "$L" --arg id "$ID2" '.items[] | select(.id == $id) | .last == 0 and .dir == env.HOME'
check "pinned folder is a project row" "$L" --arg d "$HOME/proj" --arg id "$ID4" '.items[] | select(.key == "p:"+$d) | .kind == "project" and .id == $id and .title == "proj" and .dir == $d and .last == 1700000200'
check "project running by cwd" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .running == true'
check "folder with named session: no project row" "$L" --arg d "$HOME/named" '[.items[] | select(.key == "p:"+$d)] | length == 0'
check "pinned folder without history" "$L" --arg d "$HOME/empty" '.items[] | select(.key == "p:"+$d) | .id == "" and .last == 0 and .running == false'
check "missing pinned folder skipped" "$L" --arg d "$HOME/missing" '[.items[] | select(.dir == $d)] | length == 0'
check "every item has all fields (alias optional)" "$L" '[.items[] | (keys - ["alias"] == ["bg","dir","id","idle","key","kind","last","running","term","title","wait"])] | all'
# bg: the active entry (for a project: every active entry in its folder, and exactly one) runs in the background
check "bg: background session" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .bg == true'
check "bg: interactive session is not" "$L" --arg id "$IDB" '.items[] | select(.id == $id) | .bg == false'
check "bg: inactive session is not" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .bg == false'
check "bg: project with an interactive session is not" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .bg == false'
check "bg: inactive project is not" "$L" --arg d "$HOME/empty" '.items[] | select(.key == "p:"+$d) | .bg == false'
# term (owner decision 2026-12-16): an active entry of the item is open in a Termux terminal (kind interactive);
# RootD 0.6.0 then brings Termux forward instead of attaching (`term` could only refuse it); 0.7.0 hands every row
# over to Glenn Code and reads `term` no more
check "term: interactive session waiting in its terminal" "$L" --arg id "$IDB" '.items[] | select(.id == $id) | .term == true and .wait == true'
check "term: background session is not" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .term == false'
check "term: inactive session is not" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .term == false'
check "term: project with an interactive session" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .term == true'
check "term: inactive project is not" "$L" --arg d "$HOME/empty" '.items[] | select(.key == "p:"+$d) | .term == false'
# alias: the other known name (live first, else the transcript title), only where it differs from the title shown
check "alias: live name under a map name" "$L" --arg id "$ID3" '.items[] | select(.id == $id) | .alias == "Live Name"'
check "alias: transcript title under a map name" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .alias == "Title From App"'
check "alias: none where the title is the map name" "$L" --arg id "$ID2" '.items[] | select(.id == $id) | has("alias") | not'
check "alias: none on project rows" "$L" '[.items[] | select(.kind == "project") | has("alias")] | any | not'

# --- glenn status file ---
# ~/.glenncode/status.json (7.19) decides the list while Glenn's helper lives (its pid answers kill -0); a dead or
# absent helper, a missing, broken or oversized file: the 0.6.0 answer, byte for byte. Fakes only: the file in the
# throwaway HOME, a live pid of our own `sleep`, a dead pid of a finished shell.
sleep 300 & LIVE=$!
trap 'kill "$LIVE" 2>/dev/null; rm -rf "$T"' EXIT
DEAD=$(bash -c 'echo $$')
GS="$HOME/.glenncode/status.json"; mkdir -p "$HOME/.glenncode"
glist() { run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing" ""; }
# gfile <pid json> <sessions json>: the file as the helper writes it
gfile() { rm -rf "$GS"; jq -cn --argjson p "$1" --argjson s "$2" '{at:1700000000000,pid:$p,version:1,sessions:$s}' > "$GS"; }
golden() { local G; G=$(glist); [ "${G//"$HOME"/@H}" = "$GOLDEN" ] && ok "$1" || bad "$1" "${G//"$HOME"/@H}"; }
GW=$(jq -cn --arg i "$ID1" --arg d "$HOME/proj" '[{id:$i,cwd:$d,title:"File One",state:"working",last:1700000900000,source:"glenn"}]')
gfile "$LIVE" "$GW"; rm -f "$GS"; golden "no status file (written, then deleted): golden"
gfile "$DEAD" "$GW"; golden "helper pid dead: golden"
jq -cn --argjson s "$GW" '{at:1700000000000,version:1,sessions:$s}' > "$GS"; golden "pid missing: golden"
for p in '"abc"' 0 1 -3 1099511627776; do gfile "$p" "$GW"; golden "pid $p: golden"; done
printf '{' > "$GS"; golden "file {: golden"
printf '[]' > "$GS"; golden "file []: golden"
printf '{"pid":%s,"sessions":{}}' "$LIVE" > "$GS"; golden "sessions an object: golden"
{ jq -cn --argjson p "$LIVE" --argjson s "$GW" '{pid:$p,sessions:$s}'; yes ' ' | tr -d '\n'; } | head -c 3145728 > "$GS"
golden "3 MiB file (valid, padded with spaces): golden"
rm -f "$GS"; mkdir "$GS"; golden "a directory at the path: golden"; rmdir "$GS"

gfile "$LIVE" "$GW"; : > "$HOME/stub.log"; GL=$(glist); rc=$?
[ $rc = 0 ] && ! grep -q '^agents' "$HOME/stub.log" && ok "live helper: agents not asked" || bad "live helper: agents not asked" "rc=$rc $(cat "$HOME/stub.log")"
check "live helper: agents true" "$GL" '.v == 1 and .agents == true'
touch "$HOME/agents-fail"; GL=$(glist); rm "$HOME/agents-fail"
check "live helper, claude agents failing: agents still true" "$GL" '.agents == true'

gid() { printf '%s0000%s-0000-4000-8000-00000000000%s' "$1" "$2" "$2"; }   # gid <hex prefix> <digit>
E1=$(gid e00 1); E2=$(gid e00 2); F1=$(gid f00 1); F2=$(gid f00 2); F3=$(gid f00 3); F4=$(gid f00 4)
F5=$(gid f00 5); F6=$(gid f00 6); F7=$(gid f00 7); F8=$(gid f00 8); F9=$(gid f00 9)
GM=$(jq -cn --arg h "$HOME" --arg i1 "$ID1" --arg i3 "$ID3" --arg i4 "$ID4" --arg i8 "$ID8" --arg ib "$IDB" --arg in "$IDN" \
  --arg e1 "$E1" --arg e2 "$E2" --arg f1 "$F1" --arg f2 "$F2" --arg f3 "$F3" --arg f4 "$F4" --arg f5 "$F5" --arg f6 "$F6" \
  --arg f7 "$F7" --arg f8 "$F8" --arg f9 "$F9" --arg t1 'Say "hi" | pipe 🦊'$'\t''Tab'$'\n''Next' --arg t5 "$(printf 'y%.0s' $(seq 5000))" '[
  {id:$i1, cwd:($h+"/alpha"), title:"File One", state:"working", last:1700000900000, source:"glenn"},
  {id:$i8, title:"", state:"waiting", last:"x"},
  {id:$in, title:"  File \t  Title N ", state:"idle", last:-5},
  {id:$ib, state:"thinking", last:1e30},
  {id:$i3, title:"Glenn Done", state:"done"},
  {id:$e1, cwd:($h+"/proj"), title:"Proj Idle", state:"idle", last:1700000800000},
  {id:$e2, cwd:($h+"/proj"), title:"Proj Wait", state:"waiting"},
  {id:$i4, cwd:($h+"/proj"), title:"Proj Four", state:"working"},
  {id:$f1, cwd:($h+"/glenn-secret"), title:$t1, state:"working", last:"x"},
  {id:$f2, cwd:($h+"/glenn-secret"), title:$t5, state:"idle"},
  {id:$f3, cwd:($h+"/glenn-secret"), title:"$(touch pwned)", state:"waiting"},
  {id:$f4, title:"Gone Done", state:"done"}, {id:$f5, title:"Gone Stopped", state:"stopped"},
  {id:$f6, title:"Gone Failed", state:"failed"},
  {id:$f7, cwd:($h+"/empty"), state:"idle", last:1700000950000},
  {id:$f8, cwd:($h+"/empty"), title:"Empty Work", state:"working", last:1700000960000},
  {id:$f9, cwd:($h+"/empty"), title:"Empty Stopped", state:"stopped", last:1700000990000}]')
gfile "$LIVE" "$GM"; GL=$(glist); rc=$?
[ $rc = 0 ] && ok "file mode: list exits 0" || bad "file mode: list exits 0" "rc=$rc"
it() { printf '.items[] | select(.key == "s:%s") | ' "$1"; }   # it <id>: the jq prefix selecting that session row
# states: working/waiting/idle run (unknown counts as idle); done/stopped/failed do not, whatever claude agents says
check "states: working runs, neither waits nor idles" "$GL" "$(it "$ID1")"'.running and (.wait | not) and (.idle | not)'
check "states: waiting waits and runs" "$GL" "$(it "$ID8")"'.wait and .running and (.idle | not)'
check "states: idle runs and idles" "$GL" "$(it "$IDN")"'.running and .idle and (.wait | not)'
check "states: unknown (thinking) counts as idle" "$GL" "$(it "$IDB")"'.running and .idle and (.wait | not)'
check "states: done does not run (agents says it does)" "$GL" "$(it "$ID3")"'.running == false and .wait == false and .idle == false'
check "states: a map id absent from the file does not run" "$GL" "$(it "$IDR")"'.running == false and .title == "Own Title D" and (has("alias") | not)'
check "states: never saved, absent from the file: not running" "$GL" "$(it "$ID2")"'.running == false'
check "states: done/stopped/failed never add rows" "$GL" --arg a "$F4" --arg b "$F5" --arg c "$F6" --arg d "$F9" \
  '[.items[] | select(.id == $a or .id == $b or .id == $c or .id == $d)] | length == 0'
check "states: a done entry only marks its existing row" "$GL" --arg i "$ID3" '[.items[] | select(.id == $i)] | length == 1'
# project rows: only the entry with the row's own id (the newest transcript); the folder's other sessions are rows
# of their own, so one waiting session counts once
check "project by own id: runs as its own entry, the folder's waiting one does not count" "$GL" --arg d "$HOME/proj" --arg i "$ID4" \
  '.items[] | select(.key == "p:"+$d) | .running and (.wait | not) and (.idle | not) and .id == $i and .last == 1700000200'
check "project by own id: the folder's other entries as their own rows" "$GL" --arg a "$E1" --arg b "$E2" --arg d "$HOME/proj" \
  '([.items[] | select(.key == "s:"+$a and .dir == $d and .running and .idle and .title == "Proj Idle")] | length == 1)
   and ([.items[] | select(.key == "s:"+$b and .dir == $d and .wait and .title == "Proj Wait")] | length == 1)'
check "project by own id: the entry with the project row's id only as the p: row" "$GL" --arg i "$ID4" \
  '[.items[] | select(.id == $i)] | length == 1 and .[0].kind == "project"'
check "project by own id: one waiting row in the folder, the session's own" "$GL" --arg d "$HOME/proj" --arg b "$E2" \
  '[.items[] | select(.dir == $d and .wait)] | length == 1 and .[0].key == "s:"+$b'
check "project without a transcript takes the newest running session's id" "$GL" --arg d "$HOME/empty" --arg i "$F8" \
  '.items[] | select(.key == "p:"+$d) | .id == $i and .running and (.idle | not) and .last == 1700000960 and .title == "empty"'
check "project without a transcript: the taken session has no row of its own" "$GL" --arg i "$F8" '[.items[] | select(.key == "s:"+$i)] | length == 0'
check "project without a transcript: the other running one keeps its row (title may be empty)" "$GL" "$(it "$F7")"'.title == "" and .dir == env.HOME+"/empty" and .running and .idle and (has("alias") | not)'
# titles: map name, else the file title (cleaned), else the transcript title
check "titles: map name beats the file title, alias the file title" "$GL" "$(it "$ID1")"'.title == "Alpha fallback" and .alias == "File One"'
check "titles: blank map name gives the cleaned file title, alias the transcript title" "$GL" "$(it "$IDN")"'.title == "File Title N" and .alias == "Own Title C"'
check "titles: blank file title, map name kept" "$GL" "$(it "$ID8")"'.title == "Beta" and (has("alias") | not)'
check "titles: hostile file-only title on one line" "$GL" "$(it "$F1")"'.title == "Say \"hi\" | pipe 🦊 Tab Next" and .kind == "session" and .dir == env.HOME+"/glenn-secret"'
check "titles: 5000 characters cut to 200" "$GL" "$(it "$F2")"'(.title | length) == 200'
check "titles: \$(touch pwned) stays text" "$GL" "$(it "$F3")"'.title == "$(touch pwned)" and .wait'
if [ -e "$HOME/pwned" ] || [ -e pwned ]; then bad "titles: no command substitution"; else ok "titles: no command substitution"; fi
# last: max(transcript mtime, the file's last / 1000); a bad last counts as nothing
check "last: ms from the file" "$GL" "$(it "$ID1")"'.last == 1700000900'
check 'last: "x" gives the transcript mtime' "$GL" "$(it "$ID8")"'.last == 1700000500'
check "last: -5 gives the transcript mtime" "$GL" "$(it "$IDN")"'.last == 1700000600'
check "last: 1e30 gives the transcript mtime" "$GL" "$(it "$IDB")"'.last == 1700000600'
check 'last: "x" on a file-only row gives 0' "$GL" "$(it "$F1")"'.last == 0'
# fields: the 0.6.0 key set; never [stop] (bg) nor Termux brought forward (term) for file-led sessions
check "fields: every item has all fields (alias optional)" "$GL" '[.items[] | (keys - ["alias"] == ["bg","dir","id","idle","key","kind","last","running","term","title","wait"])] | all'
check "fields: bg and term always false" "$GL" 'all(.items[]; .bg == false and .term == false)'

B1=$(gid b00 1); B2=$(gid b00 2); B3=$(gid b00 3)
GB=$(jq -cn --arg h "$HOME" --arg b1 "$B1" --arg b2 "$B2" --arg b3 "$B3" '[42, null, "x", {id:5,state:"working"},
  {id:"-rf",state:"working"}, {id:"a;b",state:"working"}, {id:"abc\n",state:"working"}, {id:$b1,cwd:"rel/dir"},
  {id:$b2,cwd:"/glenn\nctl",state:7,title:7}, {id:$b3,cwd:($h+"/glenn-good"),title:"Glenn Good",state:"working"}]')
gfile "$LIVE" "$GB"; GL=$(glist); rc=$?
[ $rc = 0 ] && ok "broken entries: list exits 0" || bad "broken entries: list exits 0" "rc=$rc"
check "broken entries drop one by one" "$GL" '[.items[] | select(.id | startswith("b00")) | .id] | sort == ([$ARGS.named[]] | sort)' \
  --arg x "$B1" --arg y "$B2" --arg z "$B3"
check "broken entries: no bad id anywhere" "$GL" '[.items[].id | select(. == "-rf" or . == "a;b" or . == "abc\n")] | length == 0'
check "broken entries: relative cwd kept, dir empty" "$GL" "$(it "$B1")"'.dir == "" and .running and .idle'
check "broken entries: cwd with a control character, state 7, title 7" "$GL" "$(it "$B2")"'.dir == "" and .idle and .title == ""'
check "broken entries: the good one" "$GL" "$(it "$B3")"'.title == "Glenn Good" and .dir == env.HOME+"/glenn-good" and .running and (.idle | not)'
check "broken entries: the map rows still there" "$GL" '[.items[] | select(.kind == "session")] | length == 10'

G6=$(jq -cn '[range(1; 601) | {id: ("d" + ("000000" + tostring)[-7:] + "-0000-4000-8000-000000000000"), state: "idle"}]')
gfile "$LIVE" "$G6"; s=$(date +%s%N); GL=$(glist); rc=$?; e=$(( ($(date +%s%N) - s) / 1000000 ))
[ $rc = 0 ] && [ "$e" -lt 10000 ] && ok "600 entries: exit 0 within 10 s" || bad "600 entries: exit 0 within 10 s" "rc=$rc ${e} ms"
check "600 entries: exactly the first 500 as rows" "$GL" '[.items[] | select(.id | startswith("d0"))] | length == 500'
check "600 entries: the 501st absent" "$GL" '[.items[] | select(.id == "d0000501-0000-4000-8000-000000000000")] | length == 0'
gfile "$LIVE" "$(jq -c 'map(.state = "done")' <<<"$G6")"; GL=$(glist)
check "600 done entries: no rows, the short list stays short" "$GL" '([.items[] | select(.id | startswith("d0"))] | length == 0) and (.items | length) == 9'

# ids in the file are compared in lower case; a title cut to 200 at a space loses that space
U8=$(printf '%s' "$ID8" | tr a-f A-F); X199=$(printf 'x%.0s' $(seq 199))
GU=$(jq -cn --arg u "$U8" --arg f1 "$F1" --arg t "$X199 yyy" '[{id:$u,state:"waiting"},{id:$f1,title:$t,state:"working"}]')
gfile "$LIVE" "$GU"; GL=$(glist)
check "upper-case id: the map row waits" "$GL" "$(it "$ID8")"'.wait and .running'
check "upper-case id: no row of its own" "$GL" --arg u "$U8" '[.items[] | select(.id == $u or .id == ($u | ascii_downcase))] | length == 1'
check "title cut to 200 at a space: no trailing space" "$GL" --arg x "$X199" "$(it "$F1")"'.title == $x'

# an upper-case id in the map (the script's own rows) meets the file's lower-case one; the row keeps its own spelling
UM=ABCDEF01-0000-4000-8000-00000000000A; cp "$HOME/.claude-sessions" "$T/map.upper"
printf '\nUpper Map|%s|%s\n' "$UM" "$HOME/alpha" >> "$HOME/.claude-sessions"
gfile "$LIVE" "$(jq -cn --arg u "$UM" '[{id:($u | ascii_downcase),title:"Upper File",state:"waiting"}]')"; GL=$(glist)
check "upper-case map id: the row waits, its id printed as it is" "$GL" --arg u "$UM" "$(it "$UM")"'.wait and .running and .id == $u and .title == "Upper Map"'
check "upper-case map id: no second row" "$GL" --arg u "$UM" '[.items[] | select((.id | ascii_downcase) == ($u | ascii_downcase))] | length == 1'
mv "$T/map.upper" "$HOME/.claude-sessions"

# one waiting session in a project folder whose newest transcript runs: counted once, on its own row (I1)
gfile "$LIVE" "$(jq -cn --arg a "$ID4" --arg b "$E2" --arg d "$HOME/proj" \
  '[{id:$a,cwd:$d,title:"Proj Four",state:"working"},{id:$b,cwd:$d,title:"Proj Wait",state:"waiting"}]')"; GL=$(glist)
check "two sessions in a project folder, one waits: exactly one row waits, its own" "$GL" --arg b "$E2" \
  '[.items[] | select(.wait)] | length == 1 and .[0].key == "s:"+$b'
check "two sessions in a project folder, one waits: the project row runs, does not wait" "$GL" --arg d "$HOME/proj" --arg a "$ID4" \
  '.items[] | select(.key == "p:"+$d) | .id == $a and .running and (.wait | not)'

GP=0; for w in "File One" "File Title" 'Say "hi"' "Proj Idle" "Proj Wait" "Proj Four" "Glenn Done" "Gone " "Empty Work" \
  "Glenn Good" glenn-secret glenn-good rel/dir "$E1" "$F1" "$F8" "$B3"; do grep -qF -- "$w" "$T/stderr" && { GP=1; bad "privacy: $w in stderr"; }; done
[ $GP = 0 ] && ok "privacy: no test title, folder or id in stderr"
rm -rf "$HOME/.glenncode"

# --- title cache (~/.cache/rootd/claude-titles): unchanged transcripts are not read again ---
TCF="$HOME/.cache/rootd/claude-titles"
[ -f "$TCF" ] && [ "$(head -n 1 "$TCF")" = "rootd-titles 1" ] && ok "cache: written after the first list" || bad "cache: written" "$(cat "$TCF" 2>/dev/null)"
[ "$(($(wc -l < "$TCF") - 1))" = 6 ] && ok "cache: one line per saved transcript of the map" || bad "cache: lines" "$(cat "$TCF")"
ls "$HOME/.cache/rootd" | grep -q '\.' && bad "cache: no temp file left" "$(ls -a "$HOME/.cache/rootd")" || ok "cache: no temp file left"
: > "$HOME/titel.log"; L2=$(run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing" "")
[ ! -s "$HOME/titel.log" ] && ok "cache hit: no transcript read again" || bad "cache hit: no transcript read" "$(cat "$HOME/titel.log")"
[ "$L2" = "$L" ] && ok "cache hit: same bytes" || bad "cache hit: same bytes" "$L2"
printf 'Renamed Title' > "$HOME/titel-override"
L2=$(run list); check "cache hit: same mtime and size, cached title kept" "$L2" --arg id "$ID1" '.items[] | select(.id == $id) | .alias == "Title From App"'
: > "$HOME/titel.log"; touch -d @1700000001 "$P_ALPHA/$ID1.jsonl"; L2=$(run list)
check "changed mtime: title read again" "$L2" --arg id "$ID1" '.items[] | select(.id == $id) | .alias == "Renamed Title" and .last == 1700000001'
[ "$(cat "$HOME/titel.log")" = "$P_ALPHA/$ID1.jsonl" ] && ok "changed mtime: only that transcript read" || bad "changed mtime: only that one read" "$(cat "$HOME/titel.log")"
echo '{"x":1}' >> "$P_ALPHA/$ID1.jsonl"; touch -d @1700000001 "$P_ALPHA/$ID1.jsonl"; printf 'Grown' > "$HOME/titel-override"
L2=$(run list); check "changed size, same mtime: title read again" "$L2" --arg id "$ID1" '.items[] | select(.id == $id) | .alias == "Grown"'
rm "$HOME/titel-override"; printf '{}\n' > "$P_ALPHA/$ID1.jsonl"; touch -d @1700000000 "$P_ALPHA/$ID1.jsonl"
# corrupt caches: ignored (titles read again), the list unchanged, the cache rewritten
for c in garbage header-only wrong-head forged-key binary; do
  case $c in
    garbage) printf 'rootd-titles 1\nno tabs here\n\t\t\t\n/x\tnotanumber\t1\tT\n' > "$TCF" ;;
    header-only) printf 'rootd-titles 1' > "$TCF" ;;
    wrong-head) printf 'rootd-titles 0\n%s\t1700000000\t3\tEvil\n' "$P_ALPHA/$ID1.jsonl" > "$TCF" ;;
    forged-key) printf 'rootd-titles 1\n%s\t1\t3\tEvil\n' "$P_ALPHA/$ID1.jsonl" > "$TCF" ;;
    binary) head -c 3000 /dev/urandom > "$TCF"; printf '\0\0\n' >> "$TCF" ;;
  esac
  : > "$HOME/titel.log"; L2=$(run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing" ""); rc=$?
  [ $rc = 0 ] && [ "${L2//"$HOME"/@H}" = "$GOLDEN" ] && ok "corrupt cache ($c): ignored, same bytes" || bad "corrupt cache ($c): ignored" "rc=$rc ${L2//"$HOME"/@H}"
  [ -s "$HOME/titel.log" ] && ok "corrupt cache ($c): transcripts read" || bad "corrupt cache ($c): transcripts read"
  [ "$(head -n 1 "$TCF")" = "rootd-titles 1" ] && [ "$(($(wc -l < "$TCF") - 1))" = 6 ] && ok "corrupt cache ($c): rewritten" || bad "corrupt cache ($c): rewritten" "$(head -c 300 "$TCF" | od -c | head -3)"
done
mv "$HOME/.cache" "$T/cache.bak"; printf 'x' > "$HOME/.cache"
L2=$(run list "$HOME/proj" "$HOME/named" "$HOME/empty/" "$HOME/missing" ""); rc=$?
[ $rc = 0 ] && [ "${L2//"$HOME"/@H}" = "$GOLDEN" ] && ok "cache not writable: same bytes" || bad "cache not writable" "rc=$rc"
rm "$HOME/.cache"; mv "$T/cache.bak" "$HOME/.cache"

# A live name of only whitespace keeps the title; a project with several active sessions in its folder
# runs if any does and waits if any waits (not only the first match).
jq --arg id "$ID1" --arg d "$HOME/proj" '. + [{"sessionId":$id,"id":"00000001","kind":"background","state":"working","name":" \t "},
  {"sessionId":"eeeeeeee-0000-0000-0000-00000000000e","id":"eeeeeeee","cwd":$d,"kind":"background","state":"blocked"}]' \
  "$T/agents.orig" > "$HOME/agents.json"
L=$(run list "$HOME/proj")
check "whitespace-only live name keeps the title" "$L" --arg id "$ID1" '.items[] | select(.id == $id) | .title == "Alpha fallback" and .alias == "Title From App" and .running == true'
check "project: waits if any session in its folder waits" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .running == true and .wait == true'
check "bg: project with two active sessions (one background) is not" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .bg == false'

# wait/idle (owner decision 2026-12-15): `wait` only for a real question (status "waiting"), or a blocked session
# whose process is gone (state "blocked", no status); a finished turn (blocked + idle) is `idle`, not waiting.
wi() { # wi <name> <entries json for $HOME/proj> <jq test on the project item>
  jq --arg d "$HOME/proj" --argjson e "$2" '[.[] | objects | select(.cwd != $d)] + ($e | map(. + {cwd: $d}))' \
    "$T/agents.orig" > "$HOME/agents.json"
  check "$1" "$(run list "$HOME/proj")" --arg d "$HOME/proj" ".items[] | select(.key == \"p:\"+\$d) | $3"; }
wi "background blocked+idle: not waiting, idle" '[{"sessionId":"e1","kind":"background","state":"blocked","status":"idle"}]' '.wait == false and .idle == true and .running == true'
wi "background blocked+waiting (permission prompt): waits" '[{"sessionId":"e1","kind":"background","state":"blocked","status":"waiting","waitingFor":"permission prompt"}]' '.wait == true and .idle == false'
wi "interactive status waiting, no state: waits" '[{"sessionId":"e1","kind":"interactive","status":"waiting","waitingFor":"input needed"}]' '.wait == true and .idle == false'
wi "background blocked, no live status: waits" '[{"sessionId":"e1","kind":"background","state":"blocked"}]' '.wait == true and .idle == false'
wi "background working+busy: running, not idle" '[{"sessionId":"e1","kind":"background","state":"working","status":"busy"}]' '.wait == false and .idle == false and .running == true'
wi "background done+idle: idle" '[{"sessionId":"e1","kind":"background","state":"done","status":"idle"}]' '.wait == false and .idle == true'
wi "blocked+busy is not waiting" '[{"sessionId":"e1","kind":"background","state":"blocked","status":"busy"}]' '.wait == false and .idle == false'
wi "two sessions, one idle one waiting: waits, not idle" '[{"sessionId":"e1","kind":"background","state":"done","status":"idle"},{"sessionId":"e2","kind":"interactive","status":"waiting","waitingFor":"dialog open"}]' '.wait == true and .idle == false'
wi "no active session: not idle" '[]' '.idle == false and .running == false'
wi "interactive busy (open in another terminal): term" '[{"sessionId":"e1","kind":"interactive","status":"busy"}]' '.term == true and .running == true and .bg == false'
wi "background blocked+waiting (dialog open): not term" '[{"sessionId":"e1","kind":"background","state":"blocked","status":"waiting","waitingFor":"dialog open"}]' '.term == false and .wait == true and .bg == true'
wi "background and interactive in one folder: term" '[{"sessionId":"e1","kind":"background","state":"working","status":"busy"},{"sessionId":"e2","kind":"interactive","status":"idle"}]' '.term == true and .bg == false'
wi "no active session: not term" '[]' '.term == false'
jq --arg d "$HOME/proj" '[.[] | objects | select(.cwd != $d)] + [{"sessionId":"eeeeeeee-0000-0000-0000-00000000000e","id":"eeeeeeee","cwd":$d,"kind":"background"}]' \
  "$T/agents.orig" > "$HOME/agents.json"
L=$(run list "$HOME/proj")
check "bg: project with exactly one active session, a background one" "$L" --arg d "$HOME/proj" '.items[] | select(.key == "p:"+$d) | .bg == true'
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
yes_ "saved: --resume with the map name" grep -qxF -- "--bg --remote-control=Alpha fallback --resume $ID1" "$HOME/stub.log"
yes_ "start runs in the session folder" grep -qxF "started $HOME/alpha" "$HOME/stub.log"
jq --arg id "$ID1" '. + [{"sessionId":$id,"id":"00000001","kind":"background"}]' "$T/agents.orig" > "$HOME/agents.json"
S=$(run start "s:$ID1"); check "within lock and listed: running" "$S" '. == {"ok":true,"state":"running"}'
cp "$T/agents.orig" "$HOME/agents.json"
: > "$HOME/stub.log"; S=$(run start "s:$IDN")
yes_ "blank map name: --resume with the transcript title" grep -qxF -- "--bg --remote-control=Own Title C --resume $IDN" "$HOME/stub.log"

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

# --- lock (I4): flock on one lock file per session, held by the starter for its whole check-and-start; its
# mtime is a stamp, so a call within 30 s after a start whose session is not listed yet says starting ---
until_() { local i; for i in $(seq 1 200); do "$@" && return 0; sleep 0.05; done; return 1; }
started_is() { [ "$(starts)" = "$1" ]; }
gate_open() { [ -p "$HOME/bg-gate" ] && printf 'go\n' 1<>"$HOME/bg-gate"; rm -f "$HOME/bg-gate"; }   # read-write: never blocks
lockfile() { printf '%s/rootd-claude-%s.flock' "$TMPDIR" "$(printf '%s' "$1" | md5sum | cut -c1-16)"; }
IDC=$(id c); echo '{}' > "$P_ALPHA/$IDC.jsonl"
printf 'Race|%s|%s\n' "$IDC" "$HOME/alpha" >> "$HOME/.claude-sessions"
LOCK=$(lockfile "$IDC")
: > "$HOME/stub.log"; mkfifo "$HOME/bg-gate"
"$SCRIPT" start "s:$IDC" > "$T/a.out" 2>>"$T/stderr" & PA=$!
until_ started_is 1 || bad "holder reached claude --bg"
S=$(run start "s:$IDC"); check "two callers: the second, during the first's start, says starting" "$S" '. == {"ok":true,"state":"starting"}'
"$SCRIPT" start "s:$IDC" > "$T/b.out" 2>>"$T/stderr" & PB=$!
"$SCRIPT" start "s:$IDC" > "$T/c.out" 2>>"$T/stderr" & PC=$!
wait $PB $PC
check "three callers: the second says starting" "$(cat "$T/b.out")" '. == {"ok":true,"state":"starting"}'
check "three callers: the third says starting" "$(cat "$T/c.out")" '. == {"ok":true,"state":"starting"}'
touch -d @1700000000 "$LOCK"   # the holder hangs past 30 s: its lock is still held, never taken over
S=$(run start "s:$IDC"); check "holder hanging > 30 s: a caller still says starting" "$S" '. == {"ok":true,"state":"starting"}'
O=$(timeout 10 "$SCRIPT" term "s:$IDC" 2>>"$T/stderr"); rc=$?
[ $rc = 1 ] && ok "term during a start: exit 1" || bad "term during a start: exit 1" "rc=$rc"
[[ $O == "rootd-claude: "*starting* ]] && ok "term during a start: one plain line saying starting" || bad "term during a start: plain line" "$O"
grep -qx -- "--resume $IDC" "$HOME/stub.log" && bad "term during a start: no claude" "$(cat "$HOME/stub.log")" || ok "term during a start: no claude"
gate_open; wait $PA
check "the holder: started" "$(cat "$T/a.out")" '. == {"ok":true,"state":"started"}'
started_is 1 && ok "concurrent callers: one start" || bad "concurrent callers: one start" "$(cat "$HOME/stub.log")"
flock -n "$LOCK" true && ok "lock free once the holder is done" || bad "lock free once the holder is done"
S=$(run start "s:$IDC"); check "within 30 s of a completed start, not listed: starting" "$S" '. == {"ok":true,"state":"starting"}'
O=$("$SCRIPT" term "s:$IDC" 2>>"$T/stderr"); rc=$?
[ $rc = 1 ] && [[ $O == *starting* ]] && ok "term within 30 s of a start, not listed: refused" || bad "term within 30 s of a start: refused" "rc=$rc $O"
started_is 1 && ok "stamp: still one start" || bad "stamp: still one start" "$(cat "$HOME/stub.log")"
touch -d @1700000000 "$LOCK"; S=$(run start "s:$IDC")
check "a stamp older than 30 s: starts again" "$S" '. == {"ok":true,"state":"started"}'
started_is 2 && ok "old stamp: second start" || bad "old stamp: second start" "$(cat "$HOME/stub.log")"

# A holder killed mid-start: the kernel frees the lock (the hanging claude it started does not hold it); the stamp
# written at the start still says starting for 30 s, since the killed start may have started.
IDD=$(id d); echo '{}' > "$P_ALPHA/$IDD.jsonl"
printf 'Killed|%s|%s\n' "$IDD" "$HOME/alpha" >> "$HOME/.claude-sessions"
LOCKD=$(lockfile "$IDD")
: > "$HOME/stub.log"; mkfifo "$HOME/bg-gate"
"$SCRIPT" start "s:$IDD" > /dev/null 2>>"$T/stderr" & PA=$!
until_ started_is 1 || bad "killed holder reached claude --bg"
kill -9 $PA; wait $PA 2>/dev/null
flock -n "$LOCKD" true && ok "killed holder: lock released (its claude child still hangs)" || bad "killed holder: lock released"
S=$(run start "s:$IDD"); check "killed holder: within 30 s, starting" "$S" '. == {"ok":true,"state":"starting"}'
gate_open; touch -d @1700000000 "$LOCKD"
S=$(run start "s:$IDD"); check "killed holder: after 30 s a new start" "$S" '. == {"ok":true,"state":"started"}'
started_is 2 && ok "killed holder: two start calls in all" || bad "killed holder: two start calls" "$(cat "$HOME/stub.log")"

# A failed start clears the stamp: the retry is not held back.
touch -d @1700000000 "$LOCKD"
touch "$HOME/fail-next"; S=$(run start "s:$IDD"); check "failed start: error start" "$S" '. == {"ok":false,"error":"start"}'
S=$(run start "s:$IDD"); check "failed start: the retry starts at once" "$S" '. == {"ok":true,"state":"started"}'

# (d) `agents --all` failing: the start goes on, but a copy is never removed (no proof it was absent before).
IDE=$(id e); echo '{}' > "$P_ALPHA/$IDE.jsonl"
printf 'NoAll|%s|%s\n' "$IDE" "$HOME/alpha" >> "$HOME/.claude-sessions"
: > "$HOME/stub.log"; touch "$HOME/agents-all-fail"; S=$(run start "s:$IDE"); rm "$HOME/agents-all-fail"
check "--all failing: start still made" "$S" '. == {"ok":true,"state":"started"}'
: > "$HOME/stub.log"; touch "$HOME/agents-all-fail"; S=$(run start "s:$ID7"); rm "$HOME/agents-all-fail"
check "--all failing, copy: error copy" "$S" '. == {"ok":false,"error":"copy"}'
grep -qE '^(stop|rm) ' "$HOME/stub.log" && bad "--all failing: copy never removed" "$(cat "$HOME/stub.log")" || ok "--all failing: copy never removed"
cp "$T/agents.orig" "$HOME/agents.json"

# flock missing: answered like a missing tool, nothing started.
: > "$HOME/stub.log"; S=$(ROOTD_FLOCK_BIN="$T/bin/no-flock" "$SCRIPT" start "s:$IDE" 2>>"$T/stderr"); rc=$?
check "flock missing: error flock missing" "$S" '. == {"ok":false,"error":"flock missing"}'
[ $rc = 1 ] && started_is 0 && ok "flock missing: exit 1, no start" || bad "flock missing: exit 1, no start" "rc=$rc"
O=$(ROOTD_FLOCK_BIN="$T/bin/no-flock" "$SCRIPT" term "s:$ID1" 2>>"$T/stderr"); rc=$?
[ $rc = 1 ] && [[ $O == "rootd-claude: "*flock* ]] && ok "flock missing: term says so in one plain line" || bad "flock missing: term plain line" "rc=$rc $O"

S=$(run start "s:aaaaaaaa-0000-0000-0000-00000000dead"); rc=$?
check "unknown key: error" "$S" '. == {"ok":false,"error":"unknown"}'
[ $rc != 0 ] && ok "unknown key: non-zero exit" || bad "unknown key: non-zero exit"
S=$(run start "s:-n"); check "id with leading -: error unknown" "$S" '. == {"ok":false,"error":"unknown"}'
S=$(run start "p:"); check "empty folder key: error dir" "$S" '. == {"ok":false,"error":"dir"}'

# --- term ---
: > "$HOME/stub.log"; O=$(run term "s:$ID3")
yes_ "term on background session attaches" grep -qx "attach 00000003" "$HOME/stub.log"
touch -d @1700000000 "$(lockfile "$ID1")"   # its start above is over 30 s ago
: > "$HOME/stub.log"; O=$(run term "s:$ID1")
yes_ "term on saved session resumes" grep -qx -- "--resume $ID1" "$HOME/stub.log"
S=$(run start "s:$ID1"); check "start right after term (not listed yet): starting, no second process" "$S" '. == {"ok":true,"state":"starting"}'
# Interactive, open in another Termux terminal: the precise refusal stays (`running`); with a fresh list RootD never
# asks (app 0.6.0 brings Termux forward; 0.7.0 never calls `term`), so the line only tells a stale caller where the
# session is.
: > "$HOME/stub.log"; O=$("$SCRIPT" term "s:$IDB" 2>>"$T/stderr"); rc=$?
[ $rc = 1 ] && [ "$O" = "rootd-claude: this session is open in another termux terminal: swipe in from the left edge to switch" ] \
  && ok "term on an interactive session: one plain line, exit 1" || bad "term on an interactive session: plain line" "rc=$rc $O"
grep -q '^attach\|^--\|^started' "$HOME/stub.log" && bad "term on an interactive session: no attach, no claude" "$(cat "$HOME/stub.log")" \
  || ok "term on an interactive session: no attach, no claude"
# A background session waiting for the owner (blocked + waiting, e.g. a dialog) or idle: attached, as before.
for st in '"state":"blocked","status":"waiting","waitingFor":"dialog open"' '"state":"blocked","status":"idle"'; do
  jq --arg id "$ID3" --argjson e "{$st}" 'map(if type == "object" and .sessionId == $id then (del(.state, .status) + $e) else . end)' \
    "$T/agents.orig" > "$HOME/agents.json"
  : > "$HOME/stub.log"; O=$(run term "s:$ID3")
  yes_ "term on a background session ($st): attaches" grep -qx "attach 00000003" "$HOME/stub.log"
done
cp "$T/agents.orig" "$HOME/agents.json"
O=$("$SCRIPT" term "s:aaaaaaaa-0000-0000-0000-00000000dead" 2>>"$T/stderr"); rc=$?
[ $rc = 1 ] && [[ $O == "rootd-claude: "* ]] && [[ $O != *'{'* ]] && ok "term on an unknown key: plain line, no JSON" || bad "term unknown key: plain line" "rc=$rc $O"

# --- stop: exactly one background session, the one asked for; never several, never rm ---
stoplines() { grep -E '^(stop|rm) ' "$HOME/stub.log" 2>/dev/null; }
nostop() { if [ -z "$(stoplines)" ]; then ok "$1"; else bad "$1" "$(cat "$HOME/stub.log")"; fi; }
agents_with() { jq "$@" "$T/agents.orig" > "$HOME/agents.json"; }
: > "$HOME/stub.log"; S=$(run stop "s:$ID3"); rc=$?
check "stop a background session: stopped" "$S" '. == {"ok":true,"state":"stopped"}'
[ $rc = 0 ] && [ "$(stoplines)" = "stop 00000003" ] && ok "stop: exactly one claude stop, with its id from claude agents" \
  || bad "stop: exactly one claude stop with its id" "rc=$rc $(cat "$HOME/stub.log")"
grep -q '^fd9 open' "$HOME/stub.log" && bad "stop: claude runs without the lock's fd 9" || ok "stop: claude runs without the lock's fd 9"

: > "$HOME/stub.log"; S=$(run stop "s:$IDB"); rc=$?
check "stop an interactive session: refused" "$S" '. == {"ok":false,"error":"interactive"}'
[ $rc = 1 ] && ok "stop interactive: exit 1" || bad "stop interactive: exit 1" "rc=$rc"
nostop "stop interactive: no claude stop"

touch -d @1700000000 "$(lockfile "$ID1")"
: > "$HOME/stub.log"; S=$(run stop "s:$ID1")
check "stop a session that is not active: stopped (nothing to do)" "$S" '. == {"ok":true,"state":"stopped"}'
nostop "stop not active: no claude stop"
printf 'started\n' > "$(lockfile "$ID1")"
: > "$HOME/stub.log"; S=$(run stop "s:$ID1")
check "stop within 30 s of a start, not listed yet: starting" "$S" '. == {"ok":false,"error":"starting"}'
nostop "stop while starting: no claude stop"
: > "$(lockfile "$ID1")"

agents_with --arg d "$HOME/proj" '. + [{"sessionId":"eeeeeeee-0000-0000-0000-00000000000e","id":"eeeeeeee","cwd":$d,"kind":"background"},
  {"sessionId":"ffffffff-0000-0000-0000-00000000000f","id":"ffffffff","cwd":$d,"kind":"background"}]'
: > "$HOME/stub.log"; S=$(run stop "p:$HOME/proj")
check "stop a folder with two background sessions: several" "$S" '. == {"ok":false,"error":"several"}'
nostop "several: no claude stop"
agents_with --arg d "$HOME/proj" '. + [{"sessionId":"eeeeeeee-0000-0000-0000-00000000000e","id":"eeeeeeee","cwd":$d,"kind":"background"}]'
: > "$HOME/stub.log"; S=$(run stop "p:$HOME/proj")
check "stop a folder with one background session (and an interactive one): stopped" "$S" '. == {"ok":true,"state":"stopped"}'
[ "$(stoplines)" = "stop eeeeeeee" ] && ok "folder: exactly the background one stopped" || bad "folder: exactly the background one stopped" "$(cat "$HOME/stub.log")"
cp "$T/agents.orig" "$HOME/agents.json"
: > "$HOME/stub.log"; S=$(run stop "p:$HOME/proj")
check "stop a folder with only an interactive session: interactive" "$S" '. == {"ok":false,"error":"interactive"}'
nostop "folder, interactive only: no claude stop"
: > "$HOME/stub.log"; S=$(run stop "p:$HOME/empty")
check "stop a folder with nothing active: stopped" "$S" '. == {"ok":true,"state":"stopped"}'
nostop "folder, nothing active: no claude stop"

agents_with --arg id "$ID3" '. + [{"sessionId":$id,"id":"0000000d","kind":"background"}]'
: > "$HOME/stub.log"; S=$(run stop "s:$ID3")
check "stop a session id listed twice: several" "$S" '. == {"ok":false,"error":"several"}'
nostop "id listed twice: no claude stop"
agents_with --arg id "$ID1" '. + [{"sessionId":$id,"kind":"background"}]'
: > "$HOME/stub.log"; S=$(run stop "s:$ID1")
check "background entry without a stop id: stop" "$S" '. == {"ok":false,"error":"stop"}'
nostop "no stop id: no claude stop"
agents_with --arg id "$ID1" '. + [{"sessionId":$id,"id":"-rf","kind":"background"}]'
: > "$HOME/stub.log"; S=$(run stop "s:$ID1")
check "background entry with a bad stop id: stop" "$S" '. == {"ok":false,"error":"stop"}'
nostop "bad stop id: no claude stop"
cp "$T/agents.orig" "$HOME/agents.json"

LOCK3=$(lockfile "$ID3"); mkfifo "$HOME/hold"
flock "$LOCK3" bash -c 'read -r _ < "$1"' _ "$HOME/hold" & PH=$!
until_ bash -c '! flock -n "$1" true' _ "$LOCK3" || bad "test holds the lock"
: > "$HOME/stub.log"; S=$(run stop "s:$ID3")
check "stop while the session lock is held: starting" "$S" '. == {"ok":false,"error":"starting"}'
nostop "lock busy: no claude stop"
printf 'go\n' 1<>"$HOME/hold"; wait $PH; rm -f "$HOME/hold"

touch "$HOME/stop-fail"; : > "$HOME/stub.log"; S=$(run stop "s:$ID3"); rc=$?; rm "$HOME/stop-fail"
check "claude stop failing: error stop" "$S" '. == {"ok":false,"error":"stop"}'
[ $rc = 1 ] && [ "$(stoplines)" = "stop 00000003" ] && ok "claude stop failing: one call, exit 1" || bad "claude stop failing: one call, exit 1" "rc=$rc $(cat "$HOME/stub.log")"
touch "$HOME/agents-fail"; : > "$HOME/stub.log"; S=$(run stop "s:$ID3"); rm "$HOME/agents-fail"
check "agents failing: error agents" "$S" '. == {"ok":false,"error":"agents"}'
nostop "agents failing: no claude stop"

printf 'started\n' > "$LOCK3"
S=$(run stop "s:$ID3"); check "stop of a listed session within 30 s of its start: stopped" "$S" '.state == "stopped"'
[ -s "$LOCK3" ] && bad "stop clears the start stamp" || ok "stop clears the start stamp"

: > "$HOME/stub.log"
S=$(run stop 's:$(touch pwned)'); check "hostile session key: unknown" "$S" '. == {"ok":false,"error":"unknown"}'
S=$(run stop "s:-n"); check "stop id with leading -: unknown" "$S" '. == {"ok":false,"error":"unknown"}'
S=$(run stop "p:$HOSTILE"); check "hostile folder key: dir" "$S" '. == {"ok":false,"error":"dir"}'
S=$(run stop "x:1"); check "stop bad key: usage" "$S" '. == {"ok":false,"error":"usage"}'
S=$(run stop); check "stop without key: usage" "$S" '. == {"ok":false,"error":"usage"}'
S=$(run stop "s:$ID3" extra); check "stop with two arguments: usage" "$S" '. == {"ok":false,"error":"usage"}'
nostop "hostile and bad keys: no claude stop"
if [ -e "$HOME/pwned" ] || [ -e pwned ]; then bad "stop: no command substitution"; else ok "stop: no command substitution"; fi

# --- slug as claude makes it: every character but A-Z a-z 0-9 becomes '-' ---
mkdir -p "$HOME/my_proj x"; P_ODD="$HOME/.claude/projects/$(slug "$HOME/my_proj x")"; mkdir -p "$P_ODD"
IDF=$(id f); echo '{}' > "$P_ODD/$IDF.jsonl"; touch -d @1700000400 "$P_ODD/$IDF.jsonl"
L=$(run list "$HOME/my_proj x")
check "folder with _ and space: its newest session found" "$L" --arg d "$HOME/my_proj x" --arg id "$IDF" '.items[] | select(.key == "p:"+$d) | .id == $id and .last == 1700000400'

# --- map names with whitespace at the ends: trimmed for the title and for --remote-control ---
cp "$HOME/.claude-sessions" "$T/map.trim"
IDP=2000000a-cccc-0000-0000-00000000002a   # "  Padded Name \t", saved
IDW=2000000b-cccc-0000-0000-00000000002b   # whitespace-only name, saved, no title of its own
IDX=2000000c-cccc-0000-0000-00000000002c   # whitespace-only name, never saved
for i in "$IDP" "$IDW"; do echo '{}' > "$P_ALPHA/$i.jsonl"; touch -d @1700000700 "$P_ALPHA/$i.jsonl"; done
printf '  Padded Name \t|%s|%s\n \t |%s|%s\n  |%s|%s\n' "$IDP" "$HOME/alpha" "$IDW" "$HOME/alpha" "$IDX" "$HOME/alpha" > "$HOME/.claude-sessions"
L=$(run list)
check "padded map name: title trimmed" "$L" --arg id "$IDP" '.items[] | select(.id == $id) | .title == "Padded Name" and (has("alias") | not)'
check "whitespace-only map name counts as blank" "$L" --arg id "$IDW" '.items[] | select(.id == $id) | .title == " \t " and (has("alias") | not)'
: > "$HOME/stub.log"; S=$(run start "s:$IDP")
check "padded map name: started" "$S" '. == {"ok":true,"state":"started"}'
yes_ "padded map name: --remote-control with the trimmed name" grep -qxF -- "--bg --remote-control=Padded Name --resume $IDP" "$HOME/stub.log"
: > "$HOME/stub.log"; S=$(run start "s:$IDW")
check "whitespace-only map name: started" "$S" '. == {"ok":true,"state":"started"}'
yes_ "whitespace-only map name: --remote-control=claude, never blank" grep -qxF -- "--bg --remote-control=claude --resume $IDW" "$HOME/stub.log"
grep -q -- '--remote-control=[[:space:]]' "$HOME/stub.log" && bad "no --remote-control= with blanks" "$(cat "$HOME/stub.log")" || ok "no --remote-control= with blanks"
: > "$HOME/stub.log"; O=$(run term "s:$IDX"); rc=$?
grep -q -- '--remote-control' "$HOME/stub.log" && bad "term never passes --remote-control" || ok "term never passes --remote-control"
mv "$T/map.trim" "$HOME/.claude-sessions"; rm -f "$P_ALPHA/$IDP.jsonl" "$P_ALPHA/$IDW.jsonl"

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
if [ -e "$HOME/pwned" ] || [ -e "$HOME/touch-pwned/pwned" ]; then bad "new: no command substitution"; else ok "new: no command substitution"; fi

: > "$HOME/stub.log"; N=$(run new "  Spaced Out "$'\t' ""); D="$HOME/spaced-out"
check "new with blanks at the ends: ok" "$N" --arg d "$D" '.ok == true and .dir == $d'
yes_ "new with blanks at the ends: trimmed in the line" grep -qxF "Spaced Out|$NEWID|$D" "$HOME/.claude-sessions"
yes_ "new with blanks at the ends: trimmed for --remote-control" grep -qF -- "--bg --remote-control=Spaced Out Neue" "$HOME/stub.log"

# --- folders: the directories directly in HOME that [+ folder] may offer; reads only ---
FH="$T/fhome"; mkdir -p "$FH"
O=$(HOME="$FH" "$SCRIPT" folders 2>>"$T/stderr"); rc=$?
check "folders: empty home gives an empty list" "$O" '. == {"ok":true,"folders":[]}'
[ $rc = 0 ] && ok "folders: exit 0" || bad "folders: exit 0" "rc=$rc"
mkdir -p "$FH"/{alpha,Beta,.hidden,storage,claude-aufraeum-sicherung-2026-12-01,'with space','a"quote',"$(printf 'nl\nname')",'pipe|name','-dash'}
mkdir -p "$FH/$(printf 'x%.0s' $(seq 201))" "$FH/$(printf 'y%.0s' $(seq 200))" "$T/target"
touch "$FH/file.txt" "$FH/plainfile"; ln -s "$T/target" "$FH/linkdir"; ln -s "$FH/file.txt" "$FH/linkfile"; ln -s "$T/nowhere" "$FH/dangling"
before=$(cd "$FH" && find . -printf '%p %y %s %T@\n' | sort | md5sum)
O=$(HOME="$FH" ROOTD_CLAUDE_BIN="$T/bin/no-claude" "$SCRIPT" folders 2>>"$T/stderr"); rc=$?
check "folders: real directories and links to directories, sorted any way" "$O" --arg y "$(printf 'y%.0s' $(seq 200))" \
  '.ok == true and (.folders | sort) == (["-dash","Beta","a\"quote","alpha","linkdir","with space",$y] | sort)'
check "folders: no hidden, storage, backups, files, dangling links" "$O" \
  '[.folders[] | select(startswith(".") or . == "storage" or startswith("claude-aufraeum-sicherung-") or . == "file.txt" or . == "plainfile" or . == "linkfile" or . == "dangling")] | length == 0'
check "folders: no newline, |, or over 200 characters" "$O" '[.folders[] | select(test("\n") or test("[|]") or length > 200)] | length == 0'
[ $rc = 0 ] && ok "folders: runs without claude" || bad "folders: runs without claude" "rc=$rc $O"
[ "$(cd "$FH" && find . -printf '%p %y %s %T@\n' | sort | md5sum)" = "$before" ] && [ ! -e "$FH/.cache" ] && [ ! -e "$FH/.claude-sessions" ] \
  && ok "folders: writes nothing" || bad "folders: writes nothing"
for i in $(seq 1 520); do mkdir "$FH/many$i"; done
O=$(HOME="$FH" "$SCRIPT" folders 2>>"$T/stderr"); check "folders: at most 500" "$O" '.folders | length == 500'
O=$(HOME="$FH" "$SCRIPT" folders extra 2>>"$T/stderr"); check "folders with an argument: usage" "$O" '. == {"ok":false,"error":"usage"}'
O=$("$SCRIPT" nosuchcommand 2>>"$T/stderr"); check "unknown command (an app newer than the script): usage" "$O" '. == {"ok":false,"error":"usage"}'

# --- missing tools: the script says so itself (never a bare exit 127) ---
before=$(md5sum < "$HOME/.claude-sessions")
for c in "list" "start s:$ID1" "new Gone x" "stop s:$ID3"; do
  O=$(ROOTD_CLAUDE_BIN="$T/bin/no-claude" "$SCRIPT" $c 2>>"$T/stderr"); rc=$?
  check "claude missing: $c answers claude missing" "$O" '. == {"ok":false,"error":"claude missing"}'
  [ $rc = 1 ] && ok "claude missing: $c exits 1" || bad "claude missing: $c exits 1" "rc=$rc"
done
[ ! -e "$HOME/gone" ] && [ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "claude missing: nothing created" || bad "claude missing: nothing created"
sed 's#^PATH=.*#PATH=/nonexistent#' "$SCRIPT" > "$T/nojq"
O=$(PATH=/nonexistent /data/data/com.termux/files/usr/bin/bash "$T/nojq" list 2>/dev/null); rc=$?
check "jq missing: answers jq missing" "$O" '. == {"ok":false,"error":"jq missing"}'
[ $rc = 1 ] && ok "jq missing: exits 1" || bad "jq missing: exits 1" "rc=$rc"

# --- rootd-sys: device chores. Only fake binaries, never the real termux-wifi-enable: the script puts Termux's
# bin first in PATH, so the fake is named through ROOTD_WIFI_BIN (an absolute path) in every single call. ---
SYS="$PWD/rootd-sys"
WLOG="$T/wifi.log"
mkdir -p "$T/sysbin"
# fake <name> <body>: a termux-wifi-enable stand-in that logs its argument first, then runs <body>.
fake() { printf '#!/data/data/com.termux/files/usr/bin/bash\nprintf "%%s\\n" "$1" >> "%s"\necho "noise on stdout"\n%s\n' "$WLOG" "$2" > "$T/sysbin/$1"
  chmod +x "$T/sysbin/$1"; }
fake wifi-ok 'exit 0'
fake wifi-offfail '[ "$1" = false ] && exit 1; exit 0'
fake wifi-onfail '[ "$1" = true ] && exit 1; exit 0'
fake wifi-hang '[ "$1" = false ] && exec sleep 30; exit 0'
# sys <fake> [env...] -- <args>: one run with that fake and no wait between off and on
sys() { local b=$1; shift; : > "$WLOG"; ROOTD_WIFI_BIN="$T/sysbin/$b" ROOTD_WIFI_WAIT=${WAIT_:-0} "$SYS" "$@" 2>>"$T/stderr"; }
calls() { tr '\n' ' ' < "$WLOG" 2>/dev/null; }

O=$(sys wifi-ok wifi-restart); rc=$?
check "sys wifi-restart: ok" "$O" '. == {"ok":true}'
[ $rc = 0 ] && ok "sys wifi-restart: exit 0" || bad "sys wifi-restart: exit 0" "rc=$rc"
[ "$(calls)" = "false true " ] && ok "sys wifi-restart: exactly false then true" || bad "sys wifi-restart: exactly false then true" "$(calls)"
[ "$(printf '%s' "$O" | jq -s length 2>/dev/null)" = 1 ] && ok "sys wifi-restart: stdout is one JSON document (tool noise kept off it)" \
  || bad "sys wifi-restart: stdout is one JSON document" "$O"
s=$(date +%s%N); O=$(WAIT_=1 sys wifi-ok wifi-restart); e=$(( ($(date +%s%N) - s) / 1000000 ))
[ "$e" -ge 1000 ] && ok "sys wifi-restart: waits ROOTD_WIFI_WAIT between off and on" || bad "sys wifi-restart: waits ROOTD_WIFI_WAIT" "${e} ms"

O=$(sys wifi-offfail wifi-restart); rc=$?
check "sys failing off: off failed" "$O" '. == {"ok":false,"error":"off failed"}'
[ $rc = 1 ] && ok "sys failing off: exit 1" || bad "sys failing off: exit 1" "rc=$rc"
[ "$(calls)" = "false true " ] && ok "sys failing off: true is still sent" || bad "sys failing off: true is still sent" "$(calls)"
O=$(sys wifi-onfail wifi-restart)
check "sys failing on: on failed" "$O" '. == {"ok":false,"error":"on failed"}'

s=$(date +%s); O=$(sys wifi-hang wifi-restart); e=$(( $(date +%s) - s ))
check "sys hanging off: off failed" "$O" '. == {"ok":false,"error":"off failed"}'
[ "$(calls)" = "false true " ] && ok "sys hanging off: true is still sent" || bad "sys hanging off: true is still sent" "$(calls)"
[ "$e" -ge 5 ] && [ "$e" -le 10 ] && ok "sys hanging off: cut by timeout 6" || bad "sys hanging off: cut by timeout 6" "${e} s"

O=$(sys no-such-tool wifi-restart); rc=$?
check "sys termux-api missing: api missing" "$O" '. == {"ok":false,"error":"api missing"}'
[ $rc = 1 ] && ok "sys termux-api missing: exit 1" || bad "sys termux-api missing: exit 1" "rc=$rc"
[ ! -s "$WLOG" ] && ok "sys termux-api missing: nothing switched" || bad "sys termux-api missing: nothing switched" "$(calls)"

for a in "" "nosuch" "wifi-restart extra"; do
  O=$(sys wifi-ok $a); rc=$?
  check "sys '$a': usage" "$O" '. == {"ok":false,"error":"usage"}'
  [ $rc = 1 ] && ok "sys '$a': exit 1" || bad "sys '$a': exit 1" "rc=$rc"
  [ ! -s "$WLOG" ] && ok "sys '$a': nothing switched" || bad "sys '$a': nothing switched" "$(calls)"
done

sed 's#^PATH=.*#PATH=/nonexistent#' "$SYS" > "$T/sysnojq"
: > "$WLOG"; O=$(PATH=/nonexistent ROOTD_WIFI_BIN="$T/sysbin/wifi-ok" ROOTD_WIFI_WAIT=0 /data/data/com.termux/files/usr/bin/bash "$T/sysnojq" wifi-restart 2>/dev/null); rc=$?
[ "$O" = '{"ok":false,"error":"jq missing"}' ] && ok "sys jq missing: the plain line" || bad "sys jq missing: the plain line" "$O"
[ $rc = 1 ] && ok "sys jq missing: exit 1" || bad "sys jq missing: exit 1" "rc=$rc"
[ ! -s "$WLOG" ] && ok "sys jq missing: nothing switched" || bad "sys jq missing: nothing switched" "$(calls)"

# TERM while waiting between off and on (and while the off call hangs): the on is still sent, at once.
for b in wifi-ok wifi-hang; do
  : > "$WLOG"
  ROOTD_WIFI_BIN="$T/sysbin/$b" ROOTD_WIFI_WAIT=20 "$SYS" wifi-restart > "$T/sys.out" 2>>"$T/stderr" & pid=$!
  for i in $(seq 100); do grep -qx false "$WLOG" 2>/dev/null && break; sleep 0.05; done
  sleep 0.2; s=$(date +%s); kill -TERM $pid; wait $pid; rc=$?; e=$(( $(date +%s) - s ))
  [ "$(calls)" = "false true " ] && ok "sys TERM ($b): true is still sent" || bad "sys TERM ($b): true is still sent" "$(calls)"
  [ "$e" -le 3 ] && ok "sys TERM ($b): handled at once" || bad "sys TERM ($b): handled at once" "${e} s"
  check "sys TERM ($b): one JSON document, interrupted" "$(cat "$T/sys.out")" '. == {"ok":false,"error":"interrupted"}'
  [ $rc = 143 ] && ok "sys TERM ($b): exit 143" || bad "sys TERM ($b): exit 143" "rc=$rc"
done

echo "--- $PASS passed, $FAIL failed"
[ "$FAIL" = 0 ]
