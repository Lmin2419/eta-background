// SPDX-License-Identifier: GPL-3.0-or-later
#include "pxp_scorer.h"

#include "llama.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <limits>
#include <map>
#include <mutex>

#ifdef __ANDROID__
#include <android/log.h>
#endif

namespace pxp {
namespace {

using clock_type = std::chrono::steady_clock;

double ms_since(clock_type::time_point start) {
    return std::chrono::duration<double, std::milli>(clock_type::now() - start).count();
}

// 只留警告和错误；模型路径之类不会出现在这一级。
void log_callback(ggml_log_level level, const char * text, void *) {
    if (level < GGML_LOG_LEVEL_WARN || text == nullptr) return;
#ifdef __ANDROID__
    __android_log_print(level == GGML_LOG_LEVEL_ERROR ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, "pxpllama", "%s", text);
#else
    std::fputs(text, stderr);
#endif
}

void init_backend() {
    static std::once_flag once;
    std::call_once(once, [] {
        llama_log_set(log_callback, nullptr);
        llama_backend_init();
    });
}

float log_sum_exp(const float * row, int n) {
    float max = -std::numeric_limits<float>::infinity();
    for (int i = 0; i < n; ++i) max = std::max(max, row[i]);
    double sum = 0;
    for (int i = 0; i < n; ++i) sum += std::exp(double(row[i] - max));
    return max + float(std::log(sum));
}

bool starts_with(const std::vector<int32_t> & value, const std::vector<int32_t> & prefix) {
    return prefix.size() <= value.size() && std::equal(prefix.begin(), prefix.end(), value.begin());
}

}  // namespace

Scorer * Scorer::load(const std::string & path, const LoadOptions & options, std::string & error) {
    init_backend();
    auto model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(path.c_str(), model_params);
    if (model == nullptr) { error = "MODEL_LOAD_FAILED"; return nullptr; }

    auto ctx_params = llama_context_default_params();
    ctx_params.n_ctx = uint32_t(std::max(512, options.n_ctx));
    ctx_params.n_batch = 512;
    ctx_params.n_ubatch = 512;
    ctx_params.n_seq_max = uint32_t(std::clamp(options.n_branches, 1, 32) + 1);
    ctx_params.n_threads = std::max(1, options.n_threads);
    ctx_params.n_threads_batch = std::max(1, options.n_threads);
    // 各候选分支复制同一段提示：统一缓冲区里复制只改元数据，不搬数据。
    ctx_params.kv_unified = true;
    ctx_params.no_perf = true;
    llama_context * ctx = llama_init_from_model(model, ctx_params);
    if (ctx == nullptr) { llama_model_free(model); error = "CONTEXT_INIT_FAILED"; return nullptr; }

    auto * scorer = new Scorer();
    scorer->model_ = model;
    scorer->ctx_ = ctx;
    scorer->vocab_ = llama_model_get_vocab(model);
    scorer->n_vocab_ = llama_vocab_n_tokens(scorer->vocab_);
    scorer->n_ctx_ = int(llama_n_ctx(ctx));
    scorer->n_batch_ = int(llama_n_batch(ctx));
    scorer->n_branches_ = int(ctx_params.n_seq_max) - 1;
    scorer->attention_only_ = !llama_model_is_recurrent(model) && !llama_model_is_hybrid(model);
    scorer->batch_ = llama_batch_ext_init(ctx);
    if (scorer->batch_ == nullptr) { delete scorer; error = "BATCH_INIT_FAILED"; return nullptr; }
    return scorer;
}

Scorer::~Scorer() {
    if (batch_ != nullptr) llama_batch_ext_free(batch_);
    if (ctx_ != nullptr) llama_free(ctx_);
    if (model_ != nullptr) llama_model_free(model_);
}

std::vector<int32_t> Scorer::tokenize(const std::string & text, bool add_special) const {
    std::vector<int32_t> tokens(text.size() + 8);
    int n = llama_tokenize(vocab_, text.data(), int32_t(text.size()), tokens.data(), int32_t(tokens.size()), add_special, true);
    if (n < 0 && n != std::numeric_limits<int32_t>::min()) {
        tokens.resize(size_t(-n));
        n = llama_tokenize(vocab_, text.data(), int32_t(text.size()), tokens.data(), int32_t(tokens.size()), add_special, true);
    }
    tokens.resize(size_t(std::max(0, n)));
    return tokens;
}

int Scorer::count_tokens(const std::string & text) const { return int(tokenize(text, false).size()); }

std::string Scorer::describe() const {
    char desc[128] = {0};
    llama_model_desc(model_, desc, sizeof(desc));
    char line[256];
    std::snprintf(line, sizeof(line), "%s|params=%llu|bytes=%llu|ctx=%d|branches=%d|hybrid=%d", desc,
        (unsigned long long) llama_model_n_params(model_), (unsigned long long) llama_model_size(model_),
        n_ctx_, n_branches_, attention_only_ ? 0 : 1);
    return line;
}

bool Scorer::decode(const std::vector<int32_t> & tokens, int pos0, bool want_last, std::string & error) {
    for (size_t start = 0; start < tokens.size(); start += size_t(n_batch_)) {
        const size_t end = std::min(tokens.size(), start + size_t(n_batch_));
        llama_batch_ext_clear(batch_);
        for (size_t i = start; i < end; ++i) {
            const int32_t idx = llama_batch_ext_add_token(batch_, 0, tokens[i]);
            if (idx < 0) { error = "BATCH_ADD_FAILED"; return false; }
            const llama_pos pos = llama_pos(pos0 + int(i));
            llama_batch_ext_set_pos(batch_, idx, &pos);
            if (want_last && i + 1 == tokens.size()) llama_batch_ext_set_output_logits(batch_, idx, true);
        }
        const int32_t code = llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch_);
        if (code != 0) { error = "DECODE_FAILED_" + std::to_string(code); return false; }
    }
    return true;
}

