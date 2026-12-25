#!/usr/bin/env bash
# Only the public, verified module dependency cache and verified plugin seed
# travel between the runner jobs. Never copy the Gradle home, local config,
# environment, credentials, signing material or APKs.
set -euo pipefail
home="${GRADLE_USER_HOME:-$HOME/.gradle}"
: "${RUNNER_TEMP:?}"
archive="$RUNNER_TEMP/eta-deps.tgz"
case "${1:-}" in
  pack)
    test -d "$home/caches/modules-2"
    test -d "$RUNNER_TEMP/compile-cache/plugin-seed"
    extras=()
    if [[ -d "$RUNNER_TEMP/robolectric-jars" ]]; then
      # The resolver checks the repository's download hashes. Also preserve
      # a transport manifest so each consumer detects any corrupted cached jar.
      (cd "$RUNNER_TEMP/robolectric-jars" && sha256sum ./*.jar > SHA256SUMS)
      extras+=(-C "$RUNNER_TEMP" robolectric-jars)
    fi
    if [[ -f "$RUNNER_TEMP/detekt.jar" ]]; then
      extras+=(-C "$RUNNER_TEMP" detekt.jar)
    fi
    tar --exclude='*.lock' --exclude=gc.properties -czf "$archive" \
      -C "$home/caches" modules-2 \
      -C "$RUNNER_TEMP/compile-cache" plugin-seed "${extras[@]}"
    du -h "$archive"
    ;;
  restore)
    test -s "$archive"
    mkdir -p "$home/caches" "$RUNNER_TEMP/compile-cache"
    # Archive is produced by the same workflow run at the same commit.
    tar -xzf "$archive" -C "$home/caches" --wildcards 'modules-2/*'
    tar -xzf "$archive" -C "$RUNNER_TEMP/compile-cache" --wildcards 'plugin-seed/*'
    if tar -tzf "$archive" | grep '^robolectric-jars/' >/dev/null; then
      tar -xzf "$archive" -C "$RUNNER_TEMP" --wildcards 'robolectric-jars/*'
      (cd "$RUNNER_TEMP/robolectric-jars" && sha256sum -c SHA256SUMS)
    fi
    if tar -tzf "$archive" | grep '^detekt.jar$' >/dev/null; then
      tar -xzf "$archive" -C "$RUNNER_TEMP" detekt.jar
    fi
    ;;
  *) exit 64 ;;
esac
