package com.tifloacosta.nativeprototype

/** Bounded, local SRT/WebVTT text parsing; no remote fetching or markup execution. */
internal object NativeVideoSubtitles {
    const val MAX_BYTES = 8 * 1024 * 1024
    private const val MAX_CUES = 50_000
    internal data class Cue(val startMs: Long, val endMs: Long, val text: String)
    private val clock = Regex("""(?:(\d{1,6}):)?([0-5]\d):([0-5]\d)[.,](\d{3})""")
    private val timing = Regex("""^\s*(\S+)\s+-->\s+(\S+)(?:\s+.*)?$""")
    private val tags = Regex("<[^>]*>")
    private fun time(value: String): Long? {
        val match = clock.matchEntire(value) ?: return null
        val (hours,minutes,seconds,millis) = match.destructured
        return (((hours.toLongOrNull() ?: 0L)*60 + minutes.toLong())*60 + seconds.toLong())*1000 + millis.toLong()
    }
    fun parse(source: String): List<Cue> {
        require(source.length <= MAX_BYTES)
        val lines = source.removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n').lines()
        val result = mutableListOf<Cue>()
        var index = 0
        while (index < lines.size) {
            while (index < lines.size && lines[index].isBlank()) index++
            val first = index
            while (index < lines.size && lines[index].isNotBlank()) index++
            if (first == index) continue
            val head = lines[first].trim()
            if (head == "WEBVTT" || head.startsWith("WEBVTT ") || head == "STYLE" ||
                head == "REGION" || head == "NOTE" || head.startsWith("NOTE ") || head.startsWith("NOTE\t")) continue
            val cueLine = if (lines[first].contains("-->")) first else first+1
            if (cueLine >= index) continue
            val match = timing.matchEntire(lines[cueLine]) ?: continue
            val start = time(match.groupValues[1]) ?: continue
            val end = time(match.groupValues[2]) ?: continue
            if (end <= start) continue
            val text = lines.subList(cueLine+1,index).joinToString("\n").replace(tags,"")
                .replace("&lt;","<").replace("&gt;",">").replace("&nbsp;"," ")
                .replace("&lrm;","\u200e").replace("&rlm;","\u200f").replace("&amp;","&").trim()
            if (text.isEmpty()) continue
            require(result.size < MAX_CUES)
            result += Cue(start,end,text)
        }
        return result.sortedBy { it.startMs }
    }

    /** Prefix maximum permits overlapping cues and binary search after arbitrary seeks. */
    class Timeline(val cues: List<Cue>) {
        private val prefixEnd = LongArray(cues.size).also { ends ->
            var last = 0L
            for (i in cues.indices) { last = maxOf(last,cues[i].endMs); ends[i] = last }
        }
        fun at(ms: Long): String {
            var low=0; var high=cues.size
            while(low<high) {
                val mid=(low+high)/2
                if(prefixEnd[mid]<=ms) low=mid+1 else high=mid
            }
            val active=mutableListOf<String>()
            for(i in low until cues.size) {
                val cue=cues[i]
                if(cue.startMs>ms) break
                if(ms<cue.endMs) active += cue.text
            }
            return active.distinct().joinToString("\n")
        }
    }
}
