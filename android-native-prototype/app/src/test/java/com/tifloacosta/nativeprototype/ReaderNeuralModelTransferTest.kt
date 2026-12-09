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
}
