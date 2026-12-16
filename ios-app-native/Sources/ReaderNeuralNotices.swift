import Foundation
import SwiftUI

// Only fixed, packaged local notices. Do not fetch embedded URLs.
struct ReaderNeuralNotices:View {
    let language:String
    private let files=["g2p-license","g2p-licenses","g2p-notice","hclust-cpp-license","kaldi-decoder-license","kaldi-hmm-gmm-license","kaldi-native-fbank-license","kaldi-native-io-license","kaldifst-license","kissfft-bsd-license","kissfft-copying-license","kissfft-unlicense-license","KittenML-Attribution","kokoro-license","kokoro-original-readme","kokoro-original-voices","onnxruntime-license","onnxruntime-third-party-notices","openfst-license","sherpa-license","simple-sentencepiece-license","utf8proc-license","nemo-speech-license","nemo-speech-notice","nemo-speech-third-party-notices","nemo-miniaudio-license","nemo-ggml-llama-license","sentencepiece-license","sentencepiece-absl-license","sentencepiece-protobuf-lite-license","sentencepiece-darts-clone-license","sentencepiece-esaxx-license","mediapipe-license","supertonic-openrail-m","kitten-model-card","speech-swift-license","pinyin-to-ipa-license","moss-tts-model-card","moss-codec-model-card","magpie-tts-model-card","magpie-codec-model-card","phonon-conversion-model-card","phonon-original-model-card","nvidia-open-model-license-2025","nvidia-open-model-license-2024","nvidia-trustworthy-ai-terms","nvidia-model-notice","nemo-dictionary-source-license","cmudict-license","cmudict-attribution","moss-source-license","mediapipe-litert-license","mediapipe-litert-lm-license","mediapipe-xnnpack-license","mediapipe-abseil-license","mediapipe-protobuf-license","mediapipe-re2-license","mediapipe-cpuinfo-license","mediapipe-pthreadpool-license","mediapipe-fp16-license","mediapipe-zlib-license","mediapipe-sentencepiece-license","mediapipe-miniaudio-license","mediapipe-stb-license","mediapipe-nlohmann-json-license","mediapipe-kissfft-license","mediapipe-audio-tools-license","mediapipe-glog-license","mediapipe-safeint-license","mediapipe-opencv-ios-source-license","mediapipe-opencv-ios-binary-license","mediapipe-gflags-license","mediapipe-flatbuffers-license","mediapipe-opencv-5-1-license","mediapipe-eigen-mpl-license","mediapipe-eigen-bsd-license","mediapipe-eigen-readme","mediapipe-eigen-source","mediapipe-pffft-license"]
    private var title:String {
        ["es":"Licencias y atribuciones","en":"Licenses and attributions","pt":"Licenças e atribuições","fr":"Licences et attributions","de":"Lizenzen und Namensnennungen","it":"Licenze e attribuzioni"][language] ?? "Licencias y atribuciones"
    }
    private var available:[String] {files.filter{Bundle.main.url(forResource:$0,withExtension:"txt") != nil}}
    var body:some View {
        if !available.isEmpty {
            NavigationLink {
                List(available,id:\.self){name in
                    NavigationLink {
                        ReaderNeuralNoticeText(name:name,language:language)
                    } label:{Text(verbatim:name.replacingOccurrences(of:"-",with:" "))}
                }.navigationTitle(Text(verbatim:title))
            } label:{Text(verbatim:title)}
        }
    }
}
private struct ReaderNeuralNoticeText:View {
    let name:String
    let language:String
    @State private var parts:[String]=[]
    var body:some View {
        List {
            ForEach(Array(parts.enumerated()),id:\.offset){entry in Text(verbatim:entry.element).textSelection(.enabled)}
        }
        .navigationTitle(Text(verbatim:name.replacingOccurrences(of:"-",with:" ")))
        .task {
            let resource=Bundle.main.url(forResource:name,withExtension:"txt")
            parts=await Task.detached {
                guard let resource,let content=try? String(contentsOf:resource,encoding:.utf8) else {
                    return [ReaderNeuralCopy.text(8,language:language)]
                }
                var start=content.startIndex,result:[String]=[]
                while start<content.endIndex {
                    let end=content.index(start,offsetBy:1800,limitedBy:content.endIndex) ?? content.endIndex
                    result.append(String(content[start..<end]));start=end
                }
                return result
            }.value
        }
    }
}
