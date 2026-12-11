import SwiftUI
import UIKit

/// A selectable, read-only text surface independent of the saved reading cursor.
/// The explicit copy button uses the exact UTF-16 range selected by VoiceOver.
struct NativeReaderSelectableText: UIViewRepresentable {
    let text: String
    let requestedOffset: Int
    @Binding var selectedText: String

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
            if UIAccessibility.isVoiceOverRunning {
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
