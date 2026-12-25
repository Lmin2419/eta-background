#!/usr/bin/env bash
# Actual Gradle resolution fixture; uses the repository's existing Gradle wrapper
# only. No Android SDK, device, test execution, external package or app changes.
set -euo pipefail
repository=$(cd "$(dirname "$0")/../../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/macrobenchmark" "$work/unrelated" "$work/repo/synthetic/worker/1" "$work/empty"
cat > "$work/settings.gradle" <<'SETTINGS'
rootProject.name = 'utp-prewarm-fixture'
include(':macrobenchmark', ':unrelated')
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories.clear()
    repositories { maven { url = uri(file('repo')) } }
}
SETTINGS
cat > "$work/repo/synthetic/worker/1/worker-1.pom" <<'POM'
<project><modelVersion>4.0.0</modelVersion><groupId>synthetic</groupId><artifactId>worker</artifactId><version>1</version></project>
POM
python3 - "$work/repo/synthetic/worker/1/worker-1.jar" <<'PYTHON'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as jar:
    jar.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n\n")
PYTHON
cat > "$work/build.gradle" <<'GRADLE'
project(':macrobenchmark') {
    configurations.create('unified-test-platform-gradle-work-action') {
        canBeResolved = true
        canBeConsumed = false
    }
    configurations.create('unified-test-platform-other-tool') {
        canBeResolved = true
        canBeConsumed = false
    }
    configurations.create('unified-test-platform-non-resolvable') {
        canBeResolved = false
        canBeConsumed = false
    }
    configurations.create('unrelated-tool') {
        canBeResolved = true
        canBeConsumed = false
    }
    dependencies {
        add('unified-test-platform-gradle-work-action', 'synthetic:worker:1')
        add('unified-test-platform-other-tool', 'synthetic:missing:1')
        add('unified-test-platform-non-resolvable', 'synthetic:missing:1')
        add('unrelated-tool', 'synthetic:missing:1')
    }
}
project(':unrelated') {
    configurations.create('unified-test-platform-gradle-work-action') {
        canBeResolved = true
        canBeConsumed = false
    }
    dependencies { add('unified-test-platform-gradle-work-action', 'synthetic:missing:1') }
}
GRADLE
# Use only a wrapper distribution already downloaded by the producer.
# An isolated Gradle home keeps synthetic dependency metadata out of the shared
# modules-2 archive. If the existing wrapper is unavailable, fail before any
# wrapper download attempt; the fixture itself is entirely offline.
producer_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
archive=$(sed -n 's#^distributionUrl=.*[/]\([^/]*[.]zip\)$#\1#p' "$repository/gradle/wrapper/gradle-wrapper.properties")
[[ "$archive" == gradle-*.zip ]] || exit 1
shopt -s nullglob
ready=("$producer_home/wrapper/dists/${archive%.zip}/"*/"$archive.ok")
if (( ${#ready[@]} == 0 )); then
    echo 'Existing Gradle wrapper distribution unavailable; offline fixture not executed' >&2
    exit 1
fi
mkdir -p "$work/gradle-home/wrapper"
ln -s "$producer_home/wrapper/dists" "$work/gradle-home/wrapper/dists"
GRADLE_USER_HOME="$work/gradle-home" "$repository/gradlew" -p "$work" --offline --no-daemon --no-configuration-cache --max-workers=1 \
    -I "$repository/etax/tools/ci39/prewarm.gradle" eta39ResolveDependencies | tee "$work/result.log"
grep -Fx 'Prewarm :macrobenchmark:unified-test-platform-gradle-work-action' "$work/result.log"
if grep -E '^Prewarm (:unrelated:|.*non-resolvable|.*unrelated-tool|.*other-tool)' "$work/result.log"; then
    echo 'Unrelated or non-resolvable configuration selected' >&2
    exit 1
fi
