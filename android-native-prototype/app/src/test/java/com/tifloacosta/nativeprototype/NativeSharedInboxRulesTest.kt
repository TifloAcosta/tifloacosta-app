package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeSharedInboxRulesTest {
    @Test fun onlyPlainHttpLinksAreClassifiedAsLinks() {
        assertTrue(NativeInboxRules.isWebLink("https://www.example.org/page?q=1"))
        assertTrue(NativeInboxRules.isWebLink("http://example.org"))
        for (value in listOf("https://user:pass@example.org", "file:///etc/hosts",
            "content://example.org/doc", "https://", "Read https://example.org",
            "https://example.org/a b", "https://example.org/" + "a".repeat(8192))) {
            assertFalse(value.take(80), NativeInboxRules.isWebLink(value))
        }
    }

    @Test fun payloadNamesCannotEscapeTheirOwnDirectory() {
        assertEquals("book.epub", NativeInboxRules.safeName("../../book.epub"))
        assertEquals("book.epub", NativeInboxRules.safeName("..\\..\\book.epub"))
        assertEquals("shared-file", NativeInboxRules.safeName(".."))
        assertEquals("shared-file", NativeInboxRules.safeName(""))
        assertTrue(NativeInboxRules.safeName("a".repeat(300) + ".pdf").endsWith(".pdf"))
        assertTrue(NativeInboxRules.safeName("a".repeat(300)).length <= 150)
    }

    @Test fun onlyCanonicalUuidCanAddressAnInboxDirectory() {
        val id = "550e8400-e29b-41d4-a716-446655440000"
        assertTrue(NativeInboxRules.validId(id))
        for (value in listOf("../$id", "invalid", "1-1-1-1-1", id.uppercase()))
            assertFalse(NativeInboxRules.validId(value))
    }
}
