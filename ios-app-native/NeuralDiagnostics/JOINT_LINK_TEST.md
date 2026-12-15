# Joint unsigned link test

The separate generator adds the original Sherpa and ONNX Runtime packages, pinned MediaPipe, the MOSS Objective-C++ bridge and SentencePiece XCFramework, and the Magpie C++ bridge plus the eight exact static libraries observed in the successful iPhoneOS link log 49494581427. The existing base app, share extension, PDF engine and Chromaprint remain in the build. The new bundle is diagnostic only and both targets stay unsigned. Only the diagnostic generated spec defines the new flags. No new approval entries are added.

The test checks device ARM64 linking, native Magpie symbols, the MOSS pin resource and dependency paths. It is not a simulator synthesis test or a device performance test. Runtime approvals, model installers, Hindi correction, all-use-path verification, license review and internal distribution gates remain separate. The original signed configuration and public workflows are unchanged. Trigger only after the current isolated run has completed.
