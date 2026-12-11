import SwiftUI

/// Shared, concise navigation for reading later and recently opened items.
/// A catalog item is resolved by stable ID and language, not by title.
struct NativeReadingActivityScreen: View {
    let kind: NativeFavoriteKind
    @EnvironmentObject private var catalog: NativeCatalogStore
    @EnvironmentObject private var activity: NativeReadingActivity
    @State private var confirmClear = false

    @Environment(\.locale) private var locale
    @State private var pendingItem: NativeCatalogItem?
    @State private var failed = false

    private var labels: [String] {
        switch locale.language.languageCode?.identifier {
        case "es": return ["Eliminar del historial", "Borrar solo este historial", "No se pudo borrar el historial"]
        case "fr": return ["Retirer de l’historique", "Effacer uniquement cet historique", "Échec de la suppression"]
        case "de": return ["Aus Verlauf entfernen", "Nur diesen Verlauf löschen", "Löschen fehlgeschlagen"]
        case "it": return ["Rimuovi dalla cronologia", "Cancella solo questa cronologia", "Eliminazione non riuscita"]
        case "pt": return ["Remover do histórico", "Limpar apenas este histórico", "Não foi possível apagar"]
        default: return ["Remove from history", "Clear only this history", "Could not delete history"]
        }
    }

    private var sectionCount: Int { activity.recentlyRead.filter { $0.kind == kind }.count }
    private var scopeTitle: String {
        if let pendingItem { return labels[0] + " · " + pendingItem.title }
        return labels[1] + " · " + MusicLocalized.message("Lecturas de Actualidad") + " (\(sectionCount))"
    }

    private var catalogItems: [NativeCatalogItem] {
        kind == .news ? catalog.news : catalog.resources
    }

    private func resolve(_ keys: [NativeFavoriteKey]) -> [NativeCatalogItem] {
        let matching = keys.filter { $0.kind == kind }
        return matching.compactMap { key in
            catalogItems.first { NativeFavoriteKey(kind, $0) == key }
        }
    }

    private var saved: [NativeCatalogItem] {
        resolve(Array(activity.savedForLater).sorted {
            $0.id.localizedStandardCompare($1.id) == .orderedAscending
        })
    }

    private var recent: [NativeCatalogItem] {
        resolve(activity.recentlyRead)
    }

    @ViewBuilder
    private func detail(_ item: NativeCatalogItem) -> some View {
        if kind == .news {
            NativeNewsArticleScreen(item: item)
        } else {
            NativeRemoteResourceScreen(item: item)
        }
    }

    var body: some View {
        List {
            Section("Leer después") {
                if saved.isEmpty {
                    Text("Todavía no hay contenidos guardados para leer después.")
                }
                ForEach(saved) { item in
                    NavigationLink(item.title) { detail(item) }
                        .accessibilityAction(named: Text("Quitar de Leer después")) {
                            _ = activity.toggleReadLater(kind, item: item)
                        }
                    Button(MusicLocalized.format("Quitar de Leer después: %@", item.title)) {
                        _ = activity.toggleReadLater(kind, item: item)
                    }
                }
            }
            Section("Consultados recientemente") {
                if recent.isEmpty {
                    Text("No hay contenidos recientes disponibles en el catálogo.")
                }
                ForEach(recent) { item in
                    if kind == .news {
                        NavigationLink(item.title) { detail(item) }
                            .accessibilityAction(named: Text(verbatim: labels[0])) {
                                pendingItem = item; confirmClear = true
                            }
                            .swipeActions(allowsFullSwipe: false) {
                                Button(role: .destructive) {
                                    pendingItem = item; confirmClear = true
                                } label: { Text(verbatim: labels[0]) }
                            }
                    } else {
                        NavigationLink(item.title) { detail(item) }
                    }
                }
                if kind == .news {
                    if failed { Text(verbatim: labels[2]) }
                    if sectionCount > 0 {
                        Button(labels[1], role: .destructive) { pendingItem = nil; confirmClear = true }
                    }
                }
            }
        }
        .tifloScreenSurface()
        .navigationTitle(MusicLocalized.message(kind == .news ? "Lecturas de Actualidad" : "Lecturas de Recursos"))
        .confirmationDialog(Text(verbatim: scopeTitle), isPresented: $confirmClear, titleVisibility: .visible) {
            Button(pendingItem == nil ? MusicLocalized.message("Borrar historial de consulta") : labels[0], role: .destructive) {
                guard kind == .news else { return }
                failed = !activity.removeFromHistory(kind: .news, item: pendingItem)
            }
            Button("Cancelar", role: .cancel) {}
        }
    }
}
