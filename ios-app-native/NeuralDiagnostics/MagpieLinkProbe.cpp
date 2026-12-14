// Never executed on the CI Mac. A link probe with actual C ABI references.
#include <cstdint>
#include <vector>
#include <nemo_speech/tts.h>
namespace tiflo_magpie {
std::vector<uint8_t> probe(const char *, const char *, const char *, const char *, const char *, int);
}
int main(int argc, char **argv) {
    if (argc != 6) return nemo_speech_tts_version() ? 0 : 1;
    auto pcm = tiflo_magpie::probe(argv[1], argv[2], argv[3], argv[4], argv[5], 0);
    return pcm.empty() ? 1 : 0;
}
