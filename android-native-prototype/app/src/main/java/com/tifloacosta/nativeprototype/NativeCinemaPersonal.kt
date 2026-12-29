package com.tifloacosta.nativeprototype

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.DocumentsContract
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.Locale

internal data class NativeCinemaPersonalItem(val id:String,val title:String,val extension:String,val size:Long,val digest:String,val folder:String?,val favorite:Boolean,val providerKey:String?=null)
internal data class NativeCinemaPersonalFolder(val id:String,val name:String)
internal data class NativeCinemaPersonalSnapshot(val items:List<NativeCinemaPersonalItem>,val folders:List<NativeCinemaPersonalFolder>)

internal object NativeCinemaPersonal {
    private val extensions=setOf("mp3","m4a","m4b","aac","wav","aif","aiff","caf","flac","mp4","m4v","mov","ogg","opus","webm","mkv")
    private const val maximum=2_000_000_000L
    private fun root(c:Context)=File(c.filesDir,"cinema-personal-v1").apply { check(isDirectory || mkdirs()) }
    private fun providerRoot(c:Context)=File(c.noBackupFilesDir,"cinema-audiocinemateca-v1").apply { check(isDirectory || mkdirs()) }
    private val downloadLock=kotlinx.coroutines.sync.Mutex()
    private fun prefs(c:Context)=c.getSharedPreferences("cinema-personal-v1",Context.MODE_PRIVATE)
    private fun validId(id:String)=runCatching { UUID.fromString(id).toString()==id }.getOrDefault(false)
    @Synchronized fun snapshot(c:Context):NativeCinemaPersonalSnapshot {
        val json=JSONObject(prefs(c).getString("catalogue","{}") ?: "{}")
        val fs=json.optJSONArray("folders") ?: JSONArray()
        val folders=(0 until fs.length()).mapNotNull { i ->
            fs.optJSONObject(i)?.let { f -> f.optString("id").takeIf(::validId)?.let { NativeCinemaPersonalFolder(it,f.optString("name").take(150)) } }
        }
        val a=json.optJSONArray("items") ?: JSONArray()
        val items=(0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { row ->
                val id=row.optString("id");val ext=row.optString("ext")
                if(!validId(id)||ext !in extensions) null else NativeCinemaPersonalItem(id,row.optString("title").take(250),ext,row.optLong("size"),row.optString("digest"),row.optString("folder").takeIf { key -> folders.any { it.id==key } },row.optBoolean("favorite"),row.optString("providerKey").takeIf { it.matches(Regex("(tape-territory:)?[0-9a-f]{64}")) })
            }
        }
        return NativeCinemaPersonalSnapshot(items,folders)
    }
    private fun save(c:Context,s:NativeCinemaPersonalSnapshot){
        val items=JSONArray();s.items.forEach { row -> items.put(JSONObject().put("id",row.id).put("title",row.title).put("ext",row.extension).put("size",row.size).put("digest",row.digest).put("folder",row.folder ?: "").put("favorite",row.favorite).put("providerKey",row.providerKey ?: "")) }
        val folders=JSONArray();s.folders.forEach { folders.put(JSONObject().put("id",it.id).put("name",it.name)) }
        check(prefs(c).edit().putString("catalogue",JSONObject().put("items",items).put("folders",folders).toString()).commit())
    }
    fun file(c:Context,item:NativeCinemaPersonalItem):File? {
        if(!validId(item.id)||item.extension !in extensions)return null
        val directory=(if(item.providerKey==null)root(c) else providerRoot(c)).canonicalFile
        val file=File(directory,item.id+"."+item.extension)
        return file.takeIf { it.canonicalFile==it.absoluteFile && it.isFile && it.length()==item.size && item.size>0 }
    }
    @Synchronized fun createFolder(c:Context,name:String):String {
        val clean=name.trim().take(150);require(clean.isNotBlank())
        val s=snapshot(c);val id=UUID.randomUUID().toString()
        save(c,s.copy(folders=s.folders+NativeCinemaPersonalFolder(id,clean)));return id
    }
    @Synchronized fun renameFolder(c:Context,id:String,name:String){
        val clean=name.trim().take(150);require(clean.isNotBlank())
        val s=snapshot(c);require(s.folders.any{it.id==id})
        save(c,s.copy(folders=s.folders.map{if(it.id==id)it.copy(name=clean)else it}))
    }
    @Synchronized fun removeFolder(c:Context,id:String){
        val s=snapshot(c);save(c,s.copy(folders=s.folders.filterNot{it.id==id},items=s.items.map{if(it.folder==id)it.copy(folder=null)else it}))
    }
    @Synchronized fun move(c:Context,id:String,folder:String?){
        val s=snapshot(c);require(folder==null||s.folders.any{it.id==folder});save(c,s.copy(items=s.items.map{if(it.id==id)it.copy(folder=folder)else it}))
    }
    @Synchronized fun favorite(c:Context,id:String){
        val s=snapshot(c);save(c,s.copy(items=s.items.map{if(it.id==id)it.copy(favorite=!it.favorite)else it}))
    }
    @Synchronized fun position(c:Context,id:String):Int=prefs(c).getInt("position:$id",0).coerceAtLeast(0)
    @Synchronized fun savePosition(c:Context,id:String,position:Int){
        if(validId(id)&&position>=0&&snapshot(c).items.any{it.id==id})prefs(c).edit().putInt("position:$id",position).apply()
    }
    @Synchronized fun remove(c:Context,ids:Set<String>):Triple<Int,Long,Int>{
        var count=0;var bytes=0L;var failed=0
        for(id in ids){
            if(NativeStreamPlaybackService.state.value.url=="personal-cinema:$id"){failed++;continue}
            val s=snapshot(c);val item=s.items.firstOrNull{it.id==id}?:continue
            val owned=file(c,item)
            if(owned==null){failed++;continue}
            try{save(c,s.copy(items=s.items.filterNot{it.id==id}))}catch(_:Exception){failed++;continue}
            if(owned.delete()){
                count++;bytes+=item.size;prefs(c).edit().remove("position:$id").apply()
                NativeCinemaSaved.remove(c,false,NativeCinemaSaved.key(NativeCinemaPersonalHistory.reference(id)))
            }
            else{runCatching{save(c,s)};failed++}
        }
        return Triple(count,bytes,failed)
    }

