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

    @Test fun searchUsesContentAndIgnoresAccentsAndCase() {
        val item = document("root", "Información por países").copy(searchText = "Diabetes y autonomía")
        assertTrue(CatalogLogic.matchesQuery(item, "AUTONOMIA paises"))
        assertFalse(CatalogLogic.matchesQuery(item, "autonomia inexistente"))
        assertFalse(CatalogLogic.matchesQuery(item, "   "))
    }

    @Test fun pillsUseDatedCounterpartOnlyWhenUnambiguous() {
        val spanish = document("es-pildoras-2026-21").copy(category = "Píldoras", title = "Píldoras 21")
        val english = document("opaque").copy(category = "Pills", title = "Tech Pills 21")
        val other = spanish.copy(id = "es-pildoras-2025-21")
        assertEquals(2026, CatalogLogic.pillYear(english, listOf(spanish, english)))
        assertNull(CatalogLogic.pillYear(english, listOf(spanish, english, other)))
        val tree = CatalogLogic.resourceTree(listOf(spanish, english), listOf(spanish, english))
        assertEquals(listOf("2026"), CatalogLogic.resourceChildren(tree, emptyList()))
        assertEquals(2, CatalogLogic.resourceDocuments(tree, listOf("2026")).size)
        assertEquals(listOf("2026", "2025"), CatalogLogic.resourceChildren(
            CatalogLogic.resourceTree(listOf(other, spanish), listOf(other, spanish)), emptyList()))
    }
}
