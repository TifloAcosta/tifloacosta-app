package com.tifloacosta.nativeprototype

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * One user-owned, resumable audio conversion. No text, API key or account
 * credential is written to the journal. Only checked WAV segments and hashes.
 * A request whose outcome is unknown must not be repeated without consent.
 */
internal class NativeGeminiConversionCheckpoint(private val directory:File, private val identity:String, private val remote:Boolean=true){
    class PendingRequest:IOException("Unconfirmed Gemini request")
    class DifferentRequest:IOException("Different saved conversion")
    class InvalidCheckpoint:IOException("Invalid saved conversion")
    private val manifest=File(directory,"identity")
    private var ordinal=0
    companion object{
        private const val LIMIT=256L*1024*1024
        private const val CLIP_LIMIT=16*1024*1024
        internal fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
        internal fun hash(vararg fields:String):String{
            val d=MessageDigest.getInstance("SHA-256")
            fields.forEach{
                val bytes=it.toByteArray(Charsets.UTF_8)
                d.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
                d.update(bytes)
            }
            return d.digest().joinToString(""){b->"%02x".format(b.toInt() and 255)}
        }
        fun directory(context:Context)=File(context.noBackupFilesDir,"reader-gemini-checkpoint-v1")
        fun exists(context:Context)=directory(context).isDirectory
        fun discard(context:Context):Boolean=directory(context).deleteRecursively()
        fun authorizeRetry(context:Context):Boolean{
            val dir=directory(context)
            val files=dir.listFiles()?:return !dir.exists()
            // Only remove request markers. Never delete a confirmed clip.
            return files.filter{it.name.matches(Regex("[0-9]+-[a-f0-9]{64}\\.pending"))}
                .all{it.isFile && it.delete()}
        }
        fun open(context:Context,bookId:String,text:String,voice:String,format:Int):NativeGeminiConversionCheckpoint{
            val identity=hash("gemini-checkpoint-v1",NativeGeminiSpeech.MODEL,bookId,text,voice,format.toString())
            return NativeGeminiConversionCheckpoint(directory(context),identity).apply{prepare()}
        }
        fun openLocal(context:Context,bookId:String,text:String,voice:String,format:String,engineIdentity:String):NativeGeminiConversionCheckpoint{
            val version=runCatching{context.packageManager.getPackageInfo(context.packageName,0).versionName}.getOrNull().orEmpty()
            val identity=hash("local-checkpoint-v1",bookId,text,voice,format,engineIdentity,
                android.os.Build.FINGERPRINT,version,java.util.Locale.getDefault().toLanguageTag())
            return NativeGeminiConversionCheckpoint(directory(context),identity,false).apply{prepare()}
        }
    }
    private fun write(file:File,data:ByteArray){
        val atomic=AtomicFile(file)
        val out=atomic.startWrite()
        try{out.write(data);atomic.finishWrite(out)}
        catch(e:Exception){atomic.failWrite(out);throw e}
    }
    private fun prepare(){
        if(!directory.isDirectory&&!directory.mkdirs())throw IOException("Cannot create conversion journal")
        if(manifest.exists()){
            if(manifest.length()!=64L||manifest.readText()!=identity)throw DifferentRequest()
        }else{
            if(directory.listFiles()?.isNotEmpty()==true)throw InvalidCheckpoint()
            write(manifest,identity.toByteArray(Charsets.US_ASCII))
        }
    }
    suspend fun render(part:String,voice:String,synthesize:suspend (String,String)->ByteArray):ByteArray{
        currentCoroutineContext().ensureActive()
        val name=(ordinal++).toString()+"-"+hash(part,voice)
        val clip=File(directory,name+".wav")
        val pending=File(directory,name+".pending")
        if(clip.exists()){
            if(clip.length() !in 76L..(CLIP_LIMIT.toLong()+32))throw InvalidCheckpoint()
            val data=clip.readBytes()
            val wav=data.copyOfRange(32,data.size)
            if(!MessageDigest.isEqual(data.copyOfRange(0,32),digest(wav)))throw InvalidCheckpoint()
            if(NativeGeminiAudioExport.pcm(wav).isEmpty())throw InvalidCheckpoint()
            if(pending.exists())pending.delete()
            return wav
        }
        if(remote && pending.exists())throw PendingRequest()
        if(remote){
            val used=directory.listFiles()?.sumOf{it.length()}?:0L
            if(used+CLIP_LIMIT+32>LIMIT)throw IOException("Conversion journal storage limit")
        }
        if(directory.usableSpace<CLIP_LIMIT*2L)throw IOException("Insufficient storage")
        // Atomic and durable before calling Gemini. If killed after the
        // network request but before saving its response, the marker remains.
        if(remote)write(pending,byteArrayOf(1))
        val wav=synthesize(part,voice)
        if(wav.size>CLIP_LIMIT||NativeGeminiAudioExport.pcm(wav).isEmpty())throw IOException("Invalid conversion audio")
        write(clip,digest(wav)+wav)
        if(remote && !pending.delete())throw IOException("Cannot commit segment marker")
        currentCoroutineContext().ensureActive()
        return wav
    }
}
