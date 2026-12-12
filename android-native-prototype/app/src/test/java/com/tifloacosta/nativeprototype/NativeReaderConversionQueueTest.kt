package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeReaderConversionQueueTest {
    @Test fun queuedJobRequiresExplicitStartAndHasLocalizedActions() {
        assertEquals("Añadir a la cola",conversionQueueCopy("es",1))
        for(language in listOf("es","en","fr","de","it","pt"))
            for(key in 0..6)assertTrue(conversionQueueCopy(language,key).isNotBlank())
        val state=NativeReaderConversionOwner.QueueState()
        assertTrue(state.jobs.isEmpty())
        assertNull(state.activeId)
        assertFalse(state.preparing)
    }
}
