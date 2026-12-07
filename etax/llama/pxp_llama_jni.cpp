// SPDX-License-Identifier: GPL-3.0-or-later
// JNI 入口：io.github.mangi.eta.agent.fastlane.LocalScorerNative。文字一律由 Kotlin 转成 UTF-8 字节再传进来。
#include <jni.h>

#include <string>
#include <vector>

#include "pxp_scorer.h"

namespace {

std::string bytes(JNIEnv * env, jbyteArray array) {
    if (array == nullptr) return {};
    const jsize size = env->GetArrayLength(array);
    std::string out(size_t(size), '\0');
    if (size > 0) env->GetByteArrayRegion(array, 0, size, reinterpret_cast<jbyte *>(out.data()));
    return out;
}

void fail(JNIEnv * env, const std::string & code) {
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (type != nullptr) env->ThrowNew(type, code.c_str());
}

pxp::Scorer * scorer(jlong handle) { return reinterpret_cast<pxp::Scorer *>(handle); }

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_io_github_mangi_eta_agent_fastlane_LocalScorerNative_nativeLoad(
        JNIEnv * env, jclass, jbyteArray path, jint n_ctx, jint n_threads, jint n_branches) {
    pxp::LoadOptions options;
    options.n_ctx = n_ctx;
    options.n_threads = n_threads;
    options.n_branches = n_branches;
    std::string error;
    pxp::Scorer * loaded = pxp::Scorer::load(bytes(env, path), options, error);
    if (loaded == nullptr) { fail(env, error.empty() ? "LOAD_FAILED" : error); return 0; }
    return reinterpret_cast<jlong>(loaded);
}

JNIEXPORT void JNICALL
Java_io_github_mangi_eta_agent_fastlane_LocalScorerNative_nativeFree(JNIEnv *, jclass, jlong handle) {
    delete scorer(handle);
}

JNIEXPORT jstring JNICALL
Java_io_github_mangi_eta_agent_fastlane_LocalScorerNative_nativeDescribe(JNIEnv * env, jclass, jlong handle) {
    if (handle == 0) return env->NewStringUTF("");
    return env->NewStringUTF(scorer(handle)->describe().c_str());
}

JNIEXPORT jint JNICALL
Java_io_github_mangi_eta_agent_fastlane_LocalScorerNative_nativeCountTokens(JNIEnv * env, jclass, jlong handle, jbyteArray text) {
    if (handle == 0) return 0;
    return scorer(handle)->count_tokens(bytes(env, text));
}

// 返回 [各候选对数概率…, 各候选 token 数…, 提示 token, 复用 token, 分支 token, 分支数, 提示耗时, 分支耗时, 总耗时]。
JNIEXPORT jfloatArray JNICALL
Java_io_github_mangi_eta_agent_fastlane_LocalScorerNative_nativeScore(
        JNIEnv * env, jclass, jlong handle, jbyteArray prefix, jbyteArray rest, jobjectArray candidates) {
    if (handle == 0) { fail(env, "NOT_LOADED"); return nullptr; }
    const jsize count = candidates == nullptr ? 0 : env->GetArrayLength(candidates);
    std::vector<std::string> options;
    options.reserve(size_t(count));
    for (jsize i = 0; i < count; ++i) {
        auto item = static_cast<jbyteArray>(env->GetObjectArrayElement(candidates, i));
        options.push_back(bytes(env, item));
        env->DeleteLocalRef(item);
    }
    const pxp::ScoreResult result = scorer(handle)->score(bytes(env, prefix), bytes(env, rest), options);
    if (!result.error.empty()) { fail(env, result.error); return nullptr; }
    std::vector<jfloat> out;
    out.reserve(options.size() * 2 + 7);
    for (float value : result.logprob) out.push_back(value);
    for (int value : result.tokens) out.push_back(jfloat(value));
    out.push_back(jfloat(result.prompt_tokens));
    out.push_back(jfloat(result.reused_tokens));
    out.push_back(jfloat(result.branch_tokens));
    out.push_back(jfloat(result.branches));
    out.push_back(jfloat(result.prefill_ms));
    out.push_back(jfloat(result.branch_ms));
    out.push_back(jfloat(result.total_ms));
    jfloatArray array = env->NewFloatArray(jsize(out.size()));
    if (array != nullptr) env->SetFloatArrayRegion(array, 0, jsize(out.size()), out.data());
    return array;
}

}  // extern "C"
