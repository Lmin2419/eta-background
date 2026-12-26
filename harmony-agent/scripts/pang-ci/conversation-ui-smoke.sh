# Separate local conversation check, after (not part of) the original three rounds.
# Source only after the existing successful chat smoke, in its isolated guest.
# All actions and data are fixed; no address, bundle, coordinate, selector or text input from outside.
(
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${bundle:-}" == com.example.harmonyagent &&
   "${device:-}" == 127.0.0.1:55555 ]] || exit 1
declare -F run_local >/dev/null || exit 1
[[ "${pid:-}" =~ ^[1-9][0-9]*$ && -x "$cli" ]] || exit 1
root_report="$ROOT/report"
out="$root_report/conversation-ui"
mkdir -p "$out"
check="$(dirname "${BASH_SOURCE[0]}")/verify-conversation-ui.py"
temp="$(mktemp -d "$ROOT/conversation-ui.XXXXXX")"
receipt="$out/status.txt"
printf 'completed_conversation_ui_stages=0\n' > "$receipt"
# The additional stage never rewrites the already-completed original receipt.
# Retain partial stage counts and failure status; raw temporary output is removed.
trap 'rc=$?; if (( rc != 0 )); then printf "CONVERSATION_UI_SMOKE_FAILED exit_code=%s\\n" "$rc" >> "$receipt"; fi; rm -rf "$temp" || true; exit "$rc"' EXIT
python3 "$check" original "$root_report/chat-rounds.txt" "$root_report/smoke-status.txt" "$pid" >> "$receipt" || exit 1

# Exact XPath follows the actual title's containing Column and Row under the list.
# The pure parser also verifies the returned row's unique owner, id prefix and long-clickability.
row_q1='xpath=//*[@id="eta-conversation-list"]//Text[@text="PANG-Q1"]/../..'
row_alpha='xpath=//*[@id="eta-conversation-list"]//Text[@text="PANG-ALPHA"]/../..'
row_beta='xpath=//*[@id="eta-conversation-list"]//Text[@text="PANG-BETA"]/../..'
composer='id=eta-composer'
list='id=eta-conversation-list'
search='id=eta-conversation-search'
rename_input='id=eta-conversation-rename-input'
model='id=eta-current-model-pang-synthetic-only'
badge='text=PANG SYNTHETIC FIXTURE'
allow() {
  case "$1" in
    "$row_q1"|"$row_alpha"|"$row_beta"|"$composer"|"$list"|"$search"|"$rename_input"|"$model"|"$badge"|\
    id=eta-history-open|id=eta-conversation-more|id=eta-new-conversation-menu|id=eta-conversation-menu-rename|\
    id=eta-conversation-menu-delete|id=eta-send|'text=Rename conversation'|'text=Delete conversation?'|\
    'text=Save'|'text=Cancel'|'id=eta-conversation-rename-input,text=PANG-ALPHA'|\
    'id=eta-conversation-rename-input,text=PANG-BETA'|text=PANG-SYNTHETIC-A1|text=PANG-SYNTHETIC-A3) return 0 ;;
    *) return 1 ;;
  esac
}
query() {
  local selector="$1" kind="$2" window="${3:-}"
  allow "$selector" || return 1
  if [[ -n "$window" ]]; then
    [[ "$window" =~ ^[0-9]+$ ]] || return 1
    run_local timeout 15 "$cli" dump layout --bundle com.example.harmonyagent --device 127.0.0.1:55555 \
      --window "$window" --selector "$selector" > "$temp/match.json" 2>"$temp/cli.log" || return 1
  else
    run_local timeout 15 "$cli" dump layout --bundle com.example.harmonyagent --device 127.0.0.1:55555 \
      --selector "$selector" > "$temp/match.json" 2>"$temp/cli.log" || return 1
  fi
  python3 "$check" "$kind" "$temp/match.json" 2>/dev/null
}
await_target() {
  local deadline=$((SECONDS + 45)) got
  while (( SECONDS < deadline )); do
    if got="$(query "$1" "$2")"; then printf '%s\n' "$got"; return 0; fi
    sleep 2
  done
  return 1
}
same_window() {
  local a b
  a="$(await_target "$1" read)" || return 1
  b="$(await_target "$2" "$3")" || return 1
  [[ "$a" == "$b" ]] || return 1
  printf '%s\n' "$b"
}
# Input actions are not chosen by arbitrary selector. Only these exact, bounded
# pairings are permitted; the actual element is verified visible and owned first.
click() {
  local anchor="$1" target="$2" win kind=action
  case "$target" in
    id=eta-history-open|id=eta-conversation-more|id=eta-new-conversation-menu|\
    id=eta-conversation-menu-rename|id=eta-conversation-menu-delete|id=eta-send|\
    'text=Save'|'text=Cancel') ;;
    "$row_q1"|"$row_alpha"|"$row_beta") kind=row ;;
    *) return 1 ;;
  esac
  win="$(same_window "$anchor" "$target" "$kind")" || return 1
  run_local timeout 25 "$cli" input --device 127.0.0.1:55555 --type click \
    --window "$win" --selector "$target" > "$temp/input.log" 2>&1
}
long_row() {
  local win
  case "$1" in "$row_q1"|"$row_alpha"|"$row_beta") ;; *) return 1 ;; esac
  win="$(same_window "$list" "$1" row)" || return 1
  run_local timeout 25 "$cli" input --device 127.0.0.1:55555 --type longClick \
    --window "$win" --selector "$1" > "$temp/input.log" 2>&1
}
fixed_text() {
  local anchor="$1" target="$2" value="$3" win
  case "$target:$value" in
    "$rename_input:PANG-ALPHA"|"$rename_input:PANG-BETA"|"$search:PANG-ALPHA"|"$search:PANG-BETA"|"$composer:PANG-Q1") ;;
    *) return 1 ;;
  esac
  win="$(same_window "$anchor" "$target" action)" || return 1
  run_local timeout 25 "$cli" input --device 127.0.0.1:55555 --type inputText \
    --window "$win" --selector "$target" --text "$value" --clear --hide-keyboard > "$temp/input.log" 2>&1
}
clear_search() {
  local win
  win="$(same_window "$list" "$search" action)" || return 1
  run_local timeout 25 "$cli" input --device 127.0.0.1:55555 --type clearText \
    --window "$win" --selector "$search" > "$temp/input.log" 2>&1
}
missing() {
  local win
  win="$(await_target "$1" read)" || return 1
  # The CLI must emit a successful exact empty result, never an error or unrelated node.
  query "$2" absent "$win" >/dev/null
}
capture() {
  local win
  case "$2" in alpha-renamed|beta-created|search-alpha|search-beta|after-cancel|alpha-content|beta-content) ;; *) return 1 ;; esac
  win="$(await_target "$1" read)" || return 1
  run_local timeout 20 "$cli" screenshot --device 127.0.0.1:55555 --window "$win" \
    --output "$out/$2.jpeg" > "$temp/screen.log" 2>&1 && [[ -s "$out/$2.jpeg" ]]
}
rename_row() {
  local row="$1" name="$2" expected="$3" input_value
  case "$name" in PANG-ALPHA) input_value='id=eta-conversation-rename-input,text=PANG-ALPHA';;
                       PANG-BETA) input_value='id=eta-conversation-rename-input,text=PANG-BETA';;
                       *) return 1;; esac
  long_row "$row" && click id=eta-conversation-menu-rename id=eta-conversation-menu-rename &&
    fixed_text 'text=Rename conversation' "$rename_input" "$name" &&
    same_window 'text=Rename conversation' "$input_value" read >/dev/null &&
    click 'text=Rename conversation' 'text=Save' &&
    same_window "$list" "$expected" row >/dev/null
}
stage=0
passed() { stage=$((stage+1)); printf 'completed_conversation_ui_stages=%s stage=%s\n' "$stage" "$1" >> "$receipt"; }

