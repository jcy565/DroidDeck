#include <jni.h>
#include <llama.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <string_view>
#include <vector>
#include <cstdio>
#include <cstdint>
#include <thread>

namespace {
std::mutex inference_mutex;
std::once_flag backend_once;
std::atomic<bool> cancelled{false};
std::atomic<int64_t> last_peak_rss{0};
constexpr int64_t rss_budget = 4000000000LL;
constexpr std::string_view low_memory_file = "13e6af49c47760a4f05cb438ca6d0828ff351f937e9f3fd78ae87a54b23c67d8.gguf";
constexpr bool low_memory_weights(std::string_view path) {
    const auto slash = path.find_last_of('/');
    return path.substr(slash == std::string_view::npos ? 0 : slash + 1) == low_memory_file;
}
static_assert(low_memory_weights(low_memory_file));
static_assert(!low_memory_weights("unrelated.gguf"));

// Restrict format only, never suggest or hard-code an INI section, key or value.
constexpr const char* edit_probe_grammar = R"gbnf(root ::= ws "{" ws "\"section\"" ws ":" ws ident ws "," ws "\"updates\"" ws ":" ws "{" ws (pair (ws "," ws pair)*)? ws "}" ws "}"
ident ::= "\"" [A-Za-z0-9_-]+ "\""
value ::= "\"" [A-Za-z0-9_. +-]* "\""
pair ::= ident ws ":" ws value
ws ::= [ \t\r\n]*
)gbnf";


// Syntax constraint only: the actual model still selects an ID and a value.
// Kotlin independently rejects non-offered IDs, types, values or unsafe plans.
constexpr const char* graphics_review_grammar = R"gbnf(root ::= ws "{" ws "\"changes\"" ws ":" ws "[" ws (entry (ws "," ws entry){0,2})? ws "]" ws "}" ws
entry ::= "{" ws "\"id\"" ws ":" ws id ws "," ws "\"value\"" ws ":" ws scalar ws "," ws "\"reason\"" ws ":" ws reason ws "}"
id ::= [1-9] [0-9]*
scalar ::= "\"" ("true" | "false" | "on" | "off" | "yes" | "no" | [0-9]+ ("." [0-9]+)?) "\""
reason ::= "\"" character{1,24} "\""
character ::= [^"\\\x00-\x1f] | "\\" ["\\/bfnrt] | "\\u" hex hex hex hex
hex ::= [0-9a-fA-F]
ws ::= [ \t\r\n]*
)gbnf";

// Preserve the caller's input and full output allowance; fit only unused KV capacity.
constexpr int fitted_context(int requested, int prompt_tokens, int output_tokens) {
    const int room = prompt_tokens + output_tokens + 32;
    if (room <= 1024) return std::min(requested, 1024);
    if (room <= 2048) return std::min(requested, 2048);
    return requested;
}
static_assert(fitted_context(4096, 608, 384) == 1024);
static_assert(fitted_context(4096, 609, 384) == 2048);
static_assert(fitted_context(4096, 1633, 384) == 4096);
static_assert(fitted_context(1024, 400, 384) == 1024);

int64_t current_rss() {
    auto* file = std::fopen("/proc/self/status", "r");
    if (!file) return -1;
    char line[256];
    long long kb = -1;
    while (std::fgets(line, sizeof(line), file)) {
        if (std::sscanf(line, "VmRSS: %lld kB", &kb) == 1) break;
    }
    std::fclose(file);
    return kb < 0 ? -1 : kb * 1024;
}

// RSS measures the isolated AI worker process. Polling is a guard, not an OS hard limit.
class MemoryGuard {
    std::atomic<bool> stop{false};
    std::atomic<bool> exceeded{false};
    std::atomic<int64_t> peak{0};
    std::thread watcher;
public:
    void sample() {
        const auto rss = current_rss();
        if (rss < 0 || rss >= rss_budget) exceeded.store(true);
        auto old = peak.load();
        while (rss > old && !peak.compare_exchange_weak(old, rss)) {}
    }
    MemoryGuard() {
        last_peak_rss.store(0);
        sample();
        watcher = std::thread([this] {
            while (!stop.load()) {
                sample();
                std::this_thread::sleep_for(std::chrono::milliseconds(50));
            }
        });
    }
    bool failed() const { return exceeded.load(); }
    void check() {
        sample();
        last_peak_rss.store(peak.load());
        if (failed()) throw std::runtime_error("AI memory budget exceeded or RSS unavailable");
    }
    ~MemoryGuard() {
        stop.store(true);
        watcher.join();
        last_peak_rss.store(peak.load());
    }
};

std::string read_bytes(JNIEnv* env, jbyteArray bytes) {
    if (!bytes) throw std::runtime_error("Missing input");
    std::string result(env->GetArrayLength(bytes), '\0');
    env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(result.size()),
                            reinterpret_cast<jbyte*>(result.data()));
    if (env->ExceptionCheck()) throw std::runtime_error("Cannot read input");
    return result;
}

