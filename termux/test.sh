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
run() { "$SCRIPT" "$@" 2>>"$T/stderr"; }

# --- stubs ---
# Stub claude: logs its argv; `agents` prints the fixture file (fails with the flag file). Anything else it is
# asked does nothing: list asks only `agents --json`.
cat > "$T/bin/claude" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
printf '%s\n' "$*" >> "$HOME/stub.log"
case $1 in
  agents) [ -e "$HOME/agents-fail" ] && exit 1; cat "$HOME/agents.json"; exit 0 ;;
esac
exit 0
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

# --- fixtures ---
id() { printf '0000000%s-aaaa-0000-0000-00000000000%s' "$1" "$1"; }
ID1=$(id 1)    # saved transcript, title from app
ID2=$(id 2)    # hostile name, never saved
ID3=$(id 3)    # name with a comma, active in the background
ID4=$(id 4)    # newest session of the pinned project
ID5=$(id 5)    # older session of the pinned project
ID8=$(id 8)    # saved, the only session in folder beta
IDB=$(id b)    # name containing '|'
IDN=1000000c-bbbb-0000-0000-00000000001c   # blank name in the map, saved with its own title
IDR=1000000d-bbbb-0000-0000-00000000001d   # blank name in the map, saved with its own title, running with a live name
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
for i in "$IDB" "$IDN" "$IDR"; do echo '{}' > "$P_ALPHA/$i.jsonl"; touch -d @1700000600 "$P_ALPHA/$i.jsonl"; done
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

# --- slug as claude makes it: every character but A-Z a-z 0-9 becomes '-' ---
mkdir -p "$HOME/my_proj x"; P_ODD="$HOME/.claude/projects/$(slug "$HOME/my_proj x")"; mkdir -p "$P_ODD"
IDF=$(id f); echo '{}' > "$P_ODD/$IDF.jsonl"; touch -d @1700000400 "$P_ODD/$IDF.jsonl"
L=$(run list "$HOME/my_proj x")
check "folder with _ and space: its newest session found" "$L" --arg d "$HOME/my_proj x" --arg id "$IDF" '.items[] | select(.key == "p:"+$d) | .id == $id and .last == 1700000400'

# --- map names with whitespace at the ends: trimmed for the title ---
cp "$HOME/.claude-sessions" "$T/map.trim"
IDP=2000000a-cccc-0000-0000-00000000002a   # "  Padded Name \t", saved
IDW=2000000b-cccc-0000-0000-00000000002b   # whitespace-only name, saved, no title of its own
IDX=2000000c-cccc-0000-0000-00000000002c   # whitespace-only name, never saved (a row without a transcript)
for i in "$IDP" "$IDW"; do echo '{}' > "$P_ALPHA/$i.jsonl"; touch -d @1700000700 "$P_ALPHA/$i.jsonl"; done
printf '  Padded Name \t|%s|%s\n \t |%s|%s\n  |%s|%s\n' "$IDP" "$HOME/alpha" "$IDW" "$HOME/alpha" "$IDX" "$HOME/alpha" > "$HOME/.claude-sessions"
L=$(run list)
check "padded map name: title trimmed" "$L" --arg id "$IDP" '.items[] | select(.id == $id) | .title == "Padded Name" and (has("alias") | not)'
check "whitespace-only map name counts as blank" "$L" --arg id "$IDW" '.items[] | select(.id == $id) | .title == " \t " and (has("alias") | not)'
mv "$T/map.trim" "$HOME/.claude-sessions"; rm -f "$P_ALPHA/$IDP.jsonl" "$P_ALPHA/$IDW.jsonl"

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
O=$(ROOTD_CLAUDE_BIN="$T/bin/no-claude" "$SCRIPT" list 2>>"$T/stderr"); rc=$?
check "claude missing: list answers claude missing" "$O" '. == {"ok":false,"error":"claude missing"}'
[ $rc = 1 ] && ok "claude missing: list exits 1" || bad "claude missing: list exits 1" "rc=$rc"
[ "$(md5sum < "$HOME/.claude-sessions")" = "$before" ] && ok "claude missing: nothing created" || bad "claude missing: nothing created"
sed 's#^PATH=.*#PATH=/nonexistent#' "$SCRIPT" > "$T/nojq"
O=$(PATH=/nonexistent /data/data/com.termux/files/usr/bin/bash "$T/nojq" list 2>/dev/null); rc=$?
check "jq missing: answers jq missing" "$O" '. == {"ok":false,"error":"jq missing"}'
[ $rc = 1 ] && ok "jq missing: exits 1" || bad "jq missing: exits 1" "rc=$rc"

