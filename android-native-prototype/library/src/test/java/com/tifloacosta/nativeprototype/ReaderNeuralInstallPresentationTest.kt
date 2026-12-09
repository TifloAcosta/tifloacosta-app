package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*

class ReaderNeuralInstallPresentationTest {
    @Test fun actionsAndProgress() {
        assertFalse(ReaderNeuralInstallPresentation.supportsInstaller(24))
        assertFalse(ReaderNeuralInstallPresentation.supportsInstaller(25))
        assertTrue(ReaderNeuralInstallPresentation.supportsInstaller(26))
        assertTrue(ReaderNeuralInstallPresentation.supportsInstaller(35))
        for (language in listOf("es","en","pt","fr","de","it")) assertTrue(ReaderNeuralInstallPresentation.legacyMessage(language).isNotBlank())
        val space = ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.INSUFFICIENT_SPACE)
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.RETRY,ReaderNeuralInstallPresentation.Action.CANCEL),space.actions)
        assertNull(space.percent)
        for(language in listOf("es","en","pt","fr","de","it")) assertTrue(ReaderNeuralInstallPresentation.status(space,language).isNotBlank())
        val blocked = ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.BLOCKED)
        assertTrue(blocked.actions.isEmpty())
        val downloading = ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.DOWNLOADING,50,100)
        assertEquals(50,downloading.percent)
        assertEquals("50% · 50 / 100 bytes",ReaderNeuralInstallPresentation.progressText(downloading,"es"))
        assertNull(ReaderNeuralInstallPresentation.progressText(downloading.copy(completed=101),"es"))
        for(language in listOf("es","en","pt","fr","de","it")) {
            assertFalse(ReaderNeuralInstallPresentation.storageText(ReaderNeuralInstallPresentation.Storage(10,100),language).isNullOrBlank())
            assertNull(ReaderNeuralInstallPresentation.storageText(ReaderNeuralInstallPresentation.Storage(-1,100),language))
            assertNull(ReaderNeuralInstallPresentation.storageText(null,language))
        }
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.PAUSE,ReaderNeuralInstallPresentation.Action.CANCEL),downloading.actions)
        assertNull(downloading.copy(completed=101).percent)
        assertNull(downloading.copy(total=0).percent)
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.RESUME,ReaderNeuralInstallPresentation.Action.CANCEL),downloading.copy(phase=ReaderNeuralInstallPresentation.Phase.PAUSED).actions)
        assertTrue(downloading.copy(phase=ReaderNeuralInstallPresentation.Phase.VERIFYING).actions.isEmpty())
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.REMOVE),downloading.copy(phase=ReaderNeuralInstallPresentation.Phase.INSTALLED).actions)
        for (language in listOf("es","en","pt","fr","de","it")) {
            for (index in 0..19) assertTrue(ReaderNeuralInstallPresentation.text(index,language).isNotBlank())
            for (index in 0..7) assertTrue(ReaderNeuralInstallPresentation.maintenanceText(index,language).isNotBlank())
        }
    }
}