    /** The system picker grants read access to a user-selected file. No public catalogue is copied. */
    suspend fun importFile(c:Context,uri:Uri,folder:String?):Boolean=withContext(Dispatchers.IO){
        require(uri.scheme=="content")
        val resolver=c.contentResolver
        val info=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{cursor->
            if(!cursor.moveToFirst())null else cursor.getString(0).orEmpty() to if(cursor.isNull(1)) -1L else cursor.getLong(1)
        }?:error("file metadata")
        val name=info.first.substringAfterLast('/').substringAfterLast('\\').take(250)
        val ext=name.substringAfterLast('.',"").lowercase(Locale.ROOT)
        require(ext in extensions && info.second<=maximum)
        val directory=root(c)
        require(info.second<0||directory.usableSpace>=info.second)
        val id=UUID.randomUUID().toString();val temporary=NativeTemporaryCache.claim(File(directory,"$id.part"));val destination=File(directory,"$id.$ext")
        var size=0L;val digest=MessageDigest.getInstance("SHA-256")
        try{
            resolver.openInputStream(uri)?.use{ input -> temporary.outputStream().use{ output ->
                val buffer=ByteArray(65536)
                while(true){
                    ensureActive();val n=input.read(buffer);if(n<0)break;if(n==0)continue
                    size+=n;require(size<=maximum&&directory.usableSpace>=n.toLong())
                    output.write(buffer,0,n);digest.update(buffer,0,n)
                }
            }}?:error("file unavailable")
            require(size>0&&(info.second<0||size==info.second))
            ensureActive()
            val hash=digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
            synchronized(this@NativeCinemaPersonal){
                val s=snapshot(c);require(folder==null||s.folders.any{it.id==folder})
                if(s.items.any{it.providerKey==null&&it.digest==hash&&it.size==size&&file(c,it)!=null})return@synchronized false
                check(temporary.renameTo(destination))
                val item=NativeCinemaPersonalItem(id,name.substringBeforeLast('.'),ext,size,hash,folder,false)
                try{save(c,s.copy(items=s.items+item));true}catch(e:Exception){destination.delete();throw e}
            }
        }finally{NativeTemporaryCache.release(temporary)}
    }

