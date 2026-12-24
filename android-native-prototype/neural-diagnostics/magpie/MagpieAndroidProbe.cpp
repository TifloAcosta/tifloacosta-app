// Android-only isolated probe. Bridge ported from the iOS diagnostic at f4405421f7b9511355ffd79d954c7206fe6bf593.
// This source is not part of the production Gradle module; it requires verified model assets.
// Standalone diagnostic bridge, not linked to the distributed application.
#ifndef TIFLO_MAGPIE_RUNTIME_BRIDGE_H
#define TIFLO_MAGPIE_RUNTIME_BRIDGE_H
#include <stddef.h>
#include <stdint.h>
#include <stdbool.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Diagnostic only. Single serialized owner; input paths must be independently verified.
 * Returned PCM is borrowed until the next render or destroy. Never free it in the caller.
 * A failed render publishes no PCM. No C++ exception crosses this interface. */
typedef struct TifloMagpieHandle TifloMagpieHandle;
typedef bool (*TifloMagpieCancel)(void *context);
TifloMagpieHandle *tiflo_magpie_create(const char *model, const char *codec, const char *tokenizer);
int tiflo_magpie_render(TifloMagpieHandle *handle, const char *text, const char *language, int speaker,
                        TifloMagpieCancel cancelled, void *context, const uint8_t **pcm,
                        size_t *bytes, int *sample_rate);
void tiflo_magpie_destroy(TifloMagpieHandle *handle);
#ifdef __cplusplus
}
#endif
#endif

#include <nemo_speech/tts.h>
#include <cstddef>
#include <cstdint>
#include <vector>
#include <stdexcept>
#include <memory>

namespace tiflo_magpie {
struct Owner {
    void operator()(nemo_speech_tts_synthesizer *p) const {
        if (p) nemo_speech_tts_destroy(p);
    }
};
class Session {
    std::unique_ptr<nemo_speech_tts_synthesizer, Owner> engine;
    struct Buffer {
        std::vector<uint8_t> bytes;
        bool (*cancelled)(void *);
        void *context;
        bool failed = false;
    };
    static bool receive(const uint8_t *pcm, size_t count, void *raw) noexcept {
        auto &b = *static_cast<Buffer *>(raw);
        try {
            if ((b.cancelled && b.cancelled(b.context)) || !pcm || count % 2 ||
                count > 1440000 - b.bytes.size()) {
                b.failed = true;
                return false;
            }
            b.bytes.insert(b.bytes.end(), pcm, pcm + count);
            return true;
        } catch (...) { b.failed = true; return false; }
    }
public:
    Session(const char *model, const char *codec, const char *tokenizer, int synthesisThreads = 2, int codecThreads = 2) {
        nemo_speech_tts_model_config files{};
        files.size = sizeof(files);
        files.magpie_model = model;
        files.codec_model = codec;
        files.tokenizer_model_dir = tokenizer;
        auto runtime = nemo_speech_tts_runtime_config_default();
        runtime.threads = synthesisThreads;
        runtime.codec_threads = codecThreads;
        runtime.lt_backend = NEMO_SPEECH_TTS_BACKEND_CPU;
        runtime.sampling_backend = NEMO_SPEECH_TTS_BACKEND_CPU;
        nemo_speech_tts_synthesizer_config config{};
        config.size = sizeof(config);
        config.model = &files;
        config.runtime = &runtime;
        nemo_speech_tts_synthesizer *raw = nullptr;
        auto status = nemo_speech_tts_create(&config, &raw);
        engine.reset(raw);
        if (status != NEMO_SPEECH_TTS_OK || !engine) throw std::runtime_error("Magpie startup failed");
    }
    std::vector<uint8_t> render(const char *text, const char *language, int speaker,
                                bool (*cancelled)(void *), void *context) {
        if (!text || !language || speaker < 0 || speaker >= nemo_speech_tts_speaker_count(engine.get()))
            throw std::runtime_error("Invalid Magpie request");
        auto options = nemo_speech_tts_synthesis_options_default();
        options.language_code = language;
        options.speaker = speaker;
        options.output_sample_rate = 0;
        auto stats = nemo_speech_tts_synthesis_stats_default();
        Buffer b{{}, cancelled, context};
        if (cancelled && cancelled(context)) throw std::runtime_error("Cancelled");
        auto status = nemo_speech_tts_synthesize_text(engine.get(), &options, text, receive, &b, &stats);
        if (status != NEMO_SPEECH_TTS_OK || b.failed || b.bytes.empty() ||
            stats.sample_rate < 8000 || stats.sample_rate > 96000 ||
            stats.sample_rate != sampleRate() ||
            (cancelled && cancelled(context))) throw std::runtime_error("Magpie synthesis failed");
        return b.bytes;
    }
    int sampleRate() const { return nemo_speech_tts_sample_rate(engine.get()); }
};
// Force the diagnostic object to emit the constructor and synthesis path.
std::vector<uint8_t> probe(const char *model,const char *codec,const char *tokenizer,const char *text,const char *lang,int speaker) {
    Session s(model,codec,tokenizer);
    return s.render(text,lang,speaker,nullptr,nullptr);
}
}

