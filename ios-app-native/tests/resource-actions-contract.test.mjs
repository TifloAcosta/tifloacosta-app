import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = name => readFileSync(new URL('../Sources/' + name, import.meta.url), 'utf8');

test('Recursos conserva el selector ajustable, categorías y aspecto nativo', () => {
  const screens = source('NativeScreens.swift');
  const section = screens.split('struct NativeResourcesScreen: View {')[1]?.split('struct NativeVideosScreen: View {')[0];
  assert.ok(section, 'NativeResourcesScreen debe existir');
  assert.match(section, /NativeChoiceMenu\(\s*title:\s*"Categoría"/);
  assert.match(section, /Section\(isSearchingResources \? "Resultados de búsqueda" : \(chosenCategory \?\? "Resultados de búsqueda"\)\)/);
  assert.match(section, /NavigationLink\s*\{\s*NativeRemoteResourceScreen/);
  assert.doesNotMatch(section, /WKWebView|UIWebView|WebView/);
});

test('Cada título de Recursos ofrece leer, guardar, descargar y compartir con VoiceOver', () => {
  const screens = source('NativeScreens.swift');
  const section = screens.split('struct NativeResourcesScreen: View {')[1]?.split('struct NativeVideosScreen: View {')[0] || '';
  for (const action of ['Leer','Guardar','Descargar','Compartir']) {
    assert.ok(section.includes('.accessibilityAction(named: Text("' + action + '"))'),
      'Acción VoiceOver ausente: ' + action);
  }
  assert.match(section, /resourceService\.saveInReader\(item, library: library\)/);
  assert.match(section, /resourceService\.exportToFiles\(item\)/);
});

test('El documento permite leer en voz alta, guardar y exportar sin capa web', () => {
  const text = source('NativeDocuments.swift');
  const service = source('NativeResourceService.swift');
  assert.match(text, /LazyVStack\(alignment: \.leading/);
  assert.match(text, /Button\("Leer en voz alta"\)/);
  assert.match(text, /Button\("Descargar en Archivos"\)/);
  assert.match(text, /Button\(MusicLocalized\.message\(imported \? "Guardado en TifloLector" : "Guardar en TifloLector"\)\)/);
  assert.match(service, /library\.importFile\(from: file, originalName: filename,/);
  assert.match(service, /preferredTitle: item\.title, sourceURL: content\.source/);
  assert.match(service, /content\.data\.write\(to: file/);
  assert.match(service, /UIDocumentPickerViewController\(forExporting:/);
  assert.match(text, /<head\\\\b/);
  assert.doesNotMatch(text + service, /WKWebView|UIWebView/);
});

test('La función de Recursos está disponible tanto en el listado como en la pantalla de lectura', () => {
  const app = source('TifloAcostaNativeApp.swift');
  assert.match(app, /@StateObject private var resourceService = NativeResourceService\(\)/);
  assert.match(app, /\.environmentObject\(resourceService\)/);
});


test('Recursos conserva el archivo original y resuelve enlaces relativos en la importación', () => {
  const service = source('NativeResourceService.swift');
  const formats = source('NativeReaderFormats.swift');
  const reader = source('NativeTifloLector.swift');
  assert.match(service, /defer \{ try\? FileManager.default.removeItem\(at: directory\) \}/);
  assert.match(reader, /filename: filename, sourceURL: sourceURL, onOCRStart:/);
  assert.match(formats, /URL\(string: raw, relativeTo: sourceURL\)\?\.absoluteURL/);
  assert.match(formats, /resolved.user == nil, resolved.password == nil/);
  assert.match(formats, /textLinks = Self.textLinks\(in: html, extracted: text, sourceURL: sourceURL\)/);
});


test('Resources shares original local file bytes on every document surface, never the URL', () => {
  const service = source('NativeResourceService.swift').split('func shareDocument(')[1].split('func exportToFiles(')[0];
  const list = source('NativeScreens.swift').split('struct NativeResourcesScreen: View {')[1].split('struct NativeVideosScreen: View {')[0];
  const details = source('NativeDocuments.swift').split('struct NativeRemoteResourceScreen: View {')[1];
  const updates = source('NativeUpdatesSettings.swift').split('private func share(_ item: NativeCatalogItem, isVideo: Bool)')[1].split('private func titleLabel')[0];
  assert.match(service, /try await payload\(for: item\)/);
  assert.match(service, /resource\.data\.write\(to: destination, options: \.atomic\)/);
  assert.match(service, /UIActivityViewController\(activityItems: \[destination\]/);
  assert.match(service, /completionWithItemsHandler/);
  assert.doesNotMatch(service, /NativeShare\.present|activityItems: \[resource\.source\]/);
  assert.match(list, /try await resourceService\.shareDocument\(item\)/);
  assert.doesNotMatch(list, /NativeShare\.present\(url:/);
  assert.match(details, /try await resourceService\.shareDocument\(item\)/);
  assert.equal((details.match(/shareResourceDocument\(\) \}/g) || []).length, 2);
  assert.doesNotMatch(details, /NativeShare\.present\(url:/);
  assert.match(updates, /if isVideo[\s\S]*NativeShare\.present\(url: url\)[\s\S]*return[\s\S]*try await resourceService\.shareDocument\(item\)/);
  assert.doesNotMatch(updates, /item\.resourceURL/);
});
