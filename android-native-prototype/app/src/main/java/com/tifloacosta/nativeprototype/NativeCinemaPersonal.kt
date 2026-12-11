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

internal data class NativeCinemaPersonalItem(val id:String,val title:String,val extension:String,val size:Long,val digest:String,val folder:String?,val favorite:Boolean)
internal data class NativeCinemaPersonalFolder(val id:String,val name:String)
internal data class NativeCinemaPersonalSnapshot(val items:List<NativeCinemaPersonalItem>,val folders:List<NativeCinemaPersonalFolder>)

internal object NativeCinemaPersonal {
    private val extensions=setOf("mp3","m4a","m4b","aac","wav","aif","aiff","caf","flac","mp4","m4v","mov","ogg","opus","webm","mkv")
    private const val maximum=2_000_000_000L
    private fun root(c:Context)=File(c.filesDir,"cinema-personal-v1").apply { check(isDirectory || mkdirs()) }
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
                if(!validId(id)||ext !in extensions) null else NativeCinemaPersonalItem(id,row.optString("title").take(250),ext,row.optLong("size"),row.optString("digest"),row.optString("folder").takeIf { key -> folders.any { it.id==key } },row.optBoolean("favorite"))
            }
        }
        return NativeCinemaPersonalSnapshot(items,folders)
    }
    private fun save(c:Context,s:NativeCinemaPersonalSnapshot){
        val items=JSONArray();s.items.forEach { row -> items.put(JSONObject().put("id",row.id).put("title",row.title).put("ext",row.extension).put("size",row.size).put("digest",row.digest).put("folder",row.folder ?: "").put("favorite",row.favorite)) }
        val folders=JSONArray();s.folders.forEach { folders.put(JSONObject().put("id",it.id).put("name",it.name)) }
        check(prefs(c).edit().putString("catalogue",JSONObject().put("items",items).put("folders",folders).toString()).commit())
    }
    fun file(c:Context,item:NativeCinemaPersonalItem):File? {
        if(!validId(item.id)||item.extension !in extensions)return null
        val directory=root(c).canonicalFile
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
            if(owned.delete()){count++;bytes+=item.size;prefs(c).edit().remove("position:$id").apply()}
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
        val id=UUID.randomUUID().toString();val temporary=File(directory,"$id.part");val destination=File(directory,"$id.$ext")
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
                if(s.items.any{it.digest==hash&&it.size==size&&file(c,it)!=null})return@synchronized false
                check(temporary.renameTo(destination))
                val item=NativeCinemaPersonalItem(id,name.substringBeforeLast('.'),ext,size,hash,folder,false)
                try{save(c,s.copy(items=s.items+item));true}catch(e:Exception){destination.delete();throw e}
            }
        }finally{temporary.delete()}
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
                buildList { while(cursor.moveToNext()){ensureActive();add(Triple(cursor.getString(0),cursor.getString(1).orEmpty(),cursor.getString(2).orEmpty()))} }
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
