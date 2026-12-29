package com.tifloacosta.nativeprototype

/** An explicit seek does not acknowledge itself. Only a fresh player sample
 * at the beginning, under the same privacy/session generation, may clear progress. */
internal object NativeVideoRestartPolicy {
    const val TIMEOUT_MS = 8_000L
    data class Request(val generation: Long, val deadline: Long, val session: Long, val consent: Long, val wasPlaying: Boolean)
    enum class Outcome { WAIT, STALE, CONFIRMED, FAILED }

    fun outcome(request: Request, generation: Long, now: Long, session: Long, consent: Long,
                ready: Boolean, error: Int, playerState: Int, seconds: Double, duration: Double): Outcome {
        if (generation != request.generation) return Outcome.STALE
        if (now >= request.deadline || session != request.session || consent != request.consent || error != 0)
            return Outcome.FAILED
        if (!ready || playerState !in listOf(-1,1,2,3,5) ||
            (!request.wasPlaying && playerState !in listOf(-1,2,5)) ||
            !seconds.isFinite() || !duration.isFinite() || duration <= 0 ||
            seconds < 0 || seconds >= 5 || seconds > duration) return Outcome.WAIT
        return Outcome.CONFIRMED
    }
}

internal object NativeVideoRestartCopy {
    fun get(language: String, key: Int): String {
        val i = listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
        return listOf(
            listOf("Empezar vídeo desde el principio","Start video from the beginning","Reprendre la vidéo depuis le début","Video von Anfang an starten","Inizia il video dall’inizio","Começar o vídeo desde o início"),
            listOf("Volviendo al principio…","Returning to the beginning…","Retour au début…","Zum Anfang zurück…","Ritorno all’inizio…","A voltar ao início…"),
            listOf("Posición reiniciada.","Position reset.","Position réinitialisée.","Position zurückgesetzt.","Posizione reimpostata.","Posição reiniciada."),
            listOf("No se pudo confirmar el reinicio. Inténtalo de nuevo.","Could not confirm the restart. Try again.","Impossible de confirmer le redémarrage. Réessayez.","Neustart konnte nicht bestätigt werden. Versuche es erneut.","Impossibile confermare il riavvio. Riprova.","Não foi possível confirmar o reinício. Tenta novamente."),
            listOf("El vídeo volvió al principio, pero no se pudo borrar su posición guardada.","The video returned to the beginning, but its saved position could not be cleared.","La vidéo est revenue au début, mais la position enregistrée n’a pas pu être effacée.","Das Video ist am Anfang, aber die gespeicherte Position konnte nicht gelöscht werden.","Il video è tornato all’inizio, ma non è stato possibile cancellare la posizione salvata.","O vídeo voltou ao início, mas não foi possível apagar a posição guardada.")
        )[key][i]
    }
}
