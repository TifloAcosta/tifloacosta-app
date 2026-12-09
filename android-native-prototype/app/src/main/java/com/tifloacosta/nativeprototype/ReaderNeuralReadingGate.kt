package com.tifloacosta.nativeprototype

import java.util.UUID

/** Pure routing contract; no I/O, network, runtime loading or authorization. */
internal object ReaderNeuralReadingGate {
    enum class Use { READING, PREVIEW, AUDIO, DAISY }
    data class Choice(val voice:String,val packages:Set<String>)
    data class Runtime(val choice:Choice,val uses:Set<Use>,val offline:Boolean)
    sealed class Decision {
        data object ExistingEngine:Decision()
        data object Denied:Decision()
        data object NeedsInstall:Decision()
        data object NeedsReselection:Decision()
        data object Unsupported:Decision()
        data class Ready(val choice:Choice):Decision()
    }
    fun resolve(selection:Choice?,use:Use,approved:Map<String,Set<String>>,
                installed:Set<String>,runtimes:List<Runtime>):Decision {
        if(selection==null)return Decision.ExistingEngine
        val packages=approved[selection.voice]?.takeIf{it.isNotEmpty()}?:return Decision.Denied
        if(selection.packages!=packages)return Decision.NeedsReselection
        if(!installed.containsAll(packages))return Decision.NeedsInstall
        val runtime=runtimes.filter{it.choice==selection}.singleOrNull()?:return Decision.Unsupported
        if(!runtime.offline || use !in runtime.uses)return Decision.Unsupported
        // Ready permits requesting an exact-package lease, not opening files.
        return Decision.Ready(selection)
    }
    class Playback(position:Int) {
        var position=position.coerceAtLeast(0);private set
        private var active:UUID?=null
        private var end:Int?=null
        fun begin(until:Int):UUID? {
            if(until<=position)return null
            return UUID.randomUUID().also{active=it;end=until}
        }
        fun completed(token:UUID):Boolean {
            if(active!=token)return false
            position=end?:return false
            stop();return true
        }
        fun stop(){active=null;end=null}
        fun seek(target:Int){stop();position=target.coerceAtLeast(0)}
    }
}
