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
