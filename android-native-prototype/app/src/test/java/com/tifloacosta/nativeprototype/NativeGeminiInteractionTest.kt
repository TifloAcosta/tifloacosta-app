package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject

class NativeGeminiInteractionTest {
    @Test fun verbatimStatelessAndSingleAudio() {
        val p=NativeGeminiInteraction.payload("Hola, mañana.","Kore")
        assertFalse(p.getBoolean("store"))
        assertEquals("Hola, mañana.",p.getJSONArray("input").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
        assertEquals("Kore",p.getJSONObject("generation_config").getJSONArray("speech_config").getJSONObject(0).getString("voice"))
        val r=JSONObject("""{"status":"completed","steps":[{"type":"model_output","content":[{"type":"audio","mime_type":"audio/wav","data":"YWJj"}]}]}""")
        assertEquals("YWJj",NativeGeminiInteraction.encodedAudio(r))
        r.put("status","failed")
        assertTrue(runCatching{NativeGeminiInteraction.encodedAudio(r)}.isFailure)
        assertEquals(NativeGeminiInteraction.Failure.REFUSED,NativeGeminiInteraction.status(403))
        assertEquals(NativeGeminiInteraction.Failure.QUOTA,NativeGeminiInteraction.status(429))
        assertEquals(NativeGeminiInteraction.Failure.MODEL_UNAVAILABLE,NativeGeminiInteraction.status(404))
        assertFalse(NativeGeminiInteraction.validWav("RIFF".toByteArray()))
        val wave=intArrayOf(82,73,70,70,38,0,0,0,87,65,86,69,102,109,116,32,16,0,0,0,1,0,1,0,192,93,0,0,128,187,0,0,2,0,16,0,100,97,116,97,2,0,0,0,1,0).map{it.toByte()}.toByteArray()
        assertTrue(NativeGeminiInteraction.validWav(wave))
        assertFalse(NativeGeminiInteraction.validWav(wave.copyOf(wave.size-1)))
    }
}