bool Scorer::restore_prefix(const std::vector<int32_t> & prefix, ScoreResult & result) {
    llama_memory_t mem = llama_get_memory(ctx_);
    for (int s = 1; s <= n_branches_; ++s) llama_memory_seq_rm(mem, s, -1, -1);
    const int n_prefix = int(prefix.size());
    if (!cached_prefix_.empty() && prefix == cached_prefix_) {
        // 纯注意力模型直接截掉上一步的内容；混合结构不能截半段，从快照恢复。
        if (attention_only_ && llama_memory_seq_rm(mem, 0, n_prefix, -1)) { result.reused_tokens = n_prefix; return true; }
        if (!prefix_state_.empty()) {
            llama_memory_seq_rm(mem, 0, -1, -1);
            if (llama_state_seq_set_data_ext(ctx_, prefix_state_.data(), prefix_state_.size(), 0, 0) > 0) {
                result.reused_tokens = n_prefix;
                return true;
            }
        }
    }
    llama_memory_clear(mem, true);
    cached_prefix_.clear();
    prefix_state_.clear();
    if (!prefix.empty() && !decode(prefix, 0, false, result.error)) return false;
    cached_prefix_ = prefix;
    if (!attention_only_ && !prefix.empty()) {
        prefix_state_.resize(llama_state_seq_get_size_ext(ctx_, 0, 0));
        const size_t written = llama_state_seq_get_data_ext(ctx_, prefix_state_.data(), prefix_state_.size(), 0, 0);
        if (written == 0) prefix_state_.clear(); else prefix_state_.resize(written);
    }
    return true;
}

