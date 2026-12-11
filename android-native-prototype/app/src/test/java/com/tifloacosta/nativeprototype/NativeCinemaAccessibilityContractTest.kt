package com.tifloacosta.nativeprototype

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source-level regression guards; actual TalkBack behavior requires a device test. */
class NativeCinemaAccessibilityContractTest {
    private fun source(name: String) =
        File("src/main/java/com/tifloacosta/nativeprototype/$name").readText()

    @Test fun catalogueCanRefreshWithoutSearchTerms() {
        val screen = source("NativeCinemaScreen.kt")
        assertTrue(screen.contains("if (job != null || (!refresh && !browseFolders && query.isBlank())) return"))
        assertTrue(screen.contains("OutlinedButton(onClick={ search(true) },enabled=job==null,"))
        assertTrue(screen.contains("phrase.isBlank() -> if (partial || stale)"))
        val index = source("NativeCinemaIndex.kt")
        assertTrue(index.contains("if (!refresh && previous != null"))
        assertTrue(index.contains("old.copy(stale = true)"))
    }

    @Test fun cinemaActionsHaveExplicitAccessibleNames() {
        val screen = source("NativeCinemaScreen.kt")
        for (name in listOf("playLabel", "favoriteLabel", "actionLabel")) {
            assertTrue(screen.contains("contentDescription = $name"))
        }
        assertTrue(screen.contains("contentDescription = t(\"resume\")"))
        val transport = source("NativeStreamTransport.kt")
        assertTrue(transport.contains("contentDescription = playLabel"))
        assertTrue(transport.contains("contentDescription = stopLabel"))
        assertTrue(transport.contains("stateDescription = time"))
        assertTrue(transport.contains("onValueChange = { NativeStreamPlaybackService.seek(context, it.toInt()) }"))
        assertTrue(transport.contains("stream.cinema && !stream.preparing && !stream.failed"))
    }

    @Test fun indexedFoldersPreserveIdsAndOnlyListDirectChildren() {
        val root = "root"
        val hits = listOf(
            NativeCinemaHit("audesc-es","a","A.mp3",listOf("Root"),false,listOf(root)),
            NativeCinemaHit("audesc-es","b","B.mp3",listOf("Root","Películas"),false,listOf(root,"films")),
            NativeCinemaHit("audesc-es","c","C.mp3",listOf("Root","Películas","Drama"),false,listOf(root,"films","drama")),
            NativeCinemaHit("audesc-es","d","D.mp3",listOf("Root","Películas"),false,listOf(root,"other")),
            NativeCinemaHit("audesc-es","e","E.mp3",listOf("Root","Películas"),false,listOf(root,"films")),
            NativeCinemaHit("audesc-es","invalid","Invalid.mp3",listOf("Root"),false,emptyList())
        )
        val top = nativeCinemaFolderListing(hits, emptyList())
        assertEquals(listOf("films","other"),top.folders.map { it.id })
        assertEquals(listOf("a"),top.titles.map { it.id })
        val films = nativeCinemaFolderListing(hits,listOf("films"))
        assertEquals(listOf("drama"),films.folders.map { it.id })
        assertEquals(listOf("b","e"),films.titles.map { it.id })
        assertEquals(listOf("c"),nativeCinemaFolderListing(hits,listOf("films","drama")).titles.map { it.id })
        assertTrue(nativeCinemaFolderListing(hits,listOf("not-a-folder")).titles.isEmpty())
    }

    @Test fun refreshConfirmationIsLocalized() {
        val messages = listOf("es","en","fr","de","it","pt").map {
            NativeCinemaText.get(it,"refreshed")
        }
        assertEquals(6, messages.toSet().size)
        assertTrue(messages.all { it.isNotBlank() })
    }
}
