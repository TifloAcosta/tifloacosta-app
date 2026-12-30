#!/usr/bin/env python3
"""Stage a private, isolated Pixel test in a disposable linked Git worktree.

Never edit the source checkout or generate public approval records.  All patches
fail closed if the exact approved baseline changes.  No Shazam/push/OAuth/Drive
production credentials.  A Pixel ARM64 diagnostic is NOT a public release.
"""
from pathlib import Path
import sys
import shutil

HERE = Path(__file__).resolve().parent
OWNER = "com.tifloacosta.app.pruebas18"
LABEL = "TifloAcosta Pruebas 1.8"

def replace(path, old, new, count=1):
    text = path.read_text(encoding="utf-8")
    if text.count(old) != count:
        raise ValueError(f"Unexpected source shape: {path.name}: {old[:80]!r}")
    path.write_text(text.replace(old, new), encoding="utf-8")

def stage(root):
    root = Path(root).resolve()
    # A linked worktree uses a .git text pointer. Never mutate the normal checkout.
    if not (root / ".git").is_file() or not (root / ".git").read_text().startswith("gitdir: "):
        raise ValueError("A disposable linked Git worktree is required")
    if root == HERE.parent.parent.parent:
        raise ValueError("Never stage in source checkout")
    app = root / "mobile/android/app/build.gradle"
    library = root / "android-native-prototype/library/build.gradle"
    candidate = root / "android-native-prototype/neural-runtime-candidate"
    main = root / "android-native-prototype/app/src/main/java/com/tifloacosta/nativeprototype"
    manifest = main / "ReaderNeuralApprovedManifest.kt"
    # Separate scope in the *temporary* app only. There are no synthetic approvals.
    replace(manifest, "public18:Boolean=false)", "public18:Boolean=false,val ownerQA:Boolean=false)")
    start = """        val empty=Compiled(emptyMap(),emptyMap())
        val public=bundledPublicProvider()
        if(public!=null) return compilePublic18(public.publicApprovals()) ?: empty
        return compile(bundledDevelopmentProvider()?.developmentApprovals().orEmpty()) ?: empty"""
    replace(manifest, start, "        return ReaderNeuralAndroid18OwnerQARegistry.manifest()")
    replace(main / "ReaderNeuralAndroid18Scope.kt", "!manifest.public18 ||", "!manifest.ownerQA ||")
    replace(main / "ReaderNeuralInstallController.kt", "if(!manifest.public18)", "if(!manifest.ownerQA)")
    replace(candidate / "release/ReaderNeuralAndroid18RuntimeRegistry.kt", "!manifest.public18 ||", "!manifest.ownerQA ||")
    dst = candidate / "release/ReaderNeuralAndroid18OwnerQARegistry.kt"
    if dst.exists():
        raise ValueError("Unexpected pre-existing owner registry")
    shutil.copyfile(HERE / dst.name, dst)
    test = root / "android-native-prototype/library/src/test/java/com/tifloacosta/nativeprototype/ReaderNeuralAndroid18OwnerQAPackageTest.kt"
    test.parent.mkdir(parents=True,exist_ok=True)
    if test.exists():
        raise ValueError("Unexpected pre-existing owner test")
    shutil.copyfile(HERE / test.name,test)

    # Reuse the full integrated runtime's native compilation and explicit source
    # allowlist, but package those inputs in the independent debug variant only.
    g = candidate / "gradle.gradle"
    replace(g, "if (publicReview && !releaseInput)", "if (publicReview)")
    replace(g, "(releaseInput ? 'release' : 'debug')", "'debug'")
    replace(g, "releaseCompileOnly", "debugCompileOnly", 2)
    replace(g, "debugCompileOnly files(new File(input,'kuromoji-core.jar'),new File(input,'kuromoji-ipadic.jar'))",
            "debugCompileOnly files(new File(input,'kuromoji-core.jar'),new File(input,'kuromoji-ipadic.jar'))\n"
            "            testImplementation files(new File(input,'kuromoji-core.jar'),new File(input,'kuromoji-ipadic.jar'))\n"
            "            testImplementation zipTree(aar).matching { include 'classes.jar' }")
    replace(g, "'ReaderNeuralAndroid18PublicApprovalFactory.kt'", "'ReaderNeuralAndroid18OwnerQARegistry.kt'")
    replace(g, "android.sourceSets.release.java.srcDir(generated)", "android.sourceSets.debug.java.srcDir(generated)")
    replace(g, "'preReleaseBuild' || it.name == 'compileReleaseKotlin'", "'preDebugBuild' || it.name == 'compileDebugKotlin'")
    replace(app, "if (neuralReleaseInput && independentTest) throw new GradleException('No release candidate in independent test package')",
            "if (!neuralReleaseInput || !independentTest || neuralDebugInput) throw new GradleException('Owner QA requires independent debug and the four-engine runtime only')")
    replace(app, "neuralReleaseInput ? 'release' : 'debug'", "'debug'", 2)
    replace(app, "neuralReleaseInput ? 'releaseImplementation' : 'debugImplementation'", "'debugImplementation'")
    replace(app, "'releaseImplementation', files(new File(candidate,'kuromoji-core.jar')", "'debugImplementation', files(new File(candidate,'kuromoji-core.jar')")
    replace(app, "android.sourceSets.release.jniLibs.srcDir(magpieJni)", "android.sourceSets.debug.jniLibs.srcDir(magpieJni)")
    replace(app, "['arm64-v8a','x86_64'].each", "['arm64-v8a'].each")
    replace(app, "abiFilters 'arm64-v8a', 'armeabi-v7a', 'x86_64', 'x86'", "abiFilters 'arm64-v8a'")
    replace(library, "minSdk 24", "minSdk 28\n        ndk { abiFilters 'arm64-v8a' }")
    replace(app, "minSdkVersion rootProject.ext.minSdkVersion", "minSdkVersion 28")
    replace(app, 'applicationIdSuffix ".pruebas"', 'applicationIdSuffix ".pruebas18"')
    replace(candidate / "prepare-magpie-runtime.sh", "    x86_64) abis=(x86_64) ;;", "    x86_64) abis=(x86_64) ;;\n    arm64-v8a) abis=(arm64-v8a) ;;")
    # Keep the existing independent identity safeguards.  Use a fresh package to
    # avoid collisions with every earlier test APK and the installed Play app.
    replace(root / "mobile/android/app/src/main/java/com/tifloacosta/app/TifloAcostaApplication.java",
            '"com.tifloacosta.app.pruebas"', f'"{OWNER}"')
    activity = main / "NativePrototypeActivity.kt"
    replace(activity, '"com.tifloacosta.app.pruebas"', f'"{OWNER}"', 2)
    replace(activity, '"TifloAcosta Pruebas"', f'"{LABEL}"')
    overlay = root / "mobile/android/app/src/independentTest/AndroidManifest.xml"
    replace(overlay, 'android:label="TifloAcosta Pruebas"', f'android:label="{LABEL}"', 3)
    print("Staged ARM64 owner QA only; no public approval provider, separate package and local storage.")

if __name__ == "__main__":
    stage(sys.argv[1])
