// JNI bridge between com.skyagent.LlamaEngine and llama.cpp.
//
// Two entry points matter:
//   nativeScore     - the log-probability of each candidate reply, given one
//                     prompt. The prompt is evaluated once, its state saved, and
//                     restored for every candidate, because the model's linear
//                     attention layers cannot be rewound token by token.
//   nativeGenerate  - plain greedy completion, kept for "say one thing" uses.

#include <android/log.h>
#include <jni.h>

#include <cmath>
#include <cstring>
#include <string>
#include <vector>

#include "llama.h"

#define TAG "SkyAgentLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 0;
    int n_past = 0;
    std::vector<uint8_t> state;   // saved state of the prompt, restored per candidate
    std::vector<llama_token> prompt;
};

std::string g_last_error;

void set_error(const std::string & what) {
    g_last_error = what;
    LOGE("%s", what.c_str());
}

void log_callback(ggml_log_level level, const char * text, void * /*user*/) {
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) {
        __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
    }
}

Engine * from_handle(jlong handle) {
    return reinterpret_cast<Engine *>(handle);
}

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text, bool add_special) {
    const int32_t needed = -llama_tokenize(vocab, text.data(), (int32_t) text.size(), nullptr, 0, add_special, true);
    if (needed <= 0) return {};
    std::vector<llama_token> out((size_t) needed);
    const int32_t got = llama_tokenize(vocab, text.data(), (int32_t) text.size(),
                                       out.data(), (int32_t) out.size(), add_special, true);
    if (got < 0) return {};
    out.resize((size_t) got);
    return out;
}

/** Decodes [tokens] starting at position [n_past] on sequence 0. Logits are kept for every token from [logits_from]. */
bool decode(Engine * e, const std::vector<llama_token> & tokens, int n_past, int logits_from) {
    const int n = (int) tokens.size();
    if (n <= 0) return true;

    std::vector<llama_pos> pos((size_t) n);
    std::vector<int32_t> n_seq_id((size_t) n, 1);
    std::vector<llama_seq_id> seq0(1, 0);
    std::vector<llama_seq_id *> seq_id((size_t) n, seq0.data());
    std::vector<int8_t> logits((size_t) n, 0);
    for (int i = 0; i < n; i++) {
        pos[(size_t) i] = n_past + i;
        logits[(size_t) i] = i >= logits_from ? 1 : 0;
    }

    // A prompt longer than the batch is decoded in pieces. Without this the engine
    // refuses the whole prompt, and a refusal that is handed back as scores is worse
    // than an error: it looks like a cautious decision.
    const int limit = llama_n_batch(e->ctx) > 0 ? llama_n_batch(e->ctx) : 512;
    for (int off = 0; off < n; off += limit) {
        const int len = std::min(limit, n - off);

        llama_batch batch{};
        batch.n_tokens = len;
        batch.token = const_cast<llama_token *>(tokens.data()) + off;
        batch.embd = nullptr;
        batch.pos = pos.data() + off;
        batch.n_seq_id = n_seq_id.data() + off;
        batch.seq_id = seq_id.data() + off;
        batch.logits = logits.data() + off;

        const int32_t rc = llama_decode(e->ctx, batch);
        if (rc != 0) {
            set_error("llama_decode failed with " + std::to_string(rc) + " on " + std::to_string(n) +
                      " tokens (batch " + std::to_string(limit) + ")");
            return false;
        }
    }
    llama_synchronize(e->ctx);
    return true;
}

/** x[i] = log softmax(x)[i], over the whole vocabulary. */
void log_softmax_inplace(float * x, int n) {
    float best = x[0];
    for (int i = 1; i < n; i++) if (x[i] > best) best = x[i];
    double sum = 0.0;
    for (int i = 0; i < n; i++) sum += std::exp((double) (x[i] - best));
    const float lse = best + (float) std::log(sum);
    for (int i = 0; i < n; i++) x[i] -= lse;
}

