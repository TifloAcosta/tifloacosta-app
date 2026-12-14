#!/usr/bin/env bash
set -euo pipefail
out="$1"
work="$2"
mkdir -p "$work" "$out/SentencePieceHeaders"
git init "$work/source"
git -C "$work/source" fetch --depth=1 https://github.com/google/sentencepiece.git 31646a467d2051eb904e0b45de3a73e91fe1c1e3
git -C "$work/source" checkout --detach FETCH_HEAD
test "$(git -C "$work/source" rev-parse HEAD)" = 31646a467d2051eb904e0b45de3a73e91fe1c1e3
# Upstream's final iOS block only sets bundle identifiers for unused command-line
# tools via a helper that does not exist when CMake uses Ninja. Do not patch
# the tokenizer implementation, model, or any of the static library targets.
python3 - "$work/source/src/CMakeLists.txt" <<'PY'
import pathlib,sys
p=pathlib.Path(sys.argv[1])
s=p.read_text()
old='if (CMAKE_SYSTEM_NAME STREQUAL "iOS")\n  set_xcode_property(spm_encode PRODUCT_BUNDLE_IDENTIFIER "SentencePiece" All)'
new='if (CMAKE_SYSTEM_NAME STREQUAL "iOS" AND COMMAND set_xcode_property)\n  set_xcode_property(spm_encode PRODUCT_BUNDLE_IDENTIFIER "SentencePiece" All)'
assert s.count(old)==1,p
p.write_text(s.replace(old,new,1))
PY
for sdk in iphoneos iphonesimulator; do
  arch=arm64
  if [ "$sdk" = iphonesimulator ]; then arch="$(uname -m)"; fi
  cmake -S "$work/source" -B "$work/$sdk" -G Ninja \
    -DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_SYSROOT="$sdk" -DCMAKE_OSX_ARCHITECTURES="$arch" \
    -DCMAKE_OSX_DEPLOYMENT_TARGET=17.0 -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY -DSPM_ENABLE_SHARED=OFF \
    -DSPM_BUILD_TEST=OFF -DSPM_ENABLE_TCMALLOC=OFF -DSPM_PROTOBUF_PROVIDER=internal \
    -DSPM_ABSL_PROVIDER=internal
  cmake --build "$work/$sdk" --target sentencepiece-static --parallel 3
  test -f "$work/$sdk/src/libsentencepiece.a"
done
cp "$work/source/src/sentencepiece_processor.h" "$out/SentencePieceHeaders/"
xcodebuild -create-xcframework \
  -library "$work/iphoneos/src/libsentencepiece.a" -headers "$out/SentencePieceHeaders" \
  -library "$work/iphonesimulator/src/libsentencepiece.a" -headers "$out/SentencePieceHeaders" \
  -output "$out/SentencePiece.xcframework"
cp "$work/source/LICENSE" "$work/sentencepiece-LICENSE.txt"
