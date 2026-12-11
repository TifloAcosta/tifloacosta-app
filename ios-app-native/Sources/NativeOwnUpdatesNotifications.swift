import Foundation
import Combine
import UserNotifications
import SwiftUI
import StoreKit
import UIKit

/// Quiet delivery in Notification Center while the app is foregrounded.
/// VoiceOver is not interrupted by a banner while the user is reading.
final class NativeLocalNotificationDelegate: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NativeLocalNotificationDelegate()

    func userNotificationCenter(_ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.list])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void) {
        let request = response.notification.request
        guard response.actionIdentifier == UNNotificationDefaultActionIdentifier,
              request.identifier.hasPrefix("tiflo-personal-news-"),
              let raw = request.content.userInfo["personalNewsArticle"] as? String,
              let url = URL(string: raw), ["https","http"].contains(url.scheme?.lowercased() ?? ""),
              url.host?.isEmpty == false, url.user == nil, url.password == nil else {
            completionHandler()
            return
        }
        Task { @MainActor in
            UIApplication.shared.open(url, options: [:]) { _ in completionHandler() }
        }
    }
}

/// Opt-in local notifications for *own* TifloAcosta documents and channel
/// videos only. External news, podcast RSS and third-party feeds are excluded.
@MainActor
final class NativeOwnUpdatesNotifications: ObservableObject {
    static let shared = NativeOwnUpdatesNotifications()

    @Published private(set) var enabled: Bool
    @Published var status = ""

    private let enabledKey = "native-own-updates-notifications-enabled-v1"
    private let seenKey = "native-own-updates-notifications-seen-v1"

    private init() {
        enabled = UserDefaults.standard.bool(forKey: enabledKey)
    }

    func enable() async {
        do {
            let accepted = try await UNUserNotificationCenter.current()
                .requestAuthorization(options: [.alert, .badge, .sound])
            enabled = accepted
            UserDefaults.standard.set(accepted, forKey: enabledKey)
            status = accepted
                ? "Avisos activados para novedades propias de TifloAcosta."
                : "No se ha concedido permiso para los avisos. Puedes revisarlo en Ajustes de iOS."
        } catch {
            enabled = false
            UserDefaults.standard.set(false, forKey: enabledKey)
            status = MusicLocalized.format("No se pudieron activar los avisos: %@", error.localizedDescription)
        }
    }

    func disable() {
        enabled = false
        UserDefaults.standard.set(false, forKey: enabledKey)
        status = MusicLocalized.message("Avisos automáticos desactivados.")
    }

    /// Runs only when the app successfully refreshes its native catalog.
    /// First refresh establishes a baseline, never alerts about old items.
    func checkOwnContent(resources: [NativeCatalogItem],
                         videos: [NativeCatalogItem]) async {
        let ownDocuments = resources.filter {
            $0.isNew == true && $0.resourceURL != nil
        }.map { ("document:" + $0.id + ":" + ($0.lang ?? ""), $0.title) }
        let ownVideos = videos.filter { $0.videoURL != nil }
            .map { ("video:" + $0.id, $0.title) }
        // A multilingual entry or a duplicated video ID should count once.
        var uniqueIDs = Set<String>()
        let candidates = (ownDocuments + ownVideos).filter {
            uniqueIDs.insert($0.0).inserted
        }
        let defaults = UserDefaults.standard
        let existing = defaults.stringArray(forKey: seenKey)
        var seen = Set(existing ?? [])
        let additions = candidates.filter { !seen.contains($0.0) }
        let currentIDs = Set(candidates.map(\.0))

        // On first launch establish a baseline; never announce old items.
        if existing == nil {
            defaults.set(Array(currentIDs).sorted(), forKey: seenKey)
            return
        }
        guard !additions.isEmpty else { return }

        // If the user has opted out, keep the baseline current without notifying.
        if !enabled {
            seen.formUnion(currentIDs)
            defaults.set(Array(seen).sorted(), forKey: seenKey)
            return
        }

        let settings = await UNUserNotificationCenter.current().notificationSettings()
        guard settings.authorizationStatus == .authorized ||
              settings.authorizationStatus == .provisional else {
            status = MusicLocalized.message("Los avisos están bloqueados en Ajustes de iOS.")
            // Do not mark unsent items as seen: they can be retried.
            return
        }
        // One digest prevents a burst of individual alerts after a refresh.
        let content = UNMutableNotificationContent()
        content.title = MusicLocalized.message("Novedades de TifloAcosta")
        if additions.count == 1, let only = additions.first {
            content.body = only.1
        } else {
            content.body = MusicLocalized.format("Hay %d nuevas incorporaciones propias: documentos o vídeos.", additions.count)
        }
        content.sound = nil
        let request = UNNotificationRequest(
            identifier: "tiflo-own-updates-" + UUID().uuidString,
            content: content, trigger: nil
        )
        do {
            try await UNUserNotificationCenter.current().add(request)
            // Record delivery only after successfully scheduling the alert.
            seen.formUnion(currentIDs)
            defaults.set(Array(seen).sorted(), forKey: seenKey)
        } catch {
            status = MusicLocalized.format("No se pudo mostrar el aviso: %@", error.localizedDescription)
        }
    }
}


