#!/usr/bin/env bash
set -euo pipefail
tools="$GITHUB_WORKSPACE/etax/tools/ci39"
bash "$tools/retry_download.sh" python3 "$GITHUB_WORKSPACE/etax/tools/ci36/plugin_seed.py" "$RUNNER_TEMP/compile-cache/plugin-seed"
bash "$tools/retry_download.sh" ./gradlew --no-daemon --no-configuration-cache --max-workers=2 \
    -I "$tools/prewarm.gradle" "$@" eta39ResolveDependencies