// Opaque boundary for an Android diagnostic adapter. No registry or distribution is enabled here.
struct TifloMagpieHandle {
    tiflo_magpie::Session session;
    std::vector<uint8_t> pcm;
    TifloMagpieHandle(const char *model, const char *codec, const char *tokenizer)
        : session(model, codec, tokenizer) {}
};
extern "C" TifloMagpieHandle *tiflo_magpie_create(const char *model, const char *codec, const char *tokenizer) {
    if (!model || !*model || !codec || !*codec || !tokenizer || !*tokenizer) return nullptr;
    try { return new TifloMagpieHandle(model, codec, tokenizer); } catch (...) { return nullptr; }
}
extern "C" int tiflo_magpie_render(TifloMagpieHandle *handle, const char *text, const char *language, int speaker,
                                    TifloMagpieCancel cancelled, void *context, const uint8_t **pcm,
                                    size_t *bytes, int *sample_rate) {
    if (pcm) *pcm = nullptr;
    if (bytes) *bytes = 0;
    if (sample_rate) *sample_rate = 0;
    if (handle) handle->pcm.clear();
    if (!handle || !pcm || !bytes || !sample_rate || !text || !*text || !language || !*language) return 0;
    try {
        handle->pcm = handle->session.render(text, language, speaker, cancelled, context);
        *pcm = handle->pcm.data();
        *bytes = handle->pcm.size();
        *sample_rate = handle->session.sampleRate();
        return 1;
    } catch (...) {
        handle->pcm.clear();
        return 0;
    }
}
extern "C" void tiflo_magpie_destroy(TifloMagpieHandle *handle) { delete handle; }


#include <cstdio>
#include <cstring>
#include <chrono>

namespace {
struct Variant { int speaker; const char *language; const char *text; };
constexpr Variant variants[] = {
    {0,"es","Hola, esta es una prueba."},
    {1,"en","Hello, this is a test."},
    {2,"de","Hallo, dies ist ein Test."},
    {3,"fr","Bonjour, ceci est un test."},
    {4,"it","Ciao, questa è una prova."},
    {3,"ko","안녕하세요. 테스트입니다."},
    {4,"hi","नमस्ते, यह एक परीक्षण है।"},
    {1,"vi","Xin chào, đây là một bài kiểm tra."},
    {4,"es","Hola, esta es una prueba."},
    {0,"pt-BR","Olá, este é um teste."},
    {0,"ar-MSA","مرحبًا، هذا اختبار."},
    {0,"ar-AE","مرحبًا، هذا اختبار."},
    {0,"ar-SA","مرحبًا، هذا اختبار."}
};
static_assert(sizeof(variants) / sizeof(variants[0]) == 13);
bool cancelled(void *) { return true; }
bool pcm_valid(const uint8_t *p, size_t n, int rate) {
    if (!p || n < static_cast<size_t>(rate / 5) || n > 1440000 ||
        n % 2 || rate < 8000 || rate > 96000) return false;
    int peak = 0;
    for (size_t i = 0; i < n; i += 2) {
        const int word = static_cast<int>(p[i]) | (static_cast<int>(p[i + 1]) << 8);
        const int sample = word >= 32768 ? word - 65536 : word;
        const int magnitude = sample < 0 ? -sample : sample;
        if (magnitude > peak) peak = magnitude;
    }
    return peak > 32;
}
}
int main(int argc, char **argv) {
    if (argc == 2 && std::strcmp(argv[1], "--link-only") == 0) {
        if (!nemo_speech_tts_version()) return 1;
        if (tiflo_magpie_create(nullptr, nullptr, nullptr)) return 1;
        const uint8_t sentinel = 1;
        const uint8_t *pcm = &sentinel; size_t bytes = 1; int rate = 1;
        if (tiflo_magpie_render(nullptr,"test","en",1,nullptr,nullptr,&pcm,&bytes,&rate)
            || pcm || bytes || rate) return 1;
        std::puts("MAGPIE_ANDROID_LINK_ONLY_OK; no models or synthesis tested");
        return 0;
    }
    if (argc != 4) {
        std::fprintf(stderr,"Usage: %s <model> <codec> <verified-tokenizer-dir>\n",argv[0]);
        return 2;
    }
    std::unique_ptr<TifloMagpieHandle, decltype(&tiflo_magpie_destroy)>
        session(tiflo_magpie_create(argv[1],argv[2],argv[3]),tiflo_magpie_destroy);
    if (!session) { std::fputs("Magpie startup failed\n",stderr); return 1; }
    for (const auto &v : variants) {
        const uint8_t *pcm = nullptr; size_t bytes = 0; int rate = 0;
        auto start = std::chrono::steady_clock::now();
        if (!tiflo_magpie_render(session.get(),v.text,v.language,v.speaker,nullptr,nullptr,&pcm,&bytes,&rate)
            || !pcm_valid(pcm,bytes,rate)) {
            std::fprintf(stderr,"MAGPIE_FAILED magpie:%d:%s\n",v.speaker,v.language); return 1;
        }
        auto elapsed = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now()-start).count();
        std::printf("MAGPIE_PCM_OK magpie:%d:%s bytes=%zu rate=%d elapsed_ms=%lld\n",
                    v.speaker,v.language,bytes,rate,static_cast<long long>(elapsed));
        std::fflush(stdout);
    }
    const uint8_t *pcm = nullptr; size_t bytes = 0; int rate = 0;
    if (tiflo_magpie_render(session.get(),"test","en",1,cancelled,nullptr,&pcm,&bytes,&rate)
        || pcm || bytes || rate) return 1;
    // Confirm an immediate cancellation neither leaks PCM nor permanently breaks the session.
    if (!tiflo_magpie_render(session.get(),"Hello.","en",1,nullptr,nullptr,&pcm,&bytes,&rate)
        || !pcm_valid(pcm,bytes,rate)) return 1;
    std::puts("MAGPIE_ANDROID_13_PCM_AND_CANCEL_OK");
    return 0;
}
