package com.tifloacosta.nativeprototype

import java.security.MessageDigest

/** OpenRAIL-M assent is separate from product/runtime approval. Only the exact
 * bundled license revision can authorize the 19 Supertonic variants. */
internal object ReaderNeuralSupertonicTermsPolicy {
    data class State(val text:String?,val acknowledged:Boolean,val loading:Boolean=false) {
        val available:Boolean get()=text!=null
    }
    fun receiptMatches(receipt:String?)=receipt==ReaderNeuralSupertonicSpec.licenseSHA256
    fun review(bytes:ByteArray?,receipt:String?):State {
        if(bytes==null || bytes.size.toLong()!=ReaderNeuralSupertonicSpec.licenseBytes)return State(null,false)
        val digest=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
        if(digest!=ReaderNeuralSupertonicSpec.licenseSHA256)return State(null,false)
        return State(bytes.toString(Charsets.UTF_8),receiptMatches(receipt))
    }
    fun requires(voice:String)=voice.startsWith("supertonic3:")
    fun permits(voice:String,state:State)=!requires(voice)||(state.available && state.acknowledged && !state.loading)
    fun permitsAction(voice:String,action:ReaderNeuralInstallPresentation.Action,state:State)=
        action in setOf(ReaderNeuralInstallPresentation.Action.PAUSE,ReaderNeuralInstallPresentation.Action.CANCEL,
            ReaderNeuralInstallPresentation.Action.REMOVE)||permits(voice,state)
}
