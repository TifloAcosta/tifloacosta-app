import SwiftUI
import UIKit

/// A selectable, read-only text surface independent of the saved reading cursor.
/// The explicit copy button uses the exact UTF-16 range selected by VoiceOver.
struct NativeReaderSelectableText: UIViewRepresentable {
    let text: String
    let requestedOffset: Int
    @Binding var selectedText: String
    var onRangeChanged: ((NSRange) -> Void)? = nil
    var initialFocus = true


    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
        view.isEditable = false
        view.isSelectable = true
        view.isScrollEnabled = true
        view.dataDetectorTypes = [.link]
        view.backgroundColor = .clear
        view.font = .preferredFont(forTextStyle: .body)
        view.adjustsFontForContentSizeCategory = true
        view.delegate = context.coordinator
        return view
    }

    func updateUIView(_ view: UITextView, context: Context) {
        context.coordinator.parent = self
        // State updates must not destroy the range currently selected by the user.
        let accessibleText = text
        guard view.text != accessibleText else { return }
        context.coordinator.settingInitialSelection = true
        view.text = accessibleText
        let validOffset = max(0, min(text.count, requestedOffset))
        let utf16Offset = String(text.prefix(validOffset)).utf16.count
        view.selectedRange = NSRange(location: utf16Offset, length: 0)
        context.coordinator.previousRange = view.selectedRange
        context.coordinator.settingInitialSelection = false
        let initialRange = view.selectedRange
        DispatchQueue.main.async { [weak view] in
            guard let view, view.window != nil, view.selectedRange == initialRange else { return }
            view.layoutIfNeeded()
            view.scrollRangeToVisible(initialRange)
            if initialFocus && UIAccessibility.isVoiceOverRunning {
                UIAccessibility.post(notification: .screenChanged, argument: view)
            }
        }
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        var parent: NativeReaderSelectableText
        var settingInitialSelection = false
        var previousRange = NSRange(location: NSNotFound, length: 0)

        init(_ parent: NativeReaderSelectableText) { self.parent = parent }

        func textViewDidChangeSelection(_ textView: UITextView) {
            guard !settingInitialSelection else { return }
            let contents = textView.text as NSString
            let range = textView.selectedRange
            let previous = previousRange
            previousRange = range
            if range != previous, range.location != NSNotFound, range.location <= contents.length,
               range.length <= contents.length - range.location {
                parent.onRangeChanged?(range)
            }
            guard range.location != NSNotFound,
                  range.length > 0,
                  range.location <= contents.length,
                  range.length <= contents.length - range.location else {
                if !parent.selectedText.isEmpty { parent.selectedText = "" }
                return
            }
            let exact = contents.substring(with: range)
            if parent.selectedText != exact { parent.selectedText = exact }

            guard UIAccessibility.isVoiceOverRunning, range != previous else { return }
            if range.length <= previous.length {
                UIAccessibility.post(notification: .announcement, argument: exact + ". " + MusicLocalized.message("Seleccionado"))
                return
            }
            let addedRange: NSRange
            if previous.length == 0 {
                addedRange = range
            } else if range.location == previous.location {
                addedRange = NSRange(location: NSMaxRange(previous), length: range.length - previous.length)
            } else if NSMaxRange(range) == NSMaxRange(previous) {
                addedRange = NSRange(location: range.location, length: range.length - previous.length)
            } else { return }
            let added = contents.substring(with: addedRange).trimmingCharacters(in: .whitespacesAndNewlines)
            guard !added.isEmpty else { return }
            let announcement = added + ". " + MusicLocalized.message("Seleccionado")
            UIAccessibility.post(notification: .announcement, argument: announcement)
        }
    }
}


/// Absolute UTF-16 limits are independent of the bounded UIKit text window.
/// Explicit controls move by composed characters or whitespace-separated
/// words. The source stays read-only and copying never uses the preview.
enum NativeReaderSelectionBounds {
    static func boundary(_ source: NSString, _ offset: Int) -> Int {
        let clamped = min(max(0, offset), source.length)
        if clamped == source.length { return clamped }
        return source.rangeOfComposedCharacterSequence(at: clamped).location
    }