// Public App Store metadata only; never use App Store Connect credentials.
// ISO 3166-1 alpha-3 to alpha-2, generated from the ISO country list.
enum NativeStoreUpdatePolicy {
    static func country(_ code: String) -> String? {
        let pairs = "ABWAW AFGAF AGOAO AIAAI ALAAX ALBAL ANDAD AREAE ARGAR ARMAM ASMAS ATAAQ ATFTF ATGAG AUSAU AUTAT AZEAZ BDIBI BELBE BENBJ BESBQ BFABF BGDBD BGRBG BHRBH BHSBS BIHBA BLMBL BLRBY BLZBZ BMUBM BOLBO BRABR BRBBB BRNBN BTNBT BVTBV BWABW CAFCF CANCA CCKCC CHECH CHLCL CHNCN CIVCI CMRCM CODCD COGCG COKCK COLCO COMKM CPVCV CRICR CUBCU CUWCW CXRCX CYMKY CYPCY CZECZ DEUDE DJIDJ DMADM DNKDK DOMDO DZADZ ECUEC EGYEG ERIER ESHEH ESPES ESTEE ETHET FINFI FJIFJ FLKFK FRAFR FROFO FSMFM GABGA GBRGB GEOGE GGYGG GHAGH GIBGI GINGN GLPGP GMBGM GNBGW GNQGQ GRCGR GRDGD GRLGL GTMGT GUFGF GUMGU GUYGY HKGHK HMDHM HNDHN HRVHR HTIHT HUNHU IDNID IMNIM INDIN IOTIO IRLIE IRNIR IRQIQ ISLIS ISRIL ITAIT JAMJM JEYJE JORJO JPNJP KAZKZ KENKE KGZKG KHMKH KIRKI KNAKN KORKR KWTKW LAOLA LBNLB LBRLR LBYLY LCALC LIELI LKALK LSOLS LTULT LUXLU LVALV MACMO MAFMF MARMA MCOMC MDAMD MDGMG MDVMV MEXMX MHLMH MKDMK MLIML MLTMT MMRMM MNEME MNGMN MNPMP MOZMZ MRTMR MSRMS MTQMQ MUSMU MWIMW MYSMY MYTYT NAMNA NCLNC NERNE NFKNF NGANG NICNI NIUNU NLDNL NORNO NPLNP NRUNR NZLNZ OMNOM PAKPK PANPA PCNPN PERPE PHLPH PLWPW PNGPG POLPL PRIPR PRKKP PRTPT PRYPY PSEPS PYFPF QATQA REURE ROURO RUSRU RWARW SAUSA SDNSD SENSN SGPSG SGSGS SHNSH SJMSJ SLBSB SLESL SLVSV SMRSM SOMSO SPMPM SRBRS SSDSS STPST SURSR SVKSK SVNSI SWESE SWZSZ SXMSX SYCSC SYRSY TCATC TCDTD TGOTG THATH TJKTJ TKLTK TKMTM TLSTL TONTO TTOTT TUNTN TURTR TUVTV TWNTW TZATZ UGAUG UKRUA UMIUM URYUY USAUS UZBUZ VATVA VCTVC VENVE VGBVG VIRVI VNMVN VUTVU WLFWF WSMWS YEMYE ZAFZA ZMBZM ZWEZW"
        return pairs.split(separator: " ").first { $0.prefix(3) == code.uppercased() }
            .map { String($0.suffix(2)).lowercased() }
    }

    static func compare(_ left: String, _ right: String) -> Int? {
        func parts(_ value: String) -> [Int]? {
            let components = value.split(separator: ".", omittingEmptySubsequences: false)
            guard (1...4).contains(components.count) else { return nil }
            let numbers = components.compactMap { Int($0) }
            guard numbers.count == components.count, numbers.allSatisfy({ $0 >= 0 }) else { return nil }
            return numbers
        }
        guard let a = parts(left), let b = parts(right) else { return nil }
        for index in 0..<max(a.count,b.count) {
            let x = index < a.count ? a[index] : 0
            let y = index < b.count ? b[index] : 0
            if x != y { return x < y ? -1 : 1 }
        }
        return 0
    }

