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
                if neuralActive,case .neural(let choice)=store.effective(book:book) {
                    if choices.contains(choice) {
                        ReaderNeuralPlaybackProfileControls(book:book, voice:choice.voice)
                            .id(choice.voice)
                    } else { Text(verbatim:tr(3)) }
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


// These controls describe actual native playback settings, not system speech
// synthesizer properties. Each voice has its own global and optional book override.
@MainActor private struct ReaderNeuralPlaybackProfileControls: View {
    let book: UUID?
    let voice: String
    @State private var profile = ReaderNeuralPlaybackProfile()
    private let pitchChoices: [Double] = [0.8, 0.9, 1, 1.1, 1.2]
    private let pauseChoices: [Double] = [0, 0.25, 0.4, 0.6, 0.8, 1, 1.5, 2]
    private var inheritedLabel: String {
        book == nil ? MusicLocalized.message("Predeterminado") : ReaderNeuralSelectionCopy.text(2)
    }
    private func save(_ value: ReaderNeuralPlaybackProfile) {
        let store = ReaderNeuralPreferenceStore()
        guard value != profile, store.saveProfile(value, voice: voice, book: book) else { return }
        profile = value
        ReaderNeuralSelectionChange.stopActiveReader?()
    }
    var body: some View {
        NativeChoiceMenu(title: "Velocidad de voz",
            choices: [inheritedLabel] + NativeReaderSpeedOptions.choices,
            selectedIndex: Binding(
                get: { profile.rate.flatMap { rate in
                    NativeReaderSpeedOptions.rates.firstIndex(where: { abs($0 - rate) < 0.001 }).map { $0 + 1 }
                } ?? 0 },
                set: { index in
                    var next = profile
                    next.rate = NativeReaderSpeedOptions.rates.indices.contains(index - 1) ? NativeReaderSpeedOptions.rates[index - 1] : nil
                    save(next)
                }))
        NativeChoiceMenu(title: "Tono de lectura",
            choices: [inheritedLabel, "Más grave", "Grave", "Normal", "Agudo", "Más agudo"],
            selectedIndex: Binding(
                get: { profile.pitchRatio.flatMap { pitchChoices.firstIndex(of: $0).map { $0 + 1 } } ?? 0 },
                set: { index in
                    var next = profile
                    next.pitchRatio = pitchChoices.indices.contains(index - 1) ? pitchChoices[index - 1] : nil
                    save(next)
                }))
        NativeChoiceMenu(title: "Volumen de esta voz",
            choices: [inheritedLabel] + (0...20).map { MusicLocalized.format("%d por ciento", $0 * 5) },
            selectedIndex: Binding(
                get: { profile.gain.map { Int(($0 * 20).rounded()) + 1 } ?? 0 },
                set: { index in
                    var next = profile
                    next.gain = (1...21).contains(index) ? Double(index - 1) / 20 : nil
                    save(next)
                }))
        NativeChoiceMenu(title: "Duración máxima de las pausas de voz",
            choices: [inheritedLabel] + pauseChoices.map {
                $0 == 0 ? MusicLocalized.message("Normal") : MusicLocalized.format("%.2f segundos", $0)
            },
            selectedIndex: Binding(
                get: { profile.pauseLimit.flatMap { pauseChoices.firstIndex(of: $0).map { $0 + 1 } } ?? 0 },
                set: { index in
                    var next = profile
                    next.pauseLimit = pauseChoices.indices.contains(index - 1) ? pauseChoices[index - 1] : nil
                    save(next)
                }))
        .task {
            profile = ReaderNeuralPreferenceStore().storedProfile(voice: voice, book: book)
        }
    }
}
