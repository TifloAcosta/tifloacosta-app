import Foundation
@main struct MagpieRangeSmoke {
    static func main() {
        let source = ReaderNeuralMagpieRange.source
        let members: [(String,Int64,Int64,Int64,String)] = [
            ("05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict",3580284,3072,3583355,"6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745"),
            ("41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",68,10907136,10907203,"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf"),
            ("61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722",1606,10909184,10910789,"b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec"),
            ("74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt",5419,10912768,10918186,"252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e"),
            ("7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict",2230910,10919936,13150845,"94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669"),
            ("c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym",44566,13152768,13197333,"771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef"),
            ("cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict",4313907,13199360,17513266,"5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094"),
            ("dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt",3093097,1459781120,1462874216,"7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa"),
            ("339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict",7319864,1462876160,1470196023,"3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc"),
            ("model_config.yaml",8358,1470197760,1470206117,"9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4")
        ]
        for (name,size,start,end,sha) in members {
            let m = ReaderNeuralMagpieRange.member(source:source,name:name,bytes:size,sha:sha)!
            precondition(m.start==start && m.end==end && m.bytes==size)
            precondition(ReaderNeuralMagpieRange.member(source:source,name:name,bytes:size+1,sha:sha)==nil)
            precondition(ReaderNeuralMagpieRange.member(source:source,name:name,bytes:size,sha:String(repeating:"0",count:64))==nil)
            precondition(ReaderNeuralMagpieRange.member(source:source+"x",name:name,bytes:size,sha:sha)==nil)
            let tag = "\"immutable\""
            let range = "bytes \(start)-\(end)/1470208000"
            precondition(ReaderNeuralMagpieRange.accept(member:m,resume:nil,status:206,length:size,range:range,etag:tag,encoding:nil)?.remaining==size)
            for status in [200,416] {
                precondition(ReaderNeuralMagpieRange.accept(member:m,resume:nil,status:status,length:size,range:range,etag:tag,encoding:nil)==nil)
            }
            precondition(ReaderNeuralMagpieRange.accept(member:m,resume:nil,status:206,length:size,range:range+"0",etag:tag,encoding:nil)==nil)
            precondition(ReaderNeuralMagpieRange.accept(member:m,resume:nil,status:206,length:size,range:range,etag:tag,encoding:"gzip")==nil)
            let offset:Int64 = 1
            let resume=ReaderNeuralTransferPolicy.Resume(offset:offset,etag:tag)
            let next="bytes \(start+offset)-\(end)/1470208000"
            precondition(ReaderNeuralMagpieRange.accept(member:m,resume:resume,status:206,length:size-offset,range:next,etag:tag,encoding:nil)?.remaining==size-offset)
            precondition(ReaderNeuralMagpieRange.accept(member:m,resume:resume,status:206,length:size-offset,range:next,etag:"\"changed\"",encoding:nil)==nil)
        }
        precondition(ReaderNeuralPinnedRedirectPolicy.next(source:source,current:source,location:"https://us.aws.cdn.hf.co/xet-bridge-us/model?signature=opaque",status:302,hops:0) != nil)
        print("All 10 exact Magpie member range policies passed")
    }
}
