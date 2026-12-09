package com.tifloacosta.nativeprototype

import org.junit.Test
import org.junit.Assert.*

class ReaderNeuralInstallPresentationTest {
    @Test fun actionsAndProgress() {
        val blocked = ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.BLOCKED)
        assertTrue(blocked.actions.isEmpty())
        val downloading = ReaderNeuralInstallPresentation.State(ReaderNeuralInstallPresentation.Phase.DOWNLOADING,50,100)
        assertEquals(50,downloading.percent)
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.PAUSE,ReaderNeuralInstallPresentation.Action.CANCEL),downloading.actions)
        assertNull(downloading.copy(completed=101).percent)
        assertNull(downloading.copy(total=0).percent)
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.RESUME,ReaderNeuralInstallPresentation.Action.CANCEL),downloading.copy(phase=ReaderNeuralInstallPresentation.Phase.PAUSED).actions)
        assertTrue(downloading.copy(phase=ReaderNeuralInstallPresentation.Phase.VERIFYING).actions.isEmpty())
        assertEquals(listOf(ReaderNeuralInstallPresentation.Action.REMOVE),downloading.copy(phase=ReaderNeuralInstallPresentation.Phase.INSTALLED).actions)
        for (language in listOf("es","en","pt","fr","de","it")) for (index in 0..19) assertTrue(ReaderNeuralInstallPresentation.text(index,language).isNotBlank())
    }
}
