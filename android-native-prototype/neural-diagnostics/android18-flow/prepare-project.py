#!/usr/bin/env python3
"""Stage a private emulator-only app from the actual integrated native sources.
The checkout and production Gradle definitions are never modified.
No public approvals, signing keys, application credentials or upload.
"""
import pathlib
import shutil
import sys
import re

repo, destination = map(lambda value: pathlib.Path(value).resolve(), sys.argv[1:])
assert not destination.exists()
destination.mkdir(parents=True)
native = destination / "native"
shutil.copytree(repo / "android-native-prototype", native,
                ignore=shutil.ignore_patterns("build", ".gradle", ".cxx", "__pycache__", "local.properties"))
module = native / "library"
build = module / "build.gradle"
text = build.read_text()
old = "apply plugin: 'com.android.library'"
assert text.count(old) == 1
text = text.replace(old, "apply plugin: 'com.android.application'", 1)
old = """androidComponents {
    beforeVariants(selector().all()) { variantBuilder ->
        variantBuilder.enableAndroidTest = false
    }
}"""
assert text.count(old) == 1
text = text.replace(old, "", 1)
# Use the actual library's compile dependencies, resources, CMake bridge,
# generated candidate source allowlist and Android manifest. Only the test
# container changes: private ID, x86_64, API 26 minimum and debug signing.
text += '''
android {
    defaultConfig {
        applicationId 'org.tifloacosta.neural18diagnostic'
        minSdk 26
        targetSdk 35
        ndk { abiFilters 'x86_64' }
        testApplicationId 'org.tifloacosta.neural18diagnostic.test'
        testInstrumentationRunner 'androidx.test.runner.AndroidJUnitRunner'
    }
    compileOptions { coreLibraryDesugaringEnabled true }
    testBuildType 'release'
    buildTypes {
        release {
            minifyEnabled false
            signingConfig signingConfigs.debug
        }
    }
    sourceSets.androidTest.java.srcDir '../neural-diagnostics/android18-flow'
    def candidate = rootProject.file(providers.gradleProperty('tifloNeuralReleaseCandidateDir').get())
    sourceSets.release.jniLibs.srcDir(new File(candidate,'magpie-jni'))
    sourceSets.release.assets.srcDir(new File(candidate,'notices'))
    packagingOptions.resources.merges += ['META-INF/LICENSE.md','META-INF/NOTICE.md','META-INF/CONTRIBUTORS.md']
}
dependencies {
    coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs:2.1.5'
    androidTestImplementation 'androidx.test:runner:1.7.0'
    androidTestImplementation 'junit:junit:4.13.2'
}
'''
build.write_text(text)
candidate = native / "neural-runtime-candidate" / "gradle.gradle"
text = candidate.read_text()
old = """            releaseCompileOnly zipTree(aar).matching { include 'classes.jar' }
            releaseCompileOnly files(new File(input,'kuromoji-core.jar'),new File(input,'kuromoji-ipadic.jar'))"""
assert text.count(old) == 1
# In the real integrated library the app packages its runtime deps. Here the
# private test module is the application and must package those exact inputs.
candidate.write_text(text.replace(old, """            releaseImplementation files(aar)
            releaseImplementation files(new File(input,'kuromoji-core.jar'),new File(input,'kuromoji-ipadic.jar'))""", 1))
manifest = module / "src/main/AndroidManifest.xml"
text = manifest.read_text()
old = '<manifest xmlns:android="http://schemas.android.com/apk/res/android">'
assert text.count(old) == 1
manifest.write_text(text.replace(old, old+'\n    <uses-permission android:name="android.permission.INTERNET" />', 1))
(destination / "settings.gradle").write_text("""
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
rootProject.name = 'Neural18FlowDiagnostic'
include ':tifloacosta-native'
project(':tifloacosta-native').projectDir = file('native/library')
""")
(destination / "build.gradle").write_text("""
buildscript {
    repositories { google(); mavenCentral() }
    dependencies {
        classpath 'com.android.tools.build:gradle:8.13.0'
        classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.21'
        classpath 'org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.3.21'
    }
}
allprojects {
    repositories { google(); mavenCentral() }
    configurations.configureEach {
        resolutionStrategy.eachDependency { details ->
            if (details.requested.group == 'org.jetbrains.kotlin' &&
                    details.requested.name in ['kotlin-stdlib-jdk7', 'kotlin-stdlib-jdk8']) {
                details.useVersion '1.8.22'
            }
        }
    }
}
""")
(destination / "gradle.properties").write_text("android.useAndroidX=true\norg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8\n")
print("Staged private diagnostic application; production sources and approval registry unchanged.")