constexpr std::string_view edit_marker = "<|im_start|>system\nDROIDDECK_VERIFY_EDIT\n";
constexpr bool is_edit_probe(bool verification, std::string_view prompt) {
    return verification && prompt.substr(0, edit_marker.size()) == edit_marker;
}
constexpr std::string_view count_marker = "<|im_start|>system\nDROIDDECK_VERIFY_COUNT\n";
constexpr bool is_count_probe(bool verification, std::string_view prompt) {
    return verification && prompt.substr(0, count_marker.size()) == count_marker;
}
constexpr int output_limit(bool selection, bool probe) {
    return selection ? 4 : probe ? 48 : 384;
}
static_assert(output_limit(false, is_edit_probe(true, edit_marker)) == 48);
static_assert(output_limit(false, is_edit_probe(false, edit_marker)) == 384);
static_assert(output_limit(false, is_edit_probe(true, "<|im_start|>system\nDROIDDECK_TRANSLATION_LINE\n")) == 384);
static_assert(output_limit(false, is_edit_probe(true, "data <|im_start|>system\nDROIDDECK_VERIFY_EDIT\n")) == 384);
static_assert(output_limit(true, false) == 4);
static_assert(output_limit(false, is_count_probe(true, count_marker)) == 48);
static_assert(output_limit(false, is_count_probe(false, count_marker)) == 384);
static_assert(output_limit(false, is_count_probe(true, "<|im_start|>system\nDROIDDECK_TRANSLATION_LINE\n")) == 384);
static_assert(output_limit(false, is_count_probe(true, "data <|im_start|>system\nDROIDDECK_VERIFY_COUNT\n")) == 384);

// For the small edit probe only: stop at a complete object, not after asking
// the model for an extra end token. Kotlin still parses and validates the edit.
bool complete_probe_object(const std::string& s) {
    const auto first = s.find_first_not_of(" \t\r\n");
    if (first == std::string::npos || s[first] != '{') return false;
    unsigned depth = 0;
    bool quoted = false, escaped = false;
    for (auto i = first; i < s.size(); ++i) {
        const char c = s[i];
        if (quoted) {
            if (escaped) escaped = false;
            else if (c == '\\') escaped = true;
            else if (c == '"') quoted = false;
        } else if (c == '"') quoted = true;
        else if (c == '{') ++depth;
        else if (c == '}' && --depth == 0) return s.find_first_not_of(" \t\r\n", i + 1) == std::string::npos;
    }
    return false;
}

// Owned only by the isolated verification worker. The callback's guard must
// outlive the mapped model. Every sample still gets a fresh context and sampler.
struct VerificationModel {
    MemoryGuard memory;
    std::string path;
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    int uses = 0;
};

// Single writer (inference thread); the llama abort callback may read concurrently.
// Use elapsed monotonic time. An overdue call cannot revive itself with late output.
struct InferenceBudget {
    using Clock = std::chrono::steady_clock;
    static int64_t now() {
        return std::chrono::duration_cast<std::chrono::milliseconds>(
            Clock::now().time_since_epoch()).count();
    }
    static constexpr int64_t idle_ms = 180000;
    static constexpr int64_t graphics_max_ms = 600000;
    const bool graphics;
    const bool verification;
    const int64_t start;
    std::atomic<int64_t> last;
    int stage = 1;
    int count = 0;

    explicit InferenceBudget(bool review, int64_t at = now(), bool verify = false) :
        graphics(review), verification(verify), start(at), last(at) {}

