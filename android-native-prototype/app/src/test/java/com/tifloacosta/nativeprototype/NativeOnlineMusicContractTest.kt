package com.tifloacosta.nativeprototype

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Static wiring checks; live provider and device behavior require separate validation. */
class NativeOnlineMusicContractTest {
    private fun source(name: String) =
        File("src/main/java/com/tifloacosta/nativeprototype/$name").readText()

    @Test fun publicProvidersAreReachableFromMusicScreen() {
        val screen = source("NativeMusicScreen.kt")
        assertTrue(screen.contains("NativeOnlineMusicScreen("))
        for (provider in listOf("Jamendo", "Audius", "Internet Archive"))
            assertTrue(screen.contains(provider))
    }

    @Test fun catalogueRequestsUseHttpsAndBoundedCancellableReads() {
        val directory = source("NativeOnlineMusicDirectory.kt")
        assertTrue(directory.contains("HttpsURLConnection"))
        assertTrue(directory.contains("instanceFollowRedirects = false"))
        assertTrue(directory.contains("ensureActive()"))
        assertTrue(directory.contains("8000000"))
        assertTrue(directory.contains("access-restricted-item"))
        assertTrue(directory.contains("optBoolean(\"stream\", false)"))
        assertTrue(directory.contains("optBoolean(\"private\", false)"))
    }

    @Test fun onlineMusicUsesExistingServiceWithoutPodcastLabel() {
        assertTrue(source("NativeOnlineMusicScreen.kt").contains("onlineMusic = true"))
        assertTrue(source("NativeRadioScreen.kt").contains("onlineMusic = true"))
        val service = source("NativeStreamPlaybackService.kt")
        assertTrue(service.contains("|| state.value.onlineMusic"))
        assertTrue(service.contains("|| s.onlineMusic"))
    }

    @Test fun cloudImportUsesReadOnlySystemDocumentSelection() {
        val screen = source("NativeMusicScreen.kt")
        assertTrue(screen.contains("ActivityResultContracts.OpenMultipleDocuments()"))
        assertTrue(screen.contains("ActivityResultContracts.OpenDocumentTree()"))
        assertTrue(screen.contains("t(\"cloudImport\")"))
        assertTrue(source("NativeMusicImporter.kt").contains("Intent.FLAG_GRANT_READ_URI_PERMISSION"))
    }
}