    static func copy(_ index: Int, language: String) -> String {
        let column = ["es","en","fr","de","it","pt"].firstIndex(of: language) ?? 0
        return [
            ["Hay una actualización de TifloAcosta disponible","A TifloAcosta update is available","Une mise à jour de TifloAcosta est disponible","Ein TifloAcosta-Update ist verfügbar","È disponibile un aggiornamento di TifloAcosta","Está disponível uma atualização do TifloAcosta"],
            ["Actualizar","Update","Mettre à jour","Aktualisieren","Aggiorna","Atualizar"],
            ["Ahora no","Not now","Pas maintenant","Nicht jetzt","Non ora","Agora não"]
        ][index][column]
    }
}

private struct NativeStoreLookupResponse: Decodable {
    struct Entry: Decodable {
        let trackId: Int
        let bundleId: String
        let version: String
        let minimumOsVersion: String
    }
    let results: [Entry]
}

/// An inline, optional home notice. No modal, automatic installation or notification permission.
@MainActor struct NativeStoreUpdateNotice: View {
    @Environment(\.openURL) private var openURL
    @State private var offered: String?
    @State private var region: String?
    let language: String
    private let defaults = UserDefaults.standard
    private let prefix = "native-store-update-v1."
    private let appID = 6820517829

    private func check() async {
        guard Bundle.main.bundleIdentifier == "com.tifloacosta.app",
              let installed = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String else { return }
        let now = Date().timeIntervalSince1970
        let last = defaults.double(forKey: prefix + "last-check")
        guard now < last || now - last >= 3600 else { return }
        defaults.set(now, forKey: prefix + "last-check")
        do {
            // No refresh(): it can prompt for authentication. Sandbox and TestFlight never announce.
            guard case .verified(let transaction) = try await AppTransaction.shared,
                  transaction.environment == .production,
                  transaction.bundleID == "com.tifloacosta.app",
                  transaction.appID == UInt64(appID),
                  let storefront = await Storefront.current,
                  let country = NativeStoreUpdatePolicy.country(storefront.countryCode) else { return }
            var components = URLComponents(string: "https://itunes.apple.com/lookup")
            components?.queryItems = [URLQueryItem(name:"id",value:String(appID)),URLQueryItem(name:"country",value:country)]
            guard let url = components?.url else { return }
            let request = URLRequest(url:url,cachePolicy:.reloadIgnoringLocalCacheData,timeoutInterval:8)
            let (data,response) = try await URLSession.shared.data(for:request)
            guard !Task.isCancelled,
                  (response as? HTTPURLResponse)?.statusCode == 200,
                  response.url?.host == "itunes.apple.com",
                  data.count <= 1_000_000,
                  let record = try JSONDecoder().decode(NativeStoreLookupResponse.self,from:data).results.first(where:{
                      $0.trackId == appID && $0.bundleId == "com.tifloacosta.app"
                  }),
                  NativeStoreUpdatePolicy.compare(record.version,installed) == 1 else { return }
            let os = ProcessInfo.processInfo.operatingSystemVersion
            let currentOS = "\(os.majorVersion).\(os.minorVersion).\(os.patchVersion)"
            guard let compatibility = NativeStoreUpdatePolicy.compare(currentOS,record.minimumOsVersion),
                  compatibility >= 0 else { return }
            let snoozed = defaults.string(forKey:prefix+"snoozed-version")
            let until = defaults.double(forKey:prefix+"snoozed-until")
            guard snoozed != record.version || until <= now else { return }
            region = country
            offered = record.version
        } catch { /* Offline, incompatible or unavailable: no notice. */ }
    }

    private func snooze(_ version:String) {
        defaults.set(version,forKey:prefix+"snoozed-version")
        defaults.set(Date().timeIntervalSince1970+86400,forKey:prefix+"snoozed-until")
        offered = nil
    }

    var body: some View {
        VStack(alignment:.leading,spacing:8) {
            if let version = offered, let country = region {
                Text(NativeStoreUpdatePolicy.copy(0,language:language) + ": " + version)
                Button(NativeStoreUpdatePolicy.copy(1,language:language)) {
                    guard let url = URL(string:"https://apps.apple.com/\(country)/app/id\(appID)") else { return }
                    openURL(url) { accepted in
                        if accepted { snooze(version) }
                    }
                }
                Button(NativeStoreUpdatePolicy.copy(2,language:language)) { snooze(version) }
            }
        }
        .task { await check() }
    }
}
