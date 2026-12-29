package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class NativeCinemaPersonalHistoryTest {
    private val first = "d79b736c-6e8a-4ad7-98d9-a77f512611ab"
    private val second = "42796b40-511b-4dd1-a902-6d3c42f2a635"
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun referenceIsLocalAndCanonical() {
        assertEquals("personal-cinema:$first", NativeCinemaPersonalHistory.reference(first))
        assertTrue(NativeCinemaPersonalHistory.isReference("personal-cinema:$first"))
        assertFalse(NativeCinemaPersonalHistory.isReference("personal-cinema:${first.uppercase()}"))
        assertFalse(NativeCinemaPersonalHistory.isReference("personal-document:$first"))
        assertFalse(NativeCinemaPersonalHistory.isReference("personal-cinema:../file"))
        assertFalse(NativeCinemaPersonalHistory.isReference("https://example.com/$first"))
    }

    @Test fun onlyMatchingOwnedIdCanBeResolved() {
        val key = hash(NativeCinemaPersonalHistory.reference(second))
        assertEquals(second, NativeCinemaPersonalHistory.findId(key,listOf(first, "../file", second),::hash))
        assertNull(NativeCinemaPersonalHistory.findId(key,listOf(first),::hash))
        assertNull(NativeCinemaPersonalHistory.findId("personal-cinema:$second",listOf(second),::hash))
        assertNull(NativeCinemaPersonalHistory.findId(hash("personal-document:$second"),listOf(second),::hash))
    }
}
