package com.tifloacosta.nativeprototype

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Exact, disposable work files only. Completed exports and offline media are never candidates. */
internal object NativeTemporaryCache {
    const val dayMillis=86_400_000L
    private val active=hashSetOf<String>()
    private val uuidPart=Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]part")
    private val scratch=Regex("tiflo-(audio-[0-9]+[.]m4a|reader-gemini-[0-9]+[.]wav|daisy-[0-9]+[.]zip[.]part)")
    data class Result(val remaining:Long,val removed:Long,val skipped:Boolean,val failed:Boolean)
    private fun prefs(c:Context)=c.getSharedPreferences("native-temporary-cleanup-v1",Context.MODE_PRIVATE)
    fun automatic(c:Context)=prefs(c).getBoolean("enabled",false)
    fun setAutomatic(c:Context,value:Boolean){prefs(c).edit().putBoolean("enabled",value).apply()}

    @Synchronized fun claim(file:File):File {
        check(active.add(file.absolutePath))
        return file
    }
    @Synchronized fun create(directory:File,prefix:String,suffix:String):File =
        claim(File.createTempFile(prefix,suffix,directory))
    @Synchronized fun release(file:File?) {
        if(file==null)return
        try{file.delete()}finally{active.remove(file.absolutePath)}
    }
    internal fun oldEnough(modified:Long,now:Long,age:Long)=modified>0&&modified<=now&&now-modified>=age

    private fun scan(c:Context,clear:Boolean,age:Long,now:Long):Result =
        scanDirectories(listOf(c.cacheDir to scratch, File(c.filesDir,"cinema-personal-v1") to uuidPart,
            File(c.noBackupFilesDir,"cinema-audiocinemateca-v1") to uuidPart),clear,age,now)

    @Synchronized internal fun scanDirectories(directories:List<Pair<File,Regex>>,clear:Boolean,age:Long,now:Long):Result {
        var remaining=0L;var removed=0L;var skipped=false;var failed=false
        for((directory,pattern) in directories){
            if(!directory.exists())continue
            if(!directory.isDirectory||runCatching{directory.canonicalFile!=directory.absoluteFile}.getOrDefault(true)){failed=true;continue}
            val files=directory.listFiles() ?: run {failed=true;emptyArray<File>()}
            for(file in files){
                if(!pattern.matches(file.name))continue
                if(!file.isFile||runCatching{file.canonicalFile!=file.absoluteFile}.getOrDefault(true)){failed=true;continue}
                if(file.absolutePath in active){skipped=true;continue}
                if(!oldEnough(file.lastModified(),now,age))continue
                val size=file.length()
                if(clear){if(file.delete())removed+=size else {failed=true;remaining+=size}}
                else remaining+=size
            }
        }
        return Result(remaining,removed,skipped,failed)
    }

    suspend fun manage(c:Context,clear:Boolean):Result=withContext(Dispatchers.IO){
        scan(c,clear,dayMillis,System.currentTimeMillis())
    }
    suspend fun automaticIfDue(c:Context)=withContext(Dispatchers.IO){
        synchronized(this@NativeTemporaryCache){
            val now=System.currentTimeMillis()
            val last=prefs(c).getLong("last",0)
            if(automatic(c)&&(last<=0||oldEnough(last,now,dayMillis))){
                scan(c,true,7*dayMillis,now)
                prefs(c).edit().putLong("last",now).apply()
            }
        }
    }
}
