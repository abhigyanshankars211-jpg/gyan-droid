#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <algorithm>
#include "llama.h"

static std::once_flag g_backend_once;

struct GyanSession {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    llama_sampler * sampler = nullptr;
    const llama_vocab * vocab = nullptr;
    std::mutex mutex;
    ~GyanSession() {
        if (sampler) llama_sampler_free(sampler);
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};

extern "C" JNIEXPORT jlong JNICALL
Java_com_mobilerun_portal_gyan_agent_LocalLlmRuntime_nativeCreate(JNIEnv * env, jobject, jstring path, jint contextSize) {
    std::call_once(g_backend_once, [] { llama_backend_init(); });
    const char * modelPath = env->GetStringUTFChars(path, nullptr);
    llama_model_params modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(modelPath, modelParams);
    env->ReleaseStringUTFChars(path, modelPath);
    if (!model) return 0;
    llama_context_params contextParams = llama_context_default_params();
    contextParams.n_ctx = static_cast<uint32_t>(contextSize > 0 ? contextSize : 2048);
    contextParams.n_batch = 512;
    contextParams.n_threads = 4;
    contextParams.n_threads_batch = 4;
    llama_context * context = llama_init_from_model(model, contextParams);
    if (!context) { llama_model_free(model); return 0; }
    auto * session = new GyanSession();
    session->model = model;
    session->context = context;
    session->vocab = llama_model_get_vocab(model);
    session->sampler = llama_sampler_init_greedy();
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mobilerun_portal_gyan_agent_LocalLlmRuntime_nativeGenerate(JNIEnv * env, jobject, jlong handle, jstring prompt, jint maxTokens) {
    auto * session = reinterpret_cast<GyanSession *>(handle);
    if (!session || !session->context || !session->vocab) return env->NewStringUTF("Local model is not loaded.");
    const char * raw = env->GetStringUTFChars(prompt, nullptr);
    std::string text = "<|im_start|>system\\nYou are Gyan AI, a helpful Android assistant. Reply in the same language as the user. Never claim to have performed a device action.<|im_end|>\\n<|im_start|>user\\n" + std::string(raw) + "\\n<|im_end|>\\n<|im_start|>assistant\\n<think>\\n\\n</think>\\n";
    env->ReleaseStringUTFChars(prompt, raw);
    std::lock_guard<std::mutex> guard(session->mutex);
    llama_memory_clear(llama_get_memory(session->context), true);
    std::vector<llama_token> tokens(text.size() + 16);
    int32_t count = llama_tokenize(session->vocab, text.c_str(), static_cast<int32_t>(text.size()), tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    if (count < 0) { tokens.resize(static_cast<size_t>(-count)); count = llama_tokenize(session->vocab, text.c_str(), static_cast<int32_t>(text.size()), tokens.data(), static_cast<int32_t>(tokens.size()), true, false); }
    if (count <= 0) return env->NewStringUTF("Unable to tokenize prompt.");
    tokens.resize(static_cast<size_t>(count));
    llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()));
    if (llama_decode(session->context, batch) != 0) return env->NewStringUTF("Prompt evaluation failed.");
    std::string output;
    const int limit = maxTokens > 0 ? std::min(maxTokens, 512) : 192;
    for (int i = 0; i < limit; ++i) {
        const llama_token token = llama_sampler_sample(session->sampler, session->context, -1);
        if (llama_vocab_is_eog(session->vocab, token)) break;
        char piece[256];
        const int pieceSize = llama_token_to_piece(session->vocab, token, piece, sizeof(piece), 0, true);
        if (pieceSize > 0) output.append(piece, static_cast<size_t>(pieceSize));
        llama_sampler_accept(session->sampler, token);
        batch = llama_batch_get_one(const_cast<llama_token *>(&token), 1);
        if (llama_decode(session->context, batch) != 0) break;
    }
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_mobilerun_portal_gyan_agent_LocalLlmRuntime_nativeDestroy(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<GyanSession *>(handle);
}