    /** Download one explicitly selected authenticated part, never a catalogue or playlist. */
    suspend fun downloadAudiocinemateca(c:Context,work:NativeAudiocinematecaWork,part:NativeAudiocinematecaPart,account:Pair<String,String>,allowCellular:Boolean,progress:suspend(Int)->Unit):Boolean {
        require(work.parts.contains(part) && NativeAudiocinemateca.mediaUrl(part.url)==part.url)
        require(account.first.isNotBlank() && ':' !in account.first && account.second.isNotEmpty())
        val identity=work.id+":"+part.season.orEmpty()+":"+part.number+":"+part.url
        val key=MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
        val title=listOf(work.title,part.season,part.number.takeIf{work.parts.size>1},part.title.takeIf{it.isNotBlank()}).filterNotNull().joinToString(" — ").take(250)
        return downloadProvider(c,part.url,key,title,"mp3",account,allowCellular,progress)
    }

    suspend fun downloadTapeTerritory(c:Context,work:NativeInternationalWork,allowCellular:Boolean,progress:suspend(Int)->Unit):Boolean {
        val key="tape-territory:"+MessageDigest.getInstance("SHA-256").digest(work.id.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
        if(snapshot(c).items.any{it.providerKey==key&&file(c,it)!=null})return false
        val url=NativeCinemaInternational.tapeSoundtrack(work) ?: error("No publisher download link")
        return downloadProvider(c,url,key,work.title.take(250),"m4a",null,allowCellular,progress)
    }

    private suspend fun downloadProvider(c:Context,url:String,key:String,title:String,extension:String,account:Pair<String,String>?,allowCellular:Boolean,progress:suspend(Int)->Unit):Boolean=withContext(Dispatchers.IO){
        require(extension in setOf("mp3","m4a"))
        check(downloadLock.tryLock())
        try {
            if(snapshot(c).items.any{it.providerKey==key&&file(c,it)!=null})return@withContext false
            val manager=c.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val network=manager.activeNetwork ?: error("network unavailable")
            if(!allowCellular)require(manager.getNetworkCapabilities(network)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)==true)
            val directory=providerRoot(c)
            val id=UUID.randomUUID().toString()
            val temporary=NativeTemporaryCache.claim(File(directory,"$id.part"))
            val destination=File(directory,"$id.$extension")
            try{
                var sizeExpected=-1L
                var validator:String?=null
                var size=0L
                var retries=0
                var last=-1
                val hash=MessageDigest.getInstance("SHA-256")
                while(sizeExpected<0||size<sizeExpected){
                    ensureActive()
                    val currentNetwork=manager.activeNetwork ?: error("network unavailable")
                    if(!allowCellular)require(manager.getNetworkCapabilities(currentNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)==true)
                    val conn=currentNetwork.openConnection(java.net.URL(url)) as javax.net.ssl.HttpsURLConnection
                    try{
                        conn.instanceFollowRedirects=false;conn.useCaches=false;conn.connectTimeout=15000;conn.readTimeout=30000
                        conn.setRequestProperty("Accept-Encoding","identity")
                        if(account!=null)conn.setRequestProperty("Authorization","Basic "+android.util.Base64.encodeToString((account.first+":"+account.second).toByteArray(Charsets.UTF_8),android.util.Base64.NO_WRAP))
                        val offset=size
                        if(offset>0){
                            require(validator!=null&&sizeExpected>offset)
                            conn.setRequestProperty("Range","bytes=$offset-")
                            conn.setRequestProperty("If-Range",validator)
                        }
                        val code=conn.responseCode
                        if(code in listOf(401,403))throw NativeCinemaAccountDenied()
                        if(offset==0L){
                            check(code==200)
                            sizeExpected=conn.contentLengthLong
                            require(sizeExpected in 1..maximum && directory.usableSpace>=sizeExpected)
                            validator=conn.getHeaderField("ETag")?.takeIf{it.startsWith("\"")&&it.endsWith("\"")&&it.length<=512}
                        }else{
                            require(code==206 && conn.getHeaderField("ETag")==validator &&
                                conn.getHeaderField("Content-Range")=="bytes $offset-"+(sizeExpected-1)+"/$sizeExpected" &&
                                conn.contentLengthLong==sizeExpected-offset)
                            require(temporary.length()==offset)
                        }
                        val type=conn.contentType.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
                        require(type.startsWith("audio/")||type=="application/octet-stream")
                        conn.inputStream.use{input->java.io.FileOutputStream(temporary,offset>0).use{output->
                            val buffer=ByteArray(65536)
                            while(true){
                                ensureActive()
                                val n=input.read(buffer);if(n<0)break;if(n==0)continue
                                require(size+n<=sizeExpected&&directory.usableSpace>=n)
                                output.write(buffer,0,n);hash.update(buffer,0,n);size+=n
                                val percent=(size*100/sizeExpected).toInt()
                                if(percent!=last){last=percent;progress(percent)}
                            }
                        }}
                        if(size!=sizeExpected)throw java.io.EOFException("Interrupted download")
                    }catch(e:java.io.IOException){
                        ensureActive()
                        if(retries>=2||validator==null||size<=0||size>=sizeExpected||temporary.length()!=size)throw e
                        retries++
                        kotlinx.coroutines.delay(750L*retries)
                    }finally{conn.disconnect()}
                }
                require(size==sizeExpected)
                ensureActive()
                val metadata=android.media.MediaMetadataRetriever()
                try{metadata.setDataSource(temporary.absolutePath);require((metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0)>0)}
                finally{metadata.release()}
                val digest=hash.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
                synchronized(this@NativeCinemaPersonal){
                    val state=snapshot(c)
                    if(state.items.any{it.providerKey==key&&file(c,it)!=null})return@synchronized false
                    check(temporary.renameTo(destination))
                    val item=NativeCinemaPersonalItem(id,title,extension,size,digest,null,false,key)
                    try{save(c,state.copy(items=state.items+item));true}catch(e:Exception){destination.delete();throw e}
                }
            }finally{NativeTemporaryCache.release(temporary)}
        }finally{downloadLock.unlock()}
    }

