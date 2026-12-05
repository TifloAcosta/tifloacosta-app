package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeCinemaDriveContractTest {
    @Test fun resourceHeaderUsesOnlyValidatedIdentifiers() {
        assertEquals("folder123456/key123456789,file12345678/key987654321",
            NativeCinemaDrive.resourceHeader(linkedMapOf("folder123456" to "key123456789", "file12345678" to "key987654321")))
        assertEquals("", NativeCinemaDrive.resourceHeader(emptyMap()))
    }
    @Test fun resourceHeaderRejectsInjection() {
        for (invalid in listOf("key1234567\r\nX-Test: yes","key1234567,other","key1234567/other","short")) {
            assertTrue(runCatching { NativeCinemaDrive.resourceHeader(mapOf("folder123456" to invalid)) }.isFailure)
            assertTrue(runCatching { NativeCinemaDrive.resourceHeader(mapOf(invalid to "key123456789")) }.isFailure)
        }
    }
    @Test fun aliasNeverAcceptsUnboundDestination() {
        val root = "1QLdGMKfZBKo7KtCyXGQM4UJUoL7P8id0"
        val parent = "1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ"
        val target = "unapproved_target_1234"
        assertNull(NativeCinemaDrive.approvedAlias("audesc-latino",root,root,parent,target,true))
        assertNull(NativeCinemaDrive.approvedAlias("audesc-es",root,root,parent,target,true))
        assertNull(NativeCinemaDrive.approvedAlias("audesc-latino","wrong_root_123",root,parent,target,true))
        assertNull(NativeCinemaDrive.approvedAlias("audesc-latino","new_configured_root", "new_configured_root",parent,target,true))
    }
}
