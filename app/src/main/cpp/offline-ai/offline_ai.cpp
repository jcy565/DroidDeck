#include <jni.h>
#include <llama.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
std::mutex inference_mutex;
std::once_flag backend_once;
std::atomic<bool> cancelled{false};

std::string read_bytes(JNIEnv* env, jbyteArray bytes) {
    if (!bytes) throw std::runtime_error("Missing input");
    std::string result(env->GetArrayLength(bytes), '\0');
    env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(result.size()),
                            reinterpret_cast<jbyte*>(result.data()));
    if (env->ExceptionCheck()) throw std::runtime_error("Cannot read input");
    return result;
}

std::string infer(const std::string& path, const std::string& prompt) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    std::call_once(backend_once, [] { llama_backend_init(); });
    using Clock = std::chrono::steady_clock;
    auto deadline = Clock::now() + std::chrono::seconds(180);
    if (cancelled.load()) throw std::runtime_error("Inference cancelled");
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.progress_callback = [](float, void*) -> bool { return !cancelled.load(); };
    mp.progress_callback_user_data = nullptr;
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model(
        llama_model_load_from_file(path.c_str(), mp), llama_model_free);
    if (!model || cancelled.load()) throw std::runtime_error("Model load failed or cancelled");
    const auto* vocab = llama_model_get_vocab(model.get());

    constexpr int max_prompt = 3072;
    constexpr int max_output = 384;
    constexpr int batch_size = 256;
    std::vector<llama_token> tokens(max_prompt);
    const int n = llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()),
                                 tokens.data(), max_prompt, false, true);
    if (n <= 0 || n > max_prompt) throw std::runtime_error("Input too long; shorten the excerpt");
    auto cp = llama_context_default_params();
    cp.n_ctx = 4096;
    cp.n_batch = batch_size;
    cp.n_ubatch = batch_size;
    cp.n_threads = 4;
    cp.n_threads_batch = 4;
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx(
        llama_init_from_model(model.get(), cp), llama_free);
    if (!ctx) throw std::runtime_error("Cannot initialize inference context");
    llama_set_abort_callback(ctx.get(), [](void* data) -> bool {
        return cancelled.load() || Clock::now() >= *static_cast<Clock::time_point*>(data);
    }, &deadline);
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
        llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    if (!sampler) throw std::runtime_error("Cannot initialize sampler");
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());

    for (int offset = 0; offset < n; offset += batch_size) {
        if (cancelled.load()) throw std::runtime_error("Inference cancelled");
        const int count = std::min(batch_size, n - offset);
        if (llama_decode(ctx.get(), llama_batch_get_one(tokens.data() + offset, count)) != 0)
            throw std::runtime_error("Prompt evaluation failed");
    }

    std::string result;
    for (int i = 0; i < max_output; ++i) {
        if (cancelled.load() || Clock::now() >= deadline) throw std::runtime_error("Offline inference cancelled or timed out");
        llama_token token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
        if (llama_vocab_is_eog(vocab, token)) break;
        char small[256];
        int len = llama_token_to_piece(vocab, token, small, sizeof(small), 0, false);
        if (len >= 0) {
            result.append(small, len);
        } else {
            std::vector<char> large(-len);
            len = llama_token_to_piece(vocab, token, large.data(), static_cast<int32_t>(large.size()), 0, false);
            if (len < 0) throw std::runtime_error("Token conversion failed");
            result.append(large.data(), len);
        }
        if (llama_decode(ctx.get(), llama_batch_get_one(&token, 1)) != 0)
            throw std::runtime_error("Generation failed");
    }
    if (cancelled.load() || Clock::now() >= deadline) throw std::runtime_error("Offline inference cancelled or timed out");
    return result;
}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_droiddeck_launcher_files_OfflineAi_generate(JNIEnv* env, jobject,
                                                     jbyteArray path, jbyteArray prompt) {
    try {
        const auto result = infer(read_bytes(env, path), read_bytes(env, prompt));
        auto bytes = env->NewByteArray(static_cast<jsize>(result.size()));
        if (bytes) env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(result.size()),
                                           reinterpret_cast<const jbyte*>(result.data()));
        return bytes;
    } catch (const std::exception& e) {
        if (!env->ExceptionCheck()) {
            auto cls = env->FindClass("java/lang/IllegalStateException");
            if (cls) env->ThrowNew(cls, e.what());
        }
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_droiddeck_launcher_files_OfflineAi_setNativeCancelled(JNIEnv*, jobject, jboolean value) {
    cancelled.store(value == JNI_TRUE);
}