ScoreResult Scorer::score(const std::string & prefix, const std::string & rest, const std::vector<std::string> & candidates) {
    ScoreResult result;
    const auto started = clock_type::now();
    const float negative_infinity = -std::numeric_limits<float>::infinity();
    result.logprob.assign(candidates.size(), negative_infinity);
    result.tokens.assign(candidates.size(), 0);

    const std::vector<int32_t> prefix_tokens = tokenize(prefix, true);
    const std::vector<int32_t> rest_tokens = tokenize(rest, false);
    std::vector<std::vector<int32_t>> options;
    options.reserve(candidates.size());
    size_t longest = 0;
    for (size_t i = 0; i < candidates.size(); ++i) {
        options.push_back(tokenize(candidates[i], false));
        result.tokens[i] = int(options.back().size());
        longest = std::max(longest, options.back().size());
    }
    const int n_prefix = int(prefix_tokens.size());
    const int n_rest = int(rest_tokens.size());
    result.prompt_tokens = n_prefix + n_rest;
    if (n_rest == 0) { result.error = "EMPTY_PROMPT"; return result; }
    if (n_prefix + n_rest + int(longest) + 1 > n_ctx_) { result.error = "PROMPT_TOO_LONG"; return result; }

    // 1) 提示：前缀命中缓存就不重算，本步内容只要最后一个位置的分布。
    const auto prefill_started = clock_type::now();
    if (!restore_prefix(prefix_tokens, result)) return result;
    if (!decode(rest_tokens, n_prefix, true, result.error)) return result;
    const float * last = llama_get_logits_ith(ctx_, -1);
    if (last == nullptr) { result.error = "NO_LOGITS"; return result; }
    const std::vector<float> root(last, last + n_vocab_);
    const float root_lse = log_sum_exp(root.data(), n_vocab_);
    result.prefill_ms = ms_since(prefill_started);

    for (size_t i = 0; i < options.size(); ++i) {
        const auto & tokens = options[i];
        if (tokens.empty() || tokens[0] < 0 || tokens[0] >= n_vocab_) continue;
        result.logprob[i] = root[size_t(tokens[0])] - root_lse;
    }

    // 2) 分支：每个候选除最后一个 token 外的前缀都要一次前向。共用前缀的候选合进同一条分支
    //    （「1」「10」「11」都走「1 1」这条），每条分支复制提示后放进同一批一起算。
    std::vector<std::vector<int32_t>> needed;
    for (const auto & tokens : options) {
        if (tokens.size() >= 2) needed.emplace_back(tokens.begin(), tokens.end() - 1);
    }
    std::sort(needed.begin(), needed.end());
    needed.erase(std::unique(needed.begin(), needed.end()), needed.end());
    std::vector<std::vector<int32_t>> branches;
    for (size_t i = 0; i < needed.size(); ++i) {
        bool dominated = false;
        for (size_t j = 0; j < needed.size() && !dominated; ++j) {
            dominated = j != i && needed[j].size() > needed[i].size() && starts_with(needed[j], needed[i]);
        }
        if (!dominated) branches.push_back(needed[i]);
    }
    std::vector<int> branch_of(options.size(), -1);
    for (size_t i = 0; i < options.size(); ++i) {
        if (options[i].size() < 2) continue;
        const std::vector<int32_t> head(options[i].begin(), options[i].end() - 1);
        for (size_t b = 0; b < branches.size(); ++b) {
            if (starts_with(branches[b], head)) { branch_of[i] = int(b); break; }
        }
    }
    result.branches = int(branches.size());

    const auto branch_started = clock_type::now();
    llama_memory_t mem = llama_get_memory(ctx_);
    const int base = n_prefix + n_rest;
    size_t next = 0;
    while (next < branches.size()) {
        // 一组：分支数不超过上限，token 数不超过一批。
        size_t end = next;
        int group_tokens = 0;
        while (end < branches.size() && int(end - next) < n_branches_ &&
               (end == next || group_tokens + int(branches[end].size()) <= n_batch_)) {
            group_tokens += int(branches[end].size());
            ++end;
        }
        llama_batch_ext_clear(batch_);
        std::vector<std::vector<int32_t>> batch_index(end - next);
        for (size_t b = next; b < end; ++b) {
            const llama_seq_id seq = llama_seq_id(b - next + 1);
            llama_memory_seq_rm(mem, seq, -1, -1);
            llama_memory_seq_cp(mem, 0, seq, -1, -1);
            for (size_t j = 0; j < branches[b].size(); ++j) {
                const int32_t idx = llama_batch_ext_add_token(batch_, seq, branches[b][j]);
                if (idx < 0) { result.error = "BATCH_ADD_FAILED"; return result; }
                const llama_pos pos = llama_pos(base + int(j));
                llama_batch_ext_set_pos(batch_, idx, &pos);
                llama_batch_ext_set_output_logits(batch_, idx, true);
                batch_index[b - next].push_back(idx);
            }
        }
        const int32_t code = llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch_);
        if (code != 0) { result.error = "DECODE_FAILED_" + std::to_string(code); return result; }
        result.branch_tokens += group_tokens;

        std::map<int32_t, float> lse_cache;
        for (size_t i = 0; i < options.size(); ++i) {
            const int b = branch_of[i];
            if (b < int(next) || b >= int(end) || !std::isfinite(result.logprob[i])) continue;
            float total = result.logprob[i];
            for (size_t j = 1; j < options[i].size(); ++j) {
                const int32_t idx = batch_index[size_t(b) - next][j - 1];
                const float * row = llama_get_logits_ith(ctx_, idx);
                const int32_t token = options[i][j];
                if (row == nullptr || token < 0 || token >= n_vocab_) { total = negative_infinity; break; }
                auto cached = lse_cache.find(idx);
                if (cached == lse_cache.end()) cached = lse_cache.emplace(idx, log_sum_exp(row, n_vocab_)).first;
                total += row[token] - cached->second;
            }
            result.logprob[i] = total;
        }
        for (size_t b = next; b < end; ++b) llama_memory_seq_rm(mem, llama_seq_id(b - next + 1), -1, -1);
        next = end;
    }
    result.branch_ms = ms_since(branch_started);
    result.total_ms = ms_since(started);
    return result;
}

}  // namespace pxp
