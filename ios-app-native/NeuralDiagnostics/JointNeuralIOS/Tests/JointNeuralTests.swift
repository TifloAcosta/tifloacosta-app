import Foundation
import XCTest
@testable import TifloAcostaNative

final class JointNeuralTests: XCTestCase {
    func testInstalledSixEngineRuntime() async throws {
        let manifest=ReaderNeuralApprovedManifest.production()
        let adapters=ReaderNeuralNativeAdapters.production()
        XCTAssertEqual(Bundle.main.bundleIdentifier,"com.tifloacosta.diagnostic.neuraljoint")
        XCTAssertEqual(manifest.voices.count,98)
        XCTAssertEqual(adapters.count,98)
        XCTAssertEqual(Set(adapters.map{$0.runtime.choice.voice}),Set(manifest.voices.keys))
        XCTAssertEqual(Set(adapters.map{$0.runtime.choice.voice.split(separator:":").first.map(String.init) ?? ""}),Set(["kokoro","phonon-en","supertonic3","kitten-pico-es","moss-nano","magpie"]))
        for adapter in adapters {
            XCTAssertTrue(adapter.runtime.offline)
            XCTAssertEqual(adapter.runtime.uses,Set([.reading,.preview,.audio,.daisy]))
            XCTAssertEqual(adapter.runtime.choice.packages,Set(manifest.voices[adapter.runtime.choice.voice] ?? []))
        }
        let root=FileManager.default.temporaryDirectory.appendingPathComponent("joint-neural-"+UUID().uuidString,isDirectory:true)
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
            ("phonon-en:freya","Hello. This is a new voice."),
            ("supertonic3:F1:es","Hola. Hoy leemos un libro."),
            ("kitten-pico-es:elena:es","Hola. Esta es una nueva voz."),
            ("moss-nano:Junhao:es","Hola. Hoy leemos un libro."),
            ("magpie:0:es","Hola. Esta es una nueva voz.")
        ]
        for (voice,phrase) in samples {
            print("JOINT_INSTALL_START",voice)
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
                    print("JOINT_WAV",voice,use,wav.count)
                    XCTAssertTrue(try owner.close(id))
                } catch {
                    _=try? owner.close(id);throw error
                }
            }
        }
        XCTAssertFalse(owner.hasSession)
        XCTAssertEqual(owner.choices(use:.reading).count,samples.count)
        print("JOINT_PASS: 98 registered voices, actual installed representative of every engine, all four uses")
    }
}