    /// A bounded announcement of the retained selection; never speak text that was removed.
    static func preview(_ source: NSString, lower: Int, upper: Int, preferEnd: Bool, limit: Int = 240) -> (text: String, partial: Bool) {
        let first = boundary(source, lower)
        let last = max(first, boundary(source, upper))
        let partial = last - first > limit
        let begin = partial && preferEnd ? max(first, boundary(source, last - limit)) : first
        let end = partial && !preferEnd ? min(last, boundary(source, first + limit)) : last
        return (source.substring(with: NSRange(location: begin, length: end - begin)), partial)
    }

    static func step(_ source: NSString, _ offset: Int, forward: Bool, word: Bool) -> Int {
        var cursor = boundary(source, offset)
        func next(_ position: Int) -> Int {
            guard position < source.length else { return source.length }
            return NSMaxRange(source.rangeOfComposedCharacterSequence(at: position))
        }
        func previous(_ position: Int) -> Int {
            guard position > 0 else { return 0 }
            return source.rangeOfComposedCharacterSequence(at: position - 1).location
        }
        func space(_ position: Int) -> Bool {
            guard position < source.length else { return true }
            let character = source.substring(with: source.rangeOfComposedCharacterSequence(at: position))
            return character.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
        if !word { return forward ? next(cursor) : previous(cursor) }
        if forward {
            while cursor < source.length && space(cursor) { cursor = next(cursor) }
            while cursor < source.length && !space(cursor) { cursor = next(cursor) }
        } else {
            while cursor > 0 && space(previous(cursor)) { cursor = previous(cursor) }
            while cursor > 0 && !space(previous(cursor)) { cursor = previous(cursor) }
        }
        return cursor
    }
}

struct NativeReaderSelectionPanel: View {
    let text: String
    @State private var lower: Int
    @State private var upper: Int
    @State private var anchor: Int
    @State private var revision = 0
    @State private var edge = 1
    @State private var unit = 1
    @State private var windowSelection = ""
    @State private var notice = ""

    init(text: String, requestedOffset: Int) {
        self.text = text
        let position = String(text.prefix(max(0, min(text.count, requestedOffset)))).utf16.count
        _lower = State(initialValue: position)
        _upper = State(initialValue: position)
        _anchor = State(initialValue: position)
    }

    private var source: NSString { text as NSString }
    private var cursor: Int { edge == 0 ? lower : upper }
    private var windowStart: Int { NativeReaderSelectionBounds.boundary(source, max(0, anchor - 2000)) }
    private var windowEnd: Int { max(anchor, NativeReaderSelectionBounds.boundary(source, min(source.length, windowStart + 8000))) }
    private var window: String { source.substring(with: NSRange(location: windowStart, length: windowEnd - windowStart)) }

    private func tr(_ key: Int) -> String {
        let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
        let i = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
        return [
            ["Límite de selección","Selection boundary","Limite de sélection","Auswahlgrenze","Limite di selezione","Limite de seleção"],
            ["Inicio","Start","Début","Anfang","Inizio","Início"],
            ["Fin","End","Fin","Ende","Fine","Fim"],
            ["Unidad","Unit","Unité","Einheit","Unità","Unidade"],
            ["Carácter","Character","Caractère","Zeichen","Carattere","Caráter"],
            ["Palabra","Word","Mot","Wort","Parola","Palavra"],
            ["Mover límite hacia atrás","Move boundary backward","Reculer la limite","Grenze zurück","Sposta limite indietro","Recuar limite"],
            ["Mover límite hacia delante","Move boundary forward","Avancer la limite","Grenze vor","Sposta limite avanti","Avançar limite"],
            ["Texto seleccionado","Selected text","Texte sélectionné","Ausgewählter Text","Testo selezionato","Texto selecionado"],
            ["Sin selección","No selection","Aucune sélection","Keine Auswahl","Nessuna selezione","Sem seleção"],
            ["Vista parcial; se copiará la selección completa.","Partial preview; the whole selection will be copied.","Aperçu partiel ; toute la sélection sera copiée.","Teilvorschau; die gesamte Auswahl wird kopiert.","Anteprima parziale; verrà copiata tutta la selezione.","Pré-visualização parcial; toda a seleção será copiada."],
            ["Texto de la posición actual","Text at current position","Texte à la position actuelle","Text an der aktuellen Position","Testo alla posizione corrente","Texto na posição atual"],
            ["Selección reducida","Selection reduced","Sélection réduite","Auswahl verkleinert","Selezione ridotta","Seleção reduzida"],
            ["Fragmento del texto seleccionado","Selected text excerpt","Extrait du texte sélectionné","Ausschnitt des ausgewählten Textes","Estratto del testo selezionato","Excerto do texto selecionado"]
        ][key][i]
    }

