import BackgroundTasks
import UserNotifications
import CryptoKit
import Foundation
import SwiftUI
import UIKit

/// La interfaz es exclusivamente SwiftUI. La fuente y la fecha se toman del
/// catálogo de noticias existente; nunca se deducen de la fecha de descarga.
enum NativeNewsMetadata {
    static let categoryLabels: [String: String] = [
        "apple": "Apple",
        "android": "Android",
        "windows": "Windows",
        "jaws": "JAWS",
        "nvda": "NVDA",
        "apps-accesibles": "Apps accesibles",
        "programas-accesibles": "Programas accesibles",
        "gafas-inteligentes": "Gafas inteligentes",
        "productos-disponibles": "Productos disponibles",
        "proyectos-prototipos": "Proyectos y prototipos",
        "tecnologia-accesibilidad": "Tecnología y accesibilidad",
        "ia-accesibilidad": "Inteligencia artificial y accesibilidad",
        "braille": "Braille y comunicación accesible",
        "movilidad": "Movilidad, orientación y autonomía",
        "sordoceguera": "Tecnología para personas sordociegas",
        "tecnologia-general": "Tecnología general"
    ]

    static func category(_ key: String) -> String {
        categoryLabels[key] ?? key.replacingOccurrences(of: "-", with: " ").capitalized
    }

    static func source(_ item: NativeCatalogItem) -> String {
        let value = item.sourceName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return value.isEmpty ? MusicLocalized.message("Fuente no indicada") : value
    }

    static func publication(_ value: String?) -> String? {
        guard let value, !value.isEmpty else { return nil }
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let standard = ISO8601DateFormatter()
        guard let date = fractional.date(from: value) ?? standard.date(from: value) else { return nil }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)))
        formatter.timeZone = .current
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }

    static func originalURL(_ item: NativeCatalogItem) -> URL? {
        guard let url = item.articleURL,
              ["https", "http"].contains(url.scheme?.lowercased() ?? ""),
              url.host != nil else { return nil }
        return url
    }

    /// Only official, explicitly present video URLs qualify for playback.
    static func linkedVideos(_ item: NativeCatalogItem) -> [NativeYouTubeVideo] {
        let texts = [item.body, item.summary].compactMap { $0 }
        let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue)
        let urls = [originalURL(item)].compactMap { $0 } + texts.flatMap { text in
            (detector?.matches(in: text, range: NSRange(text.startIndex..., in: text)) ?? []).compactMap(\.url)
        }
        var seen = Set<String>()
        return urls.compactMap { url in
            let media = NativeMediaItem(id: item.id, type: "video", sourceName: source(item),
                sourceUrl: nil, originalUrl: url.absoluteString, originalLanguage: item.lang,
                publishedAt: item.publishedAt, title: item.title, summary: item.summary, mediaUrl: nil)
            guard let video = NativeYouTubeVideo(media: media),
                  seen.insert(video.id).inserted else { return nil }
            return video
        }
    }

    static func readableBody(_ item: NativeCatalogItem) -> String {
        for candidate in [item.body, item.summary] {
            if let text = candidate?.trimmingCharacters(in: .whitespacesAndNewlines), !text.isEmpty { return text }
        }
        return ""
    }

    static func articleText(_ item: NativeCatalogItem) -> String {
        let text = readableBody(item)
        let metadata = [
            item.title,
            MusicLocalized.format("Medio: %@", source(item)),
            publication(item.publishedAt).map { MusicLocalized.format("Publicado: %@", $0) } ?? ""
        ].filter { !$0.isEmpty }
        return (metadata + [text]).joined(separator: "\n\n")
    }

    static func shareableText(_ item: NativeCatalogItem) -> String {
        let body = articleText(item)
        guard let url = originalURL(item) else { return body }
        return body + "\n\n" + url.absoluteString
    }

    static func accessibilitySummary(_ item: NativeCatalogItem) -> String {
        var labels = [item.title, MusicLocalized.format("Medio: %@", source(item))]
        if let date = publication(item.publishedAt) { labels.append(MusicLocalized.format("Publicado: %@", date)) }
        return labels.joined(separator: ". ")
    }
}

struct NativeNewsScreen: View {
    @EnvironmentObject private var catalog: NativeCatalogStore
    @EnvironmentObject private var library: NativeReaderLibrary
    @EnvironmentObject private var favorites: NativeFavoritesStore
    @EnvironmentObject private var readingActivity: NativeReadingActivity
    @AppStorage("native-ios-language") private var languageIndex = 0
    @Environment(\.openURL) private var openURL

    @State private var mediaKindIndex = 0
    @State private var categoryIndex = 0
    @State private var sourceIndex = 0
    @State private var languageFilterIndex = 0
    @State private var query = ""
    @State private var visibleCount = 10
    @State private var selectedArticle: NativeCatalogItem?
    @State private var showingArticle = false
    @State private var articleToTranslate: NativeCatalogItem?
    @State private var selectedMediaVideo: NativeYouTubeVideo?
    @State private var status: String?
    @State private var textSharePayload: NativeNewsTextSharePayload?

    private var spanishNews: [NativeCatalogItem] {
        catalog.news.filter { item in
            switch languageFilterIndex {
            case 1: return true
            case 2: return item.lang == "es"
            case 3: return item.lang == "en"
            case 4: return item.lang == "pt"
            case 5: return item.lang == "fr"
            case 6: return item.lang == "it"
            case 7: return item.lang == "de"
            default: return languageIndex > 1 || item.lang == NativeAppLanguage.code(for: languageIndex)
            }
        }
    }

    private var sources: [String] {
        Array(Set(spanishNews.map { NativeNewsMetadata.source($0) }))
            .sorted { $0.localizedStandardCompare($1) == .orderedAscending }
    }

    private var sourceChoices: [String] {
        ["Todos los medios"] + sources
    }


    private var categories: [String] {
        Array(Set(spanishNews.flatMap { $0.categories ?? [] }))
            .sorted {
                NativeNewsMetadata.category($0)
                    .localizedStandardCompare(NativeNewsMetadata.category($1)) == .orderedAscending
            }
    }

    private var categoryChoices: [String] {
        ["Selecciona una categoría", "Todas las categorías"]
            + categories.map(NativeNewsMetadata.category)
    }

