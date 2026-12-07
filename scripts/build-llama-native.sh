#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# 编译 22 号方案快手层的本地打分库 app/src/main/jniLibs/arm64-v8a/libpxpllama.so。
# 用法：ANDROID_NDK_HOME=/path/to/ndk scripts/build-llama-native.sh
# llama.cpp 固定到下面的标签和提交；KleidiAI 由 llama.cpp 的 CMake 按它自己固定的版本和摘要下载。
set -euo pipefail

LLAMA_TAG=b13047
LLAMA_COMMIT=bfc7585f888b552474a0e9a5a5be441ed2b378e4

repo=$(cd "$(dirname "$0")/.." && pwd)
ndk=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}
if [[ -z "$ndk" ]]; then
    printf '%s\n' '请设置 ANDROID_NDK_HOME，指向 gradle/libs.versions.toml 指定的 Android NDK。' >&2
    exit 64
fi
expected=$(sed -n 's/^ndk *= *"\([^"]*\)".*/\1/p' "$repo/gradle/libs.versions.toml")
actual=$(sed -n 's/^Pkg.Revision *= *//p' "$ndk/source.properties" | tr -d '[:space:]')
if [[ "$expected" != "$actual" ]]; then
    printf '此构建固定使用 NDK %s，实际版本：%s\n' "$expected" "${actual:-未知}" >&2
    exit 64
fi

work=${PXP_LLAMA_BUILD:-$repo/.analysis/llama-native}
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

build="$work/build-arm64-v8a"
cmake -S "$repo/etax/llama" -B "$build" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-33 \
    -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release \
    -DLLAMA_SRC="$src" > "$work/configure.log"
cmake --build "$build" --target pxpllama > "$work/build.log"

case $(uname -s) in
    Darwin) host=darwin-x86_64 ;;
    *) host=linux-x86_64 ;;
esac
out="$repo/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$out"
"$ndk/toolchains/llvm/prebuilt/$host/bin/llvm-strip" --strip-unneeded -o "$out/libpxpllama.so" "$build/libpxpllama.so"
printf 'llama.cpp %s (%s)\n' "$LLAMA_TAG" "$LLAMA_COMMIT"
ls -l "$out/libpxpllama.so"
sha256sum "$out/libpxpllama.so" 2>/dev/null || shasum -a 256 "$out/libpxpllama.so"
