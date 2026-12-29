package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*

class ReaderNeuralTransferPolicyTest {
    @Test fun onlyPinnedHttpsShape() {
        val p = ReaderNeuralTransferPolicy
        assertTrue(p.validSource("https://example.invalid/v1/model.onnx"))
        for (u in listOf("http://example.invalid/v1/model.onnx", "https://user@example.invalid/v1/model.onnx",
            "https://example.invalid:443/v1/model.onnx", "https://example.invalid/v1/model.onnx?x=1",
            "https://example.invalid/v1/../model.onnx", "https://example.invalid/v1/%2e%2e/model.onnx",
            "https://example.invalid/v1//model.onnx", "https://example.invalid/")) assertFalse(u,p.validSource(u))
    }
    @Test fun freshAndResumedResponses() {
        val p = ReaderNeuralTransferPolicy
        val tag = "\"v1\""
        val r = ReaderNeuralTransferPolicy.Resume(40,tag)
        assertEquals(100L,p.accept(100,null,200,100,null,tag,null)?.remaining)
        assertNull(p.accept(100,null,302,100,null,tag,null))
        assertNull(p.accept(100,null,200,99,null,tag,null))
        assertNull(p.accept(100,null,200,100,null,tag,"gzip"))
        assertNull(p.accept(100,null,206,100,"bytes 0-99/100",tag,null))
        assertNull(p.accept(100,null,200,100,null,"W/\"v1\"",null)?.strongETag)
        assertEquals(60L,p.accept(100,r,206,60,"bytes 40-99/100",tag,"identity")?.remaining)
        assertNull(p.accept(100,r,200,100,null,tag,null))
        assertNull(p.accept(100,r,206,60,"bytes 40-99/100","\"v2\"",null))
        assertNull(p.accept(100,r,206,60,"bytes 39-99/100",tag,null))
        assertNull(p.accept(100,r,206,60,"bytes 40-99/101",tag,null))
        assertNull(p.accept(100,r,206,61,"bytes 40-99/100",tag,null))
        assertNull(p.accept(100,r,206,60,"bytes 40-99/100",null,null))
        assertNull(p.accept(100,r.copy(offset=100),206,0,"bytes 100-99/100",tag,null))
    }

    @Test fun exactMagpieAndKittenDataNamesOnly() {
        val p=ReaderNeuralTransferPolicy
        assertTrue(p.validSource(ReaderNeuralMagpieRange.CODEC_SOURCE))
        assertFalse(p.validSource(ReaderNeuralMagpieRange.CODEC_SOURCE.replace("fc00890b604aa2de298d2641ffc6c5f6caf8c4d7","main")))
        val exact = listOf(
            ReaderNeuralModelVerifier.Artifact("05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict",3580284L,"6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745"),
            ReaderNeuralModelVerifier.Artifact("41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",68L,"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf"),
            ReaderNeuralModelVerifier.Artifact("61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722",1606L,"b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec"),
            ReaderNeuralModelVerifier.Artifact("74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt",5419L,"252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e"),
            ReaderNeuralModelVerifier.Artifact("7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict",2230910L,"94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669"),
            ReaderNeuralModelVerifier.Artifact("c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym",44566L,"771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef"),
            ReaderNeuralModelVerifier.Artifact("cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict",4313907L,"5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094"),
            ReaderNeuralModelVerifier.Artifact("dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt",3093097L,"7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa"),
            ReaderNeuralModelVerifier.Artifact("339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict",7319864L,"3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc"),
            ReaderNeuralModelVerifier.Artifact("model_config.yaml",8358L,"9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4"))
        assertEquals(20598079L,ReaderNeuralModelVerifier.requiredBytes(exact))
        for (pin in exact) {
            assertNotNull(ReaderNeuralMagpieRange.member(ReaderNeuralMagpieRange.SOURCE,pin.name,pin.bytes,pin.sha256))
            assertFalse(ReaderNeuralMagpieRange.validPin(ReaderNeuralMagpieRange.SOURCE,pin.name,pin.bytes+1,pin.sha256))
            assertFalse(ReaderNeuralMagpieRange.validPin("https://example.invalid/data",pin.name,pin.bytes,pin.sha256))
            assertFalse(ReaderNeuralMagpieRange.validPin(ReaderNeuralMagpieRange.SOURCE,pin.name,pin.bytes,"0".repeat(64)))
        }
        for(name in listOf("voices.npz","magpie_tts_multilingual_357m.v2607.f16.gguf",
            "nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf")) {
            assertEquals(1L,ReaderNeuralModelVerifier.requiredBytes(listOf(ReaderNeuralModelVerifier.Artifact(name,1,"a".repeat(64)))))
        }
        for(name in listOf("other.npz","unreviewed.gguf","arbitrary.dict","arbitrary.yaml","model.nemo","../voices.npz","a.tar")) {
            assertNull(ReaderNeuralModelVerifier.requiredBytes(listOf(ReaderNeuralModelVerifier.Artifact(name,1,"a".repeat(64)))))
        }
    }

    @Test fun archiveRangeNeverAcceptsWrongStatusOrRangeOrResumeValidator() {
        val range=ReaderNeuralMagpieRange
        val member=range.member(range.SOURCE,
            "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",
            68,"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf")!!
        val tag="\"archive\""
        val first="bytes 10907136-10907203/1470208000"
        assertEquals(68L,range.accept(member,null,206,68,first,tag,"identity")?.remaining)
        assertNull(range.accept(member,null,200,68,first,tag,null))
        assertNull(range.accept(member,null,206,68,"bytes 10907135-10907202/1470208000",tag,null))
        assertNull(range.accept(member,null,206,68,"bytes 10907136-10907203/68",tag,null))
        assertNull(range.accept(member,null,206,69,first,tag,null))
        assertNull(range.accept(member,null,206,68,first,tag,"gzip"))
        val resume=ReaderNeuralTransferPolicy.Resume(40,tag)
        val rest="bytes 10907176-10907203/1470208000"
        assertEquals(28L,range.accept(member,resume,206,28,rest,tag,null)?.remaining)
        assertNull(range.accept(member,resume,206,28,rest,"\"changed\"",null))
        assertNull(range.accept(member,resume,206,28,rest,null,null))
        assertNull(range.accept(member,resume,206,68,first,tag,null))
    }

    @Test fun redirectScopeExtendsOnlyToRetainedExactAssets() {
        val cdn="https://us.aws.cdn.hf.co/xet-bridge-us/fixed/item?signature=opaque"
        val sources=listOf(ReaderNeuralMagpieRange.SOURCE,ReaderNeuralMagpieRange.CODEC_SOURCE,
            "https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/voices_es.npz",
            "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/voice.bin")
        for (source in sources) {
            assertEquals(cdn,ReaderNeuralPinnedRedirectPolicy.next(source,source,cdn,302,0))
            assertNull(ReaderNeuralPinnedRedirectPolicy.next(source,source,"https://evil.example/xet-bridge-us/fixed",302,0))
            val modified=source.substringBeforeLast('/')+"/unreviewed.bin"
            assertNull(ReaderNeuralPinnedRedirectPolicy.next(modified,modified,cdn,302,0))
        }
    }
}