    private var matchingNews: [NativeCatalogItem] {
        let terms = query.trimmingCharacters(in: .whitespacesAndNewlines)
            .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "es_ES"))
            .split(whereSeparator: { $0.isWhitespace }).map(String.init)
        guard categoryIndex > 0 || !terms.isEmpty || sourceIndex > 0 else { return [] }
        let chosen = categories.indices.contains(categoryIndex - 2)
            ? categories[categoryIndex - 2] : nil

        let chosenSource = sources.indices.contains(sourceIndex - 1)
            ? sources[sourceIndex - 1] : nil
        return spanishNews.filter { item in
            if let chosenSource, NativeNewsMetadata.source(item) != chosenSource { return false }
            if let chosen, !(item.categories ?? []).contains(chosen) { return false }
            let searchable = [
                item.title, item.sourceName ?? "", item.summary ?? "",
                item.body ?? ""
            ].joined(separator: " ")
                .folding(options: [.diacriticInsensitive, .caseInsensitive],
                         locale: Locale(identifier: "es_ES"))
            return terms.allSatisfy { searchable.contains($0) }
        }
        .sorted {
            let first = $0.publishedAt ?? ""
            let second = $1.publishedAt ?? ""
            if first != second { return first > second }
            return $0.title.localizedStandardCompare($1.title) == .orderedAscending
        }
    }

    private func announce(_ message: String) {
        status = MusicLocalized.message(message)
        UIAccessibility.post(notification: .announcement, argument: status)
    }

    private func read(_ item: NativeCatalogItem) {
        selectedArticle = item
        showingArticle = true
    }

    private func save(_ item: NativeCatalogItem) {
        let contents = NativeNewsMetadata.articleText(item)
        guard !NativeNewsMetadata.readableBody(item).isEmpty else {
            announce("Esta noticia no contiene texto para guardar.")
            return
        }
        if library.documents.contains(where: { $0.title == item.title && $0.body == contents }) {
            announce("La noticia ya está guardada en TifloLector.")
            return
        }
        do {
            try library.importSharedText(contents, title: item.title)
            announce("Noticia guardada en TifloLector.")
        } catch {
            announce(MusicLocalized.format("No se pudo guardar la noticia: %@", error.localizedDescription))
        }
    }

    private func share(_ item: NativeCatalogItem) {
        if let url = NativeNewsMetadata.originalURL(item) {
            NativeShare.present(url: url)
        } else {
            announce("Esta noticia no tiene un enlace original para compartir.")
        }
    }

    private func shareText(_ item: NativeCatalogItem) {
        guard let payload = NativeNewsTextSharePayload(text: NativeNewsMetadata.shareableText(item)) else {
            announce("Esta noticia no incluye texto para leer en la aplicación.")
            return
        }
        textSharePayload = payload
    }

    private func openOriginal(_ item: NativeCatalogItem) {
        if let url = NativeNewsMetadata.originalURL(item) { openURL(url) }
        else { announce("La fuente original no está disponible.") }
    }

    var body: some View {
        List {
            Section("Mis lecturas") {
                NavigationLink("Leer después e historial") {
                    NativeReadingActivityScreen(kind: .news)
                }
            }
            Section {
                NativeChoiceMenu(
                    title: "Seleccionar contenidos multimedia",
                    choices: [
                        "Selecciona un formato",
                        "Podcasts",
                        "Canales de YouTube",
                        "Todos los formatos"
                    ],
                    selectedIndex: $mediaKindIndex
                )


            }
            .listRowBackground(TifloVisual.surfaceRaised)

            if mediaKindIndex > 0 {
                NativeMediaInlineContent(selectedVideo: $selectedMediaVideo, formatIndex: mediaKindIndex)
            } else {
                Section {
                    NativeChoiceMenu(
                        title: "Categoría",
                        choices: categoryChoices,
                        selectedIndex: $categoryIndex
                    )
                }
                .listRowBackground(TifloVisual.surfaceRaised)

                Section("Filtrar noticias") {
                    NativeChoiceMenu(
                        title: "Idioma de las noticias",
                        choices: ["Idioma de la aplicación", "Todos los idiomas", "Español", "Inglés",
                                  "Português", "Français", "Italiano", "Deutsch"],
                        selectedIndex: $languageFilterIndex
                    )
                    NativeChoiceMenu(
                        title: "Medio de origen",
                        choices: sourceChoices,
                        selectedIndex: $sourceIndex
                    )
                }
                if categoryIndex != 0 || sourceIndex != 0 ||
                   !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Section("Noticias") {
                        Text(MusicLocalized.format("%d noticias encontradas", matchingNews.count))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        if matchingNews.isEmpty {
                            Text("No hay noticias que coincidan con esta selección.")
                                .foregroundStyle(.secondary)
                        }
                        ForEach(Array(matchingNews.prefix(visibleCount))) { item in
                            NavigationLink {
                                NativeNewsArticleScreen(item: item)
                            } label: {
                                HStack(alignment: .top, spacing: 12) {
                                    RoundedRectangle(cornerRadius: 2)
                                        .fill(TifloVisual.brandRed)
                                        .frame(width: 4, height: 48)
                                        .accessibilityHidden(true)
                                    VStack(alignment: .leading, spacing: 5) {
                                        Text(item.title).font(.headline)
                                        Text(MusicLocalized.format("Medio: %@", NativeNewsMetadata.source(item)))
                                            .font(.subheadline).foregroundStyle(TifloVisual.secondaryText)
                                        if let published = NativeNewsMetadata.publication(item.publishedAt) {
                                            Text(MusicLocalized.format("Publicado: %@", published))
                                                .font(.subheadline).foregroundStyle(TifloVisual.secondaryText)
                                        }
                                        if let summary = item.summary, !summary.isEmpty {
                                            Text(summary)
                                                .font(.subheadline)
                                                .foregroundStyle(TifloVisual.secondaryText)
                                                .lineLimit(2)
                                                .accessibilityHidden(true)
                                        }
                                    }
                                }
                            }
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel(NativeNewsMetadata.accessibilitySummary(item))
                            .accessibilityAction(named: Text("Leer")) { read(item) }
                            .accessibilityAction(named: Text("Traducir noticia")) { articleToTranslate = item }
                            .accessibilityAction(named: Text("Guardar en TifloLector")) { save(item) }
                            .accessibilityAction(named: Text("Compartir")) { share(item) }
                            .accessibilityAction(named: Text("Compartir texto")) { shareText(item) }
                            .accessibilityAction(named: Text("Abrir fuente original")) { openOriginal(item) }
                            .accessibilityAction(named: Text(readingActivity.isSaved(.news, item: item)
                                ? "Quitar de Leer después" : "Guardar para leer después")) {
                                let saved = readingActivity.toggleReadLater(.news, item: item)
                                announce(saved ? "Noticia guardada para leer después." :
                                    "Noticia retirada de Leer después.")
                            }
                            .accessibilityAction(named: Text(favorites.contains(.news, item: item)
                                ? "Quitar de favoritos" : "Añadir a favoritos")) {
                                let added = favorites.toggle(.news, item: item)
                                announce(added ? "Añadido a Favoritos" : "Eliminado de Favoritos")
                            }
                        }
                        if visibleCount < matchingNews.count {
                            Button("Mostrar diez más") { visibleCount += 10 }
                        }
                    }
                    .listRowBackground(TifloVisual.surfaceRaised)
                }

                if let status {
                    Text(status).font(.footnote).foregroundStyle(.secondary)
                }
                if let error = catalog.error {
                    Text(error).foregroundStyle(.secondary)
                    Button("Actualizar noticias") {
                        Task { await catalog.refresh() }
                    }
                }
            }
        }
        .tifloScreenSurface()
        .sheet(item: $textSharePayload) { payload in
            NativeNewsTextShareSheet(text: payload.text)
        }
        .toolbar {
            NavigationLink("Mis fuentes") { NativePersonalNewsScreen() }
        }
        .navigationTitle("Actualidad")
        .sheet(item: $selectedMediaVideo) { video in
            NavigationStack { NativeYouTubePlayerScreen(video: video) }
        }
        .sheet(item: $articleToTranslate) { item in
            NavigationStack {
                if #available(iOS 18.0, *) {
                    NativeOnDemandTranslationScreen(
                        title: item.title,
                        originalText: NativeNewsMetadata.articleText(item),
                        sourceLanguage: item.lang,
                        targetLanguage: NativeAppLanguage.code(for: languageIndex)
                    )
                } else {
                    Text("La traducción integrada requiere iOS 18 o posterior.")
                }
            }
        }
        .searchable(text: $query, prompt: "Buscar noticias")
        .onChange(of: query) { _, _ in visibleCount = 10 }
        .onChange(of: categoryIndex) { _, _ in visibleCount = 10 }
        .onChange(of: sourceIndex) { _, _ in visibleCount = 10 }
        .onChange(of: languageFilterIndex) { _, _ in
            sourceIndex = 0
            categoryIndex = 0
            visibleCount = 10
        }
        .navigationDestination(isPresented: $showingArticle) {
            if let selectedArticle {
                NativeNewsArticleScreen(item: selectedArticle)
            }
        }
    }
}

