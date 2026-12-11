package com.tifloacosta.nativeprototype
import org.junit.Assert.*
import org.junit.Test
class NativeVideoResumePolicyTest {
    @Test fun onlyValidPositionsAreAccepted(){
        assertNull(NativeVideoResumePolicy.position(Double.NaN,100.0))
        assertNull(NativeVideoResumePolicy.position(12.0,0.0))
        assertNull(NativeVideoResumePolicy.position(101.0,100.0))
        assertEquals(42.0,NativeVideoResumePolicy.position(42.0,100.0)!!,0.0)
    }
    @Test fun beginningAndCompletedVideoDoNotCreateResume(){
        assertEquals(0.0,NativeVideoResumePolicy.position(3.0,100.0)!!,0.0)
        assertEquals(0.0,NativeVideoResumePolicy.position(97.0,100.0)!!,0.0)
    }
}
