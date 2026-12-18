// Standalone diagnostic bridge, not linked to the distributed application.
#include "MagpieRuntimeBridge.h"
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

// Opaque boundary for a future Swift adapter. No registry or distribution is enabled here.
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