struct NativeNewsArticleScreen: View {
    let item: NativeCatalogItem

    @EnvironmentObject private var library: NativeReaderLibrary
    @EnvironmentObject private var readingActivity: NativeReadingActivity
    @AppStorage("native-ios-language") private var languageIndex = 0
    @Environment(\.openURL) private var openURL
    @State private var status: String?
    @State private var textSharePayload: NativeNewsTextSharePayload?
    @State private var selectedVideo: NativeYouTubeVideo?
    @State private var linkedVideos: [NativeYouTubeVideo] = []

    private var paragraphs: [String] {
        let text = NativeNewsMetadata.readableBody(item)
        return text.components(separatedBy: "\n\n")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }

    private func save() {
        let text = NativeNewsMetadata.articleText(item)
        guard !paragraphs.isEmpty else {
            announce("Esta noticia no tiene texto para guardar.")
            return
        }
        if library.documents.contains(where: { $0.title == item.title && $0.body == text }) {
            announce("La noticia ya está guardada en TifloLector.")
            return
        }
        do {
            try library.importSharedText(text, title: item.title)
            announce("Noticia guardada en TifloLector.")
        } catch {
            announce(MusicLocalized.format("No se pudo guardar: %@", error.localizedDescription))
        }
    }

    private func announce(_ message: String) {
        status = MusicLocalized.message(message)
        UIAccessibility.post(notification: .announcement, argument: status)
    }

    private func shareText() {
        guard let payload = NativeNewsTextSharePayload(text: NativeNewsMetadata.shareableText(item)) else {
            announce("Esta noticia no incluye texto para leer en la aplicación.")
            return
        }
        textSharePayload = payload
    }

    private func share() {
        if let url = NativeNewsMetadata.originalURL(item) {
            NativeShare.present(url: url)
        } else {
            announce("No hay enlace original para compartir.")
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(item.title)
                    .font(.title2.bold())
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityAction(named: Text("Guardar en TifloLector")) { save() }
                    .accessibilityAction(named: Text("Compartir")) { share() }
                    .accessibilityAction(named: Text("Compartir texto")) { shareText() }
                    .accessibilityAction(named: Text("Abrir fuente original")) {
                        if let url = NativeNewsMetadata.originalURL(item) { openURL(url) }
                    }

                Text(MusicLocalized.format("Medio: %@", NativeNewsMetadata.source(item)))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)

                if let published = NativeNewsMetadata.publication(item.publishedAt) {
                    Text(MusicLocalized.format("Publicado: %@", published))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                if let categories = item.categories, !categories.isEmpty {
                    Text(MusicLocalized.format("Categorías: %@", categories.map { MusicLocalized.message(NativeNewsMetadata.category($0)) }.joined(separator: ", ")))
                        .font(.footnote).foregroundStyle(.secondary)
                }

                Button("Compartir texto") { shareText() }
                LazyVStack(alignment: .leading, spacing: 12) {
                    ForEach(paragraphs.indices, id: \.self) { index in
                        Text(paragraphs[index])
                            .font(.body)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .textSelection(.enabled)
                    }
                }
                if paragraphs.isEmpty {
                    Text("Esta noticia no incluye texto para leer en la aplicación.")
                        .foregroundStyle(.secondary)
                }

                Button(readingActivity.isSaved(.news, item: item)
                    ? "Quitar de Leer después" : "Guardar para leer después") {
                    let saved = readingActivity.toggleReadLater(.news, item: item)
                    announce(saved ? "Noticia guardada para leer después." :
                        "Noticia retirada de Leer después.")
                }
                if !paragraphs.isEmpty {
                    if #available(iOS 18.0, *) {
                        NavigationLink("Traducir noticia al idioma de la aplicación") {
                            NativeOnDemandTranslationScreen(
                                title: item.title,
                                originalText: paragraphs.joined(separator: "\n\n"),
                                sourceLanguage: item.lang,
                                targetLanguage: NativeAppLanguage.code(for: languageIndex)
                            )
                        }
                    }
                }
                ForEach(linkedVideos) { video in
                    Button {
                        selectedVideo = video
                    } label: {
                        Text(linkedVideos.count == 1
                            ? MusicLocalized.message("Reproducir vídeo en TifloAcosta")
                            : MusicLocalized.message("Reproducir vídeo en TifloAcosta") + " " + video.url.absoluteString)
                    }
                }
                Button("Guardar en TifloLector") { save() }
                Button("Compartir") { share() }
                if let url = NativeNewsMetadata.originalURL(item) {
                    Button("Abrir fuente original") { openURL(url) }
                }
                if let status {
                    Text(status).font(.footnote).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
        }
        .tifloScreenSurface()
        .sheet(item: $textSharePayload) { payload in
            NativeNewsTextShareSheet(text: payload.text)
        }
        .navigationTitle("Noticia")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $selectedVideo) { video in
            NavigationStack { NativeYouTubePlayerScreen(video: video) }
        }
        .task(id: item.id) {
            readingActivity.markOpened(.news, item: item)
            linkedVideos = NativeNewsMetadata.linkedVideos(item)
        }
    }
}