# A: Rename only the original, already-confirmed nonempty conversation.
same_window "$composer" text=PANG-SYNTHETIC-A3 read >/dev/null || exit 1
click "$composer" id=eta-history-open || exit 1
rename_row "$row_q1" PANG-ALPHA "$row_alpha" || exit 1
capture "$list" alpha-renamed || exit 1
passed alpha_renamed

# B: Select that exact row; create a second conversation using the normal UI.
click "$list" "$row_alpha" || exit 1
same_window "$composer" text=PANG-SYNTHETIC-A3 read >/dev/null || exit 1
click "$composer" id=eta-conversation-more || exit 1
click id=eta-new-conversation-menu id=eta-new-conversation-menu || exit 1
same_window "$badge" "$model" action >/dev/null && same_window "$badge" "$composer" action >/dev/null || exit 1
missing "$composer" text=PANG-SYNTHETIC-A1 && missing "$composer" text=PANG-SYNTHETIC-A3 || exit 1
fixed_text "$composer" "$composer" PANG-Q1 || exit 1
click "$composer" id=eta-send || exit 1
same_window "$composer" text=PANG-SYNTHETIC-A1 read >/dev/null || exit 1
missing "$composer" text=PANG-SYNTHETIC-A3 || exit 1
click "$composer" id=eta-history-open || exit 1
rename_row "$row_q1" PANG-BETA "$row_beta" || exit 1
same_window "$list" "$row_alpha" row >/dev/null || exit 1
capture "$list" beta-created || exit 1
passed second_conversation_created_and_renamed

# C: A title search must show exactly its intended row, not the other row.
fixed_text "$list" "$search" PANG-ALPHA || exit 1
same_window "$list" "$row_alpha" row >/dev/null && missing "$list" "$row_beta" || exit 1
capture "$list" search-alpha || exit 1
fixed_text "$list" "$search" PANG-BETA || exit 1
same_window "$list" "$row_beta" row >/dev/null && missing "$list" "$row_alpha" || exit 1
capture "$list" search-beta || exit 1
clear_search || exit 1
same_window "$list" "$row_alpha" row >/dev/null && same_window "$list" "$row_beta" row >/dev/null || exit 1
passed two_title_searches

# D: Open the existing Delete prompt for beta but only press Cancel, never Delete.
long_row "$row_beta" || exit 1
click id=eta-conversation-menu-delete id=eta-conversation-menu-delete || exit 1
click 'text=Delete conversation?' 'text=Cancel' || exit 1
same_window "$list" "$row_alpha" row >/dev/null && same_window "$list" "$row_beta" row >/dev/null || exit 1
capture "$list" after-cancel || exit 1
passed deletion_cancelled_both_rows_preserved

# E: Reopen each row within the same process and check conversation-specific content.
click "$list" "$row_alpha" || exit 1
same_window "$composer" text=PANG-SYNTHETIC-A3 read >/dev/null || exit 1
capture "$composer" alpha-content || exit 1
click "$composer" id=eta-history-open || exit 1
click "$list" "$row_beta" || exit 1
same_window "$composer" text=PANG-SYNTHETIC-A1 read >/dev/null && missing "$composer" text=PANG-SYNTHETIC-A3 || exit 1
capture "$composer" beta-content || exit 1
passed both_conversation_contents_preserved
printf 'CONVERSATION_UI_SMOKE_OK stages=5 scope=same_process no_deletion=true multi_conversation_restart=UNTESTED\n' >> "$receipt"
)