    bool progressive() const { return graphics || verification; }
    bool capped(int64_t at) const { return progressive() && at - start >= graphics_max_ms; }
    bool expired(int64_t at = now()) const {
        return capped(at) || at - last.load() >= idle_ms;
    }
    bool stop(bool cancelled, bool memory_failed, int64_t at = now()) const {
        return cancelled || memory_failed || expired(at);
    }
    bool observe(int step, int measured, int64_t at = now()) {
        if (!progressive() || expired(at) || at < last.load() || step < stage || step > 5 || measured < 0 ||
            (step == stage && measured <= count) ||
            (step == 1 && (!graphics || measured > 100)) || ((step == 2 || step == 3) && measured != 0) ||
            (step == 4 && measured > 4096) || (step == 5 && measured > (graphics ? 224 : 384))) return false;
        stage = step;
        count = measured;
        last.store(at);
        return true;
    }
    bool loaded(float fraction, int64_t at = now()) {
        return fraction >= 0 && fraction <= 1 && observe(1, static_cast<int>(fraction * 100), at);
    }
};

// Called only on the JNI inference thread. No strings, sampled IDs or logits
// leave the worker. Publish phase changes and final counts even on fast runs.
struct Progress {
    using Clock = std::chrono::steady_clock;
    JNIEnv* env;
    jobject receiver;
    jmethodID report;
    int phase = 0;
    int sent = -1;
    Clock::time_point last{};

    void emit(int step, int count = 0, bool final = false) {
        const auto now = Clock::now();
        if (step == phase && (count <= sent || (!final &&
            (now - last < std::chrono::seconds(1) || (count - sent < 4 && now - last < std::chrono::seconds(5)))))) return;
        phase = step;
        sent = count;
        last = now;
        env->CallVoidMethod(receiver, report, static_cast<jint>(step), static_cast<jint>(count));
        if (env->ExceptionCheck()) throw std::runtime_error("Progress callback failed");
    }
};

