package com.tifloacosta.nativeprototype

internal data class NativeVideoTrack(val index: Int, val language: String)

internal fun videoLabel(language: String, key: Int): String {
    val column = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Abrir vídeo local","Open local video","Ouvrir une vidéo locale","Lokales Video öffnen","Apri video locale","Abrir vídeo local"),
        listOf("Pista de subtítulos","Subtitle track","Piste de sous-titres","Untertitelspur","Traccia sottotitoli","Faixa de legendas"),
        listOf("Desactivar pista","Disable track","Désactiver la piste","Spur deaktivieren","Disattiva traccia","Desativar faixa"),
        listOf("No se pudo abrir el vídeo","Could not open video","Impossible d’ouvrir la vidéo","Video konnte nicht geöffnet werden","Impossibile aprire il video","Não foi possível abrir o vídeo"),
        listOf("Pista no disponible","Track unavailable","Piste indisponible","Spur nicht verfügbar","Traccia non disponibile","Faixa indisponível")
    )[key][column]
}
