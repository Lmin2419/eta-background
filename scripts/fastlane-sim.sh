#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# 22 号方案第 1a 期：在开发机上跑「大模型给路线、快手层按名字逐屏执行」的模拟，打印摘要。不用手机、不用模型。
#
# 用法：
#   JAVA_HOME=/path/to/jdk scripts/fastlane-sim.sh              # 只对名字（几秒出结果）
#   JAVA_HOME=… scripts/fastlane-sim.sh -v                      # 外加每个任务每一步怎么走的
#   PXP_BENCH_LIB=…/libpxpllama.so PXP_LANE_MODELS=a.gguf:b.gguf scripts/fastlane-sim.sh
#                                                               # 再比一遍「名字对不上时让小模型挑」
# 题目：etax/llama/bench/cases.jsonl（练习题）、lane_holdout.jsonl（留出题）；路线：routes.json。
set -euo pipefail

repo=$(cd "$(dirname "$0")/.." && pwd)
out=${PXP_LANE_OUT:-$repo/app/build/reports/fast-lane/sim.json}
verbose=0
[[ "${1:-}" == "-v" ]] && verbose=1

cd "$repo"
extra=()
[[ -n "${PXP_LANE_MODELS:-}" ]] && extra=(--no-configuration-cache)
PXP_LANE_OUT="$out" ./gradlew --quiet "${extra[@]}" :app:testDebugUnitTest --tests '*FastLaneSimTest' --rerun

python3 - "$out" "$verbose" <<'PY'
import json, sys
report = json.load(open(sys.argv[1], encoding="utf-8"))
verbose = sys.argv[2] == "1"
ROUND_S = 5.1  # 11 号方案前真机诊断：后台任务每轮大模型平均 5.1 秒

def show(block):
    print("==", block["title"])
    for name, label in (("seen", "练习题"), ("holdout", "留出题")):
        x = block[name]
        saved = (x["baseline_rounds"] - x["lane_rounds"]) * ROUND_S
        print(f"  {label}：{x['tasks']} 个任务、{x['actions']} 步；大模型轮数 每步都问 {x['baseline_rounds']} → 路线 {x['lane_rounds']}"
              f"（少 {x['baseline_rounds'] - x['lane_rounds']} 轮，按每轮 {ROUND_S} 秒约省 {saved:.0f} 秒）")
        print(f"    本地做了 {x['local_actions']} 步，已是目标状态跳过 {x['skips']} 步；交回 {x['hand_backs']}；"
              f"点错 {len(x['wrong'])}；多滑 {x['extra_scrolls']} 次；一次没交回的任务 {x['tasks_without_hand_back']} 个")
        print(f"    本地决策 中位 {x['decide_ms_median']:.2f} 毫秒 / 九成 {x['decide_ms_p90']:.2f} / 最长 {x['decide_ms_max']:.1f}；"
              f"小模型 {x['model_calls']} 次 {x['model_ms']:.0f} 毫秒")
        for w in x["wrong"]:
            print("    ✗", w)
        if verbose:
            for t in x["results"]:
                print(f"    · {t['task']}：{t['baseline_rounds']} → {t['lane_rounds']} 轮")
                for line in t["log"]:
                    print("        ", line)
    for p in block.get("picks", []):
        flag = "接" if p["accepted"] else "不接"
        print(f"    小模型：找「{p['target']}」→「{p['best']}」把握 {p['confidence']:.2f}（{flag}），{p['ms']:.0f} 毫秒，{p['prompt_tokens']} token")

show(report["rules"])
for block in report.get("models", []):
    show(block)
print("报告：", sys.argv[1])
PY
