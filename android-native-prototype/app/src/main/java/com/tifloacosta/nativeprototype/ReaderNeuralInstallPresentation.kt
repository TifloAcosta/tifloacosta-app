package com.tifloacosta.nativeprototype

/** Presentation policy only; never authorizes or invokes a download. */
internal object ReaderNeuralInstallPresentation {
    enum class Phase { BLOCKED, AVAILABLE, DOWNLOADING, PAUSED, VERIFYING, INSTALLED, FAILED, REMOVING, INSUFFICIENT_SPACE }
    enum class Action { DOWNLOAD, PAUSE, RESUME, CANCEL, RETRY, REMOVE }
    data class Storage(val required:Long,val free:Long)
    data class State(val phase: Phase, val completed: Long = 0, val total: Long = 0,val storage:Storage?=null) {
        val percent: Int? get() =
            if (phase in setOf(Phase.DOWNLOADING,Phase.PAUSED) && total > 0 && completed in 0..total)
                ((completed.toDouble()/total.toDouble())*100).toInt().coerceIn(0,100) else null
        val actions: List<Action> get() = when (phase) {
            Phase.AVAILABLE -> listOf(Action.DOWNLOAD)
            Phase.DOWNLOADING -> listOf(Action.PAUSE,Action.CANCEL)
            Phase.PAUSED -> listOf(Action.RESUME,Action.CANCEL)
            Phase.INSTALLED -> listOf(Action.REMOVE)
            Phase.FAILED,Phase.INSUFFICIENT_SPACE -> listOf(Action.RETRY,Action.CANCEL)
            else -> emptyList()
        }
    }
    fun progressText(state:State,language:String):String? {
        val percent=state.percent?:return null
        val unit=mapOf("fr" to "octets","de" to "Byte","it" to "byte")[language]?:"bytes"
        return "$percent% · ${state.completed} / ${state.total} $unit"
    }
    fun storageText(storage:Storage?,language:String):String? {
        if(storage==null || storage.required<0 || storage.free<0)return null
        val labels=mapOf("es" to listOf("Espacio adicional estimado","Espacio disponible en la última comprobación"),"en" to listOf("Estimated additional space","Available space at last check"),"pt" to listOf("Espaço adicional estimado","Espaço disponível na última verificação"),"fr" to listOf("Espace supplémentaire estimé","Espace disponible lors de la dernière vérification"),"de" to listOf("Geschätzter zusätzlicher Speicherbedarf","Verfügbarer Speicher bei letzter Prüfung"),"it" to listOf("Spazio aggiuntivo stimato","Spazio disponibile all’ultima verifica"))
        val label=labels[language]?:labels.getValue("es")
        val unit=mapOf("fr" to "octets","de" to "Byte","it" to "byte")[language]?:"bytes"
        val number=java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag(language))
        return "${label[0]}: ${number.format(storage.required)} $unit. ${label[1]}: ${number.format(storage.free)} $unit"
    }
    private val copy = mapOf(
        "es" to listOf("Gestión de voces","Descarga no disponible: pendiente de autorización y validación.","Disponible para descargar","Descargando","Descarga en pausa","Verificando archivos","Instalada","No se pudo completar la instalación","Eliminando","Descargar","Pausar","Reanudar","Cancelar","Reintentar","Eliminar","Acciones de instalación","Confirmar eliminación","Eliminar esta voz? Los modelos compartidos que sigan en uso se conservarán.","Cancelar","Eliminar"),
        "en" to listOf("Voice management","Download unavailable: approval and validation pending.","Available to download","Downloading","Download paused","Verifying files","Installed","Installation could not be completed","Removing","Download","Pause","Resume","Cancel","Retry","Remove","Installation actions","Confirm removal","Remove this voice? Shared models still in use will be kept.","Cancel","Remove"),
        "pt" to listOf("Gestão de vozes","Download indisponível: autorização e validação pendentes.","Disponível para download","A transferir","Transferência em pausa","A verificar ficheiros","Instalada","Não foi possível concluir a instalação","A eliminar","Transferir","Pausar","Retomar","Cancelar","Tentar novamente","Eliminar","Ações de instalação","Confirmar eliminação","Eliminar esta voz? Os modelos partilhados ainda em uso serão mantidos.","Cancelar","Eliminar"),
        "fr" to listOf("Gestion des voix","Téléchargement indisponible : autorisation et validation en attente.","Disponible au téléchargement","Téléchargement","Téléchargement en pause","Vérification des fichiers","Installée","Impossible de terminer l’installation","Suppression","Télécharger","Mettre en pause","Reprendre","Annuler","Réessayer","Supprimer","Actions d’installation","Confirmer la suppression","Supprimer cette voix ? Les modèles partagés encore utilisés seront conservés.","Annuler","Supprimer"),
        "de" to listOf("Stimmenverwaltung","Download nicht verfügbar: Freigabe und Validierung stehen aus.","Zum Download verfügbar","Download läuft","Download pausiert","Dateien werden überprüft","Installiert","Installation konnte nicht abgeschlossen werden","Wird entfernt","Herunterladen","Pausieren","Fortsetzen","Abbrechen","Erneut versuchen","Entfernen","Installationsaktionen","Entfernen bestätigen","Diese Stimme entfernen? Weiterhin verwendete gemeinsame Modelle bleiben erhalten.","Abbrechen","Entfernen"),
        "it" to listOf("Gestione delle voci","Download non disponibile: autorizzazione e convalida in sospeso.","Disponibile per il download","Download in corso","Download in pausa","Verifica dei file","Installata","Impossibile completare l’installazione","Rimozione in corso","Scarica","Metti in pausa","Riprendi","Annulla","Riprova","Rimuovi","Azioni di installazione","Conferma rimozione","Rimuovere questa voce? I modelli condivisi ancora in uso verranno conservati.","Annulla","Rimuovi")
    )
    fun supportsInstaller(api: Int) = api >= 26
    private val legacy = mapOf("es" to "La instalación de estas voces requiere Android 8 o posterior. El resto de TifloLector sigue disponible.","en" to "Installing these voices requires Android 8 or later. The rest of TifloLector remains available.","pt" to "A instalação destas vozes requer Android 8 ou posterior. As restantes funções do TifloLector continuam disponíveis.","fr" to "L’installation de ces voix nécessite Android 8 ou une version ultérieure. Le reste de TifloLector reste disponible.","de" to "Die Installation dieser Stimmen erfordert Android 8 oder neuer. Die übrigen Funktionen von TifloLector bleiben verfügbar.","it" to "L’installazione di queste voci richiede Android 8 o versioni successive. Le altre funzioni di TifloLector rimangono disponibili.")
    fun legacyMessage(language:String) = legacy[language] ?: legacy.getValue("es")
    private val spaceCopy=mapOf("es" to "Espacio insuficiente para instalar esta voz. Libera espacio y vuelve a intentarlo.","en" to "Not enough storage to install this voice. Free up space and try again.","pt" to "Espaço insuficiente para instalar esta voz. Liberta espaço e tenta novamente.","fr" to "Espace insuffisant pour installer cette voix. Libère de l’espace et réessaie.","de" to "Nicht genügend Speicherplatz für diese Stimme. Gib Speicherplatz frei und versuche es erneut.","it" to "Spazio insufficiente per installare questa voce. Libera spazio e riprova.")
    fun status(state:State,language:String)=if(state.phase==Phase.INSUFFICIENT_SPACE)spaceCopy[language]?:spaceCopy.getValue("es") else text(1+state.phase.ordinal,language)
    private val maintenanceCopy=mapOf(
        "es" to listOf("Almacenamiento de voces","Datos de modelos verificados","Espacio recuperable","Liberar espacio sin utilizar","¿Eliminar los archivos verificados que ninguna voz utiliza?","Se conservarán los archivos en uso y los de identidad desconocida.","No se pudo completar la limpieza. No se eliminaron archivos sin verificar.","Limpieza completada."),
        "en" to listOf("Voice storage","Verified model data","Reclaimable space","Free unused space","Remove verified files that no voice uses?","In-use and unidentified files will be kept.","Cleanup could not be completed. Unverified files were not removed.","Cleanup completed."),
        "pt" to listOf("Armazenamento de vozes","Dados de modelos verificados","Espaço recuperável","Libertar espaço não utilizado","Eliminar ficheiros verificados que nenhuma voz utiliza?","Os ficheiros em uso e de identidade desconhecida serão mantidos.","Não foi possível concluir a limpeza. Os ficheiros não verificados não foram eliminados.","Limpeza concluída."),
        "fr" to listOf("Stockage des voix","Données de modèles vérifiées","Espace récupérable","Libérer l’espace inutilisé","Supprimer les fichiers vérifiés qu’aucune voix n’utilise ?","Les fichiers utilisés ou non identifiés seront conservés.","Nettoyage incomplet. Les fichiers non vérifiés n’ont pas été supprimés.","Nettoyage terminé."),
        "de" to listOf("Stimmenspeicher","Verifizierte Modelldaten","Freigebbarer Speicher","Ungenutzten Speicher freigeben","Verifizierte Dateien entfernen, die keine Stimme nutzt?","Verwendete und nicht identifizierte Dateien bleiben erhalten.","Bereinigung nicht abgeschlossen. Ungeprüfte Dateien wurden nicht gelöscht.","Bereinigung abgeschlossen."),
        "it" to listOf("Archiviazione delle voci","Dati dei modelli verificati","Spazio recuperabile","Libera spazio inutilizzato","Eliminare i file verificati che nessuna voce utilizza?","I file in uso e quelli non identificati saranno conservati.","Pulizia non completata. I file non verificati non sono stati eliminati.","Pulizia completata.")
    )
    fun maintenanceText(index:Int,language:String)=(maintenanceCopy[language]?:maintenanceCopy.getValue("es"))[index]
    fun maintenanceSize(index:Int,bytes:Long,language:String):String {
        val unit=mapOf("fr" to "octets","de" to "Byte","it" to "byte")[language]?:"bytes"
        val number=java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag(language))
        return "${maintenanceText(index,language)}: ${number.format(bytes)} $unit"
    }
    fun text(index: Int, language: String) = (copy[language] ?: copy.getValue("es"))[index]
}