    private func speak(_ message: String) {
        notice = message
        if UIAccessibility.isVoiceOverRunning {
            UIAccessibility.post(notification: .announcement, argument: message)
        }
    }

    private func move(_ forward: Bool) {
        let previous = cursor
        let oldLength = upper - lower
        let next = NativeReaderSelectionBounds.step(source, previous, forward: forward, word: unit == 1)
        if edge == 0 { lower = min(next, upper) } else { upper = max(next, lower) }
        let current = cursor
        let preview = NativeReaderSelectionBounds.preview(source, lower: lower, upper: upper, preferEnd: edge == 1)
        // Recenter only for explicit boundary navigation, not VoiceOver's
        // changes to the UITextView selection. Do not steal focus again.
        anchor = current
        revision += 1
        if lower == upper {
            speak(tr(9))
        } else {
            let prefix = upper - lower < oldLength ? tr(12) + ". " : ""
            speak(prefix + (preview.partial ? tr(13) : tr(8)) + ": " + preview.text)
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                Text(tr(11)).accessibilityAddTraits(.isHeader)
                NativeReaderSelectableText(
                    text: window,
                    requestedOffset: source.substring(with: NSRange(location: windowStart, length: anchor - windowStart)).count,
                    selectedText: $windowSelection,
                    onRangeChanged: { range in
                        lower = NativeReaderSelectionBounds.boundary(source, windowStart + range.location)
                        upper = NativeReaderSelectionBounds.boundary(source, windowStart + NSMaxRange(range))
                    },
                    initialFocus: revision == 0
                )
                .id(revision)
                .frame(minHeight: 180, idealHeight: 220, maxHeight: 260)
                NativeChoiceMenu(title: tr(0), choices: [tr(1), tr(2)], selectedIndex: $edge)
                NativeChoiceMenu(title: tr(3), choices: [tr(4), tr(5)], selectedIndex: $unit)
                Button(tr(6)) { move(false) }
                    .disabled(cursor == 0 || (edge == 1 && upper == lower))
                Button(tr(7)) { move(true) }
                    .disabled(cursor == source.length || (edge == 0 && lower == upper))
                if upper > lower {
                    let end = NativeReaderSelectionBounds.boundary(source, min(upper, lower + 3000))
                    Text(tr(8)).accessibilityAddTraits(.isHeader)
                    Text(source.substring(with: NSRange(location: lower, length: end - lower)))
                    if end < upper { Text(tr(10)).font(.footnote) }
                } else { Text(tr(9)) }
                Button("Copiar texto seleccionado") {
                    guard upper > lower else { return }
                    UIPasteboard.general.string = source.substring(with: NSRange(location: lower, length: upper - lower))
                    speak(MusicLocalized.message("Texto seleccionado copiado."))
                }
                .disabled(upper == lower)
                .buttonStyle(.borderedProminent)
                if !notice.isEmpty { Text(notice).font(.footnote) }
            }
            .padding(.horizontal, 14)
        }
    }
}