std::string infer(const std::string& path, const std::string& prompt, int context_size, bool nanbeige_cache,
                  VerificationModel* shared = nullptr, Progress* progress = nullptr) {
    std::lock_guard<std::mutex> lock(inference_mutex);
    std::call_once(backend_once, [] { llama_backend_init(); });
    const bool graphics_review = !shared && prompt.rfind("<|im_start|>system\nDROIDDECK_GRAPHICS_REVIEW\n", 0) == 0;
    InferenceBudget budget(graphics_review, InferenceBudget::now(), shared != nullptr);
    const char* graphics_deadline = "Graphics inference deadline: model load";
    if (cancelled.load()) throw std::runtime_error("Inference cancelled");
    auto owned = shared ? nullptr : std::make_unique<VerificationModel>();
    auto& session = shared ? *shared : *owned;
    auto& memory = session.memory;
    auto& model = session.model;
    if (++session.uses > 3) throw std::runtime_error("Verification session exhausted");
    const auto check_running = [&] {
        memory.check();
        if (cancelled.load()) throw std::runtime_error("Inference cancelled");
        const auto at = InferenceBudget::now();
        if (budget.capped(at)) throw std::runtime_error(graphics_review ? "Graphics inference total limit" : "Offline inference deadline elapsed");
        if (budget.expired(at)) throw std::runtime_error(graphics_review ? graphics_deadline : "Offline inference deadline elapsed");
    };
    const auto advance = [&](int step, const char* label) {
        check_running();
        budget.observe(step, 0);
        check_running();
        graphics_deadline = label;
        if (progress) progress->emit(step);
    };
    struct AbortState { InferenceBudget* budget; MemoryGuard* memory; Progress* progress; };
    AbortState abort_state{&budget, &memory, progress};
    check_running();
    if (!model) {
        session.path = path;
        auto mp = llama_model_default_params();
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;
        mp.n_gpu_layers = 0;
        // The 4 GB worker budget applies to every supported profile. Avoid additional
        // repacked weight buffers; keep the SHA-verified original model memory-mapped.
        mp.use_extra_bufts = false;
        if (graphics_review) {
            // The pinned loader invokes this synchronously while mapping tensors.
            mp.progress_callback = [](float fraction, void* data) -> bool {
                auto& state = *static_cast<AbortState*>(data);
                if (state.budget->stop(cancelled.load(), state.memory->failed())) return false;
                if (state.budget->loaded(fraction) && state.progress) {
                    try { state.progress->emit(1, state.budget->count, state.budget->count == 100); }
                    catch (...) { return false; } // Never propagate a JNI error through a C callback.
                }
                return true;
            };
            mp.progress_callback_user_data = &abort_state;
        } else {
            // Verification reuses this model across calls; its guard outlives this stack frame.
            mp.progress_callback = [](float, void* data) -> bool {
                return !cancelled.load() && !static_cast<MemoryGuard*>(data)->failed();
            };
            mp.progress_callback_user_data = &memory;
        }
        if (progress) progress->emit(1);
        model.reset(llama_model_load_from_file(path.c_str(), mp));
        check_running();
        if (!model) throw std::runtime_error("Model load failed or cancelled");
    } else if (session.path != path) {
        throw std::runtime_error("Verification model changed");
    }
    advance(2, "Graphics inference deadline: input preparation");
    const auto* vocab = llama_model_get_vocab(model.get());

    if (context_size != 4096 && context_size != 2048 && context_size != 1024)
        throw std::runtime_error("Invalid context size");
    const bool resource_selection = prompt.rfind("<|im_start|>system\nDROIDDECK_RESOURCE_SELECTION\n", 0) == 0;

    const bool edit_probe = is_edit_probe(shared != nullptr, prompt);
    const bool count_probe = is_count_probe(shared != nullptr, prompt);
    // The graphics grammar limits proposals to three short entries. Keep a bounded output allowance.
    const int max_output = graphics_review ? 224 : output_limit(resource_selection, edit_probe || count_probe);
    const int max_prompt = context_size - max_output - 32;
    std::vector<llama_token> tokens(max_prompt);
    const int n = llama_tokenize(vocab, prompt.data(), static_cast<int32_t>(prompt.size()),
                                 tokens.data(), max_prompt, false, true);
    if (n <= 0 || n > max_prompt) throw std::runtime_error("Input too long; shorten the excerpt");
    const int actual_context = fitted_context(context_size, n, max_output);
    const int batch_size = actual_context >= 4096 ? 64 : 32;
    using ContextPtr = std::unique_ptr<llama_context, decltype(&llama_free)>;
    ContextPtr ctx(nullptr, llama_free);
    bool initialized = false;
    const auto load_prompt = [&](bool quantized) -> bool {
        advance(3, "Graphics inference deadline: context initialization");
        check_running();
        auto cp = llama_context_default_params();
        cp.n_ctx = actual_context;
        cp.n_batch = batch_size;
        cp.n_ubatch = batch_size;
        cp.n_threads = 4;
        cp.n_threads_batch = 4;
        if (quantized) {
            cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
            cp.type_k = GGML_TYPE_Q8_0;
            cp.type_v = GGML_TYPE_Q5_1;
        } else if (nanbeige_cache) {
            // For this bounded compatibility attempt use standard K/V and no flash attention.
            cp.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
        }
        ctx.reset(llama_init_from_model(model.get(), cp));
        check_running();
        initialized = ctx != nullptr;
        if (!ctx) return false;
        llama_set_abort_callback(ctx.get(), [](void* data) -> bool {
            const auto& state = *static_cast<AbortState*>(data);
            return state.budget->stop(cancelled.load(), state.memory->failed());
        }, &abort_state);
        advance(4, "Graphics inference deadline: prompt evaluation");
        for (int offset = 0; offset < n; offset += batch_size) {
            check_running();
            const int count = std::min(batch_size, n - offset);
            if (llama_decode(ctx.get(), llama_batch_get_one(tokens.data() + offset, count)) != 0) {
                check_running();
                return false;
            }
            if (budget.progressive()) {
                budget.observe(4, offset + count);
                check_running();
            }
            if (progress) progress->emit(4, offset + count, offset + count == n);
        }
        return true;
    };
    if (!load_prompt(nanbeige_cache)) {
        // Retry a null context once, before output. Never retry decode, memory, cancellation
        // or deadline failures. Release the old context before allocating another.
        ctx.reset();
        if (initialized || !nanbeige_cache || actual_context != 1024 || !load_prompt(false))
            throw std::runtime_error(initialized ? "Prompt evaluation failed" : "Cannot initialize inference context");
    }
    advance(5, "Graphics inference deadline: generation");
    std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
        llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    if (!sampler) throw std::runtime_error("Cannot initialize sampler");
    if (resource_selection || graphics_review || (edit_probe && low_memory_weights(path))) {
        auto* grammar = llama_sampler_init_grammar(vocab, resource_selection ? "root ::= [0-8]" : graphics_review ? graphics_review_grammar : edit_probe_grammar, "root");
        if (!grammar) throw std::runtime_error("Cannot initialize constrained output grammar");
        llama_sampler_chain_add(sampler.get(), grammar);
    }
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());

    const bool brief = prompt.rfind("<|im_start|>system\n한 문단으로 답하세요.\n", 0) == 0;
    const bool translation_line = count_probe || prompt.rfind("<|im_start|>system\nDROIDDECK_TRANSLATION_LINE\n", 0) == 0;
    std::string result;
    bool count_reply_complete = false;
    int generated = 0;
    for (int i = 0; i < max_output; ++i) {
        check_running();
        llama_token token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
        if (llama_vocab_is_eog(vocab, token)) {
            count_reply_complete = true;
            break;
        }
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
        generated = i + 1;
        if (budget.progressive()) {
            budget.observe(5, generated);
            check_running();
        }
        if (progress) progress->emit(5, generated);
        if ((edit_probe || graphics_review) && complete_probe_object(result)) break;
        if (brief) {
            const auto cut = result.find("\n\n", 1);
            if (cut != std::string::npos && cut >= 1) {
                result.resize(cut);
                break;
            }
        }
        if (translation_line) {
            const auto start = result.find_first_not_of(" \t\r\n");
            const auto cut = result.find_first_of("\r\n", start);
            if (cut != std::string::npos) {
                result.resize(cut);
                count_reply_complete = true;
                break;
            }
        }
        if (llama_decode(ctx.get(), llama_batch_get_one(&token, 1)) != 0) {
            check_running();
            throw std::runtime_error("Generation failed");
        }
    }
    check_running();
    if (progress) progress->emit(5, generated, true);
    if (count_probe && !count_reply_complete) throw std::runtime_error("Count probe output limit reached");
    return result;
}
}

