package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeResourceLogicTest {
    private fun pill(id: String, title: String, lang: String = "es", url: String = "",
                     published: String = "", folder: List<String> = emptyList()) =
        CatalogItem(id,title,lang,if(lang=="es") "Píldoras" else "Pills", emptyList(),"",url,
            folderPath=folder,readerUrl=url,publishedAt=published)

    @Test fun explicitMetadataAndUnambiguousTranslationsUseYearsWithoutDuplicatingFolders() {
        val one=pill("legacy-opaque","Píldoras 27",published="2026-12-01T10:00:00Z")
        val two=pill("translation","Pills 27","en")
        val already=pill("pill-2026-26","Píldoras 26",folder=listOf("2026"))
        val all=listOf(one,two,already)
        assertEquals(listOf("2026"),CatalogLogic.resourceTree(all,all).first { it.id==two.id }.folderPath)
        assertEquals(listOf("2026"),CatalogLogic.resourceTree(all,all).first { it.id==already.id }.folderPath)
        val ambiguous=pill("pill-2025-27","Píldoras 27")
        assertTrue(CatalogLogic.resourceTree(listOf(two),all+ambiguous).single().folderPath.isEmpty())
        val conflict=pill("pill-2025-27","Píldoras 27",published="2026-12-01T10:00:00Z")
        assertTrue(CatalogLogic.resourceTree(listOf(conflict),all).single().folderPath.isEmpty())
    }

    @Test fun editionOrderFor2026AndDateOrderForEarlierYears() {
        val docs=listOf(pill("pill-2026-11-02","Píldoras 2"),pill("pill-2026-01-03","Píldoras 27"),
            pill("pill-2025-12-01","Píldoras 1"),pill("pill-2025-02-01","Píldoras 99"))
        val tree=CatalogLogic.resourceTree(docs,docs)
        assertEquals(listOf("2026","2025"),CatalogLogic.resourceChildren(tree,emptyList()))
        assertEquals(listOf("Píldoras 27","Píldoras 2"),NativeResourceLogic.visibleDocuments(tree,listOf("2026"),"es").map { it.title })
        assertEquals(listOf("Píldoras 1","Píldoras 99"),NativeResourceLogic.visibleDocuments(tree,listOf("2025"),"es").map { it.title })
    }

    @Test fun languageAndFolderSearchKeepOnlyMatchingDocumentsAndNeverHideLegacyResources() {
        val one=pill("one","Píldoras 27",folder=listOf("2026","Accesibilidad"))
        val two=pill("two","Pills 27","en",folder=listOf("2026"))
        val three=pill("three","Píldoras 29",folder=listOf("2025"))
        val legacy=pill("legacy","Píldoras 88")
        val other=one.copy(id="other",category="Android",title="Accesibilidad móvil",folderPath=emptyList())
        val all=listOf(one,two,three,legacy,other)
        val scoped=NativeResourceLogic.scope(all,"app","es",false,emptySet())
        assertFalse(scoped.any { it.id==two.id })
        val tree=CatalogLogic.resourceTree(scoped,all)
        assertEquals(setOf("one","other"),NativeResourceLogic.search(tree,"Píldoras",emptyList(),"accesibilidad","es").map { it.id }.toSet())
        assertEquals(listOf("one"),NativeResourceLogic.search(tree,"Píldoras",listOf("2026"),"accesibilidad","es").map { it.id })
        assertTrue(NativeResourceLogic.visibleDocuments(tree.filter { it.category=="Píldoras" },emptyList(),"es").any { it.id==legacy.id })
    }

    @Test fun onlyOriginalEditorialHtmlCanBeImportedAndSavedFilterDoesNotMixLanguages() {
        val url="https://tifloacosta.com/docs/Pildoras27.html"
        val one=pill("one","Píldoras 27",url=url).copy(readerUrl="")
        val other=pill("other","Pills 27","en",url="https://example.com/doc.html")
        assertEquals(url,NativeResourceLogic.document(one).readerUrl)
        assertEquals("",NativeResourceLogic.document(other).readerUrl)
        assertEquals(listOf("one"),NativeResourceLogic.scope(listOf(one,other),"all","es",true,setOf(url)).map { it.id })
    }
    @Test fun folderStateKeysAreStableAndCannotCollideAcrossCategoriesOrNestedPaths() {
        val key = NativeResourceLogic::folderStateKey
        assertEquals(key("Recursos",listOf("a","b")),key("Recursos",arrayListOf("a","b")))
        assertNotEquals(key("Recursos",listOf("a/b")),key("Recursos",listOf("a","b")))
        assertNotEquals(key("Recursos",listOf("a")),key("Píldoras",listOf("a")))
        assertNotEquals(key("Recursos",listOf("a","bc")),key("Recursos",listOf("ab","c")))
        assertNotEquals(key("Recursos",emptyList()),key("Recursos",listOf("")))
    }
}