/// The presentation trigger and the immutable text are one value.
/// A new share gets a fresh identity, including repeated shares of a story.
private struct NativeNewsTextSharePayload: Identifiable {
    let id = UUID()
    let text: String

    init?(text: String) {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        self.text = text
    }
}

private struct NativeNewsTextShareSheet: UIViewControllerRepresentable {
    let text: String
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [text], applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}


private struct NativePersonalNewsArticle: Codable, Identifiable {
    let title: String
    let body: String
    let url: URL?
    let key: String
    var published: Date? = nil
    var id: String { key }
}

private struct NativePersonalNewsSource: Codable, Identifiable {
    let url: URL
    let title: String
    let articles: [NativePersonalNewsArticle]
    var id: URL { url }
}

private enum NativePersonalNewsFeed {
    private struct JSONFeed: Decodable {
        struct Item: Decodable {
            let id: String
            let title: String?
            let url: String?
            let content_text: String?
            let content_html: String?
            let summary: String?
            let date_published: String?
        }
        let version: String
        let title: String
        let items: [Item]
    }

    static func webURL(_ address: String, relativeTo base: URL? = nil) -> URL? {
        guard let url = URL(string: address, relativeTo: base)?.absoluteURL,
              ["https", "http"].contains(url.scheme?.lowercased() ?? ""),
              url.host?.isEmpty == false, url.user == nil, url.password == nil else { return nil }
        return url
    }

