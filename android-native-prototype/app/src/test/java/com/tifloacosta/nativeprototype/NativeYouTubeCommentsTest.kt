package com.tifloacosta.nativeprototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeYouTubeCommentsTest {
    @Test fun publicCommentsAndReplyConfirmationAreLocalized() {
        assertEquals("Comentarios", nativeCommentCopy("es",0))
        assertEquals("Publicar respuesta", nativeCommentCopy("es",7))
        for (language in listOf("es","en","fr","de","it","pt")) {
            for (key in 0..15) assertTrue(nativeCommentCopy(language,key).isNotBlank())
        }
    }
}
