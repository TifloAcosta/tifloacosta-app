package com.tifloacosta.nativeprototype

import java.security.MessageDigest
import java.util.Locale

/** Compiled, reviewed approval manifest; never populated by the research
 * catalog or remote metadata. Evidence digests identify separately reviewed
 * records; the compiler cannot itself certify license or reading quality. */
internal object ReaderNeuralApprovedManifest {
    data class DataFile(val source:String,val artifact:ReaderNeuralModelVerifier.Artifact,val license:String,val licenseEvidence:String)
    data class Package(val files:List<DataFile>)
    data class Approval(val voice:String,val packages:List<Package>,val runtimeEvidence:String,
        val readingEvidence:String,val distributionEvidence:String,val offline:Boolean,val noAdditionalCost:Boolean)
    data class Compiled(val voices:Map<String,List<String>>,val packages:Map<String,List<ReaderNeuralCheckpoint.Pin>>,val public18:Boolean=false)
    private val hash=Regex("[a-f0-9]{64}")
    private val token=Regex("[A-Za-z0-9][A-Za-z0-9_.:+-]{0,255}")
    private fun canonical(p:Package):String? {
        if(ReaderNeuralModelVerifier.requiredBytes(p.files.map{it.artifact})==null)return null
        if(p.files.any{!ReaderNeuralTransferPolicy.validSource(it.source)||
            !ReaderNeuralMagpieRange.validPin(it.source,it.artifact.name,it.artifact.bytes,it.artifact.sha256)||it.source.length>4096||
            it.source.any{c->c.code !in 33..126}||!token.matches(it.license)||!hash.matches(it.licenseEvidence)})return null
        return buildString {
            append("tiflo-neural-package-v1\n")
            for(f in p.files.sortedBy{it.artifact.name}) {
                append(f.artifact.name).append('\t').append(f.artifact.bytes).append('\t')
                    .append(f.artifact.sha256).append('\t').append(f.source).append('\t')
                    .append(f.license).append('\t').append(f.licenseEvidence).append('\n')
            }
        }
    }
    fun packageID(p:Package):String? = canonical(p)?.let {
        MessageDigest.getInstance("SHA-256").digest(it.toByteArray(Charsets.UTF_8))
            .joinToString(""){b->String.format(Locale.ROOT,"%02x",b.toInt() and 255)}
    }
    fun compile(approvals:List<Approval>):Compiled? {
        val voices=linkedMapOf<String,List<String>>()
        val packages=linkedMapOf<String,List<ReaderNeuralCheckpoint.Pin>>()
        val identities=mutableMapOf<String,String>()
        for(a in approvals){
            if(!token.matches(a.voice)||voices.containsKey(a.voice)||a.packages.isEmpty()||
                !a.offline||!a.noAdditionalCost||listOf(a.runtimeEvidence,a.readingEvidence,a.distributionEvidence).any{!hash.matches(it)})return null
            val ids=mutableListOf<String>()
            for(p in a.packages){
                val record=canonical(p)?:return null
                val id=packageID(p)?:return null
                if(id in ids || identities[id]?.let{it!=record}==true)return null
                identities[id]=record
                ids.add(id)
                packages[id]=p.files.sortedBy{it.artifact.name}.map{ReaderNeuralCheckpoint.Pin(id,it.source,it.artifact)}
            }
            voices[a.voice]=ids.toList()
        }
        return Compiled(voices.toMap(),packages.toMap())
    }
    // The optional provider is a fixed class in the app's own class loader,
    // compiled exclusively in the opt-in debug source set. Never load code
    // from model files, a user path, network or remote configuration.
    interface DevelopmentProvider { fun developmentApprovals():List<Approval> }
    internal fun bundledDevelopmentProvider():DevelopmentProvider? = try {
        Class.forName("com.tifloacosta.nativeprototype.ReaderNeuralCandidateRegistry",
            false,ReaderNeuralApprovedManifest::class.java.classLoader)
            .getDeclaredConstructor().newInstance() as? DevelopmentProvider
    } catch(_:ReflectiveOperationException){null} catch(_:LinkageError){null} catch(_:SecurityException){null}
    // Separate provider is generated only from explicitly reviewed Android public
    // evidence. iOS evidence, debug records and catalog metadata do not authorize it.
    interface PublicProvider { fun publicApprovals():List<Approval> }
    private fun bundledPublicProvider():PublicProvider? = try {
        Class.forName("com.tifloacosta.nativeprototype.ReaderNeuralAndroid18PublicApprovalRegistry",
            false,ReaderNeuralApprovedManifest::class.java.classLoader)
            .getDeclaredConstructor().newInstance() as? PublicProvider
    } catch(_:ReflectiveOperationException){null} catch(_:LinkageError){null} catch(_:SecurityException){null}
    internal fun compilePublic18(approvals:List<Approval>):Compiled? {
        if(!ReaderNeuralAndroid18Scope.exactIDs(approvals.map{it.voice}))return null
        return compile(approvals)?.copy(public18=true)
    }
    fun production():Compiled {
        val empty=Compiled(emptyMap(),emptyMap())
        val public=bundledPublicProvider()
        if(public!=null) return compilePublic18(public.publicApprovals()) ?: empty
        return compile(bundledDevelopmentProvider()?.developmentApprovals().orEmpty()) ?: empty
    }
}