    static func sourceAddress(_ text: String) -> URL? {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if let direct = webURL(value) { return direct }
        guard value.range(of: #"^[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?::[0-9]+)?(?:/.*)?$"#, options: .regularExpression) != nil else { return nil }
        return webURL("https://" + value)
    }

    static func plainText(_ text: String) -> String {
        guard text.contains("<") || text.contains("&") else { return text }
        return NativeDocumentText.extract(Data(text.utf8), from: URL(fileURLWithPath: "feed.html"))
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func publicationDate(_ raw: String?) -> Date? {
        guard let raw, !raw.isEmpty else { return nil }
        if let date = ISO8601DateFormatter().date(from: raw) { return date }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        for format in ["EEE, dd MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z"] {
            formatter.dateFormat = format
            if let date = formatter.date(from: raw) { return date }
        }
        return nil
    }

    private static func advertisedFeeds(_ data: Data, base: URL) -> [URL] {
        let html = String(decoding: data, as: UTF8.self)
        let linkPattern = #/(?i)<link\b[^>]*>/#
        let attrPattern = #/(?i)\b(href|type|rel)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/#
        var seen = Set<URL>()
        return html.matches(of: linkPattern).compactMap { match in
            var attributes: [String: String] = [:]
            for attribute in String(match.output).matches(of: attrPattern) {
                let (_, name, doubleQuoted, singleQuoted, unquoted) = attribute.output
                attributes[name.lowercased()] = String(doubleQuoted ?? singleQuoted ?? unquoted ?? "")
            }
            guard attributes["rel"]?.lowercased().split(separator: " ").contains("alternate") == true,
                  let type = attributes["type"]?.split(separator: ";").first?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                  ["application/rss+xml", "application/atom+xml", "application/feed+json"].contains(type),
                  let href = attributes["href"],
                  let url = webURL(href.replacingOccurrences(of: "&amp;", with: "&"), relativeTo: base),
                  base.scheme != "https" || url.scheme == "https",
                  seen.insert(url).inserted else { return nil }
            return url
        }
    }

    /// Some publishers link to their RSS directory from the footer instead
    /// of advertising every feed with link rel=alternate.
    private static func linkedFeedAddresses(_ data: Data, base: URL) -> [URL] {
        let html = String(decoding: data, as: UTF8.self)
        let anchorPattern = #/(?i)<a\b[^>]*>/#
        let hrefPattern = #/(?i)\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/#
        var seen = Set<URL>()
        return html.matches(of: anchorPattern).compactMap { anchor in
            guard let match = String(anchor.output).firstMatch(of: hrefPattern) else { return nil }
            let (_, doubleQuoted, singleQuoted, unquoted) = match.output
            let raw = String(doubleQuoted ?? singleQuoted ?? unquoted ?? "")
                .replacingOccurrences(of: "&amp;", with: "&")
            guard let url = webURL(raw, relativeTo: base),
                  base.scheme != "https" || url.scheme == "https",
                  seen.insert(url).inserted else { return nil }
            let host = url.host?.lowercased() ?? ""
            let segments = url.path.lowercased().split(separator: "/")
            let isFeedPath = segments.contains { part in
                part == "rss" || part == "feed" || part == "feeds" || part == "atom"
                    || part == "rss.xml" || part == "feed.xml" || part == "atom.xml"
                    || part.hasSuffix(".rss") || part.hasSuffix(".atom")
            }
            return host.hasPrefix("feeds.") || host.hasPrefix("rss.") || isFeedPath ? url : nil
        }
    }

    private static func sameSite(_ lhs: URL, _ rhs: URL) -> Bool {
        func normalized(_ url: URL) -> String? {
            guard let host = url.host?.lowercased() else { return nil }
            return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
        }
        guard let host = normalized(lhs) else { return false }
        return host == normalized(rhs)
    }

    static func load(_ source: URL, discover: Bool = false) async throws -> NativePersonalNewsSource {
        let sources = try await candidates(source, discover: discover, canonicalize: discover)
        guard sources.count == 1, let only = sources.first else { throw URLError(.cannotParseResponse) }
        return only
    }

    static func candidates(_ source: URL, discover: Bool = true, canonicalize: Bool = true,
                           directoryDepth: Int = 1) async throws -> [NativePersonalNewsSource] {
        var request = URLRequest(url: source)
        request.timeoutInterval = 20
        let (bytes, response) = try await URLSession.shared.bytes(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              let resolvedURL = response.url.flatMap({ webURL($0.absoluteString) }),
              source.scheme != "https" || resolvedURL.scheme == "https"
        else { throw URLError(.badServerResponse) }
        var data = Data()
        for try await byte in bytes {
            guard data.count < 8 * 1024 * 1024 else { throw URLError(.dataLengthExceedsMaximum) }
            data.append(byte)
        }
        var title: String
        var articles: [NativePersonalNewsArticle]
        if let json = try? JSONDecoder().decode(JSONFeed.self, from: data),
           json.version.hasPrefix("https://jsonfeed.org/version/") {
            title = json.title
            articles = json.items.map { item in
                NativePersonalNewsArticle(title: item.title ?? item.summary ?? "",
                    body: item.content_text ?? plainText(item.content_html ?? item.summary ?? ""),
                    url: item.url.flatMap { webURL($0, relativeTo: resolvedURL) }, key: item.id,
                    published: publicationDate(item.date_published))
            }
        } else {
            let delegate = NativePersonalNewsXML(base: resolvedURL)
            let parser = XMLParser(data: data)
            parser.shouldResolveExternalEntities = false
            parser.delegate = delegate
            guard parser.parse(), delegate.isFeed else {
                guard discover else { throw URLError(.cannotParseResponse) }
                var found: [NativePersonalNewsSource] = []
                var seen = Set<URL>()
                var checked = Set<URL>()
                func validate(_ urls: [URL], limit: Int = 6, followDirectory: Bool = false) async throws {
                    for feed in urls.prefix(limit) where feed != resolvedURL && checked.insert(feed).inserted {
                        try Task.checkCancellation()
                        do {
                            let follow = followDirectory && directoryDepth > 0 && sameSite(feed, resolvedURL)
                            let results = try await candidates(feed, discover: follow, canonicalize: true,
                                                               directoryDepth: max(0, directoryDepth - 1))
                            for result in results where seen.insert(result.id).inserted { found.append(result) }
                        } catch is CancellationError { throw CancellationError() }
                        catch { try Task.checkCancellation() }
                    }
                }
                try await validate(advertisedFeeds(data, base: resolvedURL))
                if found.isEmpty {
                    let links = linkedFeedAddresses(data, base: resolvedURL)
                    let direct = links.filter { !sameSite($0, resolvedURL) || $0.path.lowercased().hasSuffix(".xml") || $0.path.lowercased().hasSuffix(".rss") }
                    try await validate(direct, limit: 12)
                    if found.isEmpty {
                        try await validate(links.filter { sameSite($0, resolvedURL) }, limit: 3, followDirectory: true)
                    }
                }
                if found.isEmpty, directoryDepth > 0,
                   let components = URLComponents(url: resolvedURL, resolvingAgainstBaseURL: true),
                   let scheme = components.scheme, let host = components.host {
                    var origin = URLComponents()
                    origin.scheme = scheme; origin.host = host; origin.port = components.port
                    if let base = origin.url {
                        let common = ["/feed/", "/rss", "/rss.xml", "/atom.xml", "/feed.xml", "/index.xml"]
                        try await validate(common.compactMap { webURL($0, relativeTo: base) })
                        if found.isEmpty {
                            try await validate(["/info/rss/", "/rss/"].compactMap { webURL($0, relativeTo: base) },
                                               limit: 2, followDirectory: true)
                        }
                    }
                }
                guard !found.isEmpty else { throw URLError(.cannotParseResponse) }
                return found
            }
            title = delegate.title
            articles = delegate.articles
        }
        var seen = Set<String>()
        articles = articles.filter { !$0.title.isEmpty && seen.insert($0.id).inserted }
        if title.isEmpty { title = source.host ?? source.absoluteString }
        return [NativePersonalNewsSource(url: canonicalize ? resolvedURL : source, title: title, articles: articles)]
    }
}

private final class NativePersonalNewsXML: NSObject, XMLParserDelegate {
    let base: URL
    var title = ""
    var articles: [NativePersonalNewsArticle] = []
    var isFeed = false
    private var stack: [String] = []
    private var currentEntry = false
    private var fields: [String: String] = [:]
    private var field: String?
    private var fieldDepth = 0

    init(base: URL) { self.base = base }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
                qualifiedName qName: String?, attributes attributeDict: [String: String]) {
        let name = elementName.lowercased()
        if stack.isEmpty { isFeed = ["rss", "rdf:rdf", "feed"].contains(name) }
        stack.append(name)
        if name == "item" || name == "entry" {
            currentEntry = true
            fields = [:]
        } else if field == nil && (currentEntry || name == "title") &&
                    ["title", "summary", "description", "content", "content:encoded", "link", "id", "guid", "pubdate", "published", "updated", "dc:date"].contains(name) {
            if currentEntry, name == "link", let href = attributeDict["href"] {
                if attributeDict["rel"] == nil || attributeDict["rel"] == "alternate" { fields["link"] = href }
            } else {
                field = name
                fieldDepth = stack.count
                fields[name] = ""
            }
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if let field { fields[field, default: ""] += string }
    }

    func parser(_ parser: XMLParser, foundCDATA CDATABlock: Data) {
        if let value = String(data: CDATABlock, encoding: .utf8) { self.parser(parser, foundCharacters: value) }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?,
                qualifiedName qName: String?) {
        let name = elementName.lowercased()
        if fieldDepth == stack.count, field == name {
            fields[name] = fields[name]?.trimmingCharacters(in: .whitespacesAndNewlines)
            field = nil
            if !currentEntry && name == "title" && title.isEmpty { title = fields[name] ?? "" }
        }
        if (name == "item" || name == "entry") && currentEntry {
            let title = NativePersonalNewsFeed.plainText(fields["title"] ?? "")
            let url = fields["link"].flatMap { NativePersonalNewsFeed.webURL($0, relativeTo: base) }
            let body = fields["content:encoded"] ?? fields["content"] ?? fields["description"] ?? fields["summary"] ?? ""
            let key = fields["id"] ?? fields["guid"] ?? url?.absoluteString ?? title
            articles.append(NativePersonalNewsArticle(title: title, body: NativePersonalNewsFeed.plainText(body),
                                                      url: url, key: key,
                published: NativePersonalNewsFeed.publicationDate(fields["pubdate"] ?? fields["published"] ??
                                                                  fields["updated"] ?? fields["dc:date"])))
            currentEntry = false
        }
        if !stack.isEmpty { stack.removeLast() }
    }
}

private struct NativePersonalNewsScreen: View {
    @State private var address = ""
    @State private var sources: [NativePersonalNewsSource] = []
    @State private var status: LocalizedStringKey?
    @State private var work: Task<Void, Never>?
    @State private var pendingSources: [NativePersonalNewsSource] = []
    @State private var discoveryNotice = ""
    @ObservedObject private var alerts = NativePersonalNewsAlerts.shared
    @State private var changingAlerts = false
    @State private var alertMessage = ""

    private func changeAlerts(_ urls: [URL], enable: Bool) {
        guard !changingAlerts else { return }
        changingAlerts = true
        Task { @MainActor in
            defer { changingAlerts = false }
            alertMessage = await alerts.change(urls, enable: enable) ? "" : NativePersonalNewsAlerts.copy(8)
        }
    }


    private var storage: URL {
        URL.applicationSupportDirectory.appendingPathComponent("personal-news-sources.json")
    }

    private func persist(_ updated: [NativePersonalNewsSource]) {
        do {
            try FileManager.default.createDirectory(at: storage.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(updated).write(to: storage, options: .atomic)
            let removed = Set(sources.map(\.url)).subtracting(updated.map(\.url))
            sources = updated
            if !removed.isEmpty { alerts.remove(Array(removed)) }
        } catch { status = "No se pudieron guardar las fuentes." }
    }

    private func update(_ urls: [URL], adding: Bool) {
        guard work == nil else { return }
        status = nil
        pendingSources = []
        discoveryNotice = adding ? nativeNewsDiscoveryCopy(0) : ""
        work = Task { @MainActor in
            defer { work = nil }
            for url in urls {
                do {
                    let generation = alerts.generation(url)
                    let choices = adding ? try await NativePersonalNewsFeed.candidates(url) : [try await NativePersonalNewsFeed.load(url)]
                    try Task.checkCancellation()
                    if adding && choices.count > 1 {
                        pendingSources = choices
                        discoveryNotice = nativeNewsDiscoveryCopy(1)
                        return
                    }
                    guard let source = choices.first else { throw URLError(.cannotParseResponse) }
                    storeSource(source, adding: adding)
                    if !adding { await alerts.observe(source, expected: generation) }
                } catch is CancellationError { discoveryNotice = ""; return }
                catch { if Task.isCancelled { discoveryNotice = ""; return }; discoveryNotice = adding ? nativeNewsDiscoveryCopy(2) : ""; status = "No se pudo consultar alguna fuente." }
            }
        }
    }

    private func storeSource(_ source: NativePersonalNewsSource, adding: Bool) {
        var updated = sources
        if let index = updated.firstIndex(where: { $0.id == source.id }) {
            if adding { status = "Esta fuente ya está guardada."; discoveryNotice = ""; return }
            updated[index] = source
        } else { updated.append(source) }
        persist(updated)
        if adding && sources.contains(where: { $0.id == source.id }) {
            address = ""
            discoveryNotice = nativeNewsDiscoveryCopy(3) + ": " + source.title
        }
    }

    private var allArticles: [NativePersonalNewsArticle] {
        var seen = Set<String>()
        return sources.flatMap(\.articles).filter {
            seen.insert($0.url?.absoluteString ?? $0.title + "\u{0}" + $0.id).inserted
        }.sorted {
            ($0.published ?? .distantPast) > ($1.published ?? .distantPast)
        }
    }

    private func articleLink(_ article: NativePersonalNewsArticle) -> some View {
        NavigationLink(article.title) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text(article.title).accessibilityAddTraits(.isHeader)
                    if !article.body.isEmpty { Text(article.body).textSelection(.enabled) }
                    if let url = article.url { Link("Abrir fuente original", destination: url) }
                }
                .padding()
            }
            .navigationTitle(article.title)
        }
    }

    var body: some View {
        List {
            Section("Añadir fuente") {
                TextField(nativeNewsDiscoveryCopy(4), text: $address)
                    .disabled(!pendingSources.isEmpty)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                Button("Añadir fuente") {
                    let value = address.trimmingCharacters(in: .whitespacesAndNewlines)
                    guard let url = NativePersonalNewsFeed.sourceAddress(value) else {
                        discoveryNotice = nativeNewsDiscoveryCopy(5)
                        return
                    }
                    guard !sources.contains(where: { $0.id == url }) else {
                        status = "Esta fuente ya está guardada."
                        return
                    }
                    update([url], adding: true)
                }
                .disabled(work != nil || !pendingSources.isEmpty || address.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if let status { Text(status) }
                if !discoveryNotice.isEmpty { Text(discoveryNotice).accessibilityAddTraits(.updatesFrequently) }
                if work != nil { ProgressView(); Button("Cancelar") { work?.cancel() } }
                if !pendingSources.isEmpty {
                    ForEach(pendingSources) { candidate in
                        Button {
                            pendingSources = []
                            storeSource(candidate, adding: true)
                        } label: {
                            VStack(alignment: .leading) {
                                Text(candidate.title)
                                Text(candidate.url.absoluteString).font(.footnote)
                            }
                        }
                    }
                    Button("Cancelar", role: .cancel) { pendingSources = []; discoveryNotice = "" }
                }
            }
            if !sources.isEmpty {
                Section {
                    Text(NativePersonalNewsAlerts.copy(6))
                    Button(NativePersonalNewsAlerts.copy(1)) {
                        changeAlerts(sources.map(\.url), enable: true)
                    }
                    .disabled(changingAlerts || work != nil || sources.allSatisfy { alerts.enabled($0.url) })
                    Button(NativePersonalNewsAlerts.copy(2)) {
                        changeAlerts(sources.map(\.url), enable: false)
                    }
                    .disabled(changingAlerts || !sources.contains { alerts.enabled($0.url) })
                    NativeChoiceMenu(title: NativePersonalNewsAlerts.copy(0),
                        choices: [NativePersonalNewsAlerts.copy(4), NativePersonalNewsAlerts.copy(5)],
                        selectedIndex: Binding(get: { alerts.grouped ? 0 : 1 },
                            set: { alerts.setGrouped($0 == 0) }))
                    if !alertMessage.isEmpty { Text(alertMessage) }
                } header: { Text(NativePersonalNewsAlerts.copy(0)) }
                Button("Actualizar fuentes") { update(sources.map(\.url), adding: false) }
                    .disabled(work != nil || !pendingSources.isEmpty)
                NavigationLink("Todas las noticias") {
                    List {
                        ForEach(Array(allArticles.enumerated()), id: \.offset) { _, article in
                            articleLink(article)
                        }
                    }
                    .navigationTitle("Todas las noticias")
                    .tifloScreenSurface()
                }
            }
            ForEach(sources) { source in
                VStack(alignment: .leading, spacing: 8) {
                NavigationLink(source.title) {
                    List {
                        ForEach(source.articles) { articleLink($0) }
                    }
                    .navigationTitle(source.title)
                    .tifloScreenSurface()
                }
                .accessibilityAction(named: Text("Eliminar fuente")) {
                    if work == nil { persist(sources.filter { $0.id != source.id }) }
                }
                Toggle(NativePersonalNewsAlerts.copy(3) + source.title, isOn: Binding(
                    get: { alerts.enabled(source.url) },
                    set: { changeAlerts([source.url], enable: $0) }))
                    .disabled(changingAlerts || work != nil)
                }
            }
            .onDelete { offsets in
                if work == nil {
                    var updated = sources
                    updated.remove(atOffsets: offsets)
                    persist(updated)
                }
            }
        }
        .navigationTitle("Mis fuentes")
        .tifloScreenSurface()
        .onAppear {
            if let data = try? Data(contentsOf: storage),
               let saved = try? JSONDecoder().decode([NativePersonalNewsSource].self, from: data) {
                sources = saved
            }
        }
    }
}


private func nativeNewsDiscoveryCopy(_ key: Int) -> String {
    let code = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
    let index = ["es","en","fr","de","it","pt"].firstIndex(of: code) ?? 0
    return [
        ["Buscando fuentes de noticias…","Finding news feeds…","Recherche de flux d’actualité…","Nachrichtenquellen werden gesucht…","Ricerca delle fonti di notizie…","A procurar fontes de notícias…"],
        ["Se han encontrado varias fuentes. Elige una.","Several feeds found. Choose one.","Plusieurs flux trouvés. Choisissez-en un.","Mehrere Quellen gefunden. Wähle eine.","Trovate più fonti. Scegline una.","Foram encontradas várias fontes. Escolhe uma."],
        ["No se pudo encontrar o consultar una fuente válida.","No valid feed could be found or loaded.","Aucun flux valide trouvé ou accessible.","Keine gültige Quelle gefunden oder erreichbar.","Nessuna fonte valida trovata o accessibile.","Não foi possível encontrar ou consultar uma fonte válida."],
        ["Fuente añadida","Feed added","Flux ajouté","Quelle hinzugefügt","Fonte aggiunta","Fonte adicionada"],
        ["Dirección de la web o de la fuente","Website or feed address","Adresse du site ou du flux","Web- oder Feed-Adresse","Indirizzo del sito o della fonte","Endereço do site ou da fonte"],
        ["Escribe una dirección web o de una fuente de noticias válida.","Enter a valid website or feed address.","Saisissez une adresse de site ou de flux valide.","Gib eine gültige Web- oder Feed-Adresse ein.","Inserisci un indirizzo valido del sito o della fonte.","Escreve um endereço válido do site ou da fonte."]
    ][key][index]
}


/// Device-local opt-in feed alerts. The scheduler fetches only saved, selected
/// sources, directly from this device. No push token or feed list is uploaded.
@MainActor
final class NativePersonalNewsAlerts: ObservableObject {
    static let shared = NativePersonalNewsAlerts()
    private struct Record: Codable {
        let generation: String
        var seen: [String]?
    }
    @Published private var records: [String: Record] = [:]
    @Published private(set) var grouped = true
    private var inFlight = Set<String>()
    private let key = "native-personal-news-alerts-v1"
    private let groupedKey = "native-personal-news-alerts-grouped-v1"
    private let cursorKey = "native-personal-news-alerts-cursor-v1"
    private let center = UNUserNotificationCenter.current()
    private var registered = false
    private var identifier: String { (Bundle.main.bundleIdentifier ?? "com.tifloacosta.app") + ".personal-news-refresh" }

    private init() {
        let defaults = UserDefaults.standard
        if let bytes = defaults.data(forKey: key),
           let saved = try? JSONDecoder().decode([String:Record].self, from: bytes) { records = saved }
        grouped = defaults.object(forKey: groupedKey) as? Bool ?? true
    }
    private func hash(_ value: String) -> String {
        SHA256.hash(data: Data(value.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    private func sourceKey(_ url: URL) -> String { hash(url.absoluteString) }
    private func prefix(_ url: URL) -> String { "tiflo-personal-news-" + sourceKey(url) + "-" }
    fileprivate func enabled(_ url: URL) -> Bool { records[sourceKey(url)] != nil }
    fileprivate func generation(_ url: URL) -> String? { records[sourceKey(url)]?.generation }
    private func sources() -> [NativePersonalNewsSource] {
        let file = URL.applicationSupportDirectory.appendingPathComponent("personal-news-sources.json")
        guard let data = try? Data(contentsOf: file),
              let saved = try? JSONDecoder().decode([NativePersonalNewsSource].self, from: data) else { return [] }
        return saved
    }
    private func persist() {
        if let bytes = try? JSONEncoder().encode(records) {
            UserDefaults.standard.set(bytes, forKey: key)
        }
    }
    func setGrouped(_ value: Bool) {
        grouped = value
        UserDefaults.standard.set(value, forKey: groupedKey)
    }
    fileprivate func change(_ urls: [URL], enable: Bool) async -> Bool {
        if !enable { remove(urls); return true }
        do {
            guard try await center.requestAuthorization(options: [.alert, .sound]) else { return false }
            let existing = Set(sources().map(\.url))
            for url in urls where existing.contains(url) && !enabled(url) {
                records[sourceKey(url)] = Record(generation: UUID().uuidString, seen: nil)
            }
            persist()
            schedule()
            return true
        } catch { return false }
    }
    fileprivate func remove(_ urls: [URL]) {
        for url in urls { records.removeValue(forKey: sourceKey(url)) }
        persist()
        let prefixes = urls.map(prefix)
        Task { @MainActor in
            let pending = await center.pendingNotificationRequests()
            let delivered = await center.deliveredNotifications()
            center.removePendingNotificationRequests(withIdentifiers: pending.map(\.identifier).filter { id in prefixes.contains { id.hasPrefix($0) } })
            center.removeDeliveredNotifications(withIdentifiers: delivered.map { $0.request.identifier }.filter { id in prefixes.contains { id.hasPrefix($0) } })
        }
        schedule()
    }
    func register() {
        guard !registered else { return }
        registered = BGTaskScheduler.shared.register(forTaskWithIdentifier: identifier, using: .main) { [weak self] task in
            guard let refresh = task as? BGAppRefreshTask else { task.setTaskCompleted(success: false); return }
            Task { @MainActor in
                guard let self else { refresh.setTaskCompleted(success: false); return }
                self.schedule()
                let work = Task { @MainActor in await self.backgroundCheck() }
                refresh.expirationHandler = { work.cancel() }
                let success = await work.value
                refresh.expirationHandler = nil
                refresh.setTaskCompleted(success: success && !work.isCancelled)
            }
        }
    }
    func schedule() {
        guard registered else { return }
        let scheduler = BGTaskScheduler.shared
        guard sources().contains(where: { enabled($0.url) }) else {
            scheduler.cancel(taskRequestWithIdentifier: identifier)
            return
        }
        let id = identifier
        scheduler.getPendingTaskRequests { requests in
            guard !requests.contains(where: { $0.identifier == id }) else { return }
            Task { @MainActor in
                guard self.sources().contains(where: { self.enabled($0.url) }) else { return }
                let request = BGAppRefreshTaskRequest(identifier: id)
                request.earliestBeginDate = Date(timeIntervalSinceNow: 6 * 60 * 60)
                try? scheduler.submit(request)
            }
        }
    }
    private func permitted() async -> Bool {
        let status = await center.notificationSettings().authorizationStatus
        return status == .authorized || status == .provisional
    }
    private func backgroundCheck() async -> Bool {
        guard await permitted() else {
            for id in Array(records.keys) { records[id]?.seen = nil }
            persist()
            return true
        }
        let selected = sources().filter { enabled($0.url) }
        guard !selected.isEmpty else { return true }
        let start = min(max(0, UserDefaults.standard.integer(forKey: cursorKey)), selected.count - 1)
        let ordered = Array(selected.dropFirst(start)) + Array(selected.prefix(start))
        // App refresh is short and scheduled by iOS. Rotate through sources.
        for saved in ordered.prefix(3) {
            if Task.isCancelled { return false }
            let expected = generation(saved.url)
            do {
                let fresh = try await NativePersonalNewsFeed.load(saved.url)
                try Task.checkCancellation()
                await observe(fresh, expected: expected)
            } catch is CancellationError { return false }
            catch { if Task.isCancelled { return false } }
            if let index = selected.firstIndex(where: { $0.url == saved.url }) {
                UserDefaults.standard.set((index + 1) % selected.count, forKey: cursorKey)
            }
        }
        return !Task.isCancelled
    }
    fileprivate func observe(_ source: NativePersonalNewsSource, expected: String?) async {
        let id = sourceKey(source.url)
        guard let expected, records[id]?.generation == expected,
              sources().contains(where: { $0.url == source.url }),
              inFlight.insert(id).inserted else { return }
        defer { inFlight.remove(id) }
        let allowed = await permitted()
        guard !Task.isCancelled, var record = records[id], record.generation == expected else { return }
        guard allowed else {
            record.seen = nil
            records[id] = record
            persist()
            return
        }
        var unique = Set<String>()
        let current = source.articles.filter { unique.insert(hash($0.id)).inserted }.prefix(500)
        let ids = current.map { hash($0.id) }
        let previous = Set(record.seen ?? [])
        // First successful check establishes baseline, never historical alerts.
        let fresh = record.seen == nil ? [] : current.filter { !previous.contains(hash($0.id)) }
        var combined = Set<String>()
        let next = (ids + (record.seen ?? [])).filter { combined.insert($0).inserted }.prefix(4000)
        let batches: [[NativePersonalNewsArticle]] = fresh.isEmpty ? [] :
            ((grouped || fresh.count > 20) ? [fresh] : fresh.map { [$0] })
        for batch in batches {
            guard !Task.isCancelled, records[id]?.generation == expected,
                  let first = batch.first else { return }
            let content = UNMutableNotificationContent()
            content.title = String(source.title.prefix(200))
            content.body = String(first.title.prefix(300))
            if batch.count > 1 { content.body += " · " + Self.copy(7).replacingOccurrences(of: "%d", with: String(batch.count - 1)) }
            content.sound = nil
            if let url = first.url, NativePersonalNewsFeed.webURL(url.absoluteString) != nil {
                content.userInfo = ["personalNewsArticle": url.absoluteString]
            }
            let requestID = prefix(source.url) + hash(batch.map(\.id).joined(separator: "|"))
            do {
                try await center.add(UNNotificationRequest(identifier: requestID, content: content, trigger: nil))
            } catch { return }
            if records[id]?.generation != expected {
                center.removePendingNotificationRequests(withIdentifiers: [requestID])
                center.removeDeliveredNotifications(withIdentifiers: [requestID])
                return
            }
        }
        guard !Task.isCancelled, records[id]?.generation == expected else { return }
        record.seen = Array(next)
        records[id] = record
        persist()
    }
    static func copy(_ key: Int) -> String {
        let language = NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey))
        let i = ["es","en","fr","de","it","pt"].firstIndex(of: language) ?? 0
        return [
            ["Avisos de Actualidad","News alerts","Alertes d’actualité","Nachrichtenhinweise","Avvisi notizie","Alertas de notícias"],
            ["Activar avisos de todas las fuentes","Enable alerts for all feeds","Activer les alertes de toutes les sources","Hinweise für alle Quellen aktivieren","Attiva avvisi per tutte le fonti","Ativar alertas de todas as fontes"],
            ["Desactivar todos los avisos","Turn off all alerts","Désactiver toutes les alertes","Alle Hinweise deaktivieren","Disattiva tutti gli avvisi","Desativar todos os alertas"],
            ["Avisos de esta fuente: ","Alerts for this feed: ","Alertes de cette source : ","Hinweise dieser Quelle: ","Avvisi di questa fonte: ","Alertas desta fonte: "],
            ["Un aviso por fuente","One alert per feed","Une alerte par source","Ein Hinweis pro Quelle","Un avviso per fonte","Um alerta por fonte"],
            ["Un aviso por noticia","One alert per story","Une alerte par article","Ein Hinweis pro Artikel","Un avviso per notizia","Um alerta por notícia"],
            ["Solo nuevas noticias tras la primera consulta. Las consultas automáticas dependen de iOS; no son inmediatas. Los avisos agrupados abren la primera noticia.","Only new stories after the first check. Automatic checks depend on iOS; delivery is not immediate. Grouped alerts open the first story.","Uniquement les nouvelles après la première consultation. Les vérifications dépendent d’iOS. Les alertes groupées ouvrent le premier article.","Nur neue Artikel nach der ersten Abfrage. Automatische Abfragen hängen von iOS ab. Gruppierte Hinweise öffnen den ersten Artikel.","Solo nuove notizie dopo il primo controllo. I controlli dipendono da iOS. Gli avvisi raggruppati aprono la prima notizia.","Só novas notícias após a primeira consulta. As consultas dependem do iOS. Alertas agrupados abrem a primeira notícia."],
            ["y %d más","and %d more","et %d autres","und %d weitere","e altre %d","e mais %d"],
            ["No se pudieron activar los avisos. Revisa los permisos de notificaciones.","Could not enable alerts. Check notification permissions.","Impossible d’activer les alertes. Vérifiez les autorisations.","Hinweise konnten nicht aktiviert werden. Prüfe die Berechtigungen.","Impossibile attivare gli avvisi. Controlla i permessi.","Não foi possível ativar alertas. Verifique as permissões."]
        ][key][i]
    }
}
