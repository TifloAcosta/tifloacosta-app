package com.tifloacosta.nativeprototype

import java.util.UUID

/** Separate namespace: existing engine and document settings are unchanged.
 * Backing read must preserve wrong types; write returns actual commit result.
 * Serialize writes on the settings owner, not the playback or UI thread. */
internal class ReaderNeuralPreferenceStore(
    private val read:(String)->Any?, private val write:(String,String?)->Boolean
) {
    private fun key(book:UUID?)="native-reader-neural-selection-v1-"+(book?.toString()?:"global")
    fun stored(book:UUID?):ReaderNeuralSelection.Stored {
        val raw=read(key(book))?:return ReaderNeuralSelection.Stored.Inherit
        return if(raw is String)ReaderNeuralSelection.decode(raw) else ReaderNeuralSelection.Stored.Invalid
    }
    fun effective(book:UUID?):ReaderNeuralSelection.Stored {
        if(book!=null){val specific=stored(book);if(specific!=ReaderNeuralSelection.Stored.Inherit)return specific}
        val global=stored(null)
        return if(global==ReaderNeuralSelection.Stored.Inherit)ReaderNeuralSelection.Stored.ExistingEngine else global
    }
    fun save(choice:ReaderNeuralSelection.Stored,book:UUID?):Boolean {
        if(choice==ReaderNeuralSelection.Stored.Inherit)return write(key(book),null)
        val encoded=ReaderNeuralSelection.encode(choice)?:return false
        return write(key(book),encoded)
    }
    fun resolve(book:UUID?,use:ReaderNeuralReadingGate.Use,approved:Map<String,Set<String>>,
                installed:Set<String>,runtimes:List<ReaderNeuralReadingGate.Runtime>):ReaderNeuralReadingGate.Decision =
        when(val choice=effective(book)) {
            ReaderNeuralSelection.Stored.ExistingEngine -> ReaderNeuralReadingGate.Decision.ExistingEngine
            ReaderNeuralSelection.Stored.Invalid,ReaderNeuralSelection.Stored.Inherit -> ReaderNeuralReadingGate.Decision.Denied
            is ReaderNeuralSelection.Stored.Neural -> ReaderNeuralReadingGate.resolve(choice.choice,use,approved,installed,runtimes)
        }
}
