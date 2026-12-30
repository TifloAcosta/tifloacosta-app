package com.tifloacosta.nativeprototype

/** Model package identities are compiled and checked in the candidate.
 * Only the separately generated public provider can supply reviewed evidence.
 */
internal object ReaderNeuralAndroid18PublicApprovalFactory {
    data class Engine(val runtime:String,val reading:String,val distribution:String,val additionalLicenses:List<String>)
    fun approvals(records:Map<String,Engine>):List<ReaderNeuralApprovedManifest.Approval> {
        if(records.keys!=ReaderNeuralAndroid18Scope.engines)return emptyList()
        val kitten=ReaderNeuralApprovedManifest.Package(ReaderNeuralKittenAssets.files.map { pin ->
            val evidence=if(pin.name.startsWith("g2p_")) "c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7"
                else "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56"
            ReaderNeuralApprovedManifest.DataFile(pin.source,
                ReaderNeuralModelVerifier.Artifact(pin.name,pin.bytes,pin.sha256),"Apache-2.0",evidence)
        })
        val magpie=records.getValue("magpie").additionalLicenses
        if(magpie.size!=3)return emptyList()
        val magpiePackages=listOf(listOf(ReaderNeuralMagpieAssets.tts),
            listOf(ReaderNeuralMagpieAssets.codec),ReaderNeuralMagpieAssets.tokenizer)
            .mapIndexed { index, pins -> ReaderNeuralApprovedManifest.Package(pins.map { pin ->
                ReaderNeuralApprovedManifest.DataFile(pin.source?:ReaderNeuralMagpieRange.SOURCE,
                    ReaderNeuralModelVerifier.Artifact(pin.name,pin.bytes,pin.sha256),
                    "NVIDIA-Open-Model-License",magpie[index])
            }) }
        val packages=mapOf(
            "kokoro" to listOf(ReaderNeuralKokoroPackageSpec.exactKokoroPackage()),
            "kitten-pico-es" to listOf(kitten),
            "supertonic3" to listOf(ReaderNeuralSupertonicPreviewBindings.exactPackage()),
            "magpie" to magpiePackages)
        return ReaderNeuralAndroid18Scope.voiceIDs.sorted().map { id ->
            val engine=id.substringBefore(':')
            val row=records.getValue(engine)
            ReaderNeuralApprovedManifest.Approval(id,packages.getValue(engine),
                row.runtime,row.reading,row.distribution,offline=true,noAdditionalCost=true)
        }
    }
}
