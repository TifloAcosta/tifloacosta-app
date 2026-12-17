import Foundation
import XCTest
@testable import TifloAcostaNative

final class SafeNeuralTests: XCTestCase {
    func testSupertonicTermsRequireAcceptance() async throws {
        let defaults=UserDefaults.standard
        let key=ReaderNeuralSupertonicTerms.acceptanceKey
        let previous=defaults.object(forKey:key)
        defer { if let previous { defaults.set(previous,forKey:key) } else { defaults.removeObject(forKey:key) } }
        defaults.removeObject(forKey:key)
        XCTAssertNotNil(ReaderNeuralSupertonicTerms.checkedText())
        XCTAssertFalse(ReaderNeuralSupertonicTerms.accepted())
        XCTAssertFalse(ReaderNeuralSupertonicTerms.permitted("supertonic3:F1:es"))
        XCTAssertTrue(ReaderNeuralSupertonicTerms.permitted("kokoro:af_alloy"))
        XCTAssertTrue(ReaderNeuralSupertonicTerms.permitted("kitten-pico-es:elena:es"))
        XCTAssertTrue(ReaderNeuralSupertonicTerms.permitted("magpie:0:es"))
        let root=FileManager.default.temporaryDirectory.appendingPathComponent("terms-neural-"+UUID().uuidString,isDirectory:true)
        try FileManager.default.createDirectory(at:root,withIntermediateDirectories:false)
        defer {try? FileManager.default.removeItem(at:root)}
        let installer=ReaderNeuralVoiceInstaller.production(root:root)
        let denied=await installer.install("supertonic3:F1:es",stop:{.proceed},progress:{_,_ in})
        XCTAssertEqual(denied,.notApproved)
        XCTAssertFalse(FileManager.default.fileExists(atPath:root.appendingPathComponent("packages").path))
        defaults.set(String(repeating:"0",count:64),forKey:key)
        XCTAssertFalse(ReaderNeuralSupertonicTerms.accepted())
        XCTAssertTrue(ReaderNeuralSupertonicTerms.accept())
        XCTAssertTrue(ReaderNeuralSupertonicTerms.accepted())
        XCTAssertTrue(ReaderNeuralSupertonicTerms.permitted("supertonic3:F1:es"))
        print("SAFE_TERMS_PASS: exact terms, deliberate acceptance, only Supertonic gated, no preacceptance transfer")
    }

    func testInstalledSafeRuntime() async throws {
        let defaults=UserDefaults.standard
        let key=ReaderNeuralSupertonicTerms.acceptanceKey
        let previous=defaults.object(forKey:key)
        defer { if let previous { defaults.set(previous,forKey:key) } else { defaults.removeObject(forKey:key) } }
        XCTAssertTrue(ReaderNeuralSupertonicTerms.accept())
        let manifest=ReaderNeuralApprovedManifest.production()
        let adapters=ReaderNeuralNativeAdapters.production()
        XCTAssertEqual(Bundle.main.bundleIdentifier,"com.tifloacosta.diagnostic.neuralsafe")
        let catalogURL=try XCTUnwrap(Bundle.main.url(forResource:"reader-neural-voice-catalog",withExtension:"json"))
        let catalog=try ReaderNeuralCatalog.decode(Data(contentsOf:catalogURL))
        XCTAssertEqual(catalog.voices.count,86)
        XCTAssertEqual(Set(catalog.voices.map(\.id)),Set(manifest.voices.keys))
        XCTAssertEqual(Set(catalog.engines.map(\.id)),Set(["kokoro","supertonic3","kitten-pico-es","magpie"]))
        XCTAssertNil(Bundle.main.url(forResource:"moss-pins",withExtension:"json"))
        XCTAssertEqual(manifest.voices.count,86)
        XCTAssertEqual(adapters.count,86)
        XCTAssertEqual(Set(adapters.map{$0.runtime.choice.voice}),Set(manifest.voices.keys))
        XCTAssertEqual(Set(adapters.map{$0.runtime.choice.voice.split(separator:":").first.map(String.init) ?? ""}),Set(["kokoro","supertonic3","kitten-pico-es","magpie"]))
        for adapter in adapters {
            XCTAssertTrue(adapter.runtime.offline)
            XCTAssertEqual(adapter.runtime.uses,Set([.reading,.preview,.audio,.daisy]))
            XCTAssertEqual(adapter.runtime.choice.packages,Set(manifest.voices[adapter.runtime.choice.voice] ?? []))
        }
        let root=FileManager.default.temporaryDirectory.appendingPathComponent("safe-neural-"+UUID().uuidString,isDirectory:true)
        try FileManager.default.createDirectory(at:root,withIntermediateDirectories:false)
        defer {try? FileManager.default.removeItem(at:root)}
        let installer=ReaderNeuralVoiceInstaller.production(root:root)
        let owner=ReaderNeuralNativeRuntimeOwner(approved:manifest.voices.mapValues{Set($0)},adapters:adapters,
            installed:{choice in
                guard let lease=installer.acquireReadingAccess(choice.voice,expectedPackages:choice.packages) else{return false}
                installer.releaseReadingAccess(lease);return true
            },acquire:{installer.acquireReadingAccess($0.voice,expectedPackages:$0.packages)},
            release:{installer.releaseReadingAccess($0)})
        let samples:[(String,String)]=[
            ("kokoro:af_alloy","Hello. Today we read a book."),
            ("supertonic3:F1:es","Hola. Hoy leemos un libro."),
            ("kitten-pico-es:elena:es","Hola. Esta es una nueva voz."),
            ("magpie:0:es","Hola. Esta es una nueva voz.")
        ]
        for (voice,phrase) in samples {
            print("SAFE_INSTALL_START",voice)
            let result=await installer.install(voice,stop:{.proceed},progress:{_,_ in})
            guard result == .installed else { XCTFail("Install failed \(voice): \(result)");return }
            let ids=try XCTUnwrap(manifest.voices[voice])
            let choice=ReaderNeuralReadingGate.Choice(voice:voice,packages:Set(ids))
            for use in [ReaderNeuralReadingGate.Use.reading,.preview,.audio,.daisy] {
                guard case .started(let id,_)=owner.start(.neural(choice),use:use) else {
                    XCTFail("Runtime did not start \(voice) \(use)");return
                }
                do {
                    let wav=try owner.render(id,text:phrase,cancelled:{false})
                    XCTAssertNotNil(ReaderNeuralAudioContract.validate(wav))
                    XCTAssertGreaterThan(wav.count,2444)
                    print("SAFE_WAV",voice,use,wav.count)
                    XCTAssertTrue(try owner.close(id))
                } catch {
                    _=try? owner.close(id);throw error
                }
            }
        }
        XCTAssertFalse(owner.hasSession)
        XCTAssertEqual(owner.choices(use:.reading).count,samples.count)
        print("SAFE_PASS: 86 registered voices, actual installed representative of every engine, all four uses")
    }
}

