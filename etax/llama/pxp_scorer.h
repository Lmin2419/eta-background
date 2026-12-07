// SPDX-License-Identifier: GPL-3.0-or-later
// 22 号方案「快手层」：本地小模型只做选择题——读入提示，比较每个候选答案的概率，不逐字生成。
#pragma once

#include <cstdint>
#include <string>
#include <vector>

struct llama_model;
struct llama_context;
struct llama_vocab;
struct llama_batch_ext;

namespace pxp {

struct LoadOptions {
    int n_ctx = 4096;
    int n_threads = 4;
    // 同时打分的分支数上限（另加 1 条放提示）。混合 / 循环结构的模型每条分支各占一份状态内存。
    int n_branches = 8;
};

struct ScoreResult {
    std::vector<float> logprob;   // 每个候选：各 token 对数概率之和；空候选为 -inf
    std::vector<int> tokens;      // 每个候选的 token 数
    int prompt_tokens = 0;        // 前缀 + 本步内容
    int reused_tokens = 0;        // 前缀命中缓存、没有重算的 token
    int branch_tokens = 0;        // 候选分支一共算了多少 token
    int branches = 0;
    double prefill_ms = 0;        // 前缀（未命中时）+ 本步内容
    double branch_ms = 0;
    double total_ms = 0;
    std::string error;
};

class Scorer {
public:
    static Scorer * load(const std::string & path, const LoadOptions & options, std::string & error);
    ~Scorer();

    // prefix：每步都一样的部分（系统说明），算一次后缓存；rest：本步内容，以助手开头结束；
    // candidates：候选答案原文，各自以结束标记收尾，区分「1」和「12」。
    ScoreResult score(const std::string & prefix, const std::string & rest, const std::vector<std::string> & candidates);

    std::string describe() const;
    int count_tokens(const std::string & text) const;

private:
    Scorer() = default;
    std::vector<int32_t> tokenize(const std::string & text, bool add_special) const;
    bool decode(const std::vector<int32_t> & tokens, int pos0, bool want_last, std::string & error);
    bool restore_prefix(const std::vector<int32_t> & prefix, ScoreResult & result);

    llama_model * model_ = nullptr;
    llama_context * ctx_ = nullptr;
    const llama_vocab * vocab_ = nullptr;
    llama_batch_ext * batch_ = nullptr;
    int n_vocab_ = 0;
    int n_ctx_ = 0;
    int n_batch_ = 0;
    int n_branches_ = 0;
    bool attention_only_ = true;
    std::vector<int32_t> cached_prefix_;
    std::vector<uint8_t> prefix_state_;
};

}  // namespace pxp
