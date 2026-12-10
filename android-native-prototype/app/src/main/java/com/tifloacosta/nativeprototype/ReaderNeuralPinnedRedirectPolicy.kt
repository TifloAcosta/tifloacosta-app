package com.tifloacosta.nativeprototype

import java.net.URI

/**
 * Candidate redirect gate for exact pinned, anonymous public artifacts.
 * Not called by the production transport until platform tests and review pass.
 * The caller must additionally enforce the approved manifest, hash and byte
 * count, rebuild anonymous requests and reject revisiting a URL.
 */
internal object ReaderNeuralPinnedRedirectPolicy {
    private const val hub = "huggingface.co"
    private const val cdn = "us.aws.cdn.hf.co"
    private const val kokoro = "/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/"
    private const val g2p = "/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/"
    private val pinnedPaths = setOf(kokoro+"model.int8.onnx",kokoro+"voices.bin",kokoro+"tokens.txt",
        g2p+"onnx/g2p_encoder_int8.onnx",g2p+"onnx/g2p_decoder_int8.onnx",g2p+"g2p_tokenizer.json")
    private fun parse(value:String):URI? {
        if(value.length>16384 || value.any{it.code<=32 || it.code==127 || it=='\\'} ||
            Regex("%(?:00|0a|0d|5c)",RegexOption.IGNORE_CASE).containsMatchIn(value))return null
        return try{
            URI(value).takeIf{u->u.scheme=="https" && u.host in setOf(hub,cdn) &&
                u.userInfo==null && u.port==-1 && u.rawFragment==null &&
                !u.rawPath.isNullOrBlank() && u.rawPath.startsWith("/") &&
                !u.rawPath.contains("//") && u.normalize()==u &&
                !Regex("%(?:2e|2f)",RegexOption.IGNORE_CASE).containsMatchIn(u.rawPath)}
        }catch(_:Exception){null}
    }
    fun next(source:String,current:String,location:String?,status:Int,hops:Int):String? {
        if(hops !in 0..3 || status !in setOf(301,302,307,308) || location.isNullOrBlank())return null
        val origin=parse(source)?:return null
        if(origin.host!=hub || origin.rawQuery!=null || origin.rawPath !in pinnedPaths)return null
        val expectedCache="/api/resolve-cache/models"+origin.rawPath.replace("/resolve/","/")
        val prior=parse(current)?:return null
        if(prior.host!=hub || (current!=source && prior.rawPath!=expectedCache))return null
        if(location.startsWith("//"))return null
        val target=try{parse(prior.resolve(location).toString())}catch(_:Exception){null}?:return null
        if(target.host==hub && target.rawPath!=expectedCache)return null
        if(target.host==cdn && !target.rawPath.startsWith("/xorbs/") && !target.rawPath.startsWith("/xet-bridge-us/"))return null
        if(target.toString()==current || target.toString()==source)return null
        return target.toString()
    }
}
