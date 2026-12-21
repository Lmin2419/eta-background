#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# 编译开发机版的快手层打分库（libpxpllama.so / .dylib）和 score_cli，给 FastBenchTest 离线回放用；不进 APK。
# 用法：JAVA_HOME=/path/to/jdk scripts/build-llama-host.sh
# 产物在 .analysis/llama-host/build/；llama.cpp 和 build-llama-native.sh 固定同一个提交。
set -euo pipefail

LLAMA_TAG=b13047
LLAMA_COMMIT=bfc7585f888b552474a0e9a5a5be441ed2b378e4

repo=$(cd "$(dirname "$0")/.." && pwd)
work=${PXP_LLAMA_HOST_BUILD:-$repo/.analysis/llama-host}
src=${PXP_LLAMA_SRC:-$work/llama.cpp}
mkdir -p "$work"
if [[ ! -d "$src/.git" ]]; then
    git clone --quiet --depth 1 --branch "$LLAMA_TAG" https://github.com/ggml-org/llama.cpp.git "$src"
fi
head=$(git -C "$src" rev-parse HEAD)
if [[ "$head" != "$LLAMA_COMMIT" ]]; then
    printf 'llama.cpp 提交不符：期望 %s，实际 %s\n' "$LLAMA_COMMIT" "$head" >&2
    exit 65
fi

build="$work/build"
generator=()
command -v ninja > /dev/null && generator=(-G Ninja)
cmake -S "$repo/etax/llama/host" -B "$build" "${generator[@]}" \
    -DCMAKE_BUILD_TYPE=Release \
    -DLLAMA_SRC="$src" > "$work/configure.log"
cmake --build "$build" --target pxpllama score_cli -j "$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)" > "$work/build.log"
ls -l "$build"/libpxpllama.* "$build/score_cli"
