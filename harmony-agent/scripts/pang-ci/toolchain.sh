#!/usr/bin/env bash
# Download and check public build artifacts before extraction. No Huawei credentials.
set -euo pipefail
: "${PANG_CI_ROOT:?Use a disposable runner temp directory}"
mkdir -p "$PANG_CI_ROOT"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
fetch() {
  local url="$1" sum="$2" destination="$3"
  if [[ ! -f "$destination" ]]; then
    curl -fsSL --retry 2 --retry-delay 5 --connect-timeout 30 --max-time 1800 "$url" -o "$destination.part"
    if ! printf '%s  %s\n' "$sum" "$destination.part" | sha256sum --check; then
      rm -f "$destination.part"; return 1
    fi
    mv "$destination.part" "$destination"
  fi
  printf '%s  %s\n' "$sum" "$destination" | sha256sum --check
}
fetch https://nodejs.org/dist/v24.24.0/node-v24.24.0-linux-x64.tar.xz \
  e18f625c59096773a08eabc889e41a9b44a265478ca3ad36441b66f8216dde17 "$ROOT/node.tar.xz"
fetch https://repo.harmonyos.com/npm/@ohos/hvigor/-/@ohos/hvigor-6.26.22.tgz \
  56b3c8cb31e1cdf14849dc994c8241ca6e102014598b856fee3388bd831133d3 "$ROOT/hvigor.tgz"
fetch https://repo.harmonyos.com/npm/@ohos/hvigor-ohos-plugin/-/@ohos/hvigor-ohos-plugin-6.26.22.tgz \
  68d5d114369447e74a66077061b7973e74726131836d9edf5a4ab68bbd95f478 "$ROOT/hvigor-plugin.tgz"
fetch https://registry.npmjs.org/@oniroproject/oniro-app/-/oniro-app-0.23.0.tgz \
  0395498bb87c112e790ffe30e340641cca3beec0447dc2ceee06c676628c48e5 "$ROOT/oniro-app.tgz"
mkdir -p "$ROOT/node" "$ROOT/hvigor/node_modules/@ohos/hvigor" "$ROOT/hvigor/node_modules/@ohos/hvigor-ohos-plugin"
tar xf "$ROOT/node.tar.xz" --strip-components=1 -C "$ROOT/node"
tar xf "$ROOT/hvigor.tgz" --strip-components=1 -C "$ROOT/hvigor/node_modules/@ohos/hvigor"
tar xf "$ROOT/hvigor-plugin.tgz" --strip-components=1 -C "$ROOT/hvigor/node_modules/@ohos/hvigor-ohos-plugin"
export PATH="$ROOT/node/bin:$PATH"
test "$(node --version)" = v24.24.0
test "$(node "$ROOT/hvigor/node_modules/@ohos/hvigor/bin/hvigor.js" --version)" = 6.26.22
echo "Node $(node --version), Hvigor 6.26.22, plugin 6.26.22 (verified downloads)"
mkdir -p "$ROOT/cli"
cp "$(dirname "$0")/cli-package.json" "$ROOT/cli/package.json"
cp "$(dirname "$0")/cli-package-lock.json" "$ROOT/cli/package-lock.json"
(cd "$ROOT/cli" && npm ci --ignore-scripts --no-audit --no-fund)
test "$("$ROOT/cli/node_modules/.bin/oniro-app" --version)" = 0.23.0
echo "Oniro CLI 0.23.0"
