package com.tifloacosta.nativeprototype

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import java.io.File
import java.util.concurrent.Executors

/** One private, evictable record, never in the Android backup. FIFO disk I/O. */
internal object ReaderPhononCheckpointStore {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private fun file(context:Context) = AtomicFile(File(context.cacheDir,"reader-phonon-checkpoint.bin"))
    fun save(context:Context,value:ReaderPhononCheckpoint) {
        val app=context.applicationContext
        worker.execute {
            val target=file(app)
            val stream=try{target.startWrite()}catch(_:Exception){return@execute}
            try{stream.write(value.encode());target.finishWrite(stream)}
            catch(_:Exception){target.failWrite(stream)}
        }
    }
    fun invalidate(context:Context) {
        val app=context.applicationContext
        worker.execute { try {file(app).delete()}catch(_:Exception){} }
    }
    fun load(context:Context,identity:String,cursor:Int,completion:(ReaderPhononCheckpoint?)->Unit) {
        val app=context.applicationContext
        worker.execute {
            val value=try {
                file(app).openRead().use { input ->
                    val bytes=ByteArray(ReaderPhononCheckpoint.MAX_RECORD+1)
                    var count=0
                    while(count<bytes.size){val n=input.read(bytes,count,bytes.size-count);if(n<=0)break;count+=n}
                    ReaderPhononCheckpoint.decode(bytes.copyOf(count),identity,cursor)
                }
            }catch(_:Exception){null}
            main.post {completion(value)}
        }
    }
}
