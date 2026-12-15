#!/usr/bin/env bash
# Isolated iPhoneOS static-link feasibility diagnostic, no signing or distribution.
set -euo pipefail
repo_dir="$1"
work="$2"
sdk="${3:-iphoneos}"
case "$sdk" in
  iphoneos) expected_platform=IOS ;;
  iphonesimulator) expected_platform=IOSSIMULATOR ;;
  *) echo "Unsupported iOS SDK"; exit 1 ;;
esac
mkdir -p "$work"
source="$work/nemo"
git init "$source"
git -C "$source" fetch --depth=1 https://github.com/NVIDIA/NeMo-Speech.cpp.git abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8
git -C "$source" checkout --detach FETCH_HEAD
test "$(git -C "$source" rev-parse HEAD)" = abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8
git -C "$source" submodule update --init --depth=1 llama.cpp
git -C "$source" submodule status llama.cpp
# Only edit the disposable upstream checkout. Preserve all model and license checks.
python3 - "$source" "$repo_dir" <<'PY'
import pathlib, sys
source = pathlib.Path(sys.argv[1])
repo = pathlib.Path(sys.argv[2])
target = source / "src/tts/magpietts/CMakeLists.txt"
text = target.read_text()
old = "add_library(nemo_speech_tts SHARED"
assert text.count(old) == 1
target.write_text(text.replace(old, "add_library(nemo_speech_tts STATIC", 1))
with (source / "CMakeLists.txt").open("a") as out:
    out.write("\nadd_executable(tiflo_magpie_link_probe\n")
    for name in ("MagpieBridge.cpp", "MagpieLinkProbe.cpp"):
        path = repo / "ios-app-native/NeuralDiagnostics" / name
        assert path.is_file()
        out.write('    "' + str(path) + '"\n')
    out.write(")\ntarget_link_libraries(tiflo_magpie_link_probe PRIVATE nemo_speech_tts)\n")
PY
cmake -S "$source" -B "$work/build" -G Ninja \
  -DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_SYSROOT="$sdk" \
  -DCMAKE_OSX_ARCHITECTURES=arm64 -DCMAKE_OSX_DEPLOYMENT_TARGET=17.0 \
  -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
  -DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY \
  -DNEMO_SPEECH_BUILD_TTS=ON -DNEMO_SPEECH_BUILD_ASR=OFF \
  -DNEMO_SPEECH_BUILD_DIAR=OFF -DNEMO_SPEECH_BUILD_NMT=OFF \
  -DNEMO_SPEECH_BUILD_S2S=OFF -DNEMO_SPEECH_BUILD_SPEECHLM=OFF \
  -DNEMO_SPEECH_BUILD_CLI=OFF -DNEMO_SPEECH_BUILD_MIC_CAPTURE=OFF \
  -DNEMO_SPEECH_BUILD_HTTP=OFF -DNEMO_SPEECH_BUILD_GRPC=OFF \
  -DNEMO_SPEECH_BUILD_TESTS=OFF -DBUILD_TESTING=OFF \
  -DNEMO_SPEECH_BUILD_EXAMPLES=OFF -DNEMO_SPEECH_BUILD_TOOLS=OFF \
  -DNEMO_SPEECH_WITH_NORM=OFF -DNEMO_SPEECH_TTS_WITH_JA=OFF \
  -DNEMO_SPEECH_TTS_WITH_ZH=OFF -DGGML_NATIVE=OFF \
  -DGGML_METAL=OFF -DGGML_CUDA=OFF -DGGML_VULKAN=OFF \
  -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DGGML_BACKEND_DL=OFF
cmake --build "$work/build" --target tiflo_magpie_link_probe --parallel 3
probe="$work/build/bin/tiflo_magpie_link_probe.app/tiflo_magpie_link_probe"
if [ ! -f "$probe" ]; then probe="$work/build/bin/tiflo_magpie_link_probe"; fi
test -f "$probe"
file "$probe" | tee "$work/architecture.txt"
grep -q "arm64" "$work/architecture.txt"
xcrun nm -gU "$probe" > "$work/symbols.txt"
grep -q "_nemo_speech_tts_synthesize_text" "$work/symbols.txt"
xcrun vtool -show-build "$probe" | tee "$work/platform.txt"
grep -Eq "platform[[:space:]]+$expected_platform([[:space:]]|$)" "$work/platform.txt"
xcrun otool -L "$probe" | tee "$work/dependencies.txt"
# No bare NeMo/ggml dylibs or desktop dependencies in the linked probe.
if grep -E 'lib(nemo_speech|ggml).*\.dylib|/opt/homebrew|/usr/local/' "$work/dependencies.txt"; then
  echo "Unexpected non-system dynamic dependency"; exit 1
fi
echo "$sdk static link passed; no physical-device synthesis tested."
