# Separate own-app I2 acceptance: exact branch, fresh guest, after original three rounds.
# Fixed action sequence; no system settings, arbitrary targets, coordinates, or live accounts.
(
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true &&
   "${GITHUB_REF:-}" == refs/heads/harmony/pang-native-appearance-acceptance &&
   "${bundle:-}" == com.example.harmonyagent && "${device:-}" == 127.0.0.1:55555 ]] || exit 1
declare -F run_local >/dev/null || exit 1
[[ "${pid:-}" =~ ^[1-9][0-9]*$ && -x "$cli" ]] || exit 1
final_pid="$pid"
out="$ROOT/report/appearance-ui"
mkdir -p "$out"
receipt="$out/status.txt"
printf 'completed_appearance_frames=0\n' > "$receipt"
step=original_receipt
tmp="$(mktemp -d "$ROOT/appearance-ui.XXXXXX")"
trap 'rc=$?; if (( rc != 0 )); then printf "APPEARANCE_UI_SMOKE_FAILED exit_code=%s failed_step=%s restoration_unverified=true\n" "$rc" "$step" >> "$receipt"; fi; rm -rf "$tmp" || true; exit "$rc"' EXIT
check="$(dirname "${BASH_SOURCE[0]}")/verify-appearance-ui.py"
verify() { /usr/bin/python3 "$check" "$@"; }
verify original "$ROOT/report/chat-rounds.txt" "$ROOT/report/smoke-status.txt" "$final_pid" >> "$receipt" || exit 1
witness='id=eta-fixture-process-witness'
theme='id=pang-appearance-theme'
theme_value='id=pang-appearance-theme-value'
scale_open='id=pang-interface-scale-open'
scale_value='id=pang-interface-scale-value'
scale_input='id=pang-interface-scale-input'
mark() { step="$1"; printf 'begin_step=%s\n' "$step" >> "$receipt"; }
allowed() {
  case "$1" in
    "$witness"|id=eta-history-open|id=eta-settings-open|id=eta-appearance-open|\
    "$theme"|id=pang-appearance-theme-light|id=pang-appearance-theme-dark|id=pang-appearance-theme-system|\
    "$theme_value"|"$scale_open"|"$scale_value"|"$scale_input"|id=pang-interface-scale-confirm|\
    'id=pang-appearance-theme-value,text=Light'|'id=pang-appearance-theme-value,text=Dark'|\
    'id=pang-appearance-theme-value,text=Follow system'|'id=pang-interface-scale-value,text=100%'|\
    'id=pang-interface-scale-value,text=90%'|'id=pang-interface-scale-input,text=90'|\
    'id=pang-interface-scale-input,text=100') ;;
    *) return 1;;
  esac
}
query() {
  local selector="$1" dest="$2" win="${3:-}" rc=0
  allowed "$selector" || return 1
  if [[ -n "$win" ]]; then
    [[ "$win" =~ ^[0-9]+$ ]] || return 1
    run_local timeout 15 "$cli" dump layout --bundle com.example.harmonyagent --device 127.0.0.1:55555 \
      --window "$win" --selector "$selector" > "$dest" 2>"$tmp/selector.log" || rc=$?
  else
    [[ "$selector" == "$witness" ]] || return 1
    run_local timeout 15 "$cli" dump layout --bundle com.example.harmonyagent --device 127.0.0.1:55555 \
      --selector "$selector" > "$dest" 2>"$tmp/selector.log" || rc=$?
  fi
  printf 'step=%s selector=%s cli_rc=%s\n' "$step" "$selector" "$rc" >> "$out/guard-status.txt"
  return "$rc"
}
mark initial_own_witness
deadline=$((SECONDS+45))
baseline=""
while (( SECONDS < deadline )); do
  if query "$witness" "$tmp/baseline.json" && baseline="$(verify witness "$tmp/baseline.json" "$final_pid" 2>/dev/null)"; then break; fi
  sleep 2
