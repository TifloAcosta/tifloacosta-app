#!/usr/bin/env bash
# Build the same previously validated Magpie JNI bridge for the integrated
# release candidate. Build-time only, no models, no signing, no upload.
set -euo pipefail
out="$(cd "$1" && pwd)"
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
sdkroot="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Android SDK unavailable}}"
version=28.2.13676358
ndk="$sdkroot/ndk/$version"
if [ ! -x "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++" ]; then
    manager="$(find "$sdkroot/cmdline-tools" -type f -path '*/bin/sdkmanager' -print | sort -V | tail -n 1)"
    test -x "$manager"
    # The earlier arm64 run hit a premature EOF downloading only this NDK.
    # Retry the missing package once, never change the pinned version.
    "$manager" --sdk_root="$sdkroot" "ndk;$version" ||
        "$manager" --sdk_root="$sdkroot" "ndk;$version"
fi
grep -Eq "^Pkg.Revision[[:space:]]*=[[:space:]]*$version" "$ndk/source.properties"
source="$out/magpie-source"
rev=abb0523d8c9cd47737ebf0f6cbe389e5537ff0f8
llama_rev=bd4f514db14d87fded667787a7a963bfbaa98e89
git init "$source"
git -C "$source" fetch --depth=1 https://github.com/NVIDIA/NeMo-Speech.cpp.git "$rev"
git -C "$source" checkout --detach FETCH_HEAD
test "$(git -C "$source" rev-parse HEAD)" = "$rev"
test "$(git -C "$source" rev-parse HEAD:llama.cpp)" = "$llama_rev"
git -C "$source" submodule update --init --depth=1 llama.cpp
test "$(git -C "$source/llama.cpp" rev-parse HEAD)" = "$llama_rev"
python3 - "$source" "$repo" <<'PY'
import pathlib, sys
source,repo=map(pathlib.Path,sys.argv[1:])
target=source/"src/tts/magpietts/CMakeLists.txt"
text=target.read_text()
old="add_library(nemo_speech_tts SHARED"
assert text.count(old)==1
target.write_text(text.replace(old,"add_library(nemo_speech_tts STATIC",1))
probe=repo/"android-native-prototype/neural-diagnostics/magpie/MagpieAndroidProbe.cpp"
jni=repo/"android-native-prototype/neural-runtime-candidate/magpie/MagpieAndroidJni.cpp"
assert probe.is_file() and jni.is_file()
# Reuse the exact previously tested bridge translation unit without
# changing its CLI or triggering another full thirteen-voice probe.
with (source/"CMakeLists.txt").open("a") as out:
    out.write('\nadd_library(tiflo_magpie_jni SHARED "'+str(probe)+'" "'+str(jni)+'")\n')
    out.write('target_compile_definitions(tiflo_magpie_jni PRIVATE main=tiflo_magpie_unused_cli_entry)\n')
    out.write('target_link_libraries(tiflo_magpie_jni PRIVATE nemo_speech_tts)\n')
    out.write('target_compile_features(tiflo_magpie_jni PRIVATE cxx_std_17)\n')
    out.write('target_link_options(tiflo_magpie_jni PRIVATE -Wl,--no-undefined -Wl,-z,max-page-size=16384)\n')
    out.write('set_target_properties(tiflo_magpie_jni PROPERTIES LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/jni-out")\n')
PY
# Release builds keep both ABIs. The isolated emulator test needs x86_64 only.
case "${2:-both}" in
    both) abis=(arm64-v8a x86_64) ;;
    x86_64) abis=(x86_64) ;;
    *) echo "Unsupported Magpie build scope" >&2; exit 2 ;;
esac
for abi in "${abis[@]}"; do
    build="$out/magpie-build-$abi"
    cmake -S "$source" -B "$build" -G Ninja \
      -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
      -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
      -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
      -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
      -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
      -DCMAKE_INTERPROCEDURAL_OPTIMIZATION=OFF \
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
      -DGGML_BLAS=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DGGML_BACKEND_DL=OFF
    cmake --build "$build" --target tiflo_magpie_jni --parallel 3
    lib="$build/jni-out/libtiflo_magpie_jni.so"
    test -f "$lib"
    mkdir -p "$out/magpie-jni/$abi"
    cp "$lib" "$out/magpie-jni/$abi/"
done
# Keep only the candidate JNI files and notice inputs.
rm -rf -- "$source" "$out/magpie-build-arm64-v8a" "$out/magpie-build-x86_64"
