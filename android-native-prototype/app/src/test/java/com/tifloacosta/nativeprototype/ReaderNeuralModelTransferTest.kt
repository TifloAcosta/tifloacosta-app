package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URL
import java.nio.file.Files
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

class ReaderNeuralModelTransferTest {
    private val source="https://example.invalid/v1/model.onnx"
    private val etag="\"immutable-v1\""
    private val artifact=ReaderNeuralModelVerifier.Artifact("model.onnx",65537,"a".repeat(64))
    private class Response(url:String,private val code:Int,private val headers:Map<String,String>,private val body:ByteArray):HttpsURLConnection(URL(url)){
        var read=false
        var closed=false
        override fun connect(){}
        override fun disconnect(){closed=true}
        override fun usingProxy()=false
        override fun getCipherSuite()="fixture"
        override fun getLocalCertificates():Array<Certificate>?=null
        override fun getServerCertificates():Array<Certificate> = emptyArray()
        override fun getResponseCode()=code
        override fun getHeaderField(name:String?)=headers[name]
        override fun getInputStream():ByteArrayInputStream {read=true;return ByteArrayInputStream(body)}
    }
    @Test fun realHttpsPinnedFixture() {
        // Explicit CI diagnostic only. No user text, model, credentials or paid API.
        org.junit.Assume.assumeTrue(System.getenv("TIFLO_NEURAL_HTTPS_PROBE") == "1")
        val root=Files.createTempDirectory("neural-https-live").toFile()
        try {
            val pin=ReaderNeuralModelVerifier.Artifact("model.onnx",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            val source="https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/624262416c94beb5e803abe32664107d10ce8162/android-native-prototype/test-fixtures/neural-https-probe.txt"
            val progress=mutableListOf<Long>()
            assertEquals(ReaderNeuralModelTransfer.Result.Complete,ReaderNeuralModelTransfer.transfer(source,pin,root,null,{false},{n,_->progress.add(n)}))
            assertTrue(ReaderNeuralModelVerifier.verify(root,listOf(pin)))
            assertEquals(3L,progress.last())
            assertEquals("abc",File(root,pin.name).readText())
            println("Pinned HTTPS diagnostic: verified 3 bytes, no model installed")
        } finally {root.deleteRecursively()}
    }
    @Test fun interruptedBodyResumesOnlyWithExactIdentity() {
        val root=Files.createTempDirectory("neural-transport").toFile()
        try {
            val first=Response(source,200,mapOf("Content-Length" to "65537","ETag" to etag),ByteArray(65537){7})
            var done=0L
            val stopped=ReaderNeuralModelTransfer.transferWith(source,artifact,root,null,{done==65536L},{n,_->done=n}){first}
            val resume=(stopped as ReaderNeuralModelTransfer.Result.Interrupted).resume!!
            assertEquals(65536L,resume.offset);assertEquals(etag,resume.etag)
            assertEquals(65536L,File(root,artifact.name).length());assertTrue(first.closed)
            val bad=Response(source,206,mapOf("Content-Range" to "bytes 65536-65536/65537","ETag" to "\"changed\""),byteArrayOf(9))
            assertEquals(ReaderNeuralModelTransfer.Result.RestartRequired,ReaderNeuralModelTransfer.transferWith(source,artifact,root,resume,{false},{_,_->}){bad})
            assertFalse(bad.read)
            assertEquals(65536L,File(root,artifact.name).length())
            val good=Response(source,206,mapOf("Content-Range" to "bytes 65536-65536/65537","Content-Length" to "1","ETag" to etag),byteArrayOf(7))
            assertEquals(ReaderNeuralModelTransfer.Result.Complete,ReaderNeuralModelTransfer.transferWith(source,artifact,root,resume,{false},{_,_->}){good})
            assertEquals(ByteArray(65537){7}.toList(),File(root,artifact.name).readBytes().toList())
            assertTrue(good.closed)
            // Complete byte count is deliberately not a certificate of integrity.
            assertFalse(ReaderNeuralModelVerifier.verify(root,listOf(artifact)))
        }finally{root.deleteRecursively()}
    }
    @Test fun redirectCompressedAndOversizedResponsesNeverInstall() {
        for(headers in listOf(mapOf("Content-Encoding" to "gzip"),mapOf("Content-Length" to "65538"),mapOf("Content-Range" to "bytes 0-65536/65537"))){
            val root=Files.createTempDirectory("neural-invalid").toFile()
            try{
                val r=Response(source,200,headers,byteArrayOf(1))
                assertEquals(ReaderNeuralModelTransfer.Result.RestartRequired,ReaderNeuralModelTransfer.transferWith(source,artifact,root,null,{false},{_,_->}){r})
                assertFalse(r.read);assertFalse(File(root,artifact.name).exists())
            }finally{root.deleteRecursively()}
        }
        val root=Files.createTempDirectory("neural-redirect").toFile()
        try {
            val r=Response(source,302,mapOf("Location" to "https://example.invalid/other"),byteArrayOf(1))
            assertEquals(ReaderNeuralModelTransfer.Result.RestartRequired,ReaderNeuralModelTransfer.transferWith(source,artifact,root,null,{false},{_,_->}){r})
            assertFalse(r.read);assertTrue(r.closed)
        }finally{root.deleteRecursively()}
    }
    @Test fun exactPinnedRedirectRebuildsRequestAndPreservesResume() {
        val pinned="https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/model.int8.onnx"
        val cdn="https://us.aws.cdn.hf.co/xorbs/default/fixture?signature=opaque"
        val root=Files.createTempDirectory("neural-pinned-redirect").toFile()
        try {
            File(root,artifact.name).writeBytes(ByteArray(65536){7})
            val resume=ReaderNeuralTransferPolicy.Resume(65536,etag)
            val redirect=Response(pinned,302,mapOf("Location" to cdn),byteArrayOf(99))
            val final=Response(cdn,206,mapOf("Content-Range" to "bytes 65536-65536/65537","Content-Length" to "1","ETag" to etag),byteArrayOf(7))
            val urls=mutableListOf<String>()
            val result=ReaderNeuralModelTransfer.transferWith(pinned,artifact,root,resume,{false},{_,_->}){
                urls.add(it)
                when(it){pinned->redirect;cdn->final;else->error("unexpected request")}
            }
            assertEquals(ReaderNeuralModelTransfer.Result.Complete,result)
            assertEquals(listOf(pinned,cdn),urls)
            assertFalse(redirect.read);assertTrue(redirect.closed)
            assertEquals("bytes=65536-",final.getRequestProperty("Range"))
            assertEquals(etag,final.getRequestProperty("If-Range"))
            assertNull(final.getRequestProperty("Authorization"));assertNull(final.getRequestProperty("Cookie"))
            assertEquals(65537L,File(root,artifact.name).length())
            assertFalse(ReaderNeuralModelVerifier.verify(root,listOf(artifact)))
        } finally {root.deleteRecursively()}
    }
    @Test fun pinnedRedirectRejectsUnreviewedTargetBeforeOpeningFile() {
        val pinned="https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/model.int8.onnx"
        val root=Files.createTempDirectory("neural-pinned-hostile").toFile()
        try {
            val redirect=Response(pinned,302,mapOf("Location" to "https://evil.example/xorbs/default/a"),byteArrayOf(99))
            var calls=0
            assertEquals(ReaderNeuralModelTransfer.Result.RestartRequired,
                ReaderNeuralModelTransfer.transferWith(pinned,artifact,root,null,{false},{_,_->}){calls++;redirect})
            assertEquals(1,calls);assertFalse(redirect.read);assertTrue(redirect.closed)
            assertFalse(File(root,artifact.name).exists())
        } finally {root.deleteRecursively()}
    }


    private val magpiePin=ReaderNeuralModelVerifier.Artifact(
        "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",
        68,"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf")

    @Test fun archiveMemberRequestsExactRangeAcrossRedirectAndResume() {
        val origin=ReaderNeuralMagpieRange.SOURCE
        val cdn="https://us.aws.cdn.hf.co/xet-bridge-us/fixed/item?signature=opaque"
        val root=Files.createTempDirectory("neural-magpie-range").toFile()
        try {
            val redirect=Response(origin,302,mapOf("Location" to cdn),byteArrayOf(99))
            val first=Response(cdn,206,mapOf("Content-Range" to "bytes 10907136-10907203/1470208000",
                "Content-Length" to "68","ETag" to etag),ByteArray(40){1})
            val calls=mutableListOf<String>()
            val interrupted=ReaderNeuralModelTransfer.transferWith(origin,magpiePin,root,null,{false},{_,_->}){
                calls.add(it)
                if(it==origin)redirect else first
            } as ReaderNeuralModelTransfer.Result.Interrupted
            assertEquals(listOf(origin,cdn),calls)
            assertFalse(redirect.read)
            assertEquals("bytes=10907136-10907203",redirect.getRequestProperty("Range"))
            assertEquals("bytes=10907136-10907203",first.getRequestProperty("Range"))
            assertNull(first.getRequestProperty("If-Range"))
            assertEquals(40L,interrupted.resume!!.offset)
            assertEquals(40L,File(root,magpiePin.name).length())
            val bad=Response(origin,206,mapOf("Content-Range" to "bytes 10907176-10907203/1470208000",
                "Content-Length" to "28","ETag" to "\"changed\""),ByteArray(28))
            assertEquals(ReaderNeuralModelTransfer.Result.RestartRequired,
                ReaderNeuralModelTransfer.transferWith(origin,magpiePin,root,interrupted.resume,{false},{_,_->}){bad})
            assertFalse(bad.read)
            assertEquals(40L,File(root,magpiePin.name).length())
            val redirect2=Response(origin,302,mapOf("Location" to cdn),byteArrayOf(99))
            val rest=Response(cdn,206,mapOf("Content-Range" to "bytes 10907176-10907203/1470208000",
                "Content-Length" to "28","ETag" to etag),ByteArray(28){1})
            assertEquals(ReaderNeuralModelTransfer.Result.Complete,
                ReaderNeuralModelTransfer.transferWith(origin,magpiePin,root,interrupted.resume,{false},{_,_->}){
                    if(it==origin)redirect2 else rest
                })
            assertEquals("bytes=10907176-10907203",rest.getRequestProperty("Range"))
            assertEquals(etag,rest.getRequestProperty("If-Range"))
            assertNull(rest.getRequestProperty("Cookie")); assertNull(rest.getRequestProperty("Authorization"))
            assertEquals(68L,File(root,magpiePin.name).length())
            assertFalse(ReaderNeuralModelVerifier.verify(root,listOf(magpiePin)))
        } finally {root.deleteRecursively()}
    }

    @Test fun unknownArchivePinOrSubstitutedSourceFailsBeforeNetworking() {
        val root=Files.createTempDirectory("neural-magpie-invalid").toFile()
        try {
            for ((source,pin) in listOf(
                ReaderNeuralMagpieRange.SOURCE to magpiePin.copy(sha256="0".repeat(64)),
                ReaderNeuralMagpieRange.SOURCE to artifact,
                "https://example.invalid/archive.nemo" to magpiePin)) {
                var calls=0
                val result=ReaderNeuralModelTransfer.transferWith(source,pin,root,null,{false},{_,_->}){
                    calls++;error("Unapproved range request")
                }
                assertEquals(ReaderNeuralModelTransfer.Result.RestartRequired,result)
                assertEquals(0,calls)
                assertTrue(root.list()!!.isEmpty())
            }
        }finally{root.deleteRecursively()}
    }
}
