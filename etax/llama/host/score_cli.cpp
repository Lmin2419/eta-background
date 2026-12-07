// SPDX-License-Identifier: GPL-3.0-or-later
// 开发机自测：同一组候选分别用「分支合批」和「逐 token 直接算」两种办法打分，结果应一致；顺带看耗时。
// 用法：score_cli <model.gguf> [threads]
#include "../pxp_scorer.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

static const char * kPrefix =
    "<|im_start|>system\n"
    "你在帮用户操作安卓手机。下面给出任务和当前屏幕的元素表（编号 文字 [标志]，c=可点 s=可滑 e=可输入 k=已开 u=未开）。"
    "表里 01 是返回上一页，02 是往下滑，03 是往上滑。只回答下一步要选的两位编号。<|im_end|>\n";

static std::string user_turn(const std::string & task) {
    return "<|im_start|>user\n任务：" + task +
        "\n屏幕：com.android.settings\n"
        "01 返回上一页\n02 往下滑\n03 往上滑\n"
        "04 设置\n05 搜索设置项 [c]\n06 WLAN [c]\n07 蓝牙 [c]\n08 移动网络 [c]\n09 显示与亮度 [c]\n10 声音与振动 [c]\n"
        "11 通知与状态栏 [c]\n12 应用 [c]\n13 电池 [c]\n14 安全 [c]\n15 隐私 [c]\n"
        "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
}

int main(int argc, char ** argv) {
    if (argc < 2) { std::fprintf(stderr, "usage: %s model.gguf [threads]\n", argv[0]); return 2; }
    pxp::LoadOptions options;
    if (argc > 2) options.n_threads = std::atoi(argv[2]);
    std::string error;
    pxp::Scorer * scorer = pxp::Scorer::load(argv[1], options, error);
    if (scorer == nullptr) { std::fprintf(stderr, "load failed: %s\n", error.c_str()); return 1; }
    std::printf("%s\n", scorer->describe().c_str());

    // 定宽两位编号：每个候选正好两个 token，分支只有「第一位数字」那几条。
    std::vector<std::string> labels;
    for (int i = 1; i <= 15; ++i) labels.push_back((i < 10 ? "0" : "") + std::to_string(i));
    const std::vector<std::string> & candidates = labels;

    int failures = 0;
    for (const std::string task : {"打开深色模式", "把蓝牙关掉", "看看电池还剩多少"}) {
        const std::string rest = user_turn(task);
        for (int round = 0; round < 2; ++round) {
            const pxp::ScoreResult result = scorer->score(kPrefix, rest, candidates);
            if (!result.error.empty()) { std::fprintf(stderr, "score failed: %s\n", result.error.c_str()); return 1; }
            size_t best = 0;
            for (size_t i = 1; i < candidates.size(); ++i) if (result.logprob[i] > result.logprob[best]) best = i;
            std::printf("[%s #%d] best=%s p=%.3f prompt=%d reused=%d branches=%d branch_tokens=%d prefill=%.0fms branch=%.0fms total=%.0fms\n",
                task.c_str(), round, labels[best].c_str(), std::exp(result.logprob[best]), result.prompt_tokens,
                result.reused_tokens, result.branches, result.branch_tokens, result.prefill_ms, result.branch_ms, result.total_ms);
            if (round == 1) continue;
            // 逐 token 核对：把候选前面的部分直接接在提示后面，只看下一个 token。
            double worst = 0;
            for (size_t i = 0; i < candidates.size(); ++i) {
                const std::string & label = labels[i];
                double expected = 0;
                for (size_t j = 0; j < label.size(); ++j) {
                    const std::string next(1, label[j]);
                    const pxp::ScoreResult step = scorer->score(kPrefix, rest + label.substr(0, j), {next});
                    if (!step.error.empty() || step.tokens[0] != 1) { std::fprintf(stderr, "step failed\n"); return 1; }
                    expected += step.logprob[0];
                }
                const double diff = std::fabs(expected - result.logprob[i]);
                worst = std::max(worst, diff);
                if (diff > 0.2) {
                    ++failures;
                    std::printf("  MISMATCH %s batched=%.4f direct=%.4f\n", label.c_str(), result.logprob[i], expected);
                }
            }
            std::printf("  worst diff %.4f\n", worst);
        }
    }
    delete scorer;
    std::printf(failures == 0 ? "OK\n" : "FAILED %d\n", failures);
    return failures == 0 ? 0 : 1;
}
