#!/usr/bin/env bash
set -euo pipefail
tools="$GITHUB_WORKSPACE/etax/tools/ci39"
# Recovery checks out a historical package in a separate working directory.
# Stage the exact current pinned plugin artifacts with their current metadata;
# never assume the historical tree has that file or copy verification settings
# into it. Gradle below still resolves the caller's actual project and versions.
(
    cd "$GITHUB_WORKSPACE"
    bash "$tools/retry_download.sh" python3 "$GITHUB_WORKSPACE/etax/tools/ci36/plugin_seed.py" "$RUNNER_TEMP/compile-cache/plugin-seed"
)
bash "$tools/retry_download.sh" ./gradlew --no-daemon --no-configuration-cache --max-workers=2 \
    -I "$tools/prewarm.gradle" "$@" eta39ResolveDependencies
