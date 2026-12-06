import XCTest

/// Diagnostic captures from an unsigned, disposable simulator installation.
// Validation trigger for the 2026-12-01 TestFlight candidate; no behavioral change.
final class VisualAuditTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    private func launch(_ app: XCUIApplication, textSize: Int) {
        if app.state != .notRunning { app.terminate() }
        app.launchArguments = ["-AppleLanguages", "(es)", "-AppleLocale", "es_ES",
                               "-native-ios-language", "0", "-native-ios-color-scheme", "0",
                               "-native-ios-text-size", String(textSize)]
        app.launch()
    }

    private func reveal(_ app: XCUIApplication, _ element: XCUIElement) -> Bool {
        if element.exists && element.isHittable { return true }
        for _ in 0..<12 {
            app.swipeUp()
            if element.exists && element.isHittable { return true }
        }
        for _ in 0..<12 {
            app.swipeDown()
            if element.exists && element.isHittable { return true }
        }
        return false
    }

    private func capture(_ app: XCUIApplication, _ label: String) {
        // XCTest's idle detection can finish before SwiftUI's navigation
        // transition has visually settled. Capture the steady state instead.
        Thread.sleep(forTimeInterval: 1.2)
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = label
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    private func openRoot(_ app: XCUIApplication, _ key: String) {
        let element = app.descendants(matching: .any).matching(identifier: "tiflo.home." + key).firstMatch
        XCTAssertTrue(reveal(app, element), "Root not reachable: " + key)
        element.tap()
    }

    private func openLabel(_ app: XCUIApplication, _ label: String) {
        let predicate = NSPredicate(format: "label == %@", label)
        let button = app.buttons.matching(predicate).firstMatch
        if reveal(app, button) { button.tap(); return }
        let element = app.descendants(matching: .any).matching(predicate).firstMatch
        let reachable = reveal(app, element)
        if !reachable {
            print("VISUAL AUDIT FAILURE: " + label + "\n" + app.debugDescription)
            capture(app, "failure-" + label)
        }
        XCTAssertTrue(reachable, "Control not reachable: " + label)
        element.tap()
    }

    private func auditReader(_ app: XCUIApplication, textSize: Int) {
        app.terminate()
        app.launchArguments = ["-tiflo-reader-diagnostics", "-native-ios-language", "0",
                               "-native-ios-text-size", String(textSize)]
        app.launch()
        let ready = app.staticTexts["tiflo.reader.audit.ready"]
        let failure = app.staticTexts["tiflo.reader.audit.error"]
        let completed = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            ready.exists || failure.exists
        }, object: app)
        XCTAssertEqual(XCTWaiter.wait(for: [completed], timeout: 220), .completed)
        XCTAssertFalse(failure.exists, failure.exists ? failure.label : "")
        XCTAssertTrue(ready.exists)
        print(ready.label)
        app.buttons["Abrir PDF grande de prueba"].tap()
        XCTAssertTrue(app.buttons["Acciones"].waitForExistence(timeout: 20))
        let back = app.navigationBars.buttons.firstMatch
        XCTAssertTrue(back.exists)
        back.tap()
        XCTAssertTrue(app.buttons["Abrir escaneo de prueba"].waitForExistence(timeout: 10))
        app.buttons["Abrir escaneo de prueba"].tap()
        let notice = app.staticTexts.matching(NSPredicate(
            format: "label CONTAINS %@", "Reconocimiento completado.")).firstMatch
        XCTAssertTrue(app.buttons["Acciones"].waitForExistence(timeout: 20))
        XCTAssertFalse(notice.exists)
        app.buttons["Acciones"].tap()
        XCTAssertTrue(notice.waitForExistence(timeout: 10))
        capture(app, "36-reader-ocr-actions")
    }

    private func audit(_ textSize: Int) {
        let app = XCUIApplication()
        let sections = [("Actualidad", "news"), ("Recursos", "resources"),
                        ("TifloLector", "reader"), ("Mi Música", "music"),
                        ("Multicines Accesibles", "cinema"), ("Novedades", "updates"),
                        ("Descargar desde un enlace", "downloads"), ("Favoritos", "favorites"),
                        ("Vídeos", "videos"), ("Podcast", "podcast"), ("Configuración", "settings")]
        launch(app, textSize: textSize)
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "tiflo.home.Actualidad").firstMatch.waitForExistence(timeout: 30))
        capture(app, "00-home")
        auditReader(app, textSize: textSize)
        for (index, section) in sections.enumerated() {
            launch(app, textSize: textSize)
            openRoot(app, section.0)
            capture(app, String(format: "%02d-%@", index + 1, section.1))
        }

        launch(app, textSize: textSize)
        openRoot(app, "Descargar desde un enlace")
        let instructions = app.descendants(matching: .any).matching(identifier: "tiflo.download.instructions").firstMatch
        XCTAssertTrue(instructions.waitForExistence(timeout: 20))
        capture(app, "15-download-instructions")
        let address = app.textFields.firstMatch
        XCTAssertTrue(reveal(app, address))
        capture(app, "16-download-controls")

        launch(app, textSize: textSize)
        openRoot(app, "Vídeos")
        openLabel(app, "Buscar en YouTube")
        let search = app.textFields.matching(identifier: "tiflo.youtube.search.field").firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 20))
        XCTAssertTrue(reveal(app, search))
        capture(app, "17-youtube-search")

        // Inspect the reading-mode and equalizer adjustments added after
        // the previous visual evidence. The simulator is disposable.
        launch(app, textSize: textSize)
        openRoot(app, "TifloLector")
        let readerSettings = app.descendants(matching: .any).matching(identifier: "tiflo.reader.settings").firstMatch
        XCTAssertTrue(reveal(app, readerSettings))
        readerSettings.tap()
        let readingSettings = app.descendants(matching: .any).matching(identifier: "tiflo.reader.presentation.settings").firstMatch
        XCTAssertTrue(reveal(app, readingSettings))
        readingSettings.tap()
        let mode = app.descendants(matching: .any).matching(identifier: "tiflo.reader.presentation.mode").firstMatch
        XCTAssertTrue(reveal(app, mode))
        capture(app, "25-reader-mode")
        let initialMode = mode.value as? String
        let options = ["Voz", "Visual", "Braille"]
        for _ in options.indices {
            if mode.value as? String == "Braille" {
                capture(app, "26-reader-braille")
                let help = app.descendants(matching: .any).matching(identifier: "tiflo.reader.braille.help").firstMatch
                XCTAssertTrue(reveal(app, help))
                help.tap()
                XCTAssertTrue(app.alerts.buttons["Cerrar"].waitForExistence(timeout: 10))
                capture(app, "27-reader-braille-help")
                app.alerts.buttons["Cerrar"].tap()
                XCTAssertTrue(reveal(app, mode))
            }
            guard let value = mode.value as? String, let index = options.firstIndex(of: value) else {
                XCTFail("Unknown reading mode value")
                return
            }
            let nextValue = options[(index + 1) % options.count]
            mode.tap()
            let option = app.buttons.matching(NSPredicate(format: "label == %@", nextValue)).firstMatch
            guard option.waitForExistence(timeout: 10), option.isHittable else {
                XCTFail("Reading mode option not reachable: \(nextValue)")
                return
            }
            option.tap()
            XCTAssertEqual(mode.value as? String, nextValue)
        }
        XCTAssertEqual(mode.value as? String, initialMode)

        launch(app, textSize: textSize)
        openRoot(app, "Mi Música")
        openLabel(app, "Ajustes")
        openLabel(app, "Ecualizador")
        let bass = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Graves profundos")).firstMatch
        XCTAssertTrue(reveal(app, bass))
        capture(app, "28-music-equalizer-bass")
        let treble = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Agudos y brillo")).firstMatch
        XCTAssertTrue(reveal(app, treble))
        capture(app, "29-music-equalizer-treble")

        // Inspect the changed cinema surfaces in all three display variants.
        // Never submit a real search or access a remote account.
        for (label, name) in [("Buscar obras", "search"), ("Favoritos", "favorites"),
                              ("Historial de Multicines", "history"), ("Mi colección personal", "personal")] {
            launch(app, textSize: textSize)
            openRoot(app, "Multicines Accesibles")
            openLabel(app, label)
            capture(app, "20-cinema-" + name)
            if name == "search" {
                let field = app.textFields.firstMatch
                XCTAssertTrue(reveal(app, field), "Cinema search field not reachable")
                capture(app, "21-cinema-search-field")
            }
        }
        launch(app, textSize: textSize)
        openRoot(app, "Multicines Accesibles")
        openLabel(app, "Plataformas")
        capture(app, "22-cinema-platforms")
        openLabel(app, "Español")
        capture(app, "23-cinema-spanish")
        openLabel(app, "Universo Audesc")
        capture(app, "24-cinema-audesc-languages")

        for (provider, name) in [("Google Drive", "google-drive"), ("Dropbox", "dropbox")] {
            launch(app, textSize: textSize)
            openRoot(app, "Mi Música")
            openLabel(app, "Organizar mi música")
            openLabel(app, "Nubes")
            XCTAssertTrue(app.navigationBars["Nubes"].waitForExistence(timeout: 10), "Nubes destination did not open")
            capture(app, "12-cloud-menu-" + name)
            openLabel(app, provider)
            XCTAssertTrue(app.navigationBars[provider].waitForExistence(timeout: 10), "Cloud destination did not open: " + provider)
            capture(app, "13-cloud-" + name)
            // Do not connect accounts or import files.
        }
        launch(app, textSize: textSize)
        openRoot(app, "Configuración")
        let backup = app.buttons.matching(identifier: "tiflo.settings.backups").firstMatch
        XCTAssertTrue(reveal(app, backup))
        backup.tap()
        let close = app.buttons.matching(identifier: "tiflo.backup.close").firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 30))
        capture(app, "14-backups")
        // No changes to backup configuration, no uploads or restoration.

        launch(app, textSize: textSize)
        openRoot(app, "Configuración")
        openLabel(app, "Comunicar incidencia de accesibilidad")
        let diagnostics = app.switches["Incluir diagnóstico básico"].firstMatch
        XCTAssertTrue(reveal(app, diagnostics))
        XCTAssertEqual(diagnostics.value as? String, "0")
        let summary = app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "Catálogo. Recursos:")).firstMatch
        XCTAssertFalse(summary.exists)
        capture(app, "18-report-diagnostics-off")
        diagnostics.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        let enabled = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "1"), object: diagnostics)
        XCTAssertEqual(XCTWaiter.wait(for: [enabled], timeout: 5), .completed)
        XCTAssertTrue(reveal(app, summary), "The optional catalog summary must appear after enabling diagnostics")
        capture(app, "19-report-diagnostics-on")
    }

    func testStandard() { audit(0) }
    func testLarge() { audit(3) }
}
