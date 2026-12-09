package com.tifloacosta.nativeprototype

/** Local runtime boundary only; adapters normalize to canonical PCM first.
 * Valid structure is not proof of complete or faithful speech. */
internal object ReaderNeuralAudioContract {
    data class Clip(val frames:Int) { val duration:Double get()=frames/24000.0 }
    fun validate(wav:ByteArray):Clip? {
        if(wav.size !in 46..1_440_044)return null
        fun le(offset:Int,count:Int):Long {
            var value=0L
            for(i in 0 until count)value=value or ((wav[offset+i].toLong() and 255L) shl (8*i))
            return value
        }
        fun tag(offset:Int,value:String)=value.indices.all{wav[offset+it].toInt()==value[it].code}
        val bytes=wav.size-44
        if(!tag(0,"RIFF") || le(4,4)!=(wav.size-8).toLong() ||
            !tag(8,"WAVE") || !tag(12,"fmt ") || le(16,4)!=16L ||
            le(20,2)!=1L || le(22,2)!=1L || le(24,4)!=24000L ||
            le(28,4)!=48000L || le(32,2)!=2L || le(34,2)!=16L ||
            !tag(36,"data") || le(40,4)!=bytes.toLong() || bytes%2!=0)return null
        if((44 until wav.size).none{wav[it].toInt()!=0})return null
        return Clip(bytes/2)
    }
}
