# Chromaprint for Android

The integrated Android library and the standalone prototype build Chromaprint
1.6.2 from the same upstream archive and verify its SHA-256. The build uses the
bundled KissFFT and FFmpeg resampler from that revision. It needs no system
FFmpeg package or separately downloaded FFT library. The notices and
corresponding source information are included in the APK.

Install Android SDK 36, NDK 28.2.13676358 and CMake 3.22.1. From
`mobile/` run `npm ci` and `npm run sync:android`. Then run
`bash gradlew :app:assembleDebug` from `mobile/android/`. From the
repository root, verify the integrated package with:

```sh
python3 android-native-prototype/chromaprint/check-apk.py mobile/android/app/build/outputs/apk/debug/app-debug.apk
```

The check covers the four Android ABIs, Chromaprint C symbols, system library
dependencies and 16 KB alignment of both ELF segments and APK entries.

Builds can take the public AcoustID application identifier from the existing
`TIFLO_ACOUSTID_CLIENT` variable. The personal key is obtained on the device
and is not a build input. In Mi música, open Cuenta AcoustID, link the account,
approve it in the browser, then allow sending fingerprints.
