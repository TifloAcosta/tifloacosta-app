package com.tifloacosta.nativeprototype

/** Adapter offsets are UTF-16, not new persisted reader coordinates.
 * Lazy bounded fragments preserve source text; no total document size cap. */
internal object ReaderNeuralTextFragments {
    data class Fragment(val start:Int,val end:Int,val text:String)
    private val breaks=setOf(9,10,13,32,33,44,46,58,59,63,160,0x2028,0x2029,0x202f,0x3000,0x3002,0xff01,0xff1f)
    class Cursor private constructor(private val text:String,from:Int) {
        var position=from;private set
        fun next(limit:Int):Fragment? {
            val fragment=ReaderNeuralTextFragments.next(text,position,limit)?:return null
            position=fragment.end
            return fragment
        }
        companion object {
            fun at(text:String,from:Int=0):Cursor? {
                if(from<0||from>text.length)return null
                if(from>0&&from<text.length&&Character.isLowSurrogate(text[from])&&Character.isHighSurrogate(text[from-1]))return null
                return Cursor(text,from)
            }
        }
    }
    // Lazy sequence; each iteration creates its own cursor for this source.
    fun exportParts(text:String,limit:Int):Sequence<String> {
        require(limit in 2..1200)
        return sequence {
            val cursor=checkNotNull(Cursor.at(text))
            while(true){val fragment=cursor.next(limit)?:break;yield(fragment.text)}
            check(cursor.position==text.length)
        }
    }
    fun next(text:String,from:Int,limit:Int):Fragment? {
        if(from<0||limit<2||from>=text.length)return null
        if(from>0&&Character.isLowSurrogate(text[from])&&Character.isHighSurrogate(text[from-1]))return null
        var cursor=from
        var preferred=-1
        while(cursor<text.length) {
            val cp=text.codePointAt(cursor)
            val width=Character.charCount(cp)
            if(width>limit-(cursor-from))break
            cursor+=width
            if(cursor-from>=limit/2 && cp in breaks)preferred=cursor
        }
        if(cursor==from)return null
        if(cursor<text.length&&preferred>from)cursor=preferred
        // Long words may require scalar boundaries; never split surrogate
        // pairs or trim, normalize or discard source content.
        return Fragment(from,cursor,text.substring(from,cursor))
    }
}
