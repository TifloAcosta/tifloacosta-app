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
        assertTrue(screen.contains("if (job != null || (!refresh && query.isBlank())) return"))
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

    @Test fun refreshConfirmationIsLocalized() {
        val messages = listOf("es","en","fr","de","it","pt").map {
            NativeCinemaText.get(it,"refreshed")
        }
        assertEquals(6, messages.toSet().size)
        assertTrue(messages.all { it.isNotBlank() })
    }
}
