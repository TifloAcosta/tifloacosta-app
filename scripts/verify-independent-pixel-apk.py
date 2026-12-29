"""Fail closed unless the built Android APK has the independent test identity."""
import re
import sys
from pathlib import Path

badging = Path(sys.argv[1]).read_text()
manifest = Path(sys.argv[2]).read_text()
package = "com.tifloacosta.app.pruebas"
assert re.search(r"^package: name='com\.tifloacosta\.app\.pruebas' .*versionName='1\.8-pruebas'", badging, re.M), "Unexpected package or version"
assert "application-label:'TifloAcosta Pruebas'" in badging, "Incorrect application label"
launchers = re.findall(r"^launchable-activity: name='([^']+)'\s+label='([^']*)'", badging, re.M)
assert launchers == [("com.tifloacosta.nativeprototype.NativePrototypeActivity", "TifloAcosta Pruebas")], f"Wrong launcher: {launchers}"
assert 'com.tifloacosta.app.NativePushConsentReceiver' not in manifest, "Production push receiver still present"
assert not re.search(r'android:scheme[^\n]*="tifloacosta"', manifest), "Production OAuth callback still present"
assert not re.search(r"android:sharedUserId", manifest), "App must not share UID"
assert re.search(r'android:allowBackup[^\n]*=\(type 0x12\)0x0\b', manifest), "Backup must be disabled"
authorities = re.findall(r'android:authorities[^\n]*="([^"]+)"', manifest)
assert f"{package}.fileprovider" in authorities and f"{package}.readerprovider" in authorities, "File providers not isolated"
assert all(a.startswith(package + ".") for group in authorities for a in group.split(";")), "Non-isolated provider authority"
assert "android.intent.action.SEND" in manifest and "android.intent.action.SEND_MULTIPLE" in manifest, "Share handling missing"
print("Verified:", package, "— native launcher, isolated providers, disabled production OAuth/push and backup")
