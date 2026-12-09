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
}
