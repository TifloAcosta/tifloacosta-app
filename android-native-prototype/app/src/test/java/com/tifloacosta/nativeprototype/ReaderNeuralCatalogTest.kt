package com.tifloacosta.nativeprototype

import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class ReaderNeuralCatalogTest {
    private val raw = checkNotNull(javaClass.classLoader?.getResourceAsStream("reader-neural-voice-catalog.json")).use { it.readBytes() }
    private val catalog = ReaderNeuralCatalog.decode(raw)
    @Test fun evidenceAndFiltering() {
        assertEquals(6, catalog.engines.size)
        assertEquals(102, catalog.voices.size)
        assertEquals(54, catalog.voices.count { it.engine == "kokoro" })
        assertTrue(catalog.voices.filter { it.engine == "phonon-en" }.all { it.locale == "en-US" })
        assertEquals(8, catalog.filtered("en-GB").size)
        assertTrue(catalog.filtered("en").size > 28)
        assertTrue(catalog.filtered("es-ES").isEmpty())
        assertTrue(catalog.filtered("ar").any { it.providerLocale == "ar-MSA" })
        assertTrue(catalog.filtered("ar-MSA").isEmpty())
    }
    @Test fun android18ScopeMatchesPublicIosIdentities() {
        val scoped=catalog.forAndroid18()
        assertEquals(86,scoped.voices.size)
        assertEquals(mapOf("kokoro" to 50,"supertonic3" to 19,"kitten-pico-es" to 4,"magpie" to 13),
            scoped.voices.groupingBy { it.engine }.eachCount())
        assertTrue(ReaderNeuralAndroid18Scope.exactIDs(scoped.voices.map { it.id }))
        assertTrue(scoped.voices.all(ReaderNeuralAndroid18Scope::accepts))
        assertTrue(scoped.voices.none { it.engine=="kokoro" && it.locale=="hi" })
        assertTrue(scoped.voices.any { it.engine=="magpie" && it.locale=="hi" })
        assertTrue(scoped.voices.all { it.preview==null })
        assertEquals(102,catalog.voices.size)
        val root=JSONObject(raw.toString(Charsets.UTF_8))
        val voice=root.getJSONArray("voices").getJSONObject(0)
        voice.put("providerVoice","incorrect")
        assertTrue(runCatching { ReaderNeuralCatalog.decode(root.toString().toByteArray()).forAndroid18() }.isFailure)
    }
    @Test fun noFullRuntimeUsesWithoutExactPublicReview() {
        val ids=ReaderNeuralAndroid18Scope.voiceIDs
        val choice=ReaderNeuralReadingGate.Choice("kokoro:af_alloy",setOf("package"))
        val preview=ReaderNeuralReadingGate.Runtime(choice,setOf(ReaderNeuralReadingGate.Use.PREVIEW),true)
        val bindings=ids.associateWith { listOf("package") }
        val manifest=ReaderNeuralApprovedManifest.Compiled(bindings,emptyMap())
        assertEquals(preview.uses,ReaderNeuralAndroid18Scope.uses(manifest,preview))
        assertEquals(preview.uses,ReaderNeuralAndroid18Scope.uses(manifest.copy(voices=bindings-choice.voice,public18=true),preview))
        assertEquals(preview.uses,ReaderNeuralAndroid18Scope.uses(manifest.copy(public18=true),preview.copy(choice=choice.copy(packages=setOf("other")))))
        assertEquals(ReaderNeuralReadingGate.Use.entries.toSet(),ReaderNeuralAndroid18Scope.uses(manifest.copy(public18=true),preview))
        assertNull(ReaderNeuralApprovedManifest.compilePublic18(emptyList()))
    }
    @Test fun compatibilityAndBlockedActions() {
        val e = catalog.engines.first()
        assertEquals(ReaderNeuralCatalog.Compatibility.IncompatibleRoute(28), catalog.compatibility(e, 24))
        assertEquals(ReaderNeuralCatalog.Compatibility.IncompatibleRoute(28), catalog.compatibility(e, 26))
        assertEquals(ReaderNeuralCatalog.Compatibility.Evaluation, catalog.compatibility(e, 35))
        assertEquals(ReaderNeuralCatalog.Compatibility.Unknown, catalog.compatibility(e, null))
        assertTrue(catalog.voices.all { !catalog.canDownload(it) && !catalog.canSelectForReading(it) })
        assertEquals(40,catalog.voices.count { catalog.approvedPreview(it) != null })
    }
    private fun fixture(): Pair<JSONObject, JSONObject> {
        val root = JSONObject(raw.toString(Charsets.UTF_8))
        val voice = root.getJSONArray("voices").getJSONObject(0)
        val p = JSONObject().put("rightsApproved",true).put("voiceId",voice.getString("id"))
            .put("locale",voice.getString("locale")).put("url","https://tifloacosta.com/voices/example.wav")
            .put("sha256","ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            .put("bytes",3).put("mimeType","audio/wav").put("durationSeconds",1)
        voice.put("preview",p)
        return root to p
    }
    @Test fun sampleGateAndRealHash() {
        val (root, _) = fixture()
        val c = ReaderNeuralCatalog.decode(root.toString().toByteArray())
        val v = c.voices.first()
        assertNotNull(c.approvedPreview(v))
        assertTrue(c.verifySample("abc".toByteArray(),v))
        assertFalse(c.verifySample("abd".toByteArray(),v))
        assertFalse(c.verifySample("abcd".toByteArray(),v))
    }
    @Test fun rejectsUnsafeMetadata() {
        for ((key,value) in listOf("rightsApproved" to false, "voiceId" to "wrong", "locale" to "es",
            "url" to "https://tifloacosta.com.evil.example/a.wav",
            "url" to "https://evil.example@tifloacosta.com/a.wav",
            "url" to "https://tifloacosta.com/", "url" to "https://tifloacosta.com", "bytes" to 4194305, "durationSeconds" to 31)) {
            val (root,p) = fixture()
            p.put(key,value)
            assertTrue(runCatching { ReaderNeuralCatalog.decode(root.toString().toByteArray()) }.isFailure)
        }
    }
}
