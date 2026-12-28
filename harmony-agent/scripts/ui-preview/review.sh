#!/usr/bin/env bash
# Supplemental captures after run.sh. Keep this out of the standard test path.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
build="${UI_TEST_OUT:-$root/dist/ui-preview}"
android=${1:?Pass an extracted Android screenshot directory}
out=${2:-"$root/dist/review-$(date +%s)"}
export OHOS_SDK_ETS="${OHOS_SDK_ETS:-$HOME/.cache/ohos-sdk-26/ets}"
source "$OHOS_SDK_ETS/../previewer-runtime/env.sh"
test -d "$android"
test -s "$build/ets/modules.abc"
python3 -c 'import PIL, websockets'
# Refuse to mix results from multiple builds or hide failed paths with old files.
mkdir -p "$(dirname "$out")"
mkdir "$out"
out=$(cd "$out" && pwd)
export PREVIEW_ABC_DIR=/data/storage/el1/bundle/entry/ets/modules.abc
mkdir -p "$PREVIEW_ABC_DIR"
cp "$build/ets/modules.abc" "$PREVIEW_ABC_DIR/"
g++ -shared -fPIC -O2 "$here/review-font200.cpp" -ldl -o "$out/font.so"
if [ -z "${DISPLAY:-}" ]; then
  Xvfb -displayfd 1 -screen 0 1900x2300x24 >"$out/display" 2>"$out/xvfb.log" &
  display_pid=$!
  trap 'kill "$display_pid" 2>/dev/null || true' EXIT
  for _ in {1..100}; do [ -s "$out/display" ] && break; sleep .1; done
  test -s "$out/display"
  export DISPLAY=":$(cat "$out/display")"
fi
failed=0
export REVIEW_FRAMES=${REVIEW_FRAMES:-1}
for mode in cover unfolded dark font200; do
  (
    if [ "$mode" = font200 ]; then
      export PREVIEWER_SHIM="$out/font.so:$PREVIEWER_SHIM" PREVIEW_FONT_200=1
    fi
    python3 "$here/capture-pages.py" "$build" "$mode" "$out/screens"
  ) || failed=1
done
python3 "$here/compare-pages.py" "$android" "$out/screens" "$out/pairs"
exit "$failed"
