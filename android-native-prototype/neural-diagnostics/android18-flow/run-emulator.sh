#!/usr/bin/env bash
# The private test app is never an upload artifact and has no public approvals.
set -euo pipefail
app=org.tifloacosta.neural18diagnostic
testpackage="$app.test"
runner="$testpackage/androidx.test.runner.AndroidJUnitRunner"
evidence="$RUNNER_TEMP/neural18-flow-evidence"
mkdir -p "$evidence"
cleanup(){
    adb logcat -d -s NEURAL18_FLOW:I '*:S' > "$evidence/route-results.txt" 2>/dev/null || true
    adb shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true
    adb shell svc wifi enable >/dev/null 2>&1 || true
    adb uninstall "$testpackage" >/dev/null 2>&1 || true
    adb uninstall "$app" >/dev/null 2>&1 || true
}
trap cleanup EXIT
test "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" = x86_64
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 35
adb install "$RUNNER_TEMP/neural18-flow-project/$NEURAL18_FLOW_APP"
adb install "$RUNNER_TEMP/neural18-flow-project/$NEURAL18_FLOW_TEST"
adb logcat -c
class=com.tifloacosta.nativeprototype.Android18FlowTest
mode="${1:-representatives}"
case "$mode" in
    catalog) install_test=downloadEveryCatalogVoice; offline_test=previewEveryCatalogVoiceOffline; install_timeout=55m; offline_timeout=65m; voice_count=86 ;;
    catalog-resume) install_test=downloadRemainingCatalogVoices; offline_test=previewRemainingCatalogVoicesOffline; install_timeout=55m; offline_timeout=65m; voice_count=40 ;;
    representatives) install_test=downloadExactPackages; offline_test=readPreviewAndExportOffline; install_timeout=35m; offline_timeout=30m ;;
    *) echo "Invalid diagnostic mode" >&2; exit 2 ;;
esac
timeout "$install_timeout" adb shell am instrument -w -e class "$class#$install_test" "$runner" | tee "$evidence/install.txt"
grep -q 'OK (1 test)' "$evidence/install.txt"
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
sleep 5
timeout "$offline_timeout" adb shell am instrument -w -e class "$class#$offline_test" "$runner" | tee "$evidence/offline-flow.txt"
grep -q 'OK (1 test)' "$evidence/offline-flow.txt"
adb logcat -d -s NEURAL18_FLOW:I '*:S' > "$evidence/route-results.txt"
if [[ "$mode" = catalog || "$mode" = catalog-resume ]]; then
    for prefix in CATALOG_INSTALL_OK CATALOG_PREVIEW_OK; do
        test "$(grep -c "$prefix " "$evidence/route-results.txt")" = "$voice_count"
        grep "$prefix " "$evidence/route-results.txt" | sed -E "s/.*$prefix ([^ ]+).*/\1/" | LC_ALL=C sort -u > "$evidence/$prefix.txt"
        test "$(wc -l < "$evidence/$prefix.txt")" = "$voice_count"
    done
    cmp "$evidence/CATALOG_INSTALL_OK.txt" "$evidence/CATALOG_PREVIEW_OK.txt"
    grep -q "CATALOG_INSTALL_COMPLETE_$voice_count$" "$evidence/route-results.txt"
    grep -q MANDARIN_PREVIEW_PHONEMES_OK "$evidence/route-results.txt"
    grep -q "CATALOG_PREVIEW_COMPLETE_$voice_count$" "$evidence/route-results.txt"
    if [ "$mode" = catalog-resume ]; then
        python3 - "$evidence/CATALOG_PREVIEW_OK.txt" <<'PYTHON'
import hashlib,pathlib,sys
ids=pathlib.Path(sys.argv[1]).read_text().splitlines()
assert len(ids)==len(set(ids))==40
assert hashlib.sha256("\n".join(ids).encode()).hexdigest()=="17a85a68bf32ef2295f055e6ca6978af77d7a420b099b2882cf3cb5c581b40c0"
PYTHON
        printf '%s\n' "Android API 35 x86_64 emulator: 40 formerly unverified voices installed and produced an offline preview in their own locale with released sessions. The 46 already verified in run 52725136713 (attempt 2, artifact 18232367180) were deliberately not repeated. Diagnostic only; not listening quality, all-voice reading/export, physical Pixel, TalkBack, distribution rights or public approval evidence." > "$evidence/scope.txt"
    else
        printf '%s\n' "Android API 35 x86_64 emulator: all 86 exact catalog voices installed and produced an offline preview in their own locale with released sessions. This is diagnostic only; not listening quality, all-voice reading/export, physical Pixel, TalkBack, distribution rights or public approval evidence." > "$evidence/scope.txt"
    fi
else
    for prefix in EXACT_INSTALL_OK OFFLINE_PREVIEW_OK OFFLINE_READING_OK OFFLINE_WAV_OK OFFLINE_DAISY_OK; do
        test "$(grep -c "$prefix " "$evidence/route-results.txt")" = 4
    done
    grep -q OFFLINE_FLOW_COMPLETE_4 "$evidence/route-results.txt"
    printf '%s\n' "Android API 35 x86_64 emulator: four exact Spanish representatives passed installed local preview, reading, WAV and DAISY. Not physical Pixel, TalkBack, listening quality, commercial rights or public approval evidence." > "$evidence/scope.txt"
fi
