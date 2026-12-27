#!/usr/bin/env bash
# A placement or input failure in one round must neither suppress the next round nor turn green.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || exit 64
[[ "$SUITE" == ops-root || "$SUITE" == ops-shell ]] || exit 64
[[ "$API_LEVEL" == 36 || "$API_LEVEL" == 37 ]] || exit 64
failed=0
for round in {1..5}; do
  echo "::notice::API $API_LEVEL $SUITE round $round of 5"
  # Recreate from the immutable SDK image. Never restore the preceding guest's
  # InputDispatcher state, installed packages, observer or engine credential.
  work=$(mktemp -d "$RUNNER_TEMP/round-$round.XXXXXXXX")
  dest="build/engine-smoke/round-$round"
  if ROUND="$round" RUNNER_TEMP="$work" bash etax/engine/smoke/avd.sh "$1"; then
    echo "PASS round=$round"
  else
    echo "::error::FAIL round=$round"
    failed=1
  fi
  rm -rf -- "$work"
  grep -Eq 'step=10 .*passed=10/10$' "$dest/$SUITE/report.txt" || failed=1
  grep -Eq '^swipe down=1 move=[1-9][0-9]* up=1 cancel=0$' "$dest/$SUITE/report.txt" || failed=1
done
exit "$failed"
