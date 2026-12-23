package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeUpdatesLogicTest {
    private fun resource(id: String,date: String,language: String="es",fresh: Boolean=true,
                         url: String="https://tifloacosta.com/docs/es/recurso.html") =
        CatalogItem(id,id,language,"Recursos",emptyList(),"",url,isNew=fresh,newsDate=date,readerUrl=url)
    private fun video(id: String,date: String,url: String="https://youtu.be/AbCdEf12345") =
        CatalogItem(id,id,"es","",emptyList(),"",url,publishedAt=date)

    @Test fun ownLatestThreeUseActualPublicationDatesAcrossKinds() {
        val catalog=Catalog(
            news=listOf(resource("external-news","2026-12-24T00:00:00Z")),
            resources=listOf(resource("new-resource","2026-12-23T12:00:00+02:00"),
                resource("older-resource","2026-12-22T10:00:00Z"),
                resource("not-new","2026-12-24T00:00:00Z",fresh=false)),
            videos=listOf(video("new-video","2026-12-23T10:30:00Z"),video("old-video","2026-12-21T00:00:00Z")))
        val result=NativeUpdatesLogic.latest(catalog,"es")
        assertEquals(listOf("video:new-video","resource:new-resource","resource:older-resource"),result.map { it.key })
        assertEquals("https://www.youtube.com/watch?v=AbCdEf12345",result.first().videoUrl)
    }

    @Test fun editorialLanguageMatchesIosAndVideosRemainVisible() {
        val catalog=Catalog(resources=listOf(resource("es","2026-12-20","es"),
            resource("en","2026-12-20","en")),videos=listOf(video("video","2026-12-19")))
        assertEquals(listOf("resource:es","video:video"),NativeUpdatesLogic.latest(catalog,"es").map { it.key })
        assertEquals(listOf("resource:en","video:video"),NativeUpdatesLogic.latest(catalog,"en").map { it.key })
        for(language in listOf("pt","fr","it","de"))
            assertEquals(listOf("resource:en","resource:es","video:video"),
                NativeUpdatesLogic.latest(catalog,language).map { it.key })
    }

    @Test fun datesAndVerifiedDocumentAndVideoLinksAreRequired() {
        val catalog=Catalog(resources=listOf(resource("bad-url","2026-12-23",url="https://example.com/doc.html"),
            resource("undated",""),resource("bad-date","tomorrow"),
            resource("valid","2026-12-20")),videos=listOf(video("bad-video","2026-12-23","https://example.com/AbCdEf12345"),
            video("no-video-url","2026-12-23",""),video("undated-video","")))
        assertEquals(listOf("resource:valid"),NativeUpdatesLogic.latest(catalog,"es").map { it.key })
    }

    @Test fun duplicatesDoNotConsumeMultiplePlacesAndTiesAreStable() {
        val item=resource("z","2026-12-22")
        val catalog=Catalog(resources=listOf(item,item,resource("a","2026-12-22")),
            videos=listOf(video("a","2026-12-22"),video("b","2026-12-21")))
        assertEquals(listOf("resource:a","resource:z","video:a"),NativeUpdatesLogic.latest(catalog,"es").map { it.key })
    }
}
