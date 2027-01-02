#!/usr/bin/env bash
# Compile only the four diagnostic roots in a disposable project.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/../.."
out=${1:?Pass a NEW output directory}
mkdir "$out"
out="$(cd "$out" && pwd)"
src="$out/source"
mkdir -p "$src/scripts/ui-preview" "$src/entry/src"
cp -R AppScope oh-package.json5 build-profile.json5 hvigorfile.ts "$src/"
cp -R entry/{oh-package.json5,oh-package-lock.json5,build-profile.json5,hvigorfile.ts,libs} "$src/entry/"
cp -R entry/src/{main,emulator} "$src/entry/src/"
cp scripts/target-source-stage.cjs "$src/scripts/"
cp scripts/ui-preview/build-preview.cjs "$src/scripts/ui-preview/"
cp "$here"/pages/Scroll*.ets "$here"/pages/Scroll*.ts "$src/entry/src/main/ets/pages/"
printf '%s\n' '{"src":["pages/ScrollRichHistory","pages/ScrollConversations","pages/ScrollLibrary","pages/ScrollSettings"]}' > "$src/entry/src/main/resources/base/profile/main_pages.json"
export NODE_PATH="$PWD/node_modules${NODE_PATH:+:$NODE_PATH}"
node "$src/scripts/ui-preview/build-preview.cjs" "$out/build" 2>&1 | tee "$out/compile.log"
if grep -Eq '^(ERROR|PRINTERROR|FATAL|BUILD FAILED)|modules.abc MISSING' "$out/compile.log"; then
  echo 'SDK reported Preview errors' >&2
  exit 1
fi
test -s "$out/build/ets/modules.abc"
