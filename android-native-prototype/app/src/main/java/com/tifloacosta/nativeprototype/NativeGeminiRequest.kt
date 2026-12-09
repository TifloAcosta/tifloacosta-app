package com.tifloacosta.nativeprototype

import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.Executors
import java.util.concurrent.CancellationException

/** One request. Cancelling marks it stale immediately and disconnects the
 * local HTTP transport on a worker; Google may already have processed it. */
internal class NativeGeminiRequest {
    companion object {
        private val disconnectWorker=Executors.newCachedThreadPool { r ->
            Thread(r,"gemini-disconnect").apply { isDaemon=true }
        }
    }
    private val cancelled=AtomicBoolean(false)
    private val connection=AtomicReference<HttpURLConnection?>(null)
    fun check() {if(cancelled.get())throw CancellationException("Gemini request cancelled")}
    fun attach(value:HttpURLConnection) {
        check()
        kotlin.check(connection.compareAndSet(null,value))
        if(cancelled.get()) {
            connection.compareAndSet(value,null)
            value.disconnect()
            check()
        }
    }
    fun detach(value:HttpURLConnection) {connection.compareAndSet(value,null)}
    fun cancel() {
        cancelled.set(true)
        connection.getAndSet(null)?.let { c -> disconnectWorker.execute { runCatching { c.disconnect() } } }
    }
}