    /** Read selected tree only, retaining the relative folder names in virtual collections. */
    suspend fun importTree(c:Context,tree:Uri,progress:suspend(Int,Int,Int)->Unit):Unit=withContext(Dispatchers.IO){
        require(DocumentsContract.isTreeUri(tree))
        val resolver=c.contentResolver
        val start=DocumentsContract.getTreeDocumentId(tree)
        val parentName=resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree,start),arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null} ?: "Import"
        val pending=ArrayDeque<Pair<String,String>>();pending.add(start to parentName)
        val visited=hashSetOf<String>();var imported=0;var duplicates=0;var failed=0
        while(pending.isNotEmpty()){
            ensureActive()
            val (parent,path)=pending.removeFirst()
            if(!visited.add(parent))continue
            require(visited.size<=10000)
            val rows=resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent),arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE),null,null,null)?.use{cursor->
                buildList<Triple<String,String,String>> { while(cursor.moveToNext()){ensureActive();add(Triple(cursor.getString(0),cursor.getString(1).orEmpty(),cursor.getString(2).orEmpty()))} }
            }?:error("folder unavailable")
            var folder:String?=null
            for((child,name,mime) in rows){
                ensureActive()
                if(mime==DocumentsContract.Document.MIME_TYPE_DIR){pending.add(child to "$path/$name");continue}
                if(name.substringAfterLast('.',"").lowercase(Locale.ROOT) !in extensions)continue
                if(folder==null)folder=createFolder(c,path)
                try{if(importFile(c,DocumentsContract.buildDocumentUriUsingTree(tree,child),folder))imported++ else duplicates++}
                catch(e:CancellationException){throw e}catch(_:Exception){failed++}
                progress(imported,duplicates,failed)
            }
        }
    }
}
