// Diagnostic-only measurement for the beta 500204 reading feedback.
// Uses the same pinned CPU runtime and native bridge, no app distribution.
#include "MagpieBridge.cpp"
#include <chrono>
#include <cmath>
#include <iostream>
#include <algorithm>
#include <string>
using Clock = std::chrono::steady_clock;
static long milliseconds(Clock::time_point start) {
    return std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now()-start).count();
}
int main(int argc, char **argv) {
    if (argc != 4) return 1;
    try {
        auto opened = Clock::now();
        tiflo_magpie::Session session(argv[1], argv[2], argv[3]);
        std::cout << "MAGPIE_BETA_OPEN_MS " << milliseconds(opened) << std::endl;
        const int sr = session.sampleRate();
        if (sr != 22050) return 1;
        const std::string wrapped = "La mañana era clara.\nLa gente caminaba por la plaza.\nElla abrió su cuaderno y continuó leyendo.";
        const std::string normalized = "La mañana era clara. La gente caminaba por la plaza. Ella abrió su cuaderno y continuó leyendo.";
        const std::string firstShort = "La mañana era clara. La gente caminaba";
        auto measure = [&](const char *name, const std::string &text, int speaker) {
            const auto start = Clock::now();
            const auto pcm = session.render(text.c_str(), "es", speaker, nullptr, nullptr);
            const auto ms = milliseconds(start);
            const size_t frames = pcm.size()/2;
            if (frames == 0 || pcm.size()%2) throw std::runtime_error("invalid PCM");
            double duration = double(frames)/sr;
            const size_t block = sr/100;
            size_t run = 0, longest = 0;
            int peak = 0;
            for (size_t offset=0; offset+block<=frames; offset+=block) {
                bool quiet = true;
                for (size_t i=offset; i<offset+block; ++i) {
                    int sample=int(pcm[2*i])+(int(pcm[2*i+1])<<8);
                    if (sample>=32768) sample-=65536;
                    peak=std::max(peak,std::abs(sample));
                    if (std::abs(sample)>64) quiet=false;
                }
                if(quiet) longest=std::max(longest,++run);
                else run=0;
            }
            if (peak<=64) throw std::runtime_error("silent PCM");
            std::cout << "MAGPIE_BETA_RESULT speaker=" << speaker << " case=" << name
                      << " synthesis_ms=" << ms << " audio_seconds=" << duration
                      << " real_time_factor=" << (ms/1000.0/duration)
                      << " longest_quiet_ms=" << (double(longest)*block*1000/sr)
                      << std::endl;
        };
        for(int speaker: {0,4}) {
            measure("short_first", firstShort, speaker);
            measure("wrapped", wrapped, speaker);
            measure("normalized", normalized, speaker);
        }
        std::cout << "MAGPIE_BETA_TIMING_COMPLETE" << std::endl;
        return 0;
    } catch (const std::exception& e) {std::cerr<<e.what()<<std::endl;return 1;}
}
