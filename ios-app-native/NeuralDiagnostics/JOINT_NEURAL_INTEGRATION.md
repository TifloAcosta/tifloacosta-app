# Joint neural integration candidate — 2026-12-15

Base: f27c512b40236d78857aa300758f3ec8120f65d5. The source and test changes from the six diagnostic branches are combined in this branch. Their workflows and run-request markers are intentionally not copied: avoid accidental simultaneous builds or release changes. The registry combines the three new adapter hooks, guarded by their original flags. No new flag is enabled; no new model approval is granted; no signing or distribution workflow is altered.

Evidence (isolated tests, not app certification):
- MOSS: 49404323307, seven languages and iPhoneOS build, before new adapter/package changes.
- Magpie: 49494581427, iPhoneOS ARM64 static link plus Mac CPU corpus of thirteen combinations, before new adapter/bridge changes.
- Phonon: 49502582599, five voices successful on ARM64 simulator. Kokoro LiteRT failed to initialize.
- Supertonic and Kitten: 49507358902, 19 + 4 native simulator syntheses and cancellation/recovery; unsigned iPhoneOS build. Kitten fixture used independently verified extracted matrices.
- Kokoro ONNX: 49509174722, 18 of 22 additional voices generated audio using Swift phonemizers and ONNX Runtime on Mac. Hindi blocked by unsupported U+0266 and apostrophe in two samples; four Hindi voices remain in scope. This evidence is not a native iOS runtime validation. Existing 32-voice candidate language gate unchanged.

Next: validate each updated adapter on its own diagnostic branch, resolve Hindi without silently deleting symbols, complete exact model authorization and tokenizer install source, wire native dependencies and build conditions in a separate unsigned candidate configuration, run 102-entry and four-use-path tests, review all notices and accessibility, then verify exact audit and signed internal-only build. No changes to main, development, Android or budget. Do not treat this combined source snapshot as a distributable build.
