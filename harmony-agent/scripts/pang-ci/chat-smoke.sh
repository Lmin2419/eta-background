# Sourced only by emulator-smoke.sh after a normal installation on its
# isolated disposable guest. Three fixed messages, no arbitrary action list,
# target address, bundle, input, model, or external service.
declare -F run_local >/dev/null
[[ "${GITHUB_ACTIONS:-}" == true ]]
bundle=com.example.harmonyagent
device=127.0.0.1:55555
receipt="$ROOT/report/chat-rounds.txt"
verifier="$(dirname "$0")/verify-own-smoke.py"
printf 'installations=1\ncompleted_chat_restart_rounds=0\n' > "$receipt"

# Official CLI selector JSON is scoped to the one app. Reject ambiguous,
# off-screen, disabled or covered targets. Never fall back to coordinates.
own_selector() {
  local selector="$1" action="$2"
  case "$selector" in
    id=eta-composer|id=eta-send|id=eta-current-model-pang-synthetic-only|'text=PANG SYNTHETIC FIXTURE'|'text*=PANG SYNTHETIC FIXTURE'|'desc*=PANG SYNTHETIC FIXTURE'|'text*=pang-synthetic-only'|'desc*=pang-synthetic-only'|text=PANG-Q1|text=PANG-Q2|text=PANG-Q3|text=PANG-SYNTHETIC-A1|text=PANG-SYNTHETIC-A2|text=PANG-SYNTHETIC-A3) ;;
    *) return 2 ;;
  esac
  if ! run_local timeout 20 "$cli" dump layout --bundle "$bundle" --device "$device" \
    --selector "$selector" > "$ROOT/own-match.json" 2> "$ROOT/own-match.log"; then
    case "$selector" in
      *'PANG SYNTHETIC FIXTURE'|*'pang-synthetic-only')
        printf 'fixture_selector=%s cli_status=failed\n' "$selector" >> "$ROOT/report/fixture-selector-status.txt" ;;
    esac
    return 1
  fi
  case "$selector" in
    *'PANG SYNTHETIC FIXTURE'|*'pang-synthetic-only')
      printf 'fixture_selector=%s cli_status=ok ' "$selector" >> "$ROOT/report/fixture-selector-status.txt"
      python3 "$verifier" fixture-diagnostic "$ROOT/own-match.json" >> "$ROOT/report/fixture-selector-status.txt" 2>/dev/null ||
        printf 'malformed_report=true\n' >> "$ROOT/report/fixture-selector-status.txt" ;;
  esac
  python3 "$verifier" "window-$action" "$ROOT/own-match.json"
}
await_own() {
  local deadline=$((SECONDS + 60)) value
  while (( SECONDS < deadline )); do
    if value="$(own_selector "$1" "$2" 2>/dev/null)"; then printf '%s\n' "$value"; return 0; fi
    sleep 2
  done
  printf 'fixed_selector_unavailable=%s\n' "$1" >> "$receipt"
  return 1
}
fixture_model_visible() {
  local deadline=$((SECONDS + 60)) model_window marker_window
  while (( SECONDS < deadline )); do
    if model_window="$(own_selector id=eta-current-model-pang-synthetic-only action 2>/dev/null)" &&
       marker_window="$(own_selector 'text=PANG SYNTHETIC FIXTURE' read 2>/dev/null)" &&
       [[ -n "$model_window" && "$model_window" == "$marker_window" ]]; then
      printf 'fixture_exact_model_and_badge_same_window=true\n' >> "$receipt"
      return 0
    fi
    sleep 2
  done
  # Keep the original literal/description probes only as diagnostics. Their
  # result cannot pass this gate or authorize a send.
  for probe in 'text*=PANG SYNTHETIC FIXTURE' 'desc*=PANG SYNTHETIC FIXTURE' 'text*=pang-synthetic-only' 'desc*=pang-synthetic-only'; do
    own_selector "$probe" read >/dev/null 2>&1 || true
  done
  printf 'fixture_model_not_visible\n' >> "$receipt"
  return 1
}
launch_pid() {
  local stage="$1"
  # --smoke is the official CLI's noncredential emulator wake/launch test.
  # Its JSON has the process PID and real nonblank check; retain only the
  # screenshot and fixed booleans/PID, not raw fault data.
  local rc=0
  run_local timeout 120 "$cli" app launch --bundle "$bundle" --ability EntryAbility \
    --device "$device" --smoke --smoke-delay 5000 \
    --smoke-screenshot "$ROOT/report/$stage.jpeg" --json \
    > "$ROOT/own-launch.json" 2> "$ROOT/own-launch.log" || rc=$?
  printf 'launch_stage=%s cli_rc=%s ' "$stage" "$rc" >> "$receipt"
  python3 "$verifier" launch-diagnostic "$ROOT/own-launch.json" >> "$receipt" 2>/dev/null ||
    printf 'malformed_launch_report=true\n' >> "$receipt"
  if [[ "$rc" != 0 ]]; then
    printf 'launch_failed=%s\n' "$stage" >> "$receipt"; return 1
  fi
  test -s "$ROOT/report/$stage.jpeg" || return 1
  python3 "$verifier" launch "$ROOT/own-launch.json"
}

pid="$(launch_pid chat-initial)"
printf 'initial_verified_pid=%s\n' "$pid" >> "$receipt"
fixture_model_visible
await_own id=eta-composer action >/dev/null
for round in 1 2 3; do
  question="PANG-Q$round"
  answer="PANG-SYNTHETIC-A$round"
  window="$(await_own id=eta-composer action)"
  run_local timeout 40 "$cli" input --device "$device" --type inputText \
    --window "$window" --target-id eta-composer --text "$question" --clear --hide-keyboard \
    > "$ROOT/own-input.log" 2>&1
  window="$(await_own id=eta-send action)"
  run_local timeout 40 "$cli" input --device "$device" --type click \
    --window "$window" --target-id eta-send > "$ROOT/own-input.log" 2>&1
  await_own "text=$question" read >/dev/null
  window="$(await_own "text=$answer" read)"
  run_local timeout 30 "$cli" screenshot --device "$device" --window "$window" \
    --output "$ROOT/report/chat-$round-before-restart.jpeg" > "$ROOT/own-screen.log" 2>&1
  test -s "$ROOT/report/chat-$round-before-restart.jpeg"
  printf 'round=%s reply_visible=true pid_before=%s\n' "$round" "$pid" >> "$receipt"
  # A standard force-stop of the fixed tested package; no data clear/uninstall.
  run_local timeout 30 "$cli" app stop "$bundle" --device "$device" > "$ROOT/own-stop.log" 2>&1
  after="$(launch_pid "chat-$round-relaunch")"
  [[ "$after" != "$pid" ]] || { printf 'round=%s process_not_replaced\n' "$round" >> "$receipt"; exit 1; }
  fixture_model_visible
  await_own "text=$question" read >/dev/null
  window="$(await_own "text=$answer" read)"
  run_local timeout 30 "$cli" screenshot --device "$device" --window "$window" \
    --output "$ROOT/report/chat-$round-after-restart.jpeg" > "$ROOT/own-screen.log" 2>&1
  test -s "$ROOT/report/chat-$round-after-restart.jpeg"
  printf 'round=%s persisted_question_reply_visible=true pid_after=%s\ncompleted_chat_restart_rounds=%s\n' "$round" "$after" "$round" >> "$receipt"
  pid="$after"
done
echo "CHAT_RESTART_SMOKE_OK installs=1 completed_rounds=3 (not three installations)"
