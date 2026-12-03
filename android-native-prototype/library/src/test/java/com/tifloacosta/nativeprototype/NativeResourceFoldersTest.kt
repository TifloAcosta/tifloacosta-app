package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeResourceFoldersTest {
    private fun document(id: String, vararg path: String) = CatalogItem(
        id = id, title = id, language = "es", category = "Estudios",
        categories = listOf("Estudios"), summary = "", url = "https://tifloacosta.com/",
        folderPath = path.toList()
    )

    @Test fun preservesRootDocumentsAndEveryNestedLevel() {
        val items = listOf(document("root"), document("a", "A"),
            document("b", "A", "B"), document("c", "A", "B", "C"),
            document("sibling", "AB"), document("onlyNested", "D", "E"))
        assertEquals(listOf("A", "AB", "D"), CatalogLogic.resourceChildren(items, emptyList()))
        assertEquals(listOf("root"), CatalogLogic.resourceDocuments(items, emptyList()).map { it.id })
        assertEquals(listOf("B"), CatalogLogic.resourceChildren(items, listOf("A")))
        assertEquals(listOf("a"), CatalogLogic.resourceDocuments(items, listOf("A")).map { it.id })
        assertEquals(listOf("C"), CatalogLogic.resourceChildren(items, listOf("A", "B")))
        assertEquals(listOf("c"), CatalogLogic.resourceDocuments(items, listOf("A", "B", "C")).map { it.id })
        assertEquals(listOf("E"), CatalogLogic.resourceChildren(items, listOf("D")))
        assertTrue(CatalogLogic.resourceDocuments(items, listOf("D")).isEmpty())
    }

    @Test fun walkingTreeReturnsEachEntryExactlyOnce() {
        val items = listOf(document("root"), document("a", "A"),
            document("b", "A", "B"), document("c", "C", "B"), document("d", "A"))
        fun walk(path: List<String>): List<CatalogItem> =
            CatalogLogic.resourceDocuments(items, path) +
                CatalogLogic.resourceChildren(items, path).flatMap { walk(path + it) }
        assertEquals(items.map { it.id }.sorted(), walk(emptyList()).map { it.id }.sorted())
    }
}
