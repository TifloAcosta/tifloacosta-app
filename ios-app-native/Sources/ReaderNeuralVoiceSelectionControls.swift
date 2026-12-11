import Foundation
import SwiftUI

enum ReaderNeuralSelectionCopy {
    static func text(_ index:Int,language:String)->String {
        let translations:[String:[String]]=[
        "es":["Voz neuronal local","Usar los motores habituales","Heredar los ajustes generales","Voz seleccionada no disponible","Usar la voz neuronal de lectura","No se pudo guardar la voz."],
        "en":["Local neural voice","Use existing engines","Use general settings","Selected voice unavailable","Use the reading neural voice","Could not save the voice."],
        "pt":["Voz neural local","Usar os motores habituais","Herdar as definições gerais","Voz selecionada indisponível","Usar a voz neural de leitura","Não foi possível guardar a voz."],
        "fr":["Voix neuronale locale","Utiliser les moteurs habituels","Hériter des réglages généraux","Voix sélectionnée indisponible","Utiliser la voix neuronale de lecture","Impossible d’enregistrer la voix."],
        "de":["Lokale neuronale Stimme","Vorhandene Sprachmodule verwenden","Allgemeine Einstellungen übernehmen","Ausgewählte Stimme nicht verfügbar","Neuronale Lesestimme verwenden","Stimme konnte nicht gespeichert werden."],
        "it":["Voce neurale locale","Usare i motori abituali","Ereditare le impostazioni generali","Voce selezionata non disponibile","Usare la voce neurale di lettura","Impossibile salvare la voce."]
        ]
        return (translations[language] ?? translations["es"]!)[index]
    }
    static var language:String { NativeAppLanguage.code(for:UserDefaults.standard.integer(forKey:NativeAppLanguage.storageKey)) }
    static func text(_ index:Int)->String {text(index,language:language)}
}

@MainActor enum ReaderNeuralSelectionChange {
    static var stopActiveReader:(()->Void)?
}

// No catalog preview is selectable. The worker must confirm an approved,
// installed voice and an exact compiled reading adapter.
@MainActor struct ReaderNeuralVoiceSelectionControls:View {
    let book:UUID?
    @Binding var neuralActive:Bool
    @State private var choices:[ReaderNeuralReadingGate.Choice]=[]
    @State private var selected="inherit"
    @State private var message=""
    @State private var catalog:ReaderNeuralCatalog?
    @StateObject private var installer=ReaderNeuralInstallController.shared
    private var store:ReaderNeuralPreferenceStore {ReaderNeuralPreferenceStore()}
    private func tr(_ index:Int)->String{ReaderNeuralSelectionCopy.text(index)}
    private func label(_ choice:ReaderNeuralReadingGate.Choice)->String {
        guard let voice=catalog?.voices.first(where:{$0.id==choice.voice}) else{return choice.voice}
        let engine=catalog?.engines.first(where:{$0.id==voice.engine})?.name ?? voice.engine
        let locale=Locale(identifier:ReaderNeuralSelectionCopy.language)
        return engine+", "+voice.providerVoice+", "+(locale.localizedString(forIdentifier:voice.locale) ?? voice.locale)
    }
    private func syncSelection(){
        switch store.stored(book:book) {
        case .inherit:selected=book==nil ? "existing":"inherit"
        case .existingEngine:selected="existing"
        case .invalid:selected="unavailable"
        case .neural(let choice):
            selected=choices.contains(choice) ? (ReaderNeuralSelection.encode(.neural(choice)) ?? "unavailable"):"unavailable"
        }
        switch store.effective(book:book){
        case .neural,.invalid:neuralActive=true
        default:neuralActive=false
        }
    }
    private func select(_ value:String){
        let stored:ReaderNeuralSelection.Stored
        switch value{
        case "inherit":stored = .inherit
        case "existing":stored = .existingEngine
        default:
            stored=ReaderNeuralSelection.decode(value)
            guard case .neural(let choice)=stored,choices.contains(choice) else{return}
        }
        ReaderNeuralSelectionChange.stopActiveReader?()
        if store.save(stored,book:book){message="";syncSelection()}
        else{message=tr(5)}
    }
    private var selectionOptions: [(key:String,label:String)] {
        var options: [(key:String,label:String)] = []
        if selected == "unavailable" { options.append(("unavailable",tr(3))) }
        if book != nil { options.append(("inherit",tr(2))) }
        options.append(("existing",tr(1)))
        for choice in choices {
            if let record = ReaderNeuralSelection.encode(.neural(choice)) {
                options.append((record,label(choice)))
            }
        }
        return options
    }
    var body:some View {
        Group {
            if !choices.isEmpty || neuralActive || selected=="unavailable" {
                let options = selectionOptions
                NativeChoiceMenu(
                    title: tr(0),
                    choices: options.map { $0.label },
                    selectedIndex: Binding(
                        get: { options.firstIndex { $0.key == selected } ?? 0 },
                        set: { index in
                            guard options.indices.contains(index) else { return }
                            let key = options[index].key
                            guard key != "unavailable", key != selected else { return }
                            select(key)
                        }
                    )
                )
                if neuralActive,case .neural(let choice)=store.effective(book:book),!choices.contains(choice){
                    Text(verbatim:tr(3))
                }
                if !message.isEmpty{Text(verbatim:message)}
            }
        }
        .task {
            syncSelection()
            if let url=Bundle.main.url(forResource:"reader-neural-voice-catalog",withExtension:"json"),
               let bytes=try? Data(contentsOf:url){catalog=try? ReaderNeuralCatalog.decode(bytes)}
            choices=await installer.localChoices(use:.reading);syncSelection()
        }
        .onReceive(installer.$states){_ in
            Task{@MainActor in choices=await installer.localChoices(use:.reading);syncSelection()}
        }
    }
}
