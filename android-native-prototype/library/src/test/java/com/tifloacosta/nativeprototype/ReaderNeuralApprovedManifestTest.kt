package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.security.MessageDigest

class ReaderNeuralApprovedManifestTest {
    @Test fun canonicalIdentityAndFailClosedApproval() {
        val m=ReaderNeuralApprovedManifest
        val h="a".repeat(64);val e="b".repeat(64)
        val f=ReaderNeuralApprovedManifest.DataFile("https://example.invalid/v1/model.onnx",
            ReaderNeuralModelVerifier.Artifact("model.onnx",3,h),"Apache-2.0",e)
        val p=ReaderNeuralApprovedManifest.Package(listOf(f))
        val expected=MessageDigest.getInstance("SHA-256").digest(("tiflo-neural-package-v1\nmodel.onnx\t3\taaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\thttps://example.invalid/v1/model.onnx\tApache-2.0\tbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\n").toByteArray(Charsets.UTF_8))
            .joinToString(""){ "%02x".format(it.toInt() and 255) }
        assertEquals(expected,m.packageID(p))
        assertNotEquals(expected,m.packageID(p.copy(files=listOf(f.copy(license="MIT")))))
        assertNull(m.packageID(p.copy(files=listOf(f.copy(source="http://example.invalid/model.onnx")))))
        val a=ReaderNeuralApprovedManifest.Approval("kokoro:a",listOf(p),e,e,e,true,true)
        val result=requireNotNull(m.compile(listOf(a,a.copy(voice="kokoro:b"))))
        assertEquals(listOf(expected),result.voices["kokoro:a"])
        assertEquals(1,result.packages.size)
        assertNull(m.compile(listOf(a.copy(noAdditionalCost=false))))
        assertNull(m.compile(listOf(a.copy(readingEvidence=""))))
        assertNull(m.compile(listOf(a,a)))
        assertTrue(m.production().voices.isEmpty())
    }
}