done
[[ -n "$baseline" ]] || exit 1
read -r own_window observed_pid start unexpected <<< "$baseline"
[[ -z "${unexpected:-}" && "$own_window" =~ ^[0-9]+$ && "$observed_pid" == "$final_pid" && "$start" =~ ^[1-9][0-9]*$ ]] || exit 1
printf 'verified_own_window=%s pid=%s start=%s\n' "$own_window" "$final_pid" "$start" >> "$receipt"
await_witness() {
  local deadline=$((SECONDS+45))
  while (( SECONDS < deadline )); do
    if query "$witness" "$tmp/live.json" "$own_window" &&
       verify witness "$tmp/live.json" "$final_pid" "$start" "$own_window" >/dev/null 2>&1; then
      printf 'step=%s same_own_process=true\n' "$step" >> "$out/guard-status.txt"; return 0
    fi
    sleep 2
  done
  return 1
}
await_target() {
  local target="$1" mode="$2" deadline=$((SECONDS+45))
  while (( SECONDS < deadline )); do
    if query "$target" "$tmp/target.json" "$own_window" &&
       verify target "$tmp/target.json" "$target" "$own_window" "$mode" >/dev/null 2>&1; then
      printf 'step=%s target=%s own_gate=true\n' "$step" "$target" >> "$out/guard-status.txt"; return 0
    fi
    sleep 2
  done
  return 1
}
click_fixed() {
  local target="$1" rc=0
  case "$target" in id=eta-history-open|id=eta-settings-open|id=eta-appearance-open|\
    "$theme"|id=pang-appearance-theme-light|id=pang-appearance-theme-dark|id=pang-appearance-theme-system|\
    "$scale_open"|id=pang-interface-scale-confirm) ;; *) return 1;; esac
  await_witness && await_target "$target" action && await_witness || return 1
  run_local timeout 25 "$cli" input --device 127.0.0.1:55555 --type click \
    --window "$own_window" --selector "$target" > "$tmp/input.log" 2>&1 || rc=$?
  printf 'step=%s action=click cli_rc=%s\n' "$step" "$rc" >> "$out/guard-status.txt"
  (( rc == 0 )) && await_witness
}
input_scale() {
  local value="$1" entered rc=0
  case "$value" in 90) entered='id=pang-interface-scale-input,text=90';; 100) entered='id=pang-interface-scale-input,text=100';; *) return 1;; esac
  await_witness && await_target "$scale_input" input && await_witness || return 1
  run_local timeout 25 "$cli" input --device 127.0.0.1:55555 --type inputText \
    --window "$own_window" --selector "$scale_input" --text "$value" --clear --hide-keyboard \
    > "$tmp/input.log" 2>&1 || rc=$?
  printf 'step=%s action=inputText cli_rc=%s\n' "$step" "$rc" >> "$out/guard-status.txt"
  (( rc == 0 )) && await_witness && await_target "$entered" input && await_witness
}
capture_queries() {
  local which="$1" i=0 selector
  case "$which" in before|after) ;; *) return 1;; esac
  for selector in "$witness" "$theme" "$theme_value" "$scale_open" "$scale_value"; do
    query "$selector" "$tmp/$which-$i.json" "$own_window" || return 1
    i=$((i+1))
  done
}
frame() {
  local scene="$1" rc=0
  case "$scene" in light100|dark100|system100|system90|restored100) ;; *) return 1;; esac
  await_witness && capture_queries before || return 1
  verify snapshot "$scene" "$final_pid" "$start" "$own_window" \
    "$tmp/before-0.json" "$tmp/before-1.json" "$tmp/before-2.json" "$tmp/before-3.json" "$tmp/before-4.json" >/dev/null ||
    return 1
  await_witness || return 1
  run_local timeout 25 "$cli" screenshot --device 127.0.0.1:55555 --window "$own_window" \
    --output "$out/$scene.jpeg" > "$tmp/crop.log" 2>&1 || rc=$?
  printf 'step=%s action=screenshot cli_rc=%s\n' "$step" "$rc" >> "$out/guard-status.txt"
  (( rc == 0 )) && [[ -s "$out/$scene.jpeg" ]] && await_witness && capture_queries after || return 1
  verify frame "$scene" "$final_pid" "$start" "$own_window" "$tmp/crop.log" "$out/$scene.jpeg" \
    "$tmp/before-0.json" "$tmp/before-1.json" "$tmp/before-2.json" "$tmp/before-3.json" "$tmp/before-4.json" \
    "$tmp/after-0.json" "$tmp/after-1.json" "$tmp/after-2.json" "$tmp/after-3.json" "$tmp/after-4.json" \
    > "$out/$scene.json"
}
completed=0
passed() { completed=$((completed+1)); printf 'completed_appearance_frames=%s verified_frame=%s\n' "$completed" "$1" >> "$receipt"; }
mark open_history
click_fixed id=eta-history-open || exit 1
mark open_app_settings
click_fixed id=eta-settings-open || exit 1
mark open_app_appearance
click_fixed id=eta-appearance-open || exit 1
mark initial_own_system100
await_target 'id=pang-appearance-theme-value,text=Follow system' read &&
  await_target 'id=pang-interface-scale-value,text=100%' read && await_witness || exit 1
mark select_light
click_fixed "$theme" && click_fixed id=pang-appearance-theme-light &&
  await_target 'id=pang-appearance-theme-value,text=Light' read || exit 1
mark frame_light100
frame light100 || exit 1
passed light100
mark select_dark
click_fixed "$theme" && click_fixed id=pang-appearance-theme-dark &&
  await_target 'id=pang-appearance-theme-value,text=Dark' read || exit 1
mark frame_dark100
frame dark100 || exit 1
passed dark100
mark restore_app_system_theme
click_fixed "$theme" && click_fixed id=pang-appearance-theme-system &&
  await_target 'id=pang-appearance-theme-value,text=Follow system' read || exit 1
mark frame_system100
frame system100 || exit 1
passed system100
mark confirm_scale90
click_fixed "$scale_open" && input_scale 90 && click_fixed id=pang-interface-scale-confirm &&
  await_target 'id=pang-interface-scale-value,text=90%' read || exit 1
mark frame_system90
frame system90 || exit 1
passed system90
mark confirm_scale100
click_fixed "$scale_open" && input_scale 100 && click_fixed id=pang-interface-scale-confirm &&
  await_target 'id=pang-interface-scale-value,text=100%' read || exit 1
mark frame_restored100
frame restored100 || exit 1
passed restored100
mark compare_actual_pixels_geometry
verify compare "$out/light100.json" "$out/dark100.json" "$out/system100.json" \
  "$out/system90.json" "$out/restored100.json" > "$out/comparison.json" || exit 1
printf 'APPEARANCE_UI_SMOKE_OK frames=5 own_process=true app_theme_restored=true app_scale_restored=true\n' >> "$receipt"
)
