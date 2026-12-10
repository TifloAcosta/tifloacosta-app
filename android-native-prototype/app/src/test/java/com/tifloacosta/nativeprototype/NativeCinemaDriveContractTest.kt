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
    @Test fun publicDriveErrorsAreNotAllPermissions() {
        val limited = NativeCinemaDrive.Failure.LIMITED
        val configured = NativeCinemaDrive.Failure.CONFIGURATION
        val denied = NativeCinemaDrive.Failure.PERMISSION
        val unavailable = NativeCinemaDrive.Failure.UNAVAILABLE
        fun body(reason:String, field:String="errors") =
            """{"error":{"$field":[{"reason":"$reason"}]}}""".toByteArray()
        assertNull(NativeCinemaDrive.classify(206))
        assertEquals(limited, NativeCinemaDrive.classify(429))
        assertEquals(limited, NativeCinemaDrive.classify(403,body("downloadQuotaExceeded")))
        assertEquals(limited, NativeCinemaDrive.classify(403,body("rateLimitExceeded")))
        assertEquals(configured, NativeCinemaDrive.classify(401))
        assertEquals(configured, NativeCinemaDrive.classify(403,body("API_KEY_ANDROID_APP_BLOCKED","details")))
        assertEquals(configured, NativeCinemaDrive.classify(400,body("API_KEY_INVALID","details")))
        assertEquals(denied, NativeCinemaDrive.classify(403,body("insufficientFilePermissions")))
        assertEquals(unavailable, NativeCinemaDrive.classify(403))
        assertEquals(unavailable, NativeCinemaDrive.classify(403,"not JSON".toByteArray()))
        assertEquals(unavailable, NativeCinemaDrive.classify(403,ByteArray(65537)))
        assertEquals(NativeCinemaDrive.Failure.REMOVED, NativeCinemaDrive.classify(404))
        assertEquals(NativeCinemaDrive.Failure.REMOVED, NativeCinemaDrive.classify(410))
        assertEquals(unavailable, NativeCinemaDrive.classify(503))
    }
    @Test fun driveErrorMessagesArePresentInSixLanguages() {
        for (key in listOf("driveLimited","driveConfiguration","drivePermission","driveRemoved","driveUnavailable")) {
            val messages = listOf("es","en","fr","de","it","pt").map { NativeCinemaText.get(it,key) }
            assertTrue(messages.all { it.isNotBlank() && it != key })
            assertEquals(6,messages.toSet().size)
        }
    }
}
