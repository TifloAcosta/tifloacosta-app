package com.tifloacosta.nativeprototype

import android.app.Application
import android.os.Build
import android.os.Process

/** Owner-only physical QA: no public approval records, no production identity.
 * This class is copied solely into a temporary independent debug project.
 * The pinned package identities are built directly, not from invented review digests.
 */
@androidx.annotation.Keep
internal object ReaderNeuralAndroid18OwnerQARegistry {
    private const val ownerPackage = "com.tifloacosta.app.pruebas18"
    private const val ownerMarker = "TIFLO_ANDROID18_OWNER_QA_NO_PUBLIC_APPROVAL"
    private const val magpieModelCard = "a819e61bcc4b1f39372e0085b7b90ef128eb8eb764cca2dc39f63895384eb1fa"
    private const val codecModelCard = "80c494428488c0c5823b52b0c87efed0f2f48d53087cb27e38b76e4aa8f0608e"

    fun manifest(): ReaderNeuralApprovedManifest.Compiled {
        val empty = ReaderNeuralApprovedManifest.Compiled(emptyMap(), emptyMap())
        if (Build.VERSION.SDK_INT < 28 || !Process.is64Bit() ||
            Application.getProcessName() != ownerPackage) return empty
        // Explicitly diagnostic, not equivalent to independently reviewed public distribution.
        android.util.Log.i("TIFLO_OWNER_QA", ownerMarker)
        return packagesForOwner() ?: empty
    }

    internal fun packagesForOwner(): ReaderNeuralApprovedManifest.Compiled? {
        val kitten = ReaderNeuralApprovedManifest.Package(ReaderNeuralKittenAssets.files.map { pin ->
            val evidence = if (pin.name.startsWith("g2p_")) "c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7"
                else "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56"
            ReaderNeuralApprovedManifest.DataFile(pin.source,
                ReaderNeuralModelVerifier.Artifact(pin.name, pin.bytes, pin.sha256), "Apache-2.0", evidence)
        })
        // Pinned source model-card identities, not a purported commercial-rights review.
        val magpie = listOf(listOf(ReaderNeuralMagpieAssets.tts),
            listOf(ReaderNeuralMagpieAssets.codec), ReaderNeuralMagpieAssets.tokenizer)
            .mapIndexed { index, pins -> ReaderNeuralApprovedManifest.Package(pins.map { pin ->
                ReaderNeuralApprovedManifest.DataFile(pin.source ?: ReaderNeuralMagpieRange.SOURCE,
                    ReaderNeuralModelVerifier.Artifact(pin.name, pin.bytes, pin.sha256),
                    "NVIDIA-Open-Model-License", if (index == 1) codecModelCard else magpieModelCard)
            }) }
        val byEngine = mapOf(
            "kokoro" to listOf(ReaderNeuralKokoroPackageSpec.exactKokoroPackage()),
            "kitten-pico-es" to listOf(kitten),
            "supertonic3" to listOf(ReaderNeuralSupertonicPreviewBindings.exactPackage()),
            "magpie" to magpie
        )
        if (byEngine.keys != ReaderNeuralAndroid18Scope.engines) return null
        val voices = linkedMapOf<String, List<String>>()
        val packages = linkedMapOf<String, List<ReaderNeuralCheckpoint.Pin>>()
        for (voice in ReaderNeuralAndroid18Scope.voiceIDs.sorted()) {
            val records = byEngine[voice.substringBefore(':')] ?: return null
            val ids = mutableListOf<String>()
            for (record in records) {
                val id = ReaderNeuralApprovedManifest.packageID(record) ?: return null
                if (id in ids) return null
                val pins = record.files.sortedBy { it.artifact.name }.map {
                    ReaderNeuralCheckpoint.Pin(id, it.source, it.artifact)
                }
                if (packages[id]?.let { it != pins } == true) return null
                packages[id] = pins
                ids.add(id)
            }
            if (ids.isEmpty()) return null
            voices[voice] = ids
        }
        if (!ReaderNeuralAndroid18Scope.exactIDs(voices.keys)) return null
        return ReaderNeuralApprovedManifest.Compiled(voices.toMap(), packages.toMap(),
            public18 = false, ownerQA = true)
    }
}
