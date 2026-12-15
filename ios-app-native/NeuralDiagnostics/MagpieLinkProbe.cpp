// Never executed on the CI Mac. A link probe with actual C ABI references.
#include <cstdint>
#include <vector>
#include <nemo_speech/tts.h>
#include "MagpieRuntimeBridge.h"
namespace tiflo_magpie {
std::vector<uint8_t> probe(const char *, const char *, const char *, const char *, const char *, int);
}
int main(int argc, char **argv) {
    if (argc != 6) return nemo_speech_tts_version() ? 0 : 1;
    auto pcm = tiflo_magpie::probe(argv[1], argv[2], argv[3], argv[4], argv[5], 0);
    if (pcm.empty()) return 1;
    auto *handle = tiflo_magpie_create(argv[1], argv[2], argv[3]);
    if (!handle) return 1;
    const uint8_t *data = nullptr; size_t bytes = 0; int rate = 0;
    int ok = tiflo_magpie_render(handle, argv[4], argv[5], 0, nullptr, nullptr, &data, &bytes, &rate);
    bool valid = ok && data && bytes && rate > 0;
    tiflo_magpie_destroy(handle);
    return valid ? 0 : 1;
}
