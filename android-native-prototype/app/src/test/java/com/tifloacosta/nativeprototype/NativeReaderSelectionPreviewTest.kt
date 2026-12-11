package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeReaderSelectionPreviewTest {
    @Test fun shrinkingSelectionAnnouncesOnlyRetainedText() {
        val text = "uno dos tres"
        assertEquals("uno dos" to false, NativeReaderSelectionRange.preview(text,0,7,true))
        assertEquals("dos tres" to false, NativeReaderSelectionRange.preview(text,4,text.length,false))
        assertEquals("" to false, NativeReaderSelectionRange.preview(text,4,4,true))
    }

    @Test fun longSelectionUsesRequestedEdgeAndExplicitPartialStatus() {
        val text = "0123456789"
        assertEquals("234" to true,NativeReaderSelectionRange.preview(text,2,8,false,3))
        assertEquals("567" to true,NativeReaderSelectionRange.preview(text,2,8,true,3))
        assertEquals("234" to false,NativeReaderSelectionRange.preview(text,2,5,true,3))
    }

    @Test fun previewDoesNotSplitSurrogatePairs() {
        val text = "a😀b"
        assertEquals("a" to true,NativeReaderSelectionRange.preview(text,0,text.length,false,2))
        assertEquals("😀b" to true,NativeReaderSelectionRange.preview(text,0,text.length,true,2))
    }
}
