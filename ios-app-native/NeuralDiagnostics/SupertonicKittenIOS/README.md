# Unsigned iOS native diagnostic: Supertonic and Kitten
Run only after the current macOS job finishes. No publishing or signing, and no new budget.
From this directory on the selected standard macOS runner:
1. Install XcodeGen and numpy 2.2.6 in an isolated Python environment.
2. Run `python3 prepare-assets.py` exactly once.
3. Run `xcodegen generate`.
4. Build scheme NeuralProbe for generic/platform=iOS, without signing; inspect ARM64 device executable.
5. Boot a compatible iPhone simulator and run the NeuralProbe test scheme (native host architecture).
The tests use the application's existing Swift engines, exact pinned model bytes and canonical 24 kHz WAV encoding. They do not prove physical-device performance, package installer behavior, original NPZ reading in the full app, fidelity, or distribution eligibility. Keep the existing independent diagnostics. No change to app registry or signing settings.
