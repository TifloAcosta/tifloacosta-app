package com.tifloacosta.nativeprototype

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32

/** A bounded optional audio record; text positions remain authoritative. */
internal class ReaderPhononCheckpoint private constructor(
    val identity:String,val start:Int,val end:Int,val frame:Int,val data:ByteArray
) {
    companion object {
        const val MAX_AUDIO=1_440_044
        const val MAX_IDENTITY=4096
        const val MAX_RECORD=MAX_AUDIO+MAX_IDENTITY+32
        private val magic="TLCP0001".toByteArray(Charsets.UTF_8)
        private fun crc(d:ByteArray,length:Int)=CRC32().apply{update(d,0,length)}.value.toInt()
        fun digest(text:String):String=MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
        fun identity(document:String,source:String,revision:String,voice:String,language:String):String? {
            val fields=listOf(document,digest(source),digest(source),revision,voice,language,"phonon-wav-v2-android")
            if(revision.isEmpty()||fields.any{it.toByteArray(Charsets.UTF_8).size>512})return null
            return "TL-NATIVE-2:"+fields.joinToString(""){"${it.toByteArray(Charsets.UTF_8).size}:$it"}
        }
        fun create(identity:String,start:Int,end:Int,frame:Int,data:ByteArray):ReaderPhononCheckpoint? {
            if(identity.isEmpty() || identity.toByteArray(Charsets.UTF_8).size>MAX_IDENTITY ||
                start<0 || end<=start || end-start>240 || data.size !in 46..MAX_AUDIO)return null
            fun u16(i:Int)=(data[i].toInt() and 255) or ((data[i+1].toInt() and 255) shl 8)
            fun u32(i:Int)=u16(i).toLong() or (u16(i+2).toLong() shl 16)
            fun tag(i:Int,s:String)=(0..3).all{data[i+it].toInt()==s[it].code}
            if(!tag(0,"RIFF") || !tag(8,"WAVE") || !tag(12,"fmt ") || !tag(36,"data") ||
                u32(4)!=data.size.toLong()-8 || u32(16)!=16L || u16(20)!=1 ||
                u16(22)!=1 || u32(24)!=24000L || u32(28)!=48000L ||
                u16(32)!=2 || u16(34)!=16 || u32(40)!=data.size.toLong()-44 ||
                u32(40)%2!=0L || frame !in 0 until ((data.size-44)/2))return null
            return ReaderPhononCheckpoint(identity,start,end,frame,data)
        }
        fun decode(d:ByteArray,identity:String,cursor:Int):ReaderPhononCheckpoint? {
            if(d.size !in 32..MAX_RECORD || !d.copyOfRange(0,8).contentEquals(magic))return null
            val b=ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);b.position(8)
            val start=b.int;val end=b.int;val frame=b.int;val n=b.int;val a=b.int
            if(n !in 1..MAX_IDENTITY || a !in 46..MAX_AUDIO || d.size!=32+n+a || start!=cursor)return null
            if(crc(d,d.size-4)!=b.getInt(d.size-4) || !d.copyOfRange(28,28+n).contentEquals(identity.toByteArray(Charsets.UTF_8)))return null
            return create(identity,start,end,frame,d.copyOfRange(28+n,28+n+a))
        }
    }
    fun encode():ByteArray {
        val id=identity.toByteArray(Charsets.UTF_8)
        val b=ByteBuffer.allocate(32+id.size+data.size).order(ByteOrder.LITTLE_ENDIAN)
        b.put(magic).putInt(start).putInt(end).putInt(frame).putInt(id.size).putInt(data.size).put(id).put(data)
        b.putInt(crc(b.array(),b.position()));return b.array()
    }
}
