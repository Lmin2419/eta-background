#!/usr/bin/env bash
# SAME-MACHINE HOST Robolectric render proxy. Does not run an emulator.
# Usage: eta38-longchat-ab.sh REPO CANDIDATE_FULL_SHA NEW_OUTPUT_DIRECTORY
# Default: TEN pairs, baseline-first on odd rounds, candidate-first on even rounds.
# Environment: JAVA_HOME, ANDROID_HOME or ANDROID_SDK_ROOT must already exist.
# Optional: GRADLE_BIN=/absolute/path/gradle, GRADLE_USER_HOME, RUNNER_TEMP,
#           ETA38_GRADLE_LOCK=/tmp/eta38-gradle.lock
# Check-only: ETA38_CHECK_ONLY=1 (validates exact source and test/harness hashes,
# does not create worktrees, run Gradle or generate fake measurement values).
set -euo pipefail
[[ $# -eq 3 ]] || { echo "usage: $0 REPO CANDIDATE_FULL_SHA NEW_OUTPUT_DIRECTORY" >&2; exit 2; }
repo="$(realpath "$1")"
candidate="$2"
out="$(realpath -m "$3")"
base=bb539cc455a8afbec165d0ccb15f885f37ffc759
test_dir=app/src/test/kotlin/io/github/mangi/eta/ui/components
test_file="$test_dir/AgentChatLongConversationTest.kt"
panel_file="$test_dir/Stage3TestPanel.kt"
test_sha=2e4f988827526dde713f589a6c06a12f8e97e1909089b853116d3def7d364636
panel_sha=cb4f5409052653beba001a5441949c1835c115697995a34f4adf69eee152ea6d
class=io.github.mangi.eta.ui.components.AgentChatLongConversationTest
rounds=10
[[ "$candidate" =~ ^[a-f0-9]{40}$ ]] && [[ "$candidate" != "$base" ]] ||
    { echo "candidate must be a distinct exact 40-hex commit" >&2; exit 2; }
for rev in "$base" "$candidate"; do
    [[ "$(git -C "$repo" rev-parse --verify "$rev^{commit}")" = "$rev" ]]
    [[ "$(git -C "$repo" show "$rev:$test_file" | sha256sum | cut -d" " -f1)" = "$test_sha" ]] ||
        { echo "workload changed at $rev: $test_file" >&2; exit 2; }
    [[ "$(git -C "$repo" show "$rev:$panel_file" | sha256sum | cut -d" " -f1)" = "$panel_sha" ]] ||
        { echo "renderer fixture changed at $rev: $panel_file" >&2; exit 2; }
done
echo "Pinned baseline $base and candidate $candidate; workload and helper hashes match."
if [[ "${ETA38_CHECK_ONLY:-0}" = 1 ]]; then
    exit 0
fi
[[ ! -e "$out" ]] || { echo "output exists; refusing to overwrite: $out" >&2; exit 2; }
[[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]] ||
    { echo "set JAVA_HOME to the same provisioned JDK for both refs" >&2; exit 2; }
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[[ -n "$sdk" && -d "$sdk/platforms" && -d "$sdk/build-tools" ]] ||
    { echo "install required SDK platform/build tools and set ANDROID_HOME" >&2; exit 2; }
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk"
export PATH="$JAVA_HOME/bin:$PATH" LANG=C.UTF-8 LC_ALL=C.UTF-8
unset ETA_SHARD ETA_STAGE3_BASELINE
if [[ -n "${GRADLE_BIN:-}" ]]; then
    GRADLE_BIN="$(realpath "$GRADLE_BIN")"
    [[ -x "$GRADLE_BIN" ]]
else
    for rel in gradle/wrapper/gradle-wrapper.properties gradle/wrapper/gradle-wrapper.jar gradlew; do
        cmp -s <(git -C "$repo" show "$base:$rel") <(git -C "$repo" show "$candidate:$rel") ||
            { echo "wrapper differs: $rel; provision one verified common GRADLE_BIN" >&2; exit 2; }
    done
fi
mkdir -p "$(dirname "$out")"
mkdir "$out"  # Atomic creation; no existing evidence overwritten.
temp="$(mktemp -d "${TMPDIR:-/tmp}/eta38-longchat.XXXXXXXX")"
old="$temp/old"; new="$temp/new"
export RUNNER_TEMP="${RUNNER_TEMP:-$temp/runner-temp}"
mkdir -p "$RUNNER_TEMP"
# On shared cloud machine use the same lock as all other 38 Gradle launches.
# Hold it across preparation + testing so no concurrent compiler perturbs samples.
exec 9>"${ETA38_GRADLE_LOCK:-/tmp/eta38-gradle.lock}"
flock -x 9
# Leave worktrees on disk if interrupted/failing for diagnosis. No automatic retries.
{
    date -u
    echo "host render proxy, not device FPS"
    echo "base=$base"
    echo "candidate=$candidate"
    echo "pairs=$rounds"
    echo "test=$test_sha"
    echo "panel=$panel_sha"
    echo "gradle=${GRADLE_BIN:-identical checked-in wrappers}"
    java -version
    uname -a
    if command -v free >/dev/null; then free -h; fi
} > "$out/manifest.txt" 2>&1
git -C "$repo" worktree add --detach "$old" "$base" > "$out/worktrees.log" 2>&1
git -C "$repo" worktree add --detach "$new" "$candidate" >> "$out/worktrees.log" 2>&1
# Optional build preparation is done consistently outside timed measurements. No test weakening.
# Follow the existing project engine packaging step; the generated asset is intentionally not committed.
gradle_common=(--no-daemon --no-configuration-cache --max-workers=2 --build-cache
    -I etax/tools/ci36/shards.gradle "-Dorg.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8")
for side in old new; do
    work="$temp/$side"
    (
        cd "$work"
        [[ "$(git rev-parse HEAD)" = "$(if [[ "$side" = old ]]; then echo "$base"; else echo "$candidate"; fi)" ]]
        # Engine compilation and embedding; no emulator or phone access.
        bash etax/check_hooks.sh >> "$out/preflight-$side.log" 2>&1
        bash etax/embed_engine.sh >> "$out/preflight-$side.log" 2>&1
        git diff --quiet && git diff --cached --quiet
        "${GRADLE_BIN:-./gradlew}" --version >> "$out/preflight-$side.log" 2>&1
        "${GRADLE_BIN:-./gradlew}" "${gradle_common[@]}" \
            :app:compileDebugUnitTestJavaWithJavac :app:packageDebugUnitTestForUnitTest \
            >> "$out/preflight-$side.log" 2>&1
    )
done

# Tests report aggregate per-run metrics, not the 90 raw elapsed-time values.
# Preserve each JSON and PNG, the original JUnit XML, and complete Gradle log immediately.
run_one() {
    local round="$1" side="$2" work="$3" label="$4" flag=0
    local dst="$out/round-$(printf '%02d' "$round")/$side"
    mkdir -p "$dst"
    [[ "$label" != baseline ]] || flag=1
    (
        cd "$work"
        local reports=app/build/reports/eta-stage3
        local xml=app/build/test-results/testDebugUnitTest/TEST-$class.xml
        # Remove ONLY these predictable test outputs; no other artifact or source is touched.
        rm -f "$reports/performance-$label.json" "$reports/performance-1200-$label.json" \
            "$reports/long-conversation-$label.png" "$reports/long-conversation-1200-$label.png" "$xml"
        date -u > "$dst/start.txt"
        git rev-parse HEAD > "$dst/sha.txt"
        local rc=0
        # --rerun invalidates this task only, without re-running the entire compiler chain.
        # --no-daemon and Gradle's test worker mean each invocation executes in a fresh JVM;
        # --rerun ensures neither previous outputs nor build cache substitute for new results.
        ETA_STAGE3_BASELINE="$flag" "${GRADLE_BIN:-./gradlew}" "${gradle_common[@]}" \
            :app:testDebugUnitTest --rerun --tests "$class" > "$dst/gradle.log" 2>&1 || rc=$?
        date -u > "$dst/end.txt"
        echo "$rc" > "$dst/gradle-exit.txt"
        for f in "$reports/performance-$label.json" "$reports/performance-1200-$label.json" \
            "$reports/long-conversation-$label.png" "$reports/long-conversation-1200-$label.png" "$xml"; do
            [[ ! -f "$f" ]] || cp "$f" "$dst/"
        done
        [[ "$rc" = 0 ]] || { echo "Gradle failed in $dst (partial results retained)" >&2; return "$rc"; }
        python3 - "$dst" "$label" "$class" <<'PY'
import json, math, pathlib, sys, xml.etree.ElementTree as ET
p=pathlib.Path(sys.argv[1]); label=sys.argv[2]; class_name=sys.argv[3]
root=ET.parse(p / f"TEST-{class_name}.xml").getroot()
assert int(root.attrib["tests"]) == 2, root.attrib
assert all(int(root.attrib.get(k,"0")) == 0 for k in ("failures","errors","skipped")), root.attrib
assert {t.attrib["name"] for t in root.findall("testcase")} == {
    "fiveHundredMessagesKeepABoundedViewportWhileScrolling",
    "twelveHundredMessagesKeepABoundedViewportWhileScrolling"
}
for n,suffix in [(500,label), (1200,"1200-"+label)]:
    d=json.loads((p/f"performance-{suffix}.json").read_text())
    assert d["messages"] == n and d["samples"] == d["scrolled_frames"] == 90 and 1 <= d["max_visible_items"] <= 30, d
    assert d["kind"] == "Robolectric native CPU render proxy; not device FPS", d
    for key in ("first_content_ms","median_ms","p95_ms"):
        assert math.isfinite(d[key]) and d[key] > 0, d
    assert d["p95_ms"] >= d["median_ms"], d
    with (p/f"long-conversation-{suffix}.png").open("rb") as f:
        assert f.read(8) == b"\x89PNG\r\n\x1a\n"
PY
        git diff --quiet && git diff --cached --quiet
    )
}
for i in $(seq 1 "$rounds"); do
    if (( i % 2 )); then
        run_one "$i" old "$old" baseline; run_one "$i" new "$new" after
    else
        run_one "$i" new "$new" after; run_one "$i" old "$old" baseline
    fi
done

# Summary only after every pair passed. Every raw per-run file remains beside it.
python3 - "$out" "$rounds" <<'PY' | tee "$out/summary.md"
import json, pathlib, statistics, sys
p=pathlib.Path(sys.argv[1]); rounds=int(sys.argv[2])
print("# Same-host Robolectric native render comparison (not Android device FPS)")
print("Every pair retained; no outliers removed. Reports contain 90-frame aggregates, not elapsed time for each individual frame.")
print("messages | metric | baseline all rounds | candidate all rounds | baseline median | candidate median | change | better pairs")
print("--- | --- | --- | --- | --- | --- | --- | ---")
for n in (500,1200):
    pre=[]; post=[]
    for i in range(1,rounds+1):
        d=p/f"round-{i:02d}"
        prefix="performance-" if n==500 else "performance-1200-"
        pre.append(json.loads((d/"old"/(prefix+"baseline.json")).read_text()))
        post.append(json.loads((d/"new"/(prefix+"after.json")).read_text()))
    for key, name in (("first_content_ms","first frame"),("median_ms","scroll median"),("p95_ms","scroll P95")):
        a=[v[key] for v in pre]; b=[v[key] for v in post]
        ma=statistics.median(a); mb=statistics.median(b)
        fmt=lambda xs:", ".join(f"{v:.2f}" for v in xs)
        print(f"{n} | {name} | {fmt(a)} | {fmt(b)} | {ma:.2f} | {mb:.2f} | {(mb/ma-1)*100:+.1f}% | {sum(y<x for x,y in zip(a,b))}/{rounds}")
PY
# Manifest of all saved evidence; preserve all JSONs, images and logs.
(cd "$out"; find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)
printf '%s\n' "Complete: 20 Gradle passes / 40 measured cases. Evidence: $out"
printf '%s\n' "Worktrees retained for diagnosis: $temp"
