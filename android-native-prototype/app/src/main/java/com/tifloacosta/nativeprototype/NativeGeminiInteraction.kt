package com.tifloacosta.nativeprototype

import org.json.JSONObject
import org.json.JSONArray
import java.net.SocketTimeoutException
import java.io.IOException

/** Gemini 3.8 single-speaker, non-streaming Interactions API.
 * No prompts prefixed to the document, no history or automatic retries.
 */
internal object NativeGeminiInteraction {
    const val MODEL = "gemini-3.8-flash-tts"
    const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
    const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024
    enum class Failure { BAD_REQUEST, REFUSED, MODEL_UNAVAILABLE, QUOTA, TIMEOUT, NETWORK, SERVICE, INVALID_AUDIO }
    class SpeechFailure(val reason:Failure): IOException(reason.name)
    fun status(code:Int): Failure? = when(code) {
        in 200..299 -> null
        400 -> Failure.BAD_REQUEST
        401,403 -> Failure.REFUSED
        404,410 -> Failure.MODEL_UNAVAILABLE
        408,504 -> Failure.TIMEOUT
        429 -> Failure.QUOTA
        else -> Failure.SERVICE
    }
    fun payload(text:String,voice:String):JSONObject = JSONObject()
        .put("model",MODEL).put("store",false).put("stream",false)
        .put("input",JSONArray().put(JSONObject().put("type","user_input")
            .put("content",JSONArray().put(JSONObject().put("type","text").put("text",text)))))
        .put("response_format",JSONObject().put("type","audio").put("mime_type","audio/wav").put("sample_rate",24000))
        .put("generation_config",JSONObject().put("speech_config",JSONArray().put(JSONObject().put("voice",voice))))
    fun encodedAudio(root:JSONObject):String {
        if(root.optString("status")!="completed")throw SpeechFailure(Failure.INVALID_AUDIO)
        val steps=root.optJSONArray("steps")?:throw SpeechFailure(Failure.INVALID_AUDIO)
        var encoded:String?=null
        for(j in 0 until steps.length()){
            val step=steps.optJSONObject(j)?:continue
            if(step.optString("type")!="model_output")continue
            val content=step.optJSONArray("content")?:continue
            for(k in 0 until content.length()){
                val item=content.optJSONObject(k)?:continue
                if(item.optString("type")!="audio")continue
                if(item.optString("mime_type","audio/wav").lowercase()!="audio/wav" || encoded!=null)
                    throw SpeechFailure(Failure.INVALID_AUDIO)
                encoded=item.optString("data").takeIf{it.isNotBlank()}?:throw SpeechFailure(Failure.INVALID_AUDIO)
            }
        }
        return encoded?:throw SpeechFailure(Failure.INVALID_AUDIO)
    }
    // Accept a complete 24 kHz mono PCM WAV, including additional RIFF chunks.
    fun validWav(bytes:ByteArray):Boolean {
        fun tag(p:Int,t:String)=p>=0&&p<=bytes.size-4&&t.indices.all{bytes[p+it].toInt()==t[it].code}
        fun u16(p:Int)=(bytes[p].toInt() and 255) or ((bytes[p+1].toInt() and 255) shl 8)
        fun u32(p:Int)= (0..3).fold(0L){n,j->n or ((bytes[p+j].toLong() and 255) shl (8*j))}
        if(bytes.size<44||!tag(0,"RIFF")||!tag(8,"WAVE")||u32(4)!=bytes.size.toLong()-8)return false
        var p=12;var fmt=false;var audio=false
        while(p<=bytes.size-8){
            val size=u32(p+4);val start=p+8
            if(size>bytes.size.toLong()-start)return false
            if(tag(p,"fmt ")){
                if(fmt||size<16||u16(start)!=1||u16(start+2)!=1||u32(start+4)!=24000L||
                    u32(start+8)!=48000L||u16(start+12)!=2||u16(start+14)!=16)return false
                fmt=true
            }else if(tag(p,"data")){
                if(audio||size==0L||size%2!=0L)return false
                audio=true
            }
            val next=start.toLong()+size+(size%2)
            if(next>bytes.size)return false
            p=next.toInt()
        }
        return fmt&&audio&&p==bytes.size
    }
}
