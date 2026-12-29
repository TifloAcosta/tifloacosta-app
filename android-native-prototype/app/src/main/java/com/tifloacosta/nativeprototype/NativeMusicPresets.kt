package com.tifloacosta.nativeprototype

/** Presets from iOS 1.8 adapted to the existing five Android equalizer controls. */
internal object NativeMusicPresets {
    data class Preset(val names: List<String>, val gains: List<Int>)
    val presets = listOf(
        Preset(listOf("Normal","Normal","Normal","Normal","Normale","Normal"), listOf(0,0,0,0,0)),
        Preset(List(6) { "Rock" }, listOf(4,2,-1,3,2)),
        Preset(List(6) { "Pop" }, listOf(2,1,0,2,2)),
        Preset(listOf("Clásica","Classical","Classique","Klassik","Classica","Clássica"), listOf(0,0,0,1,2)),
        Preset(List(6) { "Jazz" }, listOf(2,1,0,1,1)),
        Preset(listOf("Claridad vocal","Vocal clarity","Clarté vocale","Stimmklarheit","Chiarezza vocale","Clareza vocal"), listOf(-2,-1,1,3,2)),
        Preset(listOf("Graves","Bass","Graves","Bass","Bassi","Graves"), listOf(5,3,0,-1,-1))
    )
    private fun column(language: String) = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    fun label(language: String) = listOf("Preajuste","Preset","Préréglage","Voreinstellung","Preimpostazione","Predefinição")[column(language)]
    fun labels(language: String) = presets.map { it.names[column(language)] } +
        listOf("Personalizado","Custom","Personnalisé","Benutzerdefiniert","Personalizzato","Personalizado")[column(language)]
    fun matchingIndex(values: List<Int>) = presets.indexOfFirst { it.gains == values }.let { if (it < 0) presets.size else it }
}
