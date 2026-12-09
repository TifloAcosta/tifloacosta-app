package com.tifloacosta.nativeprototype

/** Portable preference record; invalid explicit choices never inherit or fall back. */
internal object ReaderNeuralSelection {
    sealed class Stored {
        data object Inherit:Stored()
        data object ExistingEngine:Stored()
        data class Neural(val choice:ReaderNeuralReadingGate.Choice):Stored()
        data object Invalid:Stored()
    }
    private val voice=Regex("[A-Za-z0-9][A-Za-z0-9_.:+-]{0,255}")
    private val pkg=Regex("[a-f0-9]{64}")
    fun encode(stored:Stored):String?=when(stored){
        Stored.Inherit,Stored.Invalid -> null
        Stored.ExistingEngine -> "v1|existing"
        is Stored.Neural -> stored.choice.let{c->
            if(!voice.matches(c.voice)||c.packages.isEmpty()||!c.packages.all(pkg::matches))null
            else "v1|neural|"+c.voice+"|"+c.packages.sorted().joinToString(",")
        }
    }
    fun decode(value:String?):Stored {
        if(value==null)return Stored.Inherit
        if(value=="v1|existing")return Stored.ExistingEngine
        val fields=value.split('|')
        if(fields.size!=4||fields[0]!="v1"||fields[1]!="neural"||!voice.matches(fields[2]))return Stored.Invalid
        val choice=ReaderNeuralReadingGate.Choice(fields[2],fields[3].split(',').toSet())
        val stored=Stored.Neural(choice)
        return if(encode(stored)==value)stored else Stored.Invalid
    }
    fun effective(global:String?,book:String?):Stored {
        val specific=decode(book)
        if(specific!=Stored.Inherit)return specific
        val general=decode(global)
        return if(general==Stored.Inherit)Stored.ExistingEngine else general
    }
}
