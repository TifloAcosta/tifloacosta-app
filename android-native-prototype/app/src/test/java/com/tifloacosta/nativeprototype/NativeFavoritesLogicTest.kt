package com.tifloacosta.nativeprototype

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class NativeFavoritesLogicTest {
    private fun item(id: String,title: String,language: String="es",url: String="",reader: String="") =
        CatalogItem(id,title,language,"",emptyList(),"",url,readerUrl=reader)

    @Test fun resolvesAllKindsAlphabeticallyAndDistinguishesSameId() {
        val catalog=Catalog(news=listOf(item("same","Zeta")),resources=listOf(item("same","Ábaco")),
            videos=listOf(item("v","Berta")))
        val refs=listOf("news" to "same","video" to "v","resource" to "same","news" to "same",
            "news" to "missing")
        val selection=NativeFavoritesLogic.resolve(catalog,refs,"es")
        assertEquals(listOf("resource:same","video:v","news:same"),selection.entries.map { it.key })
        assertEquals(1,selection.missingCount)
        assertEquals(4,refs.distinct().size)
        val restored=NativeFavoritesLogic.resolve(catalog.copy(news=catalog.news+item("missing","Alfa")),refs,"es")
        assertEquals(0,restored.missingCount)
        assertEquals(4,restored.entries.size)
    }

    @Test fun noCatalogueAndDuplicateLegacyLanguageReferencesAreNonDestructive() {
        val refs=listOf("news" to "same","video" to "gone")
        assertEquals(2,NativeFavoritesLogic.resolve(Catalog(),refs,"es").missingCount)
        val rows=listOf(item("same","English","en"),item("same","Español"),item("same","Alemán","de"))
        for(order in listOf(rows,rows.reversed())) {
            val s=NativeFavoritesLogic.resolve(Catalog(news=order),refs,"es")
            assertEquals(1,s.entries.size)
            assertEquals("es",s.entries.single().item.language)
            assertEquals(1,s.missingCount)
        }
    }

    @Test fun exactLegacyJsonReferenceChangesPreserveUnknownEntriesAndAreIdempotent() {
        val raw="""[{"kind":"news","id":"a"},{"kind":"video","id":"a","old":1},{"kind":"later","id":"other"},{"kind":"resource","id":"r"},{"kind":"news","id":"a"}]"""
        assertEquals(listOf("news" to "a","video" to "a","resource" to "r"),NativeFavoritePayload.references(raw))
        assertEquals(raw,NativeFavoritePayload.set(raw,"resource","r",true))
        val removed=NativeFavoritePayload.set(raw,"news","a",false)
        val rows=JSONArray(removed)
        assertEquals(3,rows.length())
        assertEquals(1,rows.getJSONObject(0).getInt("old"))
        assertEquals("later",rows.getJSONObject(1).getString("kind"))
        assertEquals(listOf("video" to "a","resource" to "r"),NativeFavoritePayload.references(removed))
        assertEquals(removed,NativeFavoritePayload.set(removed,"news","a",false))
        val added=NativeFavoritePayload.set(removed,"news","b",true)
        assertEquals(listOf("video" to "a","resource" to "r","news" to "b"),NativeFavoritePayload.references(added))
        assertEquals(4,JSONArray(added).length())
    }

    @Test fun corruptStorageDoesNotGetReplacedAndInvalidKindIsRejected() {
        assertTrue(runCatching { NativeFavoritePayload.set("{broken","news","a",true) }.isFailure)
        assertTrue(runCatching { NativeFavoritePayload.set("[]","unknown","a",true) }.isFailure)
        assertTrue(runCatching { NativeFavoritePayload.set("[]","news"," ",true) }.isFailure)
    }

    @Test fun favoriteVideoLinksUseOnlyNormalizedYouTubeIds() {
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk",NativeFavoritesLogic.videoUrl(item("other","V",url="https://youtu.be/abcdefghijk?t=3")))
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk",NativeFavoritesLogic.videoUrl(item("other","V",reader="https://www.youtube.com/shorts/abcdefghijk")))
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk",NativeFavoritesLogic.videoUrl(item("abcdefghijk","V")))
        assertNull(NativeFavoritesLogic.videoUrl(item("other","V",url="https://example.org/watch?v=abcdefghijk")))
    }

    @Test fun sixLanguagesIncludeAllFavoriteKindsAndActions() {
        for(language in listOf("es","en","pt","fr","it","de"))
            for(key in NativeFavoritesLogic.kinds+setOf("missing","empty","remove","removed","added","youtube","unplayable","error"))
                assertTrue(NativeFavoritesText.get(language,key).isNotBlank())
    }
}
