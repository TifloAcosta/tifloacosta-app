package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativePersonalNewsAlertsTest {
    @Test fun onlyNewUniqueArticleIdsAreSelected(){
        assertEquals(listOf("c","d"),NativePersonalNewsAlerts.newIDs(setOf("a","b"),listOf("a","c","c","b","d")))
        assertTrue(NativePersonalNewsAlerts.newIDs(setOf("a"),listOf("a","a")).isEmpty())
    }
    @Test fun sourceFingerprintDoesNotStoreUrl(){
        val url="https://example.org/feed?private=example"
        val hash=NativePersonalNewsAlerts.hash(url)
        assertEquals(64,hash.length)
        assertTrue(hash.matches(Regex("[a-f0-9]{64}")))
        assertEquals(hash,NativePersonalNewsAlerts.hash(url))
        assertNotEquals(hash,NativePersonalNewsAlerts.hash(url+"2"))
    }
    @Test fun allAlertControlsHaveSixLanguageValues(){
        for(language in listOf("es","en","fr","de","it","pt")){
            for(key in 0..8)assertTrue(newsAlertCopy(language,key).isNotBlank())
            assertTrue(newsAlertCopy(language,7).contains("%d"))
        }
    }
}
