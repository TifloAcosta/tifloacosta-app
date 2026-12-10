package com.tifloacosta.nativeprototype

import android.media.MediaDataSource
import android.util.Base64
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException

/** A bounded, origin-locked byte-range reader. Credentials never enter the
 * player URL, Intent extras, notifications or platform redirect handling. */
internal class NativeCinemaRangeSource private constructor(
    @Volatile private var connection: (() -> HttpsURLConnection)?,
    expectedSize: Long,
    private val publicDrive: Boolean = false
) : MediaDataSource() {
    constructor(url: String, username: String, password: String) : this(authenticated(url,username,password),-1)
    constructor(config: NativeCinemaDrive.Config, id: String, media: NativeCinemaDrive.ValidatedMedia) : this({ NativeCinemaDrive.connection(config,id,true,media.resourceKeys) },media.size,true)
    companion object {
        private const val READ_AHEAD_BYTES = 1024 * 1024
        private val TRANSIENT_STATUSES = setOf(408, 500, 502, 503, 504)

        private class TemporaryResponse : IOException("Temporary media response")

        private fun authenticated(url: String, username: String, password: String): () -> HttpsURLConnection {
            require(NativeAudiocinemateca.mediaUrl(url) == url && username.isNotBlank() && ':' !in username && password.isNotEmpty())
            val authorization = "Basic " + Base64.encodeToString(("$username:$password").toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            return { (URL(url).openConnection() as HttpsURLConnection).apply { setRequestProperty("Authorization",authorization) } }
        }
    }
    @Volatile var driveFailure: NativeCinemaDrive.Failure? = null
        private set
    @Volatile private var closed = false
    @Volatile private var active: HttpsURLConnection? = null
    private var total = expectedSize
    private var cachedOffset = -1L
    private var cached = ByteArray(0)
    private fun fetch(offset: Long, length: Int): ByteArray {
        try {
            return fetchOnce(offset, length)
        } catch (error: IOException) {
            val retryable = error is TemporaryResponse || error is SocketException ||
                error is SocketTimeoutException || error is EOFException
            if (closed || !retryable) throw error
            return fetchOnce(offset, length)
        }
    }

    private fun fetchOnce(offset: Long, length: Int): ByteArray {
        if (closed) throw IOException("Closed")
        require(offset >= 0 && length in 1..READ_AHEAD_BYTES && offset <= Long.MAX_VALUE - length)
        val c = connection?.invoke() ?: throw IOException("Closed")
        active = c
        try {
            if (closed) throw IOException("Closed")
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("Accept-Encoding","identity")
            c.setRequestProperty("Range","bytes=$offset-${offset+length-1}")
            val status = c.responseCode
            if (status in TRANSIENT_STATUSES) throw TemporaryResponse()
            if (status != 206) {
                if (publicDrive) {
                    val failure = NativeCinemaDrive.httpFailure(c,status)
                    driveFailure = failure.kind
                    throw failure
                }
                throw IOException("Media unavailable")
            }
            val match = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(c.getHeaderField("Content-Range").orEmpty()) ?: throw IOException("Invalid range")
            val first = match.groupValues[1].toLong()
            val last = match.groupValues[2].toLong()
            val size = match.groupValues[3].toLong()
            if(first != offset || last < first || last >= size || last-first >= length || (total>=0 && total!=size)) throw IOException("Invalid range")
            val bytes = ByteArray((last-first+1).toInt())
            c.inputStream.use { input ->
                var pos=0
                while(pos<bytes.size) {
                    if(closed) throw IOException("Closed")
                    val n=input.read(bytes,pos,bytes.size-pos)
                    if (n <= 0) throw EOFException("Truncated range")
                    pos+=n
                }
                if(input.read()!=-1) throw IOException("Oversized range")
            }
            if (closed) throw IOException("Closed")
            total=size
            driveFailure=null
            return bytes
        } finally { active=null; c.disconnect() }
    }
    @Synchronized override fun getSize(): Long {
        if(closed) throw IOException("Closed")
        if(total<0) fetch(0,1)
        return total
    }
    @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if(closed) throw IOException("Closed")
        require(position>=0 && offset>=0 && size>=0 && offset<=buffer.size-size)
        if(size==0) return 0
        if(total<0) getSize()
        if(position>=total) return -1
        if(cachedOffset<0 || position<cachedOffset || position-cachedOffset>=cached.size) {
            cached = fetch(position, minOf(READ_AHEAD_BYTES.toLong(), total - position).toInt())
            cachedOffset=position
        }
        if (closed) throw IOException("Closed")
        val start=(position-cachedOffset).toInt()
        val n=minOf(size,cached.size-start)
        cached.copyInto(buffer,offset,start,start+n)
        return n
    }
    override fun close() {
        closed=true
        active?.disconnect()
        connection=null
    }
}
