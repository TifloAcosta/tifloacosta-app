package com.tifloacosta.nativeprototype

/** Serial queue for native system TTS. Silence entries never advance text. */
internal class ReaderSystemSpeechWindow {
    data class Entry(
        val id:String, val sourceEnd:Int, val mappedStart:Int?,
        val outputLength:Int, val silence:Boolean=false
    )
    private val entries = java.util.ArrayDeque<Entry>()
    val empty get() = entries.isEmpty()
    val canAddSpeech get() = entries.size < 3 && entries.count { !it.silence } < 2
    val canAddSilence get() = entries.size < 4
    fun clear() { entries.clear() }
    fun contains(id:String?):Boolean = id != null && entries.any { it.id == id }
    fun isCurrent(id:String?):Boolean = id != null && entries.peekFirst()?.id == id
    fun append(entry:Entry) {
        require(entry.id.isNotEmpty() && !contains(entry.id))
        require(if(entry.silence) canAddSilence else canAddSpeech)
        entries.addLast(entry)
    }
    fun finish(id:String?):Entry? = if(isCurrent(id)) entries.removeFirst() else null
    fun range(id:String?, start:Int, end:Int):Int? {
        val current=entries.peekFirst() ?: return null
        val base=current.mappedStart ?: return null
        if(!isCurrent(id)||current.silence||start<0||end<=start||end>current.outputLength)return null
        val value=base.toLong()+start
        return value.takeIf{it>=0&&it<current.sourceEnd}?.toInt()
    }
}
