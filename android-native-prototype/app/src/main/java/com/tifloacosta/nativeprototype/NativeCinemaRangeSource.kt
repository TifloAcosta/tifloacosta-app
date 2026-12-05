package com.tifloacosta.nativeprototype

import android.media.MediaDataSource
import android.util.Base64
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.io.IOException

/** A bounded, origin-locked byte-range reader. Credentials never enter the
 * player URL, Intent extras, notifications or platform redirect handling. */
internal class NativeCinemaRangeSource(private val url: String, username: String, password: String) : MediaDataSource() {
    @Volatile private var authorization = "Basic " + Base64.encodeToString(("$username:$password").toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    @Volatile private var closed = false
    @Volatile private var active: HttpsURLConnection? = null
    private var total = -1L
    private var cachedOffset = -1L
    private var cached = ByteArray(0)
    init {
        require(NativeAudiocinemateca.mediaUrl(url) == url && username.isNotBlank() && ':' !in username && password.isNotEmpty())
    }
    private fun fetch(offset: Long, length: Int): ByteArray {
        if (closed) throw IOException("Closed")
        require(offset >= 0 && length in 1..262144 && offset <= Long.MAX_VALUE-length)
        val c = URL(url).openConnection() as HttpsURLConnection
        active = c
        try {
            if (closed) throw IOException("Closed")
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("Authorization",authorization)
            c.setRequestProperty("Accept-Encoding","identity")
            c.setRequestProperty("Range","bytes=$offset-${offset+length-1}")
            if (c.responseCode != 206) throw IOException("Media unavailable")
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
                    if(n<=0) throw IOException("Truncated range")
                    pos+=n
                }
                if(input.read()!=-1) throw IOException("Oversized range")
            }
            if (closed) throw IOException("Closed")
            total=size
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
            cached=fetch(position,minOf(262144L,total-position).toInt())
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
        authorization=""
    }
}
