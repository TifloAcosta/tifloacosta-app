package com.tifloacosta.nativeprototype
import org.junit.Assert.*
import org.junit.Test
class NativeYouTubeChannelUpdatesTest {
    private fun item(id:String,date:String,category:String="youtube")=CatalogItem(id,id,"es",category,emptyList(),"","https://www.youtube.com/watch?v="+id,newsDate=date)
    @Test fun mergedFeedDeduplicatesAndOrdersActualTime(){
        val a=item("aaaaaaaaaaa","2026-12-10T12:00:00Z")
        val b=item("bbbbbbbbbbb","2026-12-11T10:00:00+01:00")
        val unknown=item("ccccccccccc","invalid")
        assertEquals(listOf(b,a,unknown),mergeChannelUpdates(listOf(a,unknown),listOf(b,a,item("channel","2026-12-12T00:00:00Z","youtube-channel"))))
    }
}