static jbyteArray generate_bytes(JNIEnv* env, jbyteArray path, jbyteArray prompt, jint context_size,
                                  jboolean nanbeige_cache, jboolean verification, Progress* progress) {
    try {
        VerificationModel* shared = nullptr;
        if (verification == JNI_TRUE) {
            static VerificationModel verification_model;
            shared = &verification_model;
        }
        const auto result = infer(read_bytes(env, path), read_bytes(env, prompt), context_size, nanbeige_cache == JNI_TRUE, shared, progress);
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

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_droiddeck_launcher_files_AiNative_generate(JNIEnv* env, jobject,
                                                     jbyteArray path, jbyteArray prompt, jint context_size, jboolean nanbeige_cache, jboolean verification) {
    return generate_bytes(env,path,prompt,context_size,nanbeige_cache,verification,nullptr);
}

static jbyteArray generate_observed(JNIEnv* env, jbyteArray path, jbyteArray prompt,
        jint context_size, jboolean nanbeige_cache, jboolean verification, jobject receiver) {
    auto cls = env->GetObjectClass(receiver);
    if (!cls) return nullptr;
    auto report = env->GetMethodID(cls, "report", "(II)V");
    if (!report) return nullptr;
    Progress progress{env, receiver, report};
    return generate_bytes(env,path,prompt,context_size,nanbeige_cache,verification,&progress);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_droiddeck_launcher_files_AiNative_generateObserved(JNIEnv* env, jobject, jbyteArray path,
        jbyteArray prompt, jint context_size, jboolean nanbeige_cache, jobject receiver) {
    return generate_observed(env,path,prompt,context_size,nanbeige_cache,JNI_FALSE,receiver);
}

// Same verified model session and bounded probes, with per-request counters.
// Do not pass a stack callback to the retained mmap model's load parameters.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_droiddeck_launcher_files_AiNative_generateVerificationObserved(JNIEnv* env, jobject, jbyteArray path,
        jbyteArray prompt, jint context_size, jboolean nanbeige_cache, jobject receiver) {
    return generate_observed(env,path,prompt,context_size,nanbeige_cache,JNI_TRUE,receiver);
}

extern "C" JNIEXPORT void JNICALL
Java_com_droiddeck_launcher_files_AiNative_setNativeCancelled(JNIEnv*, jobject, jboolean value) {
    cancelled.store(value == JNI_TRUE);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_droiddeck_launcher_files_AiNative_lastPeakRss(JNIEnv*, jobject) {
    return static_cast<jlong>(last_peak_rss.load());
}
