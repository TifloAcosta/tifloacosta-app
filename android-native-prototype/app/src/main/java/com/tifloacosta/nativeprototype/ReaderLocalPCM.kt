package com.tifloacosta.nativeprototype

import java.io.ByteArrayOutputStream

/** Budget covers accumulated WAV, not native model allocations or callback arrays. */
internal class ReaderLocalPCM(limit:Int) {
    enum class Reason { OVERSIZED, CANCELLED, INVALID_SAMPLE, EMPTY }
    class Failure(val reason:Reason):Exception(reason.name)
    private val limit=limit.coerceIn(0,1_440_044)
    private val pcm=ByteArrayOutputStream()
    private var failure:Reason?=null
    private fun fail(reason:Reason):Nothing {failure=reason;throw Failure(reason)}
    fun append(samples:FloatArray,cancelled:()->Boolean) {
        failure?.let{throw Failure(it)}
        if(cancelled())fail(Reason.CANCELLED)
        if(limit<44+pcm.size() || samples.size>(limit-44-pcm.size())/2)fail(Reason.OVERSIZED)
        for((i,sample) in samples.withIndex()){
            if(i%1024==0&&cancelled())fail(Reason.CANCELLED)
            if(!sample.isFinite())fail(Reason.INVALID_SAMPLE)
            val n=(sample.coerceIn(-1f,1f)*32767).toInt()
            pcm.write(n and 255);pcm.write((n ushr 8) and 255)
        }
    }
    fun finish(cancelled:()->Boolean):ByteArray {
        failure?.let{throw Failure(it)}
        if(cancelled())fail(Reason.CANCELLED)
        if(pcm.size()==0)fail(Reason.EMPTY)
        val out=ByteArrayOutputStream(44+pcm.size())
        fun tag(s:String){out.write(s.toByteArray(Charsets.US_ASCII))}
        fun le(n:Int,count:Int){repeat(count){out.write((n ushr (8*it)) and 255)}}
        tag("RIFF");le(36+pcm.size(),4);tag("WAVEfmt ");le(16,4);le(1,2);le(1,2);le(24000,4);le(48000,4);le(2,2);le(16,2);tag("data");le(pcm.size(),4);pcm.writeTo(out)
        return out.toByteArray()
    }
}
