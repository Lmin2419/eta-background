#!/usr/bin/env bash
# 离线重认留下来的牌桌画面，不碰游戏也不用模拟器。画面从牌局台的产物里下，只放在仓库外面。
#   replay.sh build            先编（改了 agent/poker 里的代码就再编一次）
#   replay.sh read 2 图…       一张一行结果，改动前后各存一份再 diff
#   replay.sh bench 2 图…      耗时和内存
# 编译器用 Gradle 自带的那份，不用另装；OUT 可以换目录，好同时留着新旧两份。
set -euo pipefail
cd "$(dirname "$0")/../.."
out="${OUT:-build/poker-replay}"
lib="$(ls -d "${GRADLE_USER_HOME:-$HOME/.gradle}"/wrapper/dists/gradle-*/*/gradle-*/lib | sort -V | tail -1)"
jars() { local IFS=:; echo "$*"; }
run="$(jars "$lib"/kotlin-stdlib-2*.jar "$lib"/kotlinx-coroutines-core-jvm*.jar)"
if [[ "$1" == build ]]; then
  mkdir -p "$out"
  src=app/src/main/kotlin/io/github/mangi/eta/agent/poker
  java -cp "$(jars "$lib"/kotlin-compiler-embeddable*.jar "$lib"/kotlin-stdlib*.jar "$lib"/kotlin-script-runtime*.jar "$lib"/kotlin-reflect*.jar "$lib"/kotlin-daemon-embeddable*.jar "$lib"/kotlinx-coroutines-core-jvm*.jar "$lib"/annotations*.jar)" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$run" "$src"/Poker{Odds,Brain,Policy,PolicyTable,Advisor,Glyphs,Table,Player}.kt etax/poker/Replay.kt -d "$out"
else
  java -Dstdout.encoding=UTF-8 -cp "$out:$run" io.github.mangi.eta.agent.poker.ReplayKt "$@"
fi
