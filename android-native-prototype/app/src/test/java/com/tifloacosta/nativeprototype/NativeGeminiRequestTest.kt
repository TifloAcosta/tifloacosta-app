package com.tifloacosta.nativeprototype
import org.junit.Test
import org.junit.Assert.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NativeGeminiRequestTest {
    @Test fun cancelBeforeAttachAndDuringTransfer() {
        val first=NativeGeminiRequest()
        first.cancel()
        assertTrue(runCatching { first.check() }.isFailure)
        val closed=CountDownLatch(1)
        val c=object:HttpURLConnection(URL("https://example.invalid")) {
            override fun connect(){}
            override fun disconnect(){closed.countDown()}
            override fun usingProxy()=false
        }
        val request=NativeGeminiRequest()
        request.attach(c)
        request.cancel()
        assertTrue(closed.await(2,TimeUnit.SECONDS))
        assertTrue(runCatching {request.check()}.isFailure)
    }
}