# --- removed in 0.8.0: start, term, new and stop answer `gone` and do nothing else (no claude call, nothing
# written, nothing on stderr), whatever their arguments, even without claude or jq ---
GONE='{"ok":false,"error":"gone","hint":"removed in 0.8.0 — sessions are started and stopped in Glenn Code"}'
GONE_LINE='rootd-claude: gone: removed in 0.8.0 — sessions are started and stopped in Glenn Code'
snap() { (cd "$T" && find home tmp -printf '%p %y %s %T@\n' | sort | md5sum); }
for c in "start s:$ID1" "start p:$HOME/proj" "start" "new Gone x" "new" "stop s:$ID3" "stop p:$HOME/proj extra"; do
  : > "$HOME/stub.log"; before=$(snap)
  O=$("$SCRIPT" $c 2>"$T/gone.err"); rc=$?
  [ "$O" = "$GONE" ] && ok "gone: $c answers gone, byte for byte" || bad "gone: $c answers gone" "$O"
  check "gone: $c is one JSON object with the hint" "$O" '.ok == false and .error == "gone" and (.hint | startswith("removed in 0.8.0"))'
  [ $rc = 1 ] && ok "gone: $c exits 1" || bad "gone: $c exits 1" "rc=$rc"
  [ ! -s "$HOME/stub.log" ] && ok "gone: $c calls no claude" || bad "gone: $c calls no claude" "$(cat "$HOME/stub.log")"
  [ ! -s "$T/gone.err" ] && [ "$(snap)" = "$before" ] && ok "gone: $c writes nothing" || bad "gone: $c writes nothing" "$(cat "$T/gone.err")"
done
[ ! -e "$HOME/gone" ] && ok "gone: new made no folder" || bad "gone: new made no folder"
for c in "term s:$ID1" "term p:$HOME/proj" "term"; do
  : > "$HOME/stub.log"; before=$(snap)
  O=$("$SCRIPT" $c 2>"$T/gone.err"); rc=$?
  [ "$O" = "$GONE_LINE" ] && ok "gone: $c answers in one plain line" || bad "gone: $c plain line" "$O"
  [ $rc = 1 ] && ok "gone: $c exits 1" || bad "gone: $c exits 1" "rc=$rc"
  [ ! -s "$HOME/stub.log" ] && ok "gone: $c calls no claude" || bad "gone: $c calls no claude" "$(cat "$HOME/stub.log")"
  [ ! -s "$T/gone.err" ] && [ "$(snap)" = "$before" ] && ok "gone: $c writes nothing" || bad "gone: $c writes nothing" "$(cat "$T/gone.err")"
done
O=$(ROOTD_CLAUDE_BIN="$T/bin/no-claude" "$SCRIPT" stop "s:$ID3" 2>>"$T/stderr"); rc=$?
[ "$O" = "$GONE" ] && [ $rc = 1 ] && ok "gone: without claude still gone" || bad "gone: without claude" "rc=$rc $O"
O=$(PATH=/nonexistent /data/data/com.termux/files/usr/bin/bash "$T/nojq" start "s:$ID1" 2>/dev/null); rc=$?
[ "$O" = "$GONE" ] && [ $rc = 1 ] && ok "gone: without jq still gone" || bad "gone: without jq" "rc=$rc $O"
O=$("$SCRIPT" Start 2>>"$T/stderr"); check "gone: only the exact names (Start is an unknown command: usage)" "$O" '. == {"ok":false,"error":"usage"}'

# --- leftovers: nothing of the removed commands is left in the script ---
LEFT=$(grep -nE -- '--bg|--resume|--continue|--session-id|--remote-control|attach|flock|FLOCK|9>|(claude|CLAUDE"?)[[:space:]]+(stop|rm)([[:space:]]|$)|>>[[:space:]]*"\$MAP"|am start|termux-open|exec[[:space:]]|cmd_(start|term|new|stop)|resolve|active_entry|copy_short|bg_short|stamp' "$SCRIPT")
[ -z "$LEFT" ] && ok "leftovers: no claude --bg/--resume/stop/attach, no lock, no map writer in the script" || bad "leftovers in the script" "$LEFT"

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
