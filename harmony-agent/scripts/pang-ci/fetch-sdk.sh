#!/usr/bin/env bash
# Same public SDK pin as fetch-ohos-sdk.sh; build needs the complete Linux
# component set, not merely the existing stand-alone checker components.
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
archive="$ROOT/ohos-sdk-26.tar.gz"
url=https://mirrors.huaweicloud.com/openharmony/os/7.0-Release/ohos-sdk-windows_linux-public.tar.gz
sha=130a438cbcddd46a2a5b09ee9925339cddf4cca99223329b860f96a5c72f338f
if [[ ! -f "$archive" ]]; then
  # A fixed public GET may be interrupted mid-file (curl 18/56). Retry at
  # most the existing two retries; explicit file output is reset by curl.
  # The whole download, including retries, is bounded separately.
  rc=0
  timeout --kill-after=10s 1800s curl -fsSL --retry 2 --retry-all-errors --retry-delay 5 --retry-max-time 1800 --connect-timeout 30 --max-time 1800 "$url" -o "$archive.part" || rc=$?
  if [[ "$rc" != 0 ]]; then rm -f "$archive.part"; exit "$rc"; fi
  if ! printf '%s  %s\n' "$sha" "$archive.part" | sha256sum --check; then rm -f "$archive.part"; exit 1; fi
  mv "$archive.part" "$archive"
fi
printf '%s  %s\n' "$sha" "$archive" | sha256sum --check
# API 26 uses a dotted SDK directory. Let the official pinned installer read
# the verified manifests; never rewrite component metadata or SDK checks.
export PATH="$ROOT/node/bin:$PATH"
export ONIRO_SDK_ROOT_DIR="$ROOT/sdk"
"$ROOT/cli/node_modules/.bin/oniro-app" sdk install --from-archive "$archive"
mkdir -p "$ROOT/report"
printf 'archive_sha256=%s verified=true\n' "$sha" > "$ROOT/report/sdk-verified.txt"
python3 - "$ROOT/sdk/linux/26.0.0" <<'PYTHON' | tee -a "$ROOT/report/sdk-verified.txt"
from pathlib import Path
import json
import sys
sdk = Path(sys.argv[1])
for component in ("ets", "js", "native", "toolchains"):
    path = sdk / component / "oh-uni-package.json"
    meta = json.loads(path.read_text())
    assert str(meta["apiVersion"]) == "26", (component, meta["apiVersion"])
    assert meta["version"] == "26.0.0.38", (component, meta["version"])
    assert meta.get("platformVersion") == "26.0.0", (component, meta.get("platformVersion"))
    print(f"{component}: API {meta['apiVersion']} platform {meta['platformVersion']} version {meta['version']}")
PYTHON
test -x "$ROOT/sdk/linux/26.0.0/toolchains/restool"
test -x "$ROOT/sdk/linux/26.0.0/toolchains/hdc"
echo "OpenHarmony SDK API 26.0.0.38-Beta archive verified; official dotted layout installed" | tee -a "$ROOT/report/sdk-verified.txt"
