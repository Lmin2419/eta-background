#!/usr/bin/env bash
# Execute the complete plan against one read-only preview build. Every Previewer
# uses PID-scoped command sockets, its own leased image port and a unique report.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$1"; REPORT="$2"; shift 2
(( $# > 0 )) || { echo 'Empty preview plan' >&2; exit 2; }
scenarios=("$@")
rows="$(mktemp -d)"
trap 'rm -r -- "$rows"' EXIT

# A native signal in the previewer with no JavaScript error message is a previewer fault, not an app error.
native_crash() {
  [ -f "$1" ] && grep -aq 'Error: signal :' "$1" && ! grep -aqE 'Error message:|FIX THIS APPLICATION ERROR|TypeError:|ReferenceError:' "$1"
}

run_scenario() {
  local scenario="$1" summary="$2" name retried why status=0
  # The report folder is named after the scenario's "name" field (uitest.py writes there).
  name="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["name"])' "$scenario" 2>/dev/null || basename "$scenario" .json)"
  echo "== $name"
  retried=""
  timeout 300 python3 "$HERE/uitest.py" "$OUT" "$scenario" "$REPORT" || status=$?
  if ((status != 0)) && native_crash "$REPORT/$name/previewer.log"; then
    # The previewer itself sometimes segfaults (for example in TextFieldPattern::GetInspectorId) with no
    # application error. Run such a scenario once more; a crash that repeats, or any JS error, still fails.
    echo "   previewer crashed natively without an application error; running $name once more"
    rm -rf "${REPORT:?}/$name-attempt1"; mv "$REPORT/$name" "$REPORT/$name-attempt1"; retried="（第一次预览器原生崩溃，已重跑；首轮日志在 $name-attempt1）"
    status=0
    timeout 300 python3 "$HERE/uitest.py" "$OUT" "$scenario" "$REPORT" || status=$?
  fi
  # Require both a successful process and a successful result, even on a retry.
  if ((status == 0)) && [ -f "$REPORT/$name/result.json" ] && python3 -c "import json,sys; sys.exit(0 if json.load(open(sys.argv[1]))['ok'] is True else 1)" "$REPORT/$name/result.json"; then
    echo "| $name | pass$retried |" > "$summary"
  else
    # Name the failing step and its error, so the summary alone tells what broke.
    why="$(python3 - "$REPORT/$name/result.json" <<'PY' 2>/dev/null || echo 'no result.json: the previewer did not start or the run timed out; see previewer.log'
import json, sys
r = json.load(open(sys.argv[1]))
bad = [s for s in r['steps'] if not s['ok']]
print(('step %02d %s: %s' % (bad[0]['step'], bad[0]['action'], bad[0]['error'])).replace('|', '/')[:300] if bad else 'failed before the first step')
PY
)"
    echo "| $name | **FAIL** $why |" > "$summary"; failed=1
  fi
}

# Only CI plans have already checked for duplicate scene names. Local ad-hoc
# commands retain their original ordering and a single display.
workers=1
if [[ -n ${UI_SHARD:-} && ${#scenarios[@]} -ge 2 ]]; then workers=2; fi
run_lane() {
  local index failed=0
  for ((index=$1; index<${#scenarios[@]}; index+=workers)); do
    run_scenario "${scenarios[index]}" "$rows/$index"
  done
  return "$failed"
}

failed=0
pids=()
for ((lane=0; lane<workers; lane++)); do
  run_lane "$lane" &
  pids+=("$!")
done
for pid in "${pids[@]}"; do
  wait "$pid" || failed=1
done

# Only the parent writes the summary. Missing worker output always fails.
{
  echo "# UI preview test report"; echo; echo "| Scenario | Result |"; echo "| --- | --- |"
  for index in "${!scenarios[@]}"; do
    if [[ -s "$rows/$index" ]]; then
      cat "$rows/$index"
    else
      echo "| ${scenarios[index]##*/} | **FAIL** worker stopped without a result |"
      failed=1
    fi
  done
} > "$REPORT/summary.md"
echo; cat "$REPORT/summary.md"
echo "Screenshots and logs: $REPORT"
exit $failed