/** Evaluates the prompt and saves the state every candidate starts from. */
bool prepare(Engine * e, const std::string & prompt) {
    e->prompt = tokenize(e->vocab, prompt, /*add_special*/ true);
    if (e->prompt.empty()) {
        set_error("The prompt produced no tokens");
        return false;
    }
    if ((int) e->prompt.size() + 64 >= e->n_ctx) {
        set_error("The prompt needs " + std::to_string(e->prompt.size()) + " tokens, the context holds " +
                  std::to_string(e->n_ctx));
        return false;
    }

    llama_memory_clear(llama_get_memory(e->ctx), true);
    if (!decode(e, e->prompt, 0, (int) e->prompt.size() - 1)) return false;
    e->n_past = (int) e->prompt.size();

    const size_t size = llama_state_seq_get_size(e->ctx, 0);
    if (size == 0) {
        set_error("Could not save the prompt state");
        return false;
    }
    e->state.resize(size);
    if (llama_state_seq_get_data(e->ctx, e->state.data(), e->state.size(), 0) != size) {
        set_error("Could not copy the prompt state");
        return false;
    }
    return true;
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_skyagent_LlamaEngine_nativeVersion(JNIEnv * env, jclass) {
    return env->NewStringUTF(llama_print_system_info());
}

JNIEXPORT jstring JNICALL
Java_com_skyagent_LlamaEngine_nativeLastError(JNIEnv * env, jclass) {
    return env->NewStringUTF(g_last_error.c_str());
}

JNIEXPORT void JNICALL
Java_com_skyagent_LlamaEngine_nativeBackendInit(JNIEnv *, jclass) {
    llama_log_set(log_callback, nullptr);
    llama_backend_init();
}

JNIEXPORT jlong JNICALL
Java_com_skyagent_LlamaEngine_nativeLoad(JNIEnv * env, jclass, jstring jpath, jint n_ctx, jint n_threads) {
    g_last_error.clear();
    const char * path = env->GetStringUTFChars(jpath, nullptr);
    const std::string model_path(path);
    env->ReleaseStringUTFChars(jpath, path);

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    // v1.2.0 folds mmap/mlock into one load mode. Mapping the file keeps the
    // weights out of the Java heap and lets the OS drop pages it needs back.
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;

    llama_model * model = llama_model_load_from_file(model_path.c_str(), model_params);
    if (model == nullptr) {
        set_error("llama.cpp could not open " + model_path + " (not a GGUF this build understands?)");
        return 0;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = (uint32_t) n_ctx;
    ctx_params.n_batch = 2048;
    ctx_params.n_ubatch = 512;
    ctx_params.n_seq_max = 1;
    ctx_params.n_threads = n_threads;
    ctx_params.n_threads_batch = n_threads;
    ctx_params.no_perf = true;

    llama_context * ctx = llama_init_from_model(model, ctx_params);
    if (ctx == nullptr) {
        llama_model_free(model);
        set_error("llama.cpp could not create a context of " + std::to_string(n_ctx) + " tokens");
        return 0;
    }

    auto * engine = new Engine();
    engine->model = model;
    engine->ctx = ctx;
    engine->vocab = llama_model_get_vocab(model);
    engine->n_ctx = n_ctx;
    LOGI("loaded %s (n_ctx=%d threads=%d)", model_path.c_str(), n_ctx, n_threads);
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT void JNICALL
Java_com_skyagent_LlamaEngine_nativeFree(JNIEnv *, jclass, jlong handle) {
    Engine * e = from_handle(handle);
    if (e == nullptr) return;
    if (e->ctx) llama_free(e->ctx);
    if (e->model) llama_model_free(e->model);
    delete e;
}

JNIEXPORT jint JNICALL
Java_com_skyagent_LlamaEngine_nativeTokenCount(JNIEnv * env, jclass, jlong handle, jstring jtext) {
    Engine * e = from_handle(handle);
    if (e == nullptr) return -1;
    const char * text = env->GetStringUTFChars(jtext, nullptr);
    const auto tokens = tokenize(e->vocab, std::string(text), true);
    env->ReleaseStringUTFChars(jtext, text);
    return (jint) tokens.size();
}

/**
 * Log P(candidate | prompt) for every candidate, the same quantity
 * andy_select.py's score() computes: the first candidate token scored from the
 * prompt's last position, the rest from the candidate's own positions.
 */
JNIEXPORT jdoubleArray JNICALL
Java_com_skyagent_LlamaEngine_nativeScore(JNIEnv * env, jclass, jlong handle,
                                          jstring jprompt, jobjectArray jcandidates) {
    Engine * e = from_handle(handle);
    const jsize count = env->GetArrayLength(jcandidates);
    jdoubleArray result = env->NewDoubleArray(count);
    if (e == nullptr || count == 0) return result;

    const char * prompt_chars = env->GetStringUTFChars(jprompt, nullptr);
    const std::string prompt(prompt_chars);
    env->ReleaseStringUTFChars(jprompt, prompt_chars);

    // A failed decode must not come back as scores. A zero-filled array of the right
    // length passes every size check downstream and turns a refusal into a 1/N guess.
    if (!prepare(e, prompt)) return nullptr;

    const int n_vocab = llama_vocab_n_tokens(e->vocab);
    std::vector<double> scores((size_t) count, -1e9);
    std::vector<float> first((size_t) n_vocab);

    const float * last = llama_get_logits_ith(e->ctx, -1);
    if (last == nullptr) {
        set_error("No logits for the prompt");
        return nullptr;
    }
    std::memcpy(first.data(), last, sizeof(float) * (size_t) n_vocab);
    log_softmax_inplace(first.data(), n_vocab);

    std::vector<llama_token> candidate;
    for (jsize c = 0; c < count; c++) {
        auto jstr = (jstring) env->GetObjectArrayElement(jcandidates, c);
        const char * chars = env->GetStringUTFChars(jstr, nullptr);
        const std::string text(chars);
        env->ReleaseStringUTFChars(jstr, chars);
        env->DeleteLocalRef(jstr);

        candidate = tokenize(e->vocab, text, /*add_special*/ false);
        if (candidate.empty()) continue;

        if (llama_state_seq_set_data(e->ctx, e->state.data(), e->state.size(), 0) != e->state.size()) {
            set_error("Could not restore the prompt state");
            return nullptr;
        }
        // Logits are needed for every candidate token except the last one.
        if (!decode(e, candidate, e->n_past, 0)) return nullptr;

        double total = first[(size_t) candidate[0]];
        for (size_t j = 1; j < candidate.size(); j++) {
            float * row = llama_get_logits_ith(e->ctx, (int32_t) (j - 1));
            if (row == nullptr) {
                total = -1e9;
                break;
            }
            log_softmax_inplace(row, n_vocab);
            total += row[(size_t) candidate[j]];
        }
        // The sum grows with the length of the string, so a short candidate beats a
        // better long one on arithmetic alone. Score the mean log-probability per token.
        const double mean = total / (double) candidate.size();
        scores[(size_t) c] = mean;
        LOGI("candidate %d tokens=%d sum=%.3f mean=%.3f", (int) c, (int) candidate.size(), total, mean);
    }

    env->SetDoubleArrayRegion(result, 0, count, scores.data());
    return result;
}

JNIEXPORT jstring JNICALL
Java_com_skyagent_LlamaEngine_nativeGenerate(JNIEnv * env, jclass, jlong handle, jstring jprompt, jint max_tokens) {
    Engine * e = from_handle(handle);
    if (e == nullptr) return env->NewStringUTF("");

    const char * chars = env->GetStringUTFChars(jprompt, nullptr);
    const std::string prompt(chars);
    env->ReleaseStringUTFChars(jprompt, chars);

    if (!prepare(e, prompt)) return env->NewStringUTF("");

    std::string out;
    std::vector<llama_token> one(1);
    std::vector<char> piece(256);
    int n_past = e->n_past;
    // After prepare() the newest logits belong to the prompt's last token.
    int32_t logits_index = (int32_t) e->prompt.size() - 1;

    for (int i = 0; i < max_tokens; i++) {
        const float * logits = llama_get_logits_ith(e->ctx, logits_index);
        if (logits == nullptr) break;
        llama_token best = 0;
        float best_value = -1e30f;
        for (int t = 0; t < llama_vocab_n_tokens(e->vocab); t++) {
            if (logits[t] > best_value) { best_value = logits[t]; best = (llama_token) t; }
        }
        if (llama_vocab_is_eog(e->vocab, best)) break;
        const int32_t len = llama_token_to_piece(e->vocab, best, piece.data(), (int32_t) piece.size(), 0, true);
        if (len > 0) out.append(piece.data(), (size_t) len);
        one[0] = best;
        if (!decode(e, one, n_past, 0)) break;
        n_past++;
        logits_index = 0;
        if (out.size() > 8192) break;
    }
    return env->NewStringUTF(out.c_str());
}

} // extern "C"
