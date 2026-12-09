import Foundation

// Presentation policy only. No authorization or transfer.
enum ReaderNeuralInstallPresentation {
    enum Phase: Int { case blocked, available, downloading, paused, verifying, installed, failed, removing, insufficientSpace }
    enum Action: Int, Hashable { case download, pause, resume, cancel, retry, remove }
    struct Storage: Equatable, Sendable { let required:Int64; let free:Int64 }
    struct State {
        let phase: Phase
        var completed: Int64 = 0
        var total: Int64 = 0
        var storage: Storage? = nil
        var percent: Int? {
            guard phase == .downloading || phase == .paused, total > 0,
                  completed >= 0, completed <= total else { return nil }
            return min(100,max(0,Int(Double(completed)/Double(total)*100)))
        }
        var actions: [Action] {
            switch phase {
            case .available: return [.download]
            case .downloading: return [.pause,.cancel]
            case .paused: return [.resume,.cancel]
            case .installed: return [.remove]
            case .failed,.insufficientSpace: return [.retry,.cancel]
            default: return []
            }
        }
    }
    static func progressText(_ state:State,language:String)->String? {
        guard let percent=state.percent else{return nil}
        let unit=["fr":"octets","de":"Byte","it":"byte"][language] ?? "bytes"
        return "\(percent)% · \(state.completed) / \(state.total) \(unit)"
    }
    static func storageText(_ storage:Storage?,language:String)->String? {
        guard let storage,storage.required>=0,storage.free>=0 else{return nil}
        let labels:[String:[String]]=["es":["Espacio adicional estimado","Espacio disponible en la última comprobación"],"en":["Estimated additional space","Available space at last check"],"pt":["Espaço adicional estimado","Espaço disponível na última verificação"],"fr":["Espace supplémentaire estimé","Espace disponible lors de la dernière vérification"],"de":["Geschätzter zusätzlicher Speicherbedarf","Verfügbarer Speicher bei letzter Prüfung"],"it":["Spazio aggiuntivo stimato","Spazio disponibile all’ultima verifica"]]
        let label=labels[language] ?? labels["es"]!
        let format=ByteCountFormatter()
        format.countStyle = .file
        return label[0]+": "+format.string(fromByteCount:storage.required)+". "+label[1]+": "+format.string(fromByteCount:storage.free)
    }
    static func maintenanceText(_ index:Int,language:String)->String {
        let copy:[String:[String]]=[
            "es":["Almacenamiento de voces","Datos de modelos verificados","Espacio recuperable","Liberar espacio sin utilizar","¿Eliminar los archivos verificados que ninguna voz utiliza?","Se conservarán los archivos en uso y los de identidad desconocida.","No se pudo completar la limpieza. No se eliminaron archivos sin verificar.","Limpieza completada."],
            "en":["Voice storage","Verified model data","Reclaimable space","Free unused space","Remove verified files that no voice uses?","In-use and unidentified files will be kept.","Cleanup could not be completed. Unverified files were not removed.","Cleanup completed."],
            "pt":["Armazenamento de vozes","Dados de modelos verificados","Espaço recuperável","Libertar espaço não utilizado","Eliminar ficheiros verificados que nenhuma voz utiliza?","Os ficheiros em uso e de identidade desconhecida serão mantidos.","Não foi possível concluir a limpeza. Os ficheiros não verificados não foram eliminados.","Limpeza concluída."],
            "fr":["Stockage des voix","Données de modèles vérifiées","Espace récupérable","Libérer l’espace inutilisé","Supprimer les fichiers vérifiés qu’aucune voix n’utilise ?","Les fichiers utilisés ou non identifiés seront conservés.","Nettoyage incomplet. Les fichiers non vérifiés n’ont pas été supprimés.","Nettoyage terminé."],
            "de":["Stimmenspeicher","Verifizierte Modelldaten","Freigebbarer Speicher","Ungenutzten Speicher freigeben","Verifizierte Dateien entfernen, die keine Stimme nutzt?","Verwendete und nicht identifizierte Dateien bleiben erhalten.","Bereinigung nicht abgeschlossen. Ungeprüfte Dateien wurden nicht gelöscht.","Bereinigung abgeschlossen."],
            "it":["Archiviazione delle voci","Dati dei modelli verificati","Spazio recuperabile","Libera spazio inutilizzato","Eliminare i file verificati che nessuna voce utilizza?","I file in uso e quelli non identificati saranno conservati.","Pulizia non completata. I file non verificati non sono stati eliminati.","Pulizia completata."]
        ]
        return (copy[language] ?? copy["es"]!)[index]
    }
    static func maintenanceSize(_ index:Int,bytes:Int64,language:String)->String {
        maintenanceText(index,language:language)+": "+ByteCountFormatter.string(fromByteCount:bytes,countStyle:.file)
    }
    static func status(_ state:State,language:String)->String {
        let copy:[String:String]=["es":"Espacio insuficiente para instalar esta voz. Libera espacio y vuelve a intentarlo.","en":"Not enough storage to install this voice. Free up space and try again.","pt":"Espaço insuficiente para instalar esta voz. Liberta espaço e tenta novamente.","fr":"Espace insuffisant pour installer cette voix. Libère de l’espace et réessaie.","de":"Nicht genügend Speicherplatz für diese Stimme. Gib Speicherplatz frei und versuche es erneut.","it":"Spazio insufficiente per installare questa voce. Libera spazio e riprova."]
        return state.phase == .insufficientSpace ? (copy[language] ?? copy["es"]!) : text(1+state.phase.rawValue,language:language)
    }
    static func text(_ index: Int, language: String) -> String {
        let copy: [String:[String]] = [
            "es": ["Gestión de voces","Descarga no disponible: pendiente de autorización y validación.","Disponible para descargar","Descargando","Descarga en pausa","Verificando archivos","Instalada","No se pudo completar la instalación","Eliminando","Descargar","Pausar","Reanudar","Cancelar","Reintentar","Eliminar","Acciones de instalación","Confirmar eliminación","Eliminar esta voz? Los modelos compartidos que sigan en uso se conservarán.","Cancelar","Eliminar"],
            "en": ["Voice management","Download unavailable: approval and validation pending.","Available to download","Downloading","Download paused","Verifying files","Installed","Installation could not be completed","Removing","Download","Pause","Resume","Cancel","Retry","Remove","Installation actions","Confirm removal","Remove this voice? Shared models still in use will be kept.","Cancel","Remove"],
            "pt": ["Gestão de vozes","Download indisponível: autorização e validação pendentes.","Disponível para download","A transferir","Transferência em pausa","A verificar ficheiros","Instalada","Não foi possível concluir a instalação","A eliminar","Transferir","Pausar","Retomar","Cancelar","Tentar novamente","Eliminar","Ações de instalação","Confirmar eliminação","Eliminar esta voz? Os modelos partilhados ainda em uso serão mantidos.","Cancelar","Eliminar"],
            "fr": ["Gestion des voix","Téléchargement indisponible : autorisation et validation en attente.","Disponible au téléchargement","Téléchargement","Téléchargement en pause","Vérification des fichiers","Installée","Impossible de terminer l’installation","Suppression","Télécharger","Mettre en pause","Reprendre","Annuler","Réessayer","Supprimer","Actions d’installation","Confirmer la suppression","Supprimer cette voix ? Les modèles partagés encore utilisés seront conservés.","Annuler","Supprimer"],
            "de": ["Stimmenverwaltung","Download nicht verfügbar: Freigabe und Validierung stehen aus.","Zum Download verfügbar","Download läuft","Download pausiert","Dateien werden überprüft","Installiert","Installation konnte nicht abgeschlossen werden","Wird entfernt","Herunterladen","Pausieren","Fortsetzen","Abbrechen","Erneut versuchen","Entfernen","Installationsaktionen","Entfernen bestätigen","Diese Stimme entfernen? Weiterhin verwendete gemeinsame Modelle bleiben erhalten.","Abbrechen","Entfernen"],
            "it": ["Gestione delle voci","Download non disponibile: autorizzazione e convalida in sospeso.","Disponibile per il download","Download in corso","Download in pausa","Verifica dei file","Installata","Impossibile completare l’installazione","Rimozione in corso","Scarica","Metti in pausa","Riprendi","Annulla","Riprova","Rimuovi","Azioni di installazione","Conferma rimozione","Rimuovere questa voce? I modelli condivisi ancora in uso verranno conservati.","Annulla","Rimuovi"]
        ]
        return (copy[language] ?? copy["es"]!)[index]
    }
}
