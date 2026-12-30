package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class ReaderNeuralSupertonicTermsTest {
    private val supertonic="supertonic3:F1:es"
    private val other="kokoro:ef_dora"
    @Test fun missingOrCorruptAgreementNeverAuthorizesUse() {
        val policy=ReaderNeuralSupertonicTermsPolicy
        for(bytes in listOf(null,byteArrayOf(),ByteArray(ReaderNeuralSupertonicSpec.licenseBytes.toInt()))) {
            val state=policy.review(bytes,ReaderNeuralSupertonicSpec.licenseSHA256)
            assertFalse(state.available)
            assertFalse(policy.permits(supertonic,state))
            assertTrue(policy.permits(other,state))
        }
    }
    @Test fun acknowledgementDoesNotApplyToChangedAgreement() {
        val policy=ReaderNeuralSupertonicTermsPolicy
        assertFalse(policy.receiptMatches(null))
        assertFalse(policy.receiptMatches("accepted"))
        assertFalse(policy.receiptMatches("0".repeat(64)))
        assertTrue(policy.receiptMatches(ReaderNeuralSupertonicSpec.licenseSHA256))
    }
    @Test fun acknowledgedStatePermitsOnlyWhenLicenseIsAvailable() {
        val policy=ReaderNeuralSupertonicTermsPolicy
        assertFalse(policy.permits(supertonic,ReaderNeuralSupertonicTermsPolicy.State(null,true)))
        assertFalse(policy.permits(supertonic,ReaderNeuralSupertonicTermsPolicy.State("verified",false)))
        assertTrue(policy.permits(supertonic,ReaderNeuralSupertonicTermsPolicy.State("verified",true)))
        assertFalse(policy.permits(supertonic,ReaderNeuralSupertonicTermsPolicy.State("verified",true,loading=true)))
    }
    @Test fun beforeAssentOnlyTransferActionsAreBlocked() {
        val policy=ReaderNeuralSupertonicTermsPolicy
        val state=ReaderNeuralSupertonicTermsPolicy.State(null,false)
        for(voice in ReaderNeuralSupertonicSpec.variants.map{it.id}) {
            assertFalse(policy.permits(voice,state))
            for(action in ReaderNeuralInstallPresentation.Action.entries) {
                val allowed=action in setOf(ReaderNeuralInstallPresentation.Action.PAUSE,ReaderNeuralInstallPresentation.Action.CANCEL,ReaderNeuralInstallPresentation.Action.REMOVE)
                assertEquals(allowed,policy.permitsAction(voice,action,state))
                assertTrue(policy.permitsAction(other,action,state))
            }
        }
    }
}
